package com.aitorgf.threekt.loaders.gltf

import com.aitorgf.threekt.core.*
import com.aitorgf.threekt.serializers.ObjectNode
import kotlin.io.encoding.Base64

internal class GLTFAccessors(
    private val json: ObjectNode,
    private val binary: ByteArray?,
    private val resources: Map<String, ByteArray>,
    private val meshoptDecoder: MeshoptDecoder?,
) {
    private val decodedViews = mutableMapOf<Int, ByteArray>()
    private val buffers = mutableMapOf<Int, ByteArray>()
    private val accessors = mutableMapOf<Int, BufferAttribute>()
    private val views = json.objects("bufferViews")
    private val definitions = json.objects("accessors")

    fun resource(uri: String): ByteArray = if (uri.startsWith("data:")) {
        val header = uri.substringBefore(',')
        val payload = uri.substringAfter(',').encodeToByteArray()
        val decoded = ByteArray(payload.size)
        var input = 0
        var output = 0
        while (input < payload.size) {
            val byte = payload[input++]
            decoded[output++] = if (byte == '%'.code.toByte()) {
                require(input + 1 < payload.size) { "GLTFLoader: Incomplete escape in a data URI." }
                val high = payload[input++].toInt().toChar().digitToInt(16)
                val low = payload[input++].toInt().toChar().digitToInt(16)
                (high * 16 + low).toByte()
            } else byte
        }
        val bytes = decoded.copyOf(output)
        if (header.endsWith(";base64")) Base64.decode(bytes) else bytes
    } else requireNotNull(resources[uri]) { "GLTFLoader: Missing external resource '$uri'." }

    private fun buffer(index: Int): ByteArray = buffers.getOrPut(index) {
        val entry = json.objects("buffers")[index]
        val data = (entry.value("uri") as? String)?.let(::resource) ?: requireNotNull(binary)
        require(data.size >= entry.read("byteLength", 0)) { "GLTFLoader: Truncated buffer $index." }
        data
    }

    private fun view(index: Int): Triple<ByteArray, Int, Int> {
        val view = views[index]
        val compressed = view.extension("EXT_meshopt_compression")
        if (compressed != null && meshoptDecoder != null) {
            val decoded = decodedViews.getOrPut(index) {
                val count = compressed.read("count", 0)
                val stride = compressed.read("byteStride", 0)
                val offset = compressed.read("byteOffset", 0)
                val length = compressed.read("byteLength", 0)
                val bytes = buffer(compressed.read("buffer", 0))
                require(stride > 0 && count in 0..Int.MAX_VALUE / stride &&
                    offset in 0..bytes.size && length in 0..bytes.size - offset)
                meshoptDecoder.decode(bytes.copyOfRange(offset, offset + length), count, stride,
                    compressed.read("mode", ""), compressed.read("filter", "NONE")).also {
                    require(it.size == count * stride && it.size == view.read("byteLength", 0))
                }
            }
            return Triple(decoded, 0, decoded.size)
        }
        val required = json.strings("extensionsRequired") ?: emptyArray()
        require(compressed == null || "EXT_meshopt_compression" !in required) {
            "GLTFLoader: Meshopt compression requires a decoder."
        }
        val bytes = buffer(view.read("buffer", 0))
        val offset = view.read("byteOffset", 0)
        val length = view.read("byteLength", 0)
        require(offset in 0..bytes.size && length in 0..bytes.size - offset)
        return Triple(bytes, offset, length)
    }

    fun loadBufferView(index: Int): ByteArray {
        val (bytes, offset, length) = view(index)
        return bytes.copyOfRange(offset, offset + length)
    }

    private fun read(index: Int, offset: Int, count: Int, components: Int, columns: Int, bytesPerComponent: Int): IntArray {
        val (bytes, start, length) = view(index)
        val rows = components / columns
        val columnBytes = rows * bytesPerComponent
        val columnStride = if (columns == 1) columnBytes else (columnBytes + 3) and -4
        val elementBytes = columns * columnStride
        val stride = views[index].read("byteStride", elementBytes)
        require(stride >= elementBytes && offset in 0..length)
        val end = if (count == 0) offset.toLong() else offset.toLong() + (count - 1L) * stride + elementBytes
        require(end <= length) { "GLTFLoader: Accessor exceeds its buffer view." }
        val reader = BinaryReader(bytes, littleEndian = true)
        return IntArray(count * components) { item ->
            val component = item % components
            reader.offset = start + offset + item / components * stride +
                component / rows * columnStride + component % rows * bytesPerComponent
            reader.int(bytesPerComponent)
        }
    }

    fun loadAccessor(index: Int): BufferAttribute = accessors.getOrPut(index) {
        val source = definitions[index]
        val (components, columns) = when (source.name) {
            "SCALAR" -> 1 to 1
            "VEC2" -> 2 to 1
            "VEC3" -> 3 to 1
            "VEC4" -> 4 to 1
            "MAT2" -> 4 to 2
            "MAT3" -> 9 to 3
            "MAT4" -> 16 to 4
            else -> error("GLTFLoader: Unsupported accessor type '${source.name}'.")
        }
        val count = source.read("count", 0)
        require(count in 0..Int.MAX_VALUE / components)
        val type = source.read("componentType", 0)
        val width = when (type) {
            5120, 5121 -> 1
            5122, 5123 -> 2
            5125, 5126 -> 4
            else -> error("GLTFLoader: Unsupported accessor component type $type.")
        }
        val viewIndex = source.read("bufferView", -1)
        val data = if (viewIndex >= 0) read(viewIndex, source.read("byteOffset", 0), count, components, columns, width)
        else IntArray(components * count)
        source.objects("sparse").firstOrNull()?.let { sparse ->
            val patchCount = sparse.read("count", 0)
            require(patchCount in 0..count)
            val indexData = sparse.objects("indices").single()
            val indexWidth = when (indexData.read("componentType", 0)) {
                5121 -> 1
                5123 -> 2
                5125 -> 4
                else -> error("GLTFLoader: Invalid sparse index component type.")
            }
            val indices = read(indexData.read("bufferView", -1), indexData.read("byteOffset", 0), patchCount, 1, 1, indexWidth)
            val patch = sparse.objects("values").single()
            val values = read(patch.read("bufferView", -1), patch.read("byteOffset", 0), patchCount, components, columns, width)
            indices.forEachIndexed { i, target ->
                require(target in 0 until count && (i == 0 || target > indices[i - 1]))
                values.copyInto(data, target * components, i * components, (i + 1) * components)
            }
        }
        typedAttribute(data, components, type, source.read("normalized", false))
    }

    /** Draco's browser adapter returns floats; restore the accessor's integer storage and normalization. */
    fun applyDracoAccessor(index: Int, attribute: BufferAttribute): BufferAttribute {
        val source = definitions.getOrNull(index) ?: return attribute
        val type = source.read("componentType", 5126)
        if (type == 5126 || attribute !is Float32BufferAttribute) return attribute
        val components = attribute.itemSize
        val values = IntArray(attribute.count * components) {
            attribute.getComponent(it / components, it % components).toInt()
        }
        return typedAttribute(values, components, type, source.read("normalized", false))
    }

    private fun typedAttribute(data: IntArray, components: Int, type: Int, normalized: Boolean): BufferAttribute = when (type) {
        5120 -> Int8BufferAttribute(ByteArray(data.size) { data[it].toByte() }, components, normalized)
        5121 -> Uint8BufferAttribute(ByteArray(data.size) { data[it].toByte() }, components, normalized)
        5122 -> Int16BufferAttribute(ShortArray(data.size) { data[it].toShort() }, components, normalized)
        5123 -> Uint16BufferAttribute(ShortArray(data.size) { data[it].toShort() }, components, normalized)
        5125 -> Uint32BufferAttribute(data, components, normalized)
        5126 -> Float32BufferAttribute(FloatArray(data.size) { Float.fromBits(data[it]) }, components)
        else -> error("GLTFLoader: Unsupported accessor component type $type.")
    }

    fun values(index: Int): DoubleArray {
        val attribute = loadAccessor(index)
        return DoubleArray(attribute.count * attribute.itemSize) { attribute.getComponent(it / attribute.itemSize, it % attribute.itemSize) }
    }
}

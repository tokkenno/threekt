package com.aitorgf.threekt.loaders.gltf

import com.aitorgf.threekt.loaders.textures.KTX2Loader
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.json.JsonSerializer
import kotlin.js.JsExport

/**
 * Reads glTF 2.0 JSON and GLB containers. As with other Threekt loaders, callers fetch the model and
 * its external resources. Use [getResourceUris] to discover the latter before calling [parse].
 * Browser textures update in place as their images finish decoding. The loader uses the renderer's
 * existing texture coordinates and skinning support. Applications supply compression decoders through the setters.
 */
@JsExport
class GLTFLoader {
    private var dracoLoader: DRACOLoader? = null
    private var meshoptDecoder: MeshoptDecoder? = null
    private var ktx2Loader: KTX2Loader? = null

    /** Installs the decoder for EXT_meshopt_compression buffer views. */
    fun setMeshoptDecoder(decoder: MeshoptDecoder): GLTFLoader = apply { meshoptDecoder = decoder }

    /** Installs the loader for KHR_texture_basisu images. */
    fun setKTX2Loader(loader: KTX2Loader): GLTFLoader = apply { ktx2Loader = loader }

    /** Installs the decoder used for primitives with KHR_draco_mesh_compression. */
    fun setDRACOLoader(loader: DRACOLoader): GLTFLoader = apply { dracoLoader = loader }

    /** Lists the external buffer and image URIs declared by the document. */
    fun getResourceUris(data: ByteArray): Array<String> {
        val json = readContainer(data).first
        return (json.objects("buffers") + json.objects("images")).mapNotNull { it.value("uri") as? String }
            .filterNot { it.startsWith("data:") }.distinct().toTypedArray()
    }

    /** Returns the scene, animations and typed access to the parsed resources. */
    fun parse(data: ByteArray, resources: Array<GLTFResource> = emptyArray()): GLTF {
        val (json, binary) = readContainer(data)
        require(json.objects("asset").firstOrNull()?.value("version") == "2.0") { "GLTFLoader: Expected glTF 2.0." }
        return GLTF(GLTFParser(json, binary, resources.associate { it.uri to it.data }, dracoLoader, meshoptDecoder, ktx2Loader))
    }

    private fun readContainer(data: ByteArray): Pair<ObjectNode, ByteArray?> {
        val reader = BinaryReader(data, littleEndian = true)
        var binary: ByteArray? = null
        val source = if (data.size < 4 || reader.int() != 0x46546c67) data.decodeToString()
        else {
            require(reader.int() == 2 && reader.int() == data.size) { "GLTFLoader: Invalid GLB header." }
            val length = reader.int()
            require(reader.int() == 0x4e4f534a && length in 0..data.size - reader.offset) { "GLTFLoader: Invalid GLB JSON chunk." }
            val json = data.decodeToString(reader.offset, reader.offset + length)
            reader.offset += length
            while (reader.offset < data.size) {
                val size = reader.int()
                val type = reader.int()
                require(size in 0..data.size - reader.offset) { "GLTFLoader: Invalid GLB chunk length." }
                if (type == 0x004e4942 && binary == null) binary = data.copyOfRange(reader.offset, reader.offset + size)
                reader.offset += size
            }
            json
        }
        return ObjectNode.of(JsonSerializer().parse(source.removePrefix("\uFEFF"))) to binary
    }
}

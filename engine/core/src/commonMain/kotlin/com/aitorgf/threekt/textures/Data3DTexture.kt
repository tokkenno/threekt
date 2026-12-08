package com.aitorgf.threekt.textures

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * Raw three-dimensional texels, ordered with X changing fastest, then Y and Z.
 * Threekt retains an unsigned-byte array with fixed dimensions and format.
 */
@JsExport
class Data3DTexture(
    val data: ByteArray,
    val width: Int,
    val height: Int,
    val depth: Int,
    val format: TextureFormat = TextureFormat.RGBA,
) : Texture() {
    init {
        require(width > 0 && height > 0 && depth > 0 && data.size.toLong() == width.toLong() * height * depth * format.components)
        colorSpace = ColorSpace.None
        minFilter = TextureFilter.Nearest
        magFilter = TextureFilter.Nearest
        generateMipmaps = false
        flipY = false
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("width", width), ValueNode("height", height), ValueNode("depth", depth), ValueNode("format", format.name),
        ValueNode("data", IntArray(data.size) { data[it].toInt() and 255 }),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val objectNode = ObjectNode.of(node)
        require(objectNode.read("width", width) == width && objectNode.read("height", height) == height &&
            objectNode.read("depth", depth) == depth && objectNode.enum("format", format) == format)
        objectNode.ints("data")?.let { values ->
            require(values.size == data.size)
            values.forEachIndexed { index, value -> data[index] = value.toByte() }
        }
        markUpdated()
    }
}

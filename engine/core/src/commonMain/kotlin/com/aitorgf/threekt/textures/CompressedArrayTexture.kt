package com.aitorgf.threekt.textures

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * An array texture with one compressed mip level. Threekt supports fixed-size ETC2 RGBA layers and
 * stores the blocks for all layers contiguously in [data]. Each ETC2 block covers 4 × 4 texels.
 */
@JsExport
class CompressedArrayTexture(val data: ByteArray, val width: Int, val height: Int, val depth: Int) : Texture() {
    /** Number of bytes in each layer. */
    val layerSize: Int
        get() = ((width + 3) / 4) * ((height + 3) / 4) * 16

    init {
        require(width > 0 && height > 0 && depth > 0 && layerSize.toLong() * depth == data.size.toLong())
        colorSpace = ColorSpace.None
        minFilter = TextureFilter.Linear
        magFilter = TextureFilter.Linear
        generateMipmaps = false
        flipY = false
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("width", width), ValueNode("height", height), ValueNode("depth", depth),
        ValueNode("data", IntArray(data.size) { data[it].toInt() and 255 }),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val objectNode = ObjectNode.of(node)
        require(objectNode.read("width", width) == width && objectNode.read("height", height) == height &&
            objectNode.read("depth", depth) == depth)
        objectNode.ints("data")?.let { values ->
            require(values.size == data.size)
            values.forEachIndexed { index, value -> data[index] = value.toByte() }
        }
        markUpdated()
    }
}

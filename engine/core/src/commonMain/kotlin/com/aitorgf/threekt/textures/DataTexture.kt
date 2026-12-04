package com.aitorgf.threekt.textures

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** A tightly packed RGBA8 pixel array with its first row at the bottom. Call [markUpdated] after writes. */
@JsExport
open class DataTexture(val data: ByteArray, val width: Int, val height: Int) : Texture() {
    init {
        require(width > 0 && height > 0 && width.toLong() * height * 4 == data.size.toLong())
        colorSpace = ColorSpace.None
        minFilter = TextureFilter.Nearest
        magFilter = TextureFilter.Nearest
        generateMipmaps = false
        flipY = false
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("width", width),
        ValueNode("height", height),
        ValueNode("data", IntArray(data.size) { data[it].toInt() and 0xff }),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        require(o.read("width", width) == width && o.read("height", height) == height) {
            "The texture is $width × $height pixels."
        }
        o.ints("data")?.let { pixels ->
            require(pixels.size == data.size) { "The texture has ${data.size} bytes." }
            pixels.forEachIndexed { index, value -> data[index] = value.toByte() }
        }
        markUpdated()
    }
}

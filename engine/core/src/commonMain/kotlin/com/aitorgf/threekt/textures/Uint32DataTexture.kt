package com.aitorgf.threekt.textures

import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * A [DataTexture] of unsigned 32-bit integer components. Kotlin has no unsigned array that JavaScript can
 * use, so the values are stored in an [IntArray] with the same bits: values above [Int.MAX_VALUE] appear
 * negative.
 *
 * @param data The texel data, which is retained. It holds `width * height * format.components` values.
 * @param width The width of the texture in texels.
 * @param height The height of the texture in texels.
 * @param format The channels of each texel.
 */
@JsExport
open class Uint32DataTexture(
    val data: IntArray,
    width: Int,
    height: Int,
    format: TextureFormat = TextureFormat.RGBA,
) : DataTexture(width, height, format) {
    override val type: TextureDataType get() = TextureDataType.UnsignedInt

    override val size: Int get() = data.size

    init {
        requireSize()
    }

    override fun serialize(): ObjectNode = super.serialize().append(ValueNode("data", data.copyOf()))

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        ObjectNode.of(node).ints("data")?.let { values ->
            require(values.size == data.size) { "The texture has ${data.size} values." }
            values.copyInto(data)
        }
    }
}

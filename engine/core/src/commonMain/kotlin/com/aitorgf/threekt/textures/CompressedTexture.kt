package com.aitorgf.threekt.textures

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * A texture with explicit compressed mip levels. Threekt stores levels in [levels] as the base
 * texture's mipmap images are reserved for platform image sources.
 */
@JsExport
class CompressedTexture(
    levels: Array<CompressedMipmap>,
    format: CompressedTextureFormat,
) : Texture() {
    var levels: Array<CompressedMipmap> = levels.copyOf()
        private set
    var format: CompressedTextureFormat = format
        private set

    init {
        require(levels.isNotEmpty())
        colorSpace = ColorSpace.None
        flipY = false
        generateMipmaps = false
        minFilter = if (levels.size > 1) TextureFilter.LinearMipmapLinear else TextureFilter.Linear
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("format", format.name),
        ObjectNode.property("levels", *levels.map {
            ObjectNode("CompressedMipmap", emptyList()).append(
                ValueNode("width", it.width), ValueNode("height", it.height),
                ValueNode("data", IntArray(it.data.size) { i -> it.data[i].toInt() and 255 }),
            )
        }.toTypedArray()),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val objectNode = ObjectNode.of(node)
        format = objectNode.enum("format", format)
        val restored = objectNode.objects("levels")
        if (restored.isNotEmpty()) levels = restored.map {
            val values = requireNotNull(it.ints("data"))
            CompressedMipmap(ByteArray(values.size) { i -> values[i].toByte() }, it.read("width", 1), it.read("height", 1))
        }.toTypedArray()
        markUpdated()
    }
}

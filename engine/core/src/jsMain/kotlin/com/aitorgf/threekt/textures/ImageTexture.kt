package com.aitorgf.threekt.textures

import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.ValueNode

/** Texture backed by a decoded browser image or canvas. */
@JsExport
class ImageTexture(override val image: Any) : Texture() {
    override fun serialize(): ObjectNode =
        super.serialize().append((image.asDynamic().src as? String)?.let { ValueNode("src", it) })
}

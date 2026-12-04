package com.aitorgf.threekt.serializers

import com.aitorgf.threekt.textures.ImageTexture
import kotlinx.browser.document
import org.w3c.dom.HTMLImageElement

/**
 * Registers `ImageTexture`, created from the `src` of its node. The image loads asynchronously, and the
 * texture is marked updated once it has loaded. `VideoTexture` is not registered, because playback needs
 * the application.
 */
internal actual fun registerPlatformTypes(types: SerializableTypes) {
    types.register("ImageTexture") { node ->
        val src = node.value("src") as? String
            ?: throw IllegalArgumentException("An ImageTexture without a src cannot be created.")
        val image = document.createElement("img") as HTMLImageElement
        val texture = ImageTexture(image)
        image.onload = { texture.markUpdated() }
        image.src = src
        texture
    }
}

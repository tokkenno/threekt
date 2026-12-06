package com.aitorgf.threekt.textures

import co.touchlab.kermit.Logger

internal actual fun decodeImageTexture(data: ByteArray, mimeType: String): Texture {
    val canvas = js("document.createElement('canvas')")
    canvas.width = 1
    canvas.height = 1
    val context = canvas.getContext("2d")
    context.fillStyle = "#ffffff"
    context.fillRect(0, 0, 1, 1)
    val texture = ImageTexture(canvas)
    val blob = js("new Blob([data], {type: mimeType})")
    val url = js("URL.createObjectURL(blob)")
    val image = js("new Image()")
    image.onload = {
        try {
            canvas.width = image.naturalWidth
            canvas.height = image.naturalHeight
            context.drawImage(image, 0, 0)
            texture.markUpdated()
        } finally {
            js("URL.revokeObjectURL(url)")
        }
    }
    image.onerror = {
        js("URL.revokeObjectURL(url)")
        Logger.e(tag = "engine:textures/textures/ImageTextureDecoder") { "ImageTextureDecoder: Failed to decode an embedded texture." }
    }
    image.src = url
    return texture
}

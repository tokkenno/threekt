package com.aitorgf.threekt.textures

import javax.imageio.ImageIO

internal actual fun decodeImageTexture(data: ByteArray, mimeType: String): Texture {
    val image = requireNotNull(ImageIO.read(data.inputStream())) { "ImageTextureDecoder: Could not decode $mimeType texture." }
    val pixels = ByteArray(image.width * image.height * 4)
    for (y in 0 until image.height) for (x in 0 until image.width) {
        val argb = image.getRGB(x, image.height - y - 1)
        val index = (y * image.width + x) * 4
        pixels[index] = (argb shr 16).toByte()
        pixels[index + 1] = (argb shr 8).toByte()
        pixels[index + 2] = argb.toByte()
        pixels[index + 3] = (argb ushr 24).toByte()
    }
    return Uint8DataTexture(pixels, image.width, image.height)
}

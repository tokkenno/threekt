package com.aitorgf.threekt.loaders.textures

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.textures.*
import kotlin.js.JsExport

/** Reads DirectDraw Surface textures. Threekt takes file bytes and returns a texture or null for invalid data. */
@JsExport
class DDSLoader {
    /** Keeps the encoded mip levels and converts uncompressed BGR and BGRA data to RGBA. */
    fun parse(data: ByteArray, loadMipmaps: Boolean = true): Texture? = try {
        val reader = TextureContainerReader(data)
        require(reader.int(0) == fourCC("DDS ")) { "Invalid magic number in DDS header." }
        require(reader.int(4) == 124) { "Invalid DDS header size." }
        val width = reader.int(16)
        val height = reader.int(12)
        val mipmaps = if (reader.int(8) and 0x20000 != 0) maxOf(1, reader.int(28)) else 1
        validateTextureDimensions(width, height, mipmaps)
        val fourCC = reader.int(84)
        val bpp = reader.int(88)
        reader.offset = 128
        val format = when (fourCC) {
            fourCC("DXT1") -> CompressedTextureFormat.Dxt1
            fourCC("DXT3") -> CompressedTextureFormat.Dxt3
            fourCC("DXT5") -> CompressedTextureFormat.Dxt5
            fourCC("ETC1") -> CompressedTextureFormat.Etc1
            fourCC("DX10") -> {
                require(reader.int(132) == 3 && reader.int(140) == 1) { "Unsupported DX10 resource dimensions." }
                reader.offset += 20
                when (reader.int(128)) {
                    95 -> CompressedTextureFormat.Bc6hUnsigned
                    96 -> CompressedTextureFormat.Bc6hSigned
                    else -> throw IllegalArgumentException("Unsupported DXGI_FORMAT code ${reader.int(128)}.")
                }
            }
            else -> {
                require(bpp in listOf(24, 32) &&
                    reader.int(92) == 0xff0000 && reader.int(96) == 0xff00 && reader.int(100) == 0xff &&
                    (bpp == 24 || reader.int(104) == 0xff000000.toInt())
                ) { "Unsupported FourCC code." }
                CompressedTextureFormat.Rgba
            }
        }
        val caps = reader.int(112)
        val cube = caps and 0x200 != 0
        require(!cube || caps and 0xfc00 == 0xfc00) { "Incomplete cubemap faces." }
        val faces = Array<Texture>(if (cube) 6 else 1) {
            val levels = Array(mipmaps) { level ->
                val w = mipDimension(width, level)
                val h = mipDimension(height, level)
                if (format == CompressedTextureFormat.Rgba) {
                    val pixelBytes = bpp / 8
                    val source = reader.bytes(payloadLength(w, h, pixelBytes))
                    val pixels = ByteArray(payloadLength(w, h, 4))
                    for (i in 0 until w * h) {
                        val src = i * pixelBytes
                        val dst = i * 4
                        pixels[dst] = source[src + 2]
                        pixels[dst + 1] = source[src + 1]
                        pixels[dst + 2] = source[src]
                        pixels[dst + 3] = if (pixelBytes == 4) source[src + 3] else -1
                    }
                    CompressedMipmap(pixels, w, h)
                } else {
                    val blockBytes = if (format == CompressedTextureFormat.Dxt1 || format == CompressedTextureFormat.Etc1) 8 else 16
                    reader.level(payloadLength((w - 1) / 4 + 1, (h - 1) / 4 + 1, blockBytes), w, h)
                }
            }
            CompressedTexture(if (loadMipmaps) levels else arrayOf(levels[0]), format)
        }
        if (cube) CubeTexture(faces) else faces[0]
    } catch (error: IllegalArgumentException) {
        Logger.e(tag = "engine:loaders:textures/loaders/textures/DDSLoader") { "DDSLoader: ${error.message}" }
        null
    }
}

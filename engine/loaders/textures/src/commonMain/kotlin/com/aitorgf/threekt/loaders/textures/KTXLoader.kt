package com.aitorgf.threekt.loaders.textures

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.textures.*
import kotlin.js.JsExport

/** Reads compressed 2D and cube textures from KTX 1 files. Threekt parses bytes directly. */
@JsExport
class KTXLoader {
    /** Retains the mip levels and returns null for an invalid or unsupported container. */
    fun parse(data: ByteArray, loadMipmaps: Boolean = true): Texture? = try {
        val header = TextureContainerReader(data)
        require(header.bytes(12).contentEquals(byteArrayOf(-85, 75, 84, 88, 32, 49, 49, -69, 13, 10, 26, 10))) {
            "Invalid KTX identifier."
        }
        val marker = header.int(12)
        require(marker == 0x04030201 || marker == 0x01020304) { "Invalid KTX byte order." }
        val reader = TextureContainerReader(data, littleEndian = marker == 0x04030201)
        require(reader.int(16) == 0 && reader.int(24) == 0 && reader.int(44) == 0 && reader.int(48) == 0) {
            "Only compressed two-dimensional textures are supported."
        }
        val format = when (reader.int(28)) {
            0x83f0 -> CompressedTextureFormat.Dxt1
            0x83f2 -> CompressedTextureFormat.Dxt3
            0x83f3 -> CompressedTextureFormat.Dxt5
            0x8dbd -> CompressedTextureFormat.Bc5
            0x8d64, 0x9274 -> CompressedTextureFormat.Etc1
            0x9272 -> CompressedTextureFormat.EacRg
            0x93b0 -> CompressedTextureFormat.Astc4x4
            0x93b7 -> CompressedTextureFormat.Astc8x8
            0x8c00 -> CompressedTextureFormat.Pvrtc4Rgb
            0x8c01 -> CompressedTextureFormat.Pvrtc2Rgb
            0x8c02 -> CompressedTextureFormat.Pvrtc4Rgba
            0x8c03 -> CompressedTextureFormat.Pvrtc2Rgba
            else -> throw IllegalArgumentException("Unsupported KTX texture format.")
        }
        val width = reader.int(36)
        val height = reader.int(40)
        val faces = reader.int(52)
        val mipmaps = maxOf(1, reader.int(56))
        validateTextureDimensions(width, height, mipmaps)
        require(faces == 1 || faces == 6) { "Invalid KTX face count." }
        val metadata = reader.int(60)
        require(metadata in 0..data.size - 64)
        reader.offset = 64 + metadata
        val levels = Array(faces) { ArrayList<CompressedMipmap>() }
        repeat(if (loadMipmaps) mipmaps else 1) { mip ->
            val length = reader.int(reader.offset)
            reader.offset += 4
            require(length > 0)
            for (face in levels) {
                face += reader.level(length, mipDimension(width, mip), mipDimension(height, mip))
                reader.bytes((4 - length % 4) % 4)
            }
        }
        val textures = Array<Texture>(faces) { CompressedTexture(levels[it].toTypedArray(), format) }
        if (faces == 6) CubeTexture(textures) else textures[0]
    } catch (error: IllegalArgumentException) {
        Logger.e(tag = "engine:loaders:textures/loaders/textures/KTXLoader") { "KTXLoader: ${error.message}" }
        null
    }
}

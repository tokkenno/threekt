package com.aitorgf.threekt.loaders.textures

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.textures.*
import kotlin.js.JsExport

/**
 * Decodes 2D KTX2 textures. Threekt keeps native block data and delegates Basis Universal data
 * to a platform transcoder. In JavaScript, call [preloadBasisTranscoder] before parsing Basis files.
 * Floating-point and packed pixel inputs are expanded to RGBA float texels at the base level.
 */
@JsExport
class KTX2Loader(private val transcoder: KTX2Transcoder? = null) {
    fun parse(data: ByteArray): Texture {
        val reader = TextureContainerReader(data)
        require(reader.bytes(12).contentEquals(byteArrayOf(-85, 75, 84, 88, 32, 50, 48, -69, 13, 10, 26, 10)))
        val vk = reader.int(12)
        val width = reader.int(20)
        val height = reader.int(24)
        val count = maxOf(1, reader.int(40))
        validateTextureDimensions(width, height, count)
        require(reader.int(28) == 0 && reader.int(32) == 0 && reader.int(36) == 1) {
            "KTX2Loader: Only 2D textures are supported."
        }
        val model = reader.int(48)
        reader.offset = model + 14
        val srgb = reader.bytes(1)[0].toInt() == 2

        if (vk == 0) {
            val codec = transcoder ?: defaultKTX2Transcoder() ?: error("KTX2Loader: No Basis Universal transcoder is available.")
            return CompressedTexture(codec.transcode(data), CompressedTextureFormat.Rgba).apply {
                colorSpace = if (srgb) ColorSpace.SRGB else ColorSpace.None
            }
        }
        require(reader.int(44) == 0) { "KTX2Loader: Supercompressed native textures are unsupported." }

        val levels = Array(count) { level ->
            val start = 80 + level * 24
            require(reader.int(start + 4) == 0 && reader.int(start + 12) == 0)
            reader.offset = reader.int(start)
            reader.level(reader.int(start + 8), mipDimension(width, level), mipDimension(height, level))
        }
        val format = when (vk) {
            37, 43 -> CompressedTextureFormat.Rgba
            131, 132 -> CompressedTextureFormat.Dxt1
            137, 138 -> CompressedTextureFormat.Dxt5
            139 -> CompressedTextureFormat.Bc4
            141 -> CompressedTextureFormat.Bc5
            145, 146 -> CompressedTextureFormat.Bc7
            147, 148 -> CompressedTextureFormat.Etc1
            151, 152 -> CompressedTextureFormat.Etc2Rgba
            157, 158 -> CompressedTextureFormat.Astc4x4
            else -> null
        }
        if (format != null) return CompressedTexture(levels, format).apply {
            colorSpace = if (srgb) ColorSpace.SRGB else ColorSpace.None
        }
        val base = levels[0].data
        val pixels = payloadLength(width, height, 4)
        val source = TextureContainerReader(base)
        return when (vk) {
            97 -> {
                require(base.size.toLong() == pixels * 2L)
                Float16DataTexture(ShortArray(pixels) { source.uint16(it * 2).toShort() }, width, height)
            }
            91 -> {
                require(base.size.toLong() == pixels * 2L)
                Float32DataTexture(FloatArray(pixels) { source.uint16(it * 2) / 65535f }, width, height)
            }
            109 -> {
                require(base.size.toLong() == pixels * 4L)
                Float32DataTexture(FloatArray(pixels) { Float.fromBits(source.int(it * 4)) }, width, height)
            }
            122, 123 -> {
                require(base.size == pixels)
                val expanded = FloatArray(pixels)
                for (i in 0 until pixels / 4) {
                    val packed = source.int(i * 4)
                    val at = i * 4
                    if (vk == 122) {
                        expanded[at] = unsignedFloat(packed and 2047, 6)
                        expanded[at + 1] = unsignedFloat((packed ushr 11) and 2047, 6)
                        expanded[at + 2] = unsignedFloat(packed ushr 22, 5)
                    } else {
                        val scale = Float.fromBits(((packed ushr 27) + 103) shl 23)
                        expanded[at] = (packed and 511) * scale
                        expanded[at + 1] = ((packed ushr 9) and 511) * scale
                        expanded[at + 2] = ((packed ushr 18) and 511) * scale
                    }
                    expanded[at + 3] = 1f
                }
                Float32DataTexture(expanded, width, height)
            }
            else -> throw IllegalArgumentException("KTX2Loader: Unsupported Vulkan format $vk.")
        }
    }

    private fun unsignedFloat(value: Int, fractionBits: Int): Float {
        val exponent = value ushr fractionBits
        val fraction = value and ((1 shl fractionBits) - 1)
        if (exponent == 31) return if (fraction == 0) Float.POSITIVE_INFINITY else Float.NaN
        if (exponent == 0) return fraction * Float.fromBits((113 - fractionBits) shl 23)
        return Float.fromBits(((exponent + 112) shl 23) or (fraction shl (23 - fractionBits)))
    }
}

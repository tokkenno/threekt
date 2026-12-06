package com.aitorgf.threekt.loaders.textures

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.textures.Float32DataTexture
import com.aitorgf.threekt.textures.TextureFilter
import kotlin.js.JsExport
import kotlin.math.pow

/**
 * Decodes Radiance RGBE images into linear RGBA float textures. This port accepts the usual
 * top-to-bottom, left-to-right orientation and returns a [Float32DataTexture] directly from [parse].
 * Rows are written bottom-first so engines that upload typed arrays without a flip preserve orientation.
 */
@JsExport
class HDRLoader {
    /** Parses a Radiance RGBE header and decodes raw or run-length encoded scanlines. */
    fun parse(bytes: ByteArray): Float32DataTexture {
        var offset = 0

        fun next(): Int {
            require(offset < bytes.size) { "HDRLoader: Unexpected end of RGBE data." }
            return bytes[offset++].toInt() and 255
        }

        fun line(): String {
            val start = offset
            while (next() != 10) Unit
            return bytes.decodeToString(start, offset - 1).trimEnd('\r')
        }

        require(line() in listOf("#?RADIANCE", "#?RGBE")) { "HDRLoader: Invalid Radiance header." }
        var format = ""
        while (true) {
            val header = line()
            if (header.isEmpty()) break
            if (header.startsWith("FORMAT=")) format = header.substringAfter('=')
        }
        require(format == "32-bit_rle_rgbe") { "HDRLoader: Unsupported HDR format." }
        val resolution = Regex("-Y\\s+(\\d+)\\s+\\+X\\s+(\\d+)").matchEntire(line())
            ?: throw IllegalArgumentException("HDRLoader: Unsupported scanline orientation.")
        val height = resolution.groupValues[1].toInt()
        val width = resolution.groupValues[2].toInt()
        require(width > 0 && height > 0 && width.toLong() * height <= Int.MAX_VALUE / 4) {
            "HDRLoader: Invalid image dimensions."
        }
        require(offset + 4L <= bytes.size) { "HDRLoader: Missing RGBE pixels." }
        val rle = width in 8..32767 && bytes[offset] == 2.toByte() && bytes[offset + 1] == 2.toByte() &&
            (bytes[offset + 2].toInt() and 128) == 0
        val minimumRowBytes = if (rle) 4L + ((width + 126L) / 127L) * 8L else width * 4L
        require(offset + minimumRowBytes * height <= bytes.size) { "HDRLoader: Missing RGBE pixels." }
        val pixels = FloatArray(width * height * 4)
        val scanline = IntArray(width * 4)
        for (row in 0 until height) {
            if (rle) {
                val marker = (next() shl 8) or next()
                val scanlineWidth = (next() shl 8) or next()
                require(marker == 0x0202 && scanlineWidth == width) { "HDRLoader: Invalid scanline header." }

                for (channel in 0 until 4) {
                    var column = 0
                    while (column < width) {
                        val code = next()
                        val count = if (code > 128) code - 128 else code
                        require(count in 1..width - column) { "HDRLoader: Invalid RGBE run." }
                        val start = channel * width + column
                        if (code > 128) {
                            scanline.fill(next(), start, start + count)
                        } else {
                            for (i in start until start + count) scanline[i] = next()
                        }
                        column += count
                    }
                }
            } else {
                for (column in 0 until width) {
                    for (channel in 0 until 4) scanline[channel * width + column] = next()
                }
            }

            for (column in 0 until width) {
                val scale = 2.0.pow(scanline[3 * width + column] - 128) / 255.0
                val destination = ((height - row - 1) * width + column) * 4
                for (channel in 0 until 3) pixels[destination + channel] = (scanline[channel * width + column] * scale).toFloat()
                pixels[destination + 3] = 1f
            }
        }

        return Float32DataTexture(pixels, width, height).apply {
            colorSpace = ColorSpace.LinearSRGB
            minFilter = TextureFilter.Linear
            magFilter = TextureFilter.Linear
        }
    }
}

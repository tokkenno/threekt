package com.aitorgf.threekt.loaders.textures

import com.aitorgf.threekt.textures.Float32DataTexture
import com.aitorgf.threekt.textures.TextureFilter
import kotlin.js.JsExport

/**
 * Decodes scanline OpenEXR images into linear RGBA float textures with the bottom row first.
 * Threekt parses bytes directly and supports uncompressed and PIZ scanlines with half and float
 * channels. Tiled images, subsampled channels, deep images and multipart files are unsupported.
 */
@JsExport
class EXRLoader {
    private class Channel(val name: String, val size: Int)

    /** Decodes RGB(A) channels, or copies a luminance channel into RGB. */
    fun parse(data: ByteArray): Float32DataTexture {
        val reader = TextureContainerReader(data)
        require(reader.int(0) == 20000630 && reader.int(4) and 0x1a00 == 0) { "Unsupported OpenEXR header." }
        reader.offset = 8
        val channels = mutableListOf<Channel>()
        var width = 0
        var height = 0
        var minY = 0
        var compression = -1
        while (true) {
            val name = reader.string()
            if (name.isEmpty()) break
            reader.string()
            val length = reader.int(reader.offset)
            reader.offset += 4
            val attribute = reader.bytes(length)
            val values = TextureContainerReader(attribute)
            when (name) {
                "channels" -> while (true) {
                    val channel = values.string()
                    if (channel.isEmpty()) break
                    val type = values.int(values.offset)
                    require(type == 1 || type == 2)
                    require(values.int(values.offset + 8) == 1 && values.int(values.offset + 12) == 1)
                    channels.add(Channel(channel, type))
                    values.offset += 16
                }
                "compression" -> compression = attribute.single().toInt()
                "dataWindow" -> {
                    width = values.int(8) - values.int(0) + 1
                    minY = values.int(4)
                    height = values.int(12) - minY + 1
                }
            }
        }
        require(channels.isNotEmpty() && compression in listOf(0, 4)) { "Unsupported OpenEXR scanline format." }
        val pixelCount = payloadLength(width, height, 4)
        val output = FloatArray(pixelCount) { if (it % 4 == 3) 1f else 0f }
        val blockHeight = if (compression == 4) 32 else 1
        val blocks = (height - 1) / blockHeight + 1
        val offsets = IntArray(blocks) { index ->
            val start = reader.offset + index * 8
            require(reader.int(start + 4) == 0) { "OpenEXR chunk offset is too large." }
            reader.int(start)
        }
        val wordCount = channels.sumOf { it.size }
        val planes = channels.map { it.size }.toIntArray()
        for (offset in offsets) {
            val line = reader.int(offset) - minY
            require(line in 0 until height)
            val rows = minOf(blockHeight, height - line)
            val byteCount = payloadLength(width, rows, wordCount * 2)
            val length = reader.int(offset + 4)
            require(length in 1..byteCount)
            reader.offset = offset + 8
            val bytes = reader.bytes(length)
            val samples = if (compression == 4 && length < byteCount) EXRPizDecoder(bytes).decode(width, rows, planes) else null
            require(samples != null || length == byteCount)
            fun word(index: Int): Int = samples?.get(index)
                ?: ((bytes[index * 2].toInt() and 255) or ((bytes[index * 2 + 1].toInt() and 255) shl 8))
            for (row in 0 until rows) {
                var channelOffset = 0
                for (channel in channels) {
                    val component = when (channel.name) {
                        "R", "Y" -> 0
                        "G" -> 1
                        "B" -> 2
                        "A" -> 3
                        else -> -1
                    }
                    val start = if (samples == null) (row * wordCount + channelOffset) * width
                        else (channelOffset * rows + row * channel.size) * width
                    if (component >= 0) for (x in 0 until width) {
                        val index = start + x * channel.size
                        val value = if (channel.size == 1) half(word(index)) else Float.fromBits(word(index) or (word(index + 1) shl 16))
                        val pixel = ((height - line - row - 1) * width + x) * 4
                        output[pixel + component] = value
                        if (channel.name == "Y") {
                            output[pixel + 1] = value
                            output[pixel + 2] = value
                        }
                    }
                    channelOffset += channel.size
                }
            }
        }
        return Float32DataTexture(output, width, height).apply {
            minFilter = TextureFilter.Linear
            magFilter = TextureFilter.Linear
        }
    }

    private fun TextureContainerReader.string(): String {
        val chars = StringBuilder()
        while (true) {
            val value = bytes(1)[0].toInt() and 255
            if (value == 0) return chars.toString()
            chars.append(value.toChar())
        }
    }

    private fun half(value: Int): Float {
        val exponent = (value shr 10) and 31
        val fraction = value and 1023
        val sign = if (value and 32768 != 0) -1f else 1f
        return when (exponent) {
            0 -> sign * fraction / 16777216f
            31 -> if (fraction == 0) sign * Float.POSITIVE_INFINITY else Float.NaN
            else -> sign * Float.fromBits(((exponent + 112) shl 23) or (fraction shl 13))
        }
    }
}

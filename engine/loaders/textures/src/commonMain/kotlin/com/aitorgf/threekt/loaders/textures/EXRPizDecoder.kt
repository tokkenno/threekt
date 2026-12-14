package com.aitorgf.threekt.loaders.textures

/** PIZ entropy decoding, inverse wavelet transform and range expansion for scanline blocks. */
internal class EXRPizDecoder(private val data: ByteArray) {
    private val reader = TextureContainerReader(data)

    fun decode(width: Int, lines: Int, channelSizes: IntArray): IntArray {
        require(data.size >= 8)
        val first = reader.uint16(0)
        val last = reader.uint16(2)
        require(last < 8192)
        val bitmap = ByteArray(8192)
        reader.offset = 4
        if (first <= last) reader.bytes(last - first + 1).copyInto(bitmap, first)
        val lut = IntArray(65536)
        var entries = 1
        for (i in 1 until lut.size) {
            if ((bitmap[i shr 3].toInt() and (1 shl (i and 7))) != 0) lut[entries++] = i
        }
        val length = reader.int(reader.offset)
        reader.offset += 4
        val samples = decodeHuffman(reader.bytes(length), width * lines * channelSizes.sum())
        var start = 0
        for (words in channelSizes) {
            for (word in 0 until words) wavelet(samples, start + word, width, lines, words, entries - 1 < 16384)
            start += width * lines * words
        }
        for (i in samples.indices) {
            require(samples[i] < entries) { "Invalid PIZ range index." }
            samples[i] = lut[samples[i]]
        }
        return samples
    }

    private fun decodeHuffman(encoded: ByteArray, count: Int): IntArray {
        val header = TextureContainerReader(encoded)
        val first = header.int(0)
        val last = header.int(4)
        val tableLength = header.int(8)
        val bitCount = header.int(12)
        require(first in 0..65536 && last in first..65536 && tableLength in 0..encoded.size - 20)
        val dataOffset = 20 + tableLength
        require(bitCount >= 0 && bitCount.toLong() <= (encoded.size - dataOffset) * 8L)
        var cursor = 20 * 8
        var limit = dataOffset * 8
        fun bits(n: Int): Int {
            require(cursor <= limit - n) { "Truncated PIZ Huffman stream." }
            var value = 0
            repeat(n) {
                value = (value shl 1) or ((encoded[cursor shr 3].toInt() shr (7 - (cursor and 7))) and 1)
                cursor++
            }
            return value
        }
        val lengths = IntArray(last + 1)
        val frequencies = LongArray(59)
        var symbol = first
        while (symbol <= last) {
            val length = bits(6)
            when {
                length == 63 -> symbol += bits(8) + 6
                length >= 59 -> symbol += length - 57
                else -> {
                    lengths[symbol++] = length
                    frequencies[length]++
                }
            }
        }
        require(symbol == last + 1)
        var code = 0L
        for (length in 58 downTo 1) {
            val next = (code + frequencies[length]) shr 1
            frequencies[length] = code
            code = next
        }
        // OpenEXR canonical codes are ordered by length, then symbol.
        val codes = Array(59) { mutableMapOf<Long, Int>() }
        for (i in first..last) {
            val length = lengths[i]
            if (length > 0) codes[length][frequencies[length]++] = i
        }
        cursor = dataOffset * 8
        limit = cursor + bitCount
        val output = IntArray(count)
        var next = 0
        val maxLength = lengths.max()
        while (next < output.size) {
            var word = 0L
            var value: Int? = null
            for (length in 1..maxLength) {
                word = (word shl 1) or bits(1).toLong()
                value = codes[length][word]
                if (value != null) break
            }
            requireNotNull(value) { "Invalid PIZ Huffman code." }
            if (value == last) {
                val repeats = bits(8)
                require(next > 0 && repeats <= output.size - next)
                val previous = output[next - 1]
                output.fill(previous, next, next + repeats)
                next += repeats
            } else output[next++] = value
        }
        return output
    }

    private fun wavelet(data: IntArray, start: Int, width: Int, height: Int, words: Int, narrow: Boolean) {
        fun pair(low: Int, high: Int): Int {
            val a: Int
            val b: Int
            if (narrow) {
                val difference = high.toShort().toInt()
                a = low.toShort().toInt() + (difference and 1) + (difference shr 1)
                b = a - difference
            } else {
                b = (low - (high shr 1)) and 65535
                a = high + b - 32768
            }
            return ((a and 65535) shl 16) or (b and 65535)
        }
        fun apply(a: Int, b: Int) {
            val result = pair(data[a], data[b])
            data[a] = result ushr 16
            data[b] = result and 65535
        }
        fun at(x: Int, y: Int) = start + (y * width + x) * words

        var step = (1 shl (31 - minOf(width, height).countLeadingZeroBits())) shr 1
        while (step > 0) {
            val span = step * 2
            var y = 0
            while (y <= height - span) {
                var x = 0
                while (x <= width - span) {
                    val topLeft = at(x, y)
                    val topRight = at(x + step, y)
                    val bottomLeft = at(x, y + step)
                    val bottomRight = at(x + step, y + step)
                    apply(topLeft, bottomLeft)
                    apply(topRight, bottomRight)
                    apply(topLeft, topRight)
                    apply(bottomLeft, bottomRight)
                    x += span
                }
                if ((width and step) != 0) apply(at(x, y), at(x, y + step))
                y += span
            }
            if ((height and step) != 0) {
                for (x in 0..width - span step span) apply(at(x, y), at(x + step, y))
            }
            step = step shr 1
        }
    }

}

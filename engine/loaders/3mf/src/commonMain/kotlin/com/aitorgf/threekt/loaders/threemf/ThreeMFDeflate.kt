package com.aitorgf.threekt.loaders.threemf

/** Raw DEFLATE decoder for compressed 3MF parts. */
internal class ThreeMFDeflate(private val data: ByteArray, offset: Int, size: Int) {
    private var cursor = offset
    private val end = offset + size
    private var bits = 0
    private var available = 0

    private fun read(count: Int): Int {
        while (available < count) {
            require(cursor < end) { "Truncated 3MF DEFLATE stream." }
            bits = bits or ((data[cursor++].toInt() and 255) shl available)
            available += 8
        }
        val value = bits and ((1 shl count) - 1)
        bits = bits ushr count
        available -= count
        return value
    }

    private class Huffman(lengths: IntArray) {
        private val counts = IntArray(16)
        private val symbols = IntArray(lengths.size)

        init {
            for (length in lengths) if (length != 0) counts[length]++
            val offsets = IntArray(16)
            var slots = 1
            for (length in 1..15) {
                slots = slots * 2 - counts[length]
                require(slots >= 0) { "Oversubscribed 3MF DEFLATE Huffman tree." }
                offsets[length] = offsets[length - 1] + counts[length - 1]
            }
            lengths.forEachIndexed { symbol, length ->
                if (length != 0) symbols[offsets[length]++] = symbol
            }
        }

        fun decode(stream: ThreeMFDeflate): Int {
            var code = 0
            var first = 0
            var index = 0
            for (length in 1..15) {
                code = (code shl 1) or stream.read(1)
                val count = counts[length]
                if (code - first in 0 until count) return symbols[index + code - first]
                first = (first + count) shl 1
                index += count
            }
            error("Invalid 3MF DEFLATE Huffman code.")
        }
    }

    private fun dynamicTrees(): Pair<Huffman, Huffman> {
        val literalCount = read(5) + 257
        val distanceCount = read(5) + 1
        val codeCount = read(4) + 4
        val order = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
        val codeLengths = IntArray(19)
        repeat(codeCount) { codeLengths[order[it]] = read(3) }
        val tree = Huffman(codeLengths)
        val lengths = IntArray(literalCount + distanceCount)
        var index = 0
        while (index < lengths.size) {
            val symbol = tree.decode(this)
            if (symbol <= 15) {
                lengths[index++] = symbol
            } else {
                val count = when (symbol) {
                    16 -> read(2) + 3
                    17 -> read(3) + 3
                    else -> read(7) + 11
                }
                require(index + count <= lengths.size && (symbol != 16 || index > 0))
                val length = if (symbol == 16) lengths[index - 1] else 0
                repeat(count) { lengths[index++] = length }
            }
        }
        require(lengths[256] != 0)
        return Huffman(lengths.copyOfRange(0, literalCount)) to Huffman(lengths.copyOfRange(literalCount, lengths.size))
    }

    fun inflate(length: Int): ByteArray {
        require(length.toLong() <= (end - cursor).toLong() * 1032) { "Invalid 3MF DEFLATE output size." }
        val output = ByteArray(length)
        var position = 0
        do {
            val final = read(1) != 0
            val block = read(2)
            if (block == 0) {
                read(available % 8)
                val count = read(16)
                require(read(16) == (count xor 0xffff) && count <= length - position)
                repeat(count) { output[position++] = read(8).toByte() }
            } else {
                val (literal, distance) = when (block) {
                    1 -> fixed
                    2 -> dynamicTrees()
                    else -> error("Invalid 3MF DEFLATE block.")
                }
                while (true) {
                    val symbol = literal.decode(this)
                    if (symbol == 256) break
                    if (symbol < 256) {
                        require(position < length)
                        output[position++] = symbol.toByte()
                    } else {
                        val index = symbol - 257
                        require(index in lengthBase.indices)
                        val count = lengthBase[index] + read(if (index == 28) 0 else maxOf(0, index / 4 - 1))
                        val code = distance.decode(this)
                        require(code < 30)
                        val extra = maxOf(0, code / 2 - 1)
                        val back = (if (code < 2) code + 1 else ((2 + (code and 1)) shl extra) + 1) + read(extra)
                        require(back <= position && count <= length - position)
                        repeat(count) {
                            output[position] = output[position - back]
                            position++
                        }
                    }
                }
            }
        } while (!final)
        require(position == length) { "Incorrect 3MF DEFLATE output size." }
        return output
    }

    private companion object {
        val lengthBase = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        val fixed = Huffman(IntArray(288) { when (it) {
            in 0..143 -> 8
            in 144..255 -> 9
            in 256..279 -> 7
            else -> 8
        } }) to Huffman(IntArray(32) { 5 })
    }
}

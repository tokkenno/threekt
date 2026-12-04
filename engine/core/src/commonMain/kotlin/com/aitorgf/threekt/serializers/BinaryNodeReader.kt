package com.aitorgf.threekt.serializers

import com.aitorgf.threekt.serializers.BinaryNodeFormat
import com.aitorgf.threekt.serializers.BinaryNodeFormat as F

/** Reads a [SerializedNode] tree in the format described by [BinaryNodeFormat]. */
internal class BinaryNodeReader(private val bytes: ByteArray) {
    private var position = 0

    fun isAtEnd(): Boolean = position == bytes.size

    fun readHeader() {
        require(F.MAGIC.all { byte() == it }) { "The data is not a serialized node tree." }
        val version = byte()
        require(version == F.VERSION) { "Unsupported serialized node format version $version." }
    }

    fun readNode(): SerializedNode = when (val kind = byte()) {
        F.OBJECT -> {
            val name = string()
            ObjectNode(name, List(count()) { readNode() })
        }
        F.VALUE -> ValueNode(string(), readValue())
        else -> throw IllegalArgumentException("Unknown node kind $kind at byte ${position - 1}.")
    }

    private fun readValue(): Any? = when (val type = byte()) {
        F.NULL -> null
        F.FALSE -> false
        F.TRUE -> true
        F.NUMBER -> Double.fromBits(long())
        F.LONG -> long()
        F.STRING -> string()
        F.BOOLEAN_ARRAY -> BooleanArray(count()) { byte() != 0.toByte() }
        F.BYTE_ARRAY -> ByteArray(count()) { byte() }
        F.SHORT_ARRAY -> ShortArray(count()) { fixed(2).toShort() }
        F.INT_ARRAY -> IntArray(count()) { fixed(4).toInt() }
        F.LONG_ARRAY -> LongArray(count()) { long() }
        F.FLOAT_ARRAY -> FloatArray(count()) { Float.fromBits(fixed(4).toInt()) }
        F.DOUBLE_ARRAY -> DoubleArray(count()) { Double.fromBits(long()) }
        F.STRING_ARRAY -> Array(count()) { string() }
        F.ARRAY -> arrayOfNulls<Any?>(count()).also { array -> array.indices.forEach { array[it] = readValue() } }
        else -> throw IllegalArgumentException("Unknown value type $type at byte ${position - 1}.")
    }

    private fun string(): String {
        val length = count()
        require(length <= bytes.size - position) { "Truncated string at byte $position." }
        return bytes.decodeToString(position, position + length).also { position += length }
    }

    /** Reads a varint count and checks that the remaining data could hold that many elements. */
    private fun count(): Int {
        var value = 0
        var shift = 0
        while (true) {
            val b = byte().toInt()
            value = value or ((b and 0x7f) shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            require(shift < 35) { "Malformed length at byte $position." }
        }
        require(value in 0..(bytes.size - position)) { "Invalid length $value at byte $position." }
        return value
    }

    private fun long(): Long = fixed(8)

    /** Reads [count] bytes, least significant first. */
    private fun fixed(count: Int): Long {
        var value = 0L
        for (i in 0 until count) value = value or ((byte().toLong() and 0xff) shl (8 * i))
        return value
    }

    private fun byte(): Byte {
        require(position < bytes.size) { "Unexpected end of the serialized data." }
        return bytes[position++]
    }
}

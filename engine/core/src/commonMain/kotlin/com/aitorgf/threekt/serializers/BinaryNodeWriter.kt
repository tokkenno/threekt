package com.aitorgf.threekt.serializers

import com.aitorgf.threekt.serializers.BinaryNodeFormat
import com.aitorgf.threekt.serializers.BinaryNodeFormat as F

/** Writes a [SerializedNode] tree in the format described by [BinaryNodeFormat]. */
internal class BinaryNodeWriter {
    private var buffer = ByteArray(256)
    private var size = 0

    fun toByteArray(): ByteArray = buffer.copyOf(size)

    fun writeHeader() {
        F.MAGIC.forEach(::byte)
        byte(F.VERSION)
    }

    fun writeNode(node: SerializedNode) {
        when (node) {
            is ObjectNode -> {
                byte(F.OBJECT)
                string(node.name)
                varint(node.children.size)
                node.children.forEach(::writeNode)
            }
            is ValueNode<*> -> {
                byte(F.VALUE)
                string(node.name)
                writeValue(node.value)
            }
        }
    }

    private fun writeValue(value: Any?) {
        when (value) {
            null -> byte(F.NULL)
            is Boolean -> byte(if (value) F.TRUE else F.FALSE)
            is String -> { byte(F.STRING); string(value) }
            is Long -> { byte(F.LONG); long(value) }
            // In JavaScript every number passes `is Double`, so all scalar numbers share one type.
            is Number -> { byte(F.NUMBER); long(value.toDouble().toRawBits()) }
            is BooleanArray -> { byte(F.BOOLEAN_ARRAY); varint(value.size); value.forEach { byte(if (it) 1 else 0) } }
            is ByteArray -> { byte(F.BYTE_ARRAY); varint(value.size); value.forEach(::byte) }
            is ShortArray -> { byte(F.SHORT_ARRAY); varint(value.size); value.forEach { fixed(it.toLong(), 2) } }
            is IntArray -> { byte(F.INT_ARRAY); varint(value.size); value.forEach { fixed(it.toLong(), 4) } }
            is LongArray -> { byte(F.LONG_ARRAY); varint(value.size); value.forEach(::long) }
            is FloatArray -> { byte(F.FLOAT_ARRAY); varint(value.size); value.forEach { fixed(it.toRawBits().toLong(), 4) } }
            is DoubleArray -> { byte(F.DOUBLE_ARRAY); varint(value.size); value.forEach { long(it.toRawBits()) } }
            is Array<*> -> if (value.all { it is String }) {
                byte(F.STRING_ARRAY); varint(value.size); value.forEach { string(it as String) }
            } else {
                byte(F.ARRAY); varint(value.size); value.forEach(::writeValue)
            }
            else -> throw IllegalArgumentException("Cannot write a ${value::class.simpleName} value in binary form.")
        }
    }

    private fun string(value: String) {
        val bytes = value.encodeToByteArray()
        varint(bytes.size)
        bytes.forEach(::byte)
    }

    private fun varint(value: Int) {
        var rest = value
        while (rest and 0x7f.inv() != 0) {
            byte(((rest and 0x7f) or 0x80).toByte())
            rest = rest ushr 7
        }
        byte(rest.toByte())
    }

    private fun long(value: Long) = fixed(value, 8)

    /** Writes the low [count] bytes of [value], least significant first. */
    private fun fixed(value: Long, count: Int) {
        for (i in 0 until count) byte((value ushr (8 * i)).toByte())
    }

    private fun byte(value: Byte) {
        if (size == buffer.size) buffer = buffer.copyOf(buffer.size * 2)
        buffer[size++] = value
    }
}

package com.aitorgf.threekt.serializers

/**
 * Constants of the binary form of a [SerializedNode] tree, shared by [BinaryNodeWriter] and
 * [BinaryNodeReader].
 *
 * The data starts with the [MAGIC] bytes and the [VERSION] byte. A node is then a kind byte ([OBJECT] or
 * [VALUE]) and its name; an object continues with its child count and children, and a value with a type
 * byte and its payload. Counts and lengths are unsigned LEB128 varints, strings are UTF-8 and numbers are
 * little-endian.
 */
internal object BinaryNodeFormat {
    val MAGIC: ByteArray = "TKSN".encodeToByteArray()
    const val VERSION: Byte = 1

    const val OBJECT: Byte = 0
    const val VALUE: Byte = 1

    const val NULL: Byte = 0
    const val FALSE: Byte = 1
    const val TRUE: Byte = 2
    const val NUMBER: Byte = 3
    const val LONG: Byte = 4
    const val STRING: Byte = 5
    const val BOOLEAN_ARRAY: Byte = 6
    const val BYTE_ARRAY: Byte = 7
    const val SHORT_ARRAY: Byte = 8
    const val INT_ARRAY: Byte = 9
    const val LONG_ARRAY: Byte = 10
    const val FLOAT_ARRAY: Byte = 11
    const val DOUBLE_ARRAY: Byte = 12
    const val STRING_ARRAY: Byte = 13
    const val ARRAY: Byte = 14
}

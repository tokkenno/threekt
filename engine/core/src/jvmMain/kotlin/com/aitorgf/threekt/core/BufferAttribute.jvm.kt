package com.aitorgf.threekt.core

/**
 * Saturates [value] to the range from [Int.MIN_VALUE] to [UInt.MAX_VALUE] and keeps the low 32 bits, so that
 * signed and unsigned 32-bit values convert without loss.
 */
internal actual fun doubleToInt(value: Double): Int =
    value.toLong().coerceIn(Int.MIN_VALUE.toLong(), UInt.MAX_VALUE.toLong()).toInt()

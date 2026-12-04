package com.aitorgf.threekt.core

import kotlin.test.Test
import kotlin.test.assertEquals

class BufferAttributeJvmTest {
    @Test
    fun saturatesOutsideTheSignedAndUnsignedRanges() {
        assertEquals(-1, doubleToInt(4294967301.0))
        assertEquals(Int.MIN_VALUE, doubleToInt(-4294967297.0))
        assertEquals(-1, doubleToInt(Double.POSITIVE_INFINITY))
    }
}

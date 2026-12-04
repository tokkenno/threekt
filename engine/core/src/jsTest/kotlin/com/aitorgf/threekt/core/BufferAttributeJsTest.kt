package com.aitorgf.threekt.core

import kotlin.test.Test
import kotlin.test.assertEquals

class BufferAttributeJsTest {
    @Test
    fun wrapsModulo2To32AsTypedArrays() {
        assertEquals(5, doubleToInt(4294967301.0))
        assertEquals(-1, doubleToInt(-4294967297.0))
        assertEquals(0, doubleToInt(Double.POSITIVE_INFINITY))
    }
}

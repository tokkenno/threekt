package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.Float32BufferAttribute
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

class CoreQuaternionTest {
    @Test
    fun quaternionBufferOperationsRespectOffsetsAndAllowAliasing() {
        val a = Quaternion(1.0, 0.0, 0.0, 0.0)
        val b = Quaternion(0.0, 1.0, 0.0, 0.0)
        val array = doubleArrayOf(99.0) + a.toArray() + b.toArray()
        assertSame(array, Quaternion.multiplyQuaternionsFlat(array, 1, array, 1, array, 5))
        assertContentEquals(doubleArrayOf(99.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0), array)
        val attribute = Float32BufferAttribute(floatArrayOf(0f, 0f, 0f, 1f, 99f, 0f, 0f, 1f, 0f, 99f), 5)
        assertEquals(Quaternion(0.0, 0.0, 1.0, 0.0), CoreQuaternion.fromBufferAttribute(Quaternion(), attribute, 1))
        assertEquals(a.copy().multiply(b), b.copy().premultiply(a))
    }
}

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.Float32BufferAttribute
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class CoreMutableVectorTest {
    @Test
    fun mutableVectorArrayAndAttributeOffsetsRejectInvalidRangesBeforeMutating() {
        val vector = Vector3()
        val attribute = Float32BufferAttribute(floatArrayOf(1f, 2f, 3f, 99f, 4f, 5f, 6f, 99f), 4)
        assertSame(vector, CoreMutableVector.fromBufferAttribute(vector, attribute, 1))
        assertEquals(Vector3(4.0, 5.0, 6.0), vector)
        val output = DoubleArray(5) { -1.0 }
        assertSame(output, vector.toArray(output, 1))
        assertContentEquals(doubleArrayOf(-1.0, 4.0, 5.0, 6.0, -1.0), output)
        assertEquals(vector, Vector3().fromArray(output, 1))
        assertFailsWith<IllegalArgumentException> { vector.fromArray(output, 3) }
        assertFailsWith<IllegalArgumentException> { vector.toArray(output, -1) }
        assertFailsWith<IllegalArgumentException> { CoreMutableVector.fromBufferAttribute(vector, attribute, 2) }
        assertFailsWith<IllegalArgumentException> { CoreMutableVector.fromBufferAttribute(vector, Float32BufferAttribute(floatArrayOf(1f), 1), 0) }
        assertFailsWith<IndexOutOfBoundsException> { vector[3] }
        assertFailsWith<IndexOutOfBoundsException> { vector[-1] = 0.0 }
        assertEquals(Vector3(4.0, 5.0, 6.0), vector)
    }
}

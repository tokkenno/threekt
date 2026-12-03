package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.Float32BufferAttribute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CoreTriangleTest {
    @Test
    fun triangleComputesBarycentricCoordinatesAndInterpolatesTypedAttributes() {
        val triangle = Triangle(Vector3(), Vector3(2.0, 0.0, 0.0), Vector3(0.0, 2.0, 0.0))
        val point = Vector3(0.5, 0.5, 4.0)
        val weights = assertNotNull(triangle.getBarycoord(point, Vector3()))
        assertEquals(Vector3(0.5, 0.25, 0.25), weights)
        assertTrue(triangle.containsPoint(point))
        assertFalse(triangle.containsPoint(Vector3(2.0, 2.0, 0.0)))
        val target = Vector2()
        assertSame(target, triangle.getInterpolation(point, Vector2(), Vector2(8.0, 0.0), Vector2(0.0, 4.0), target))
        assertEquals(Vector2(2.0, 1.0), target)
        val attribute = Float32BufferAttribute(floatArrayOf(0f, 0f, 8f, 0f, 0f, 4f), 2)
        val out = CoreTriangle.getInterpolatedAttribute(attribute, 0, 1, 2, weights, Vector4())
        assertEquals(Vector4(2.0, 1.0, 0.0, 0.0), out)
        assertFailsWith<IllegalArgumentException> {
            CoreTriangle.getInterpolatedAttribute(attribute, 0, 1, 3, weights, out)
        }
        assertNull(Triangle().getBarycoord(point, weights))
        assertEquals(Vector3(), weights)
    }

    @Test
    fun closestTrianglePointHandlesFacesEdgesAndDegenerateVertices() {
        val attribute = Float32BufferAttribute(floatArrayOf(0f, 0f, 0f, 2f, 0f, 0f, 0f, 2f, 0f), 3)
        val triangle = CoreTriangle.setFromAttributeAndIndices(Triangle(), attribute, 0, 1, 2)
        assertEquals(2.0, triangle.getArea())
        assertEquals(Vector3(2.0 / 3.0, 2.0 / 3.0, 0.0), triangle.getMidpoint(Vector3()))
        assertEquals(1.0, triangle.getNormal(Vector3()).z)
        assertEquals(Vector3(0.5, 0.5, 0.0), triangle.closestPointToPoint(Vector3(0.5, 0.5, 2.0), Vector3()))
        assertEquals(Vector3(1.0, 1.0, 0.0), triangle.closestPointToPoint(Vector3(2.0, 2.0, 2.0), Vector3()))
        assertEquals(Vector3(), Triangle().closestPointToPoint(Vector3(1.0, 1.0, 1.0), Vector3()))
        assertTrue(triangle.isFrontFacing(Vector3(0.0, 0.0, -1.0)))
        assertFalse(triangle.isFrontFacing(Vector3(0.0, 0.0, 1.0)))
    }
}

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.objects.Mesh
import kotlin.math.PI
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoreBox3Test {
    @Test
    fun box3BuildsBoundsFromStridedAttributesAndTransformsEveryCorner() {
        val attribute = Float32BufferAttribute(floatArrayOf(-1f, -2f, -3f, 99f, 1f, 2f, 3f, 99f), 4)
        val box = CoreBox3.setFromBufferAttribute(Box3(), attribute)
        assertEquals(Box3().setFromArray(doubleArrayOf(-1.0, -2.0, -3.0, 1.0, 2.0, 3.0)), box)
        val snapshot = box.snapshot()
        val transform = Matrix4().makeRotationZ(PI / 2).setPosition(4.0, 0.0, 2.0)
        box.applyMatrix4(transform)
        assertEquals(0.0, box.min.distanceTo(Vector3(2.0, -1.0, -1.0)), 1e-12)
        assertEquals(0.0, box.max.distanceTo(Vector3(6.0, 1.0, 5.0)), 1e-12)
        assertEquals(Vector3(4.0, 0.0, 2.0), box.getCenter(Vector3()))
        assertEquals(sqrt(14.0), box.getBoundingSphere(Sphere()).radius, 1e-12)
        assertEquals(CoreBox3.setFromBufferAttribute(Box3(), attribute), box.restore(snapshot))
        assertTrue(box.makeEmpty().applyMatrix4(transform).isEmpty())
        assertTrue(box.getBoundingSphere(Sphere(Vector3(), 2.0)).isEmpty())
    }

    @Test
    fun preciseObjectBoundsUseWorldSpaceVerticesInsteadOfLocalBoundingCorners() {
        val geometry = BufferGeometry().setAttribute(
            "position", Float32BufferAttribute(floatArrayOf(0f, 0f, 0f, 2f, 0f, 0f, 0f, 2f, 0f), 3),
        )
        val group = Object3D()
        group.position.y = 5.0
        val mesh = Mesh(geometry)
        mesh.quaternion.setFromAxisAngle(Vector3(0.0, 0.0, 1.0), PI / 4)
        group.add(mesh)

        val precise = CoreBox3.setFromObject(Box3(), group, precise = true)
        val conservative = CoreBox3.setFromObject(Box3(), group)
        assertEquals(5.0 + sqrt(2.0), precise.max.y, 1e-12)
        assertEquals(5.0 + 2.0 * sqrt(2.0), conservative.max.y, 1e-12)
        assertTrue(conservative.containsBox(precise))
    }
}

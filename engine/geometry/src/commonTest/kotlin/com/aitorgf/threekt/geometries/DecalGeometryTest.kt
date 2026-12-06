package com.aitorgf.threekt.geometries

import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.math.Euler
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Mesh
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DecalGeometryTest {
    private val epsilon = 1e-5

    private fun vectors(attribute: BufferAttribute) =
        List(attribute.count) { Vector3(attribute.getX(it), attribute.getY(it), if (attribute.itemSize > 2) attribute.getZ(it) else 0.0) }

    /** Sum of the triangle areas of a non-indexed position attribute. */
    private fun area(positions: List<Vector3>): Double {
        var total = 0.0
        for (i in positions.indices step 3) {
            val ab = positions[i + 1].copy().sub(positions[i])
            val ac = positions[i + 2].copy().sub(positions[i])
            total += ab.cross(ac).length() / 2
        }
        return total
    }

    @Test
    fun clipsAPlaneToTheProjectorBox() {
        // A 4×4 plane in the XY plane, projected with a 2×2×2 box at the origin.
        val mesh = Mesh(PlaneGeometry(4.0, 4.0, 3, 3))
        mesh.updateMatrixWorld()
        val geometry = DecalGeometry(mesh, Vector3(), Euler(), Vector3(2.0, 2.0, 2.0))

        val positions = vectors(assertNotNull(geometry.getAttribute("position")))
        val uvs = vectors(assertNotNull(geometry.getAttribute("uv")))
        val normals = vectors(assertNotNull(geometry.getAttribute("normal")))
        assertNull(geometry.index)
        assertTrue(positions.isNotEmpty())
        assertEquals(0, positions.size % 3)
        assertEquals(positions.size, uvs.size)
        assertEquals(positions.size, normals.size)

        for ((i, p) in positions.withIndex()) {
            assertTrue(abs(p.x) <= 1 + epsilon && abs(p.y) <= 1 + epsilon, "vertex $p lies outside the projector")
            assertEquals(0.0, p.z, epsilon)
            // UVs are the projector-space coordinates mapped over the size.
            assertEquals(0.5 + p.x / 2, uvs[i].x, epsilon)
            assertEquals(0.5 + p.y / 2, uvs[i].y, epsilon)
            assertEquals(1.0, normals[i].z, epsilon)
        }
        // The clipped faces exactly cover the projector's 2×2 footprint and keep facing +Z.
        assertEquals(4.0, area(positions), epsilon)
        for (i in positions.indices step 3) {
            val n = positions[i + 1].copy().sub(positions[i]).cross(positions[i + 2].copy().sub(positions[i]))
            assertTrue(n.z >= -epsilon, "clipping flipped the winding of face ${i / 3}")
        }
    }

    @Test
    fun clipsEachCaseOfASingleTriangle() {
        // One face per clipping case against the +X plane of a 2-wide projector (x <= 1).
        fun decal(vararg xs: Double): List<Vector3> {
            val geometry = BufferGeometry()
            val ys = doubleArrayOf(0.0, 0.0, 0.5)
            val array = FloatArray(9) { if (it % 3 == 0) xs[it / 3].toFloat() else if (it % 3 == 1) ys[it / 3].toFloat() else 0f }
            geometry.setAttribute("position", Float32BufferAttribute(array, 3))
            val mesh = Mesh(geometry)
            mesh.updateMatrixWorld()
            val decal = DecalGeometry(mesh, Vector3(), Euler(), Vector3(2.0, 2.0, 2.0))
            assertNull(decal.getAttribute("normal"))
            return vectors(assertNotNull(decal.getAttribute("position")))
        }
        assertEquals(3, decal(-0.5, 0.5, 0.0).size) // inside
        val one = decal(0.0, 2.0, 0.0) // second vertex outside: a quad of two faces
        assertEquals(6, one.size)
        assertTrue(one.all { it.x <= 1 + epsilon })
        assertEquals(6, decal(2.0, 0.0, 0.0).size) // first vertex outside
        assertEquals(6, decal(0.0, 0.0, 2.0).size) // third vertex outside
        val two = decal(0.0, 2.0, 2.0) // two outside: a smaller triangle
        assertEquals(3, two.size)
        assertTrue(two.all { it.x <= 1 + epsilon })
        assertEquals(0, decal(2.0, 3.0, 4.0).size) // entirely outside
    }

    @Test
    fun appliesTheMeshTransformAndProjectorOrientation() {
        // An indexed plane scaled ×10 by its mesh, projected by a box rotated 90° about Z and offset in X.
        val mesh = Mesh(PlaneGeometry(1.0, 1.0))
        mesh.scale.set(10.0, 10.0, 10.0)
        mesh.updateMatrixWorld()
        val geometry = DecalGeometry(mesh, Vector3(2.0, 0.0, 0.0), Euler(0.0, 0.0, PI / 2), Vector3(2.0, 4.0, 1.0))
        val positions = vectors(assertNotNull(geometry.getAttribute("position")))
        val uvs = vectors(assertNotNull(geometry.getAttribute("uv")))

        // The rotated projector covers x in [0, 4] (its local y) and y in [-1, 1] (its local x), in world space.
        for (p in positions) {
            assertTrue(p.x in -epsilon..4 + epsilon && p.y in -1 - epsilon..1 + epsilon, "vertex $p lies outside")
        }
        assertEquals(8.0, area(positions), 1e-4)
        assertTrue(uvs.all { it.x in -epsilon..1 + epsilon && it.y in -epsilon..1 + epsilon })
        // Normals use the mesh's normal matrix and stay unit length despite the scale.
        val normals = vectors(assertNotNull(geometry.getAttribute("normal")))
        assertTrue(normals.all { abs(it.z - 1) < epsilon })
    }

    @Test
    fun emptyMeshProducesEmptyAttributes() {
        val geometry = DecalGeometry()
        assertEquals(0, assertNotNull(geometry.getAttribute("position")).count)
        assertEquals(0, assertNotNull(geometry.getAttribute("uv")).count)
        assertFalse(geometry.hasAttribute("normal"))
    }

    @Test
    fun decalVertexCloneCopiesItsVectors() {
        val vertex = DecalVertex(Vector3(1.0, 2.0, 3.0), Vector3(0.0, 0.0, 1.0))
        val clone = vertex.clone()
        clone.position.x = 5.0
        clone.normal!!.z = -1.0
        assertEquals(1.0, vertex.position.x)
        assertEquals(1.0, vertex.normal!!.z)
        assertNull(DecalVertex(Vector3()).clone().normal)
    }
}

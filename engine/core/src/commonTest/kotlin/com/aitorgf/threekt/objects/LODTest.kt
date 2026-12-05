package com.aitorgf.threekt.objects

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Plane
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.test.*

class LODTest {
    private fun lod(): Triple<LOD, Object3D, Object3D> {
        val near = Object3D().also { it.name = "near" }
        val far = Object3D().also { it.name = "far" }
        val lod = LOD()
        lod.addLevel(far, -10.0, 0.5)
        lod.addLevel(near)
        return Triple(lod, near, far)
    }

    @Test
    fun sortsLevelsByDistance() {
        val (lod, near, far) = lod()
        assertEquals(listOf(0.0, 10.0), lod.levels.map { it.distance }, "Distances are sorted and positive.")
        assertEquals(listOf(far, near), lod.children.toList().let { listOf(it[0], it[1]) })
        assertSame(near, lod.getObjectForDistance(4.0), "Hysteresis lowers the distance of a visible level to 5.")
        assertSame(far, lod.getObjectForDistance(10.0))
        assertNull(LOD().getObjectForDistance(1.0))
        assertTrue(lod.removeLevel(10.0))
        assertFalse(lod.removeLevel(10.0))
        assertNull(far.parent)
    }

    @Test
    fun updateShowsTheLevelForTheCameraDistance() {
        val (lod, near, far) = lod()
        val camera = PerspectiveCamera()
        camera.position.z = 12.0
        camera.updateMatrixWorld()
        lod.updateMatrixWorld()
        lod.update(camera)
        assertEquals(1, lod.getCurrentLevel())
        assertFalse(near.visible)
        assertTrue(far.visible)

        camera.position.z = 7.0
        camera.updateMatrixWorld()
        lod.update(camera)
        assertEquals(1, lod.getCurrentLevel(), "Hysteresis keeps the far level until half its distance.")
        camera.position.z = 4.0
        camera.updateMatrixWorld()
        lod.update(camera)
        assertEquals(0, lod.getCurrentLevel())
        assertTrue(near.visible)
        assertFalse(far.visible)

        camera.zoom = 0.25
        lod.update(camera)
        assertEquals(1, lod.getCurrentLevel(), "Zooming out increases the distance.")
    }

    @Test
    fun copiesAndRestoresTheLevels() {
        val (lod, near, _) = lod()
        lod.autoUpdate = false
        val clone = lod.clone()
        assertEquals(2, clone.children.size, "Only the cloned levels are added.")
        assertNotSame(near, clone.levels[0].`object`)
        assertEquals("near", clone.levels[0].`object`.name)
        assertFalse(clone.autoUpdate)

        val restored = assertIs<LOD>(Object3D().also {
            it.deserialize(SerializedNode.fromBinary(Object3D().also { root -> root.add(lod) }.serialize().binary()))
        }.children[0])
        assertEquals(listOf(0.0, 10.0), restored.levels.map { it.distance })
        assertEquals(listOf(0.0, 0.5), restored.levels.map { it.hysteresis })
        assertSame(restored.children.first { it.name == "near" }, restored.levels[0].`object`)
        assertFalse(restored.autoUpdate)
    }

    @Test
    fun clippingGroupsKeepTheirPlanes() {
        val group = ClippingGroup()
        group.clippingPlanes = arrayOf(Plane(Vector3(0.0, 1.0, 0.0), 2.0))
        group.clipIntersection = true
        val clone = group.clone()
        assertNotSame(group.clippingPlanes[0], clone.clippingPlanes[0])
        assertEquals(2.0, clone.clippingPlanes[0].constant)
        val restored = ClippingGroup()
        restored.deserialize(SerializedNode.fromBinary(group.serialize().binary()))
        assertEquals(1.0, restored.clippingPlanes[0].normal.y)
        assertTrue(restored.clipIntersection)
        assertTrue(restored.enabled)
    }
}

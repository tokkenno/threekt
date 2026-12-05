@file:OptIn(RendererApi::class)

package com.aitorgf.threekt.objects

import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.core.Raycaster
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.geometries.PlaneGeometry
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.math.*
import com.aitorgf.threekt.renderers.Renderer
import com.aitorgf.threekt.renderers.RendererApi
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.test.*

class BatchedMeshTest {
    /** A batch of a box (24 vertices, 36 indices) and a plane (4 vertices, 6 indices). */
    private fun batch(maxInstanceCount: Int = 4): Triple<BatchedMesh, Int, Int> {
        val mesh = BatchedMesh(maxInstanceCount, 100, 200, MeshBasicMaterial())
        val box = mesh.addGeometry(BoxGeometry())
        val plane = mesh.addGeometry(PlaneGeometry())
        return Triple(mesh, box, plane)
    }

    @Test
    fun packsGeometriesIntoSharedBuffers() {
        val (mesh, box, plane) = batch()
        assertEquals(0, box)
        assertEquals(1, plane)
        val range = mesh.getGeometryRangeAt(plane)
        assertEquals(24, range.vertexStart)
        assertEquals(36, range.indexStart)
        assertEquals(6, range.count)
        assertEquals(100 - 28, mesh.unusedVertexCount)
        assertEquals(200 - 42, mesh.unusedIndexCount)
        // The indices of the plane point at its own vertices.
        assertEquals(24.0, mesh.geometry.index!!.getX(36))
        assertEquals(0.5, mesh.geometry.getAttribute("position")!!.getX(0))
        assertFailsWith<IllegalArgumentException> { mesh.addGeometry(BoxGeometry(), 80) }
        assertFailsWith<IllegalArgumentException> { mesh.addGeometry(BoxGeometry().toNonIndexed()) }
        assertFailsWith<IllegalArgumentException> { mesh.setGeometryAt(plane, BoxGeometry()) }
    }

    @Test
    fun managesInstances() {
        val (mesh, box, plane) = batch(maxInstanceCount = 2)
        val first = mesh.addInstance(box)
        val second = mesh.addInstance(plane)
        assertEquals(2, mesh.instanceCount)
        assertFailsWith<IllegalStateException> { mesh.addInstance(box) }
        mesh.deleteInstance(first)
        assertEquals(1, mesh.instanceCount)
        assertFailsWith<IllegalArgumentException> { mesh.getMatrixAt(first, Matrix4()) }
        assertEquals(first, mesh.addInstance(plane), "Deleted ids are reused.")
        assertEquals(plane, mesh.getGeometryIdAt(first))
        mesh.setGeometryIdAt(second, box)
        assertEquals(box, mesh.getGeometryIdAt(second))

        mesh.setMatrixAt(second, Matrix4().makeTranslation(1.0, 2.0, 3.0))
        assertEquals(3.0, mesh.getMatrixAt(second, Matrix4()).elements[14])
        assertEquals(Color(1.0, 1.0, 1.0), mesh.getColorAt(second, Color()), "Instances are white without colors.")
        assertNull(mesh.colorsTexture)
        mesh.setColorAt(second, Color(1.0, 0.0, 0.0))
        assertEquals(Color(1.0, 0.0, 0.0), mesh.getColorAt(second, Color()))
        assertEquals(Vector4(1.0, 1.0, 1.0, 1.0), mesh.getColorAt(first, Vector4()))
        mesh.setColorAt(first, Vector4(0.0, 0.5, 0.0, 0.25))
        assertEquals(0.25, mesh.getColorAt(first, Vector4()).w)

        mesh.setVisibleAt(first, false)
        assertTrue(!mesh.getVisibleAt(first))
        mesh.deleteGeometry(box)
        assertEquals(1, mesh.instanceCount, "Deleting a geometry deletes its instances.")
        assertFailsWith<IllegalArgumentException> { mesh.validateGeometryId(box) }
    }

    @Test
    fun computesBoundsFromTheInstances() {
        val (mesh, box, plane) = batch()
        assertEquals(Box3(Vector3(-0.5, -0.5, -0.5), Vector3(0.5, 0.5, 0.5)), mesh.getBoundingBoxAt(box, Box3()))
        assertEquals(0.0, mesh.getBoundingBoxAt(plane, Box3())!!.max.z)
        assertNull(mesh.getBoundingBoxAt(5, Box3()))
        val id = mesh.addInstance(box)
        mesh.setMatrixAt(id, Matrix4().makeTranslation(10.0, 0.0, 0.0))
        mesh.addInstance(plane)
        mesh.computeBoundingBox()
        assertEquals(10.5, mesh.boundingBox!!.max.x)
        assertEquals(-0.5, mesh.boundingBox!!.min.x)
        mesh.computeBoundingSphere()
        assertTrue(mesh.boundingSphere!!.radius > 5.0)
    }

    @Test
    fun optimizeRepacksTheRemainingGeometries() {
        val (mesh, box, plane) = batch()
        val id = mesh.addInstance(plane)
        mesh.deleteGeometry(box)
        mesh.optimize()
        val range = mesh.getGeometryRangeAt(plane)
        assertEquals(0, range.vertexStart)
        assertEquals(0, range.start)
        assertEquals(100 - 4, mesh.unusedVertexCount)
        val index = mesh.geometry.index!!
        val plane2 = PlaneGeometry()
        for (i in 0 until 6) assertEquals(plane2.index!!.getX(i), index.getX(i), "Index $i follows its vertices.")
        assertEquals(plane2.getAttribute("position")!!.getX(1), mesh.geometry.getAttribute("position")!!.getX(1))
        assertEquals(plane, mesh.getGeometryIdAt(id))
        assertEquals(box, mesh.addGeometry(BoxGeometry()), "Deleted geometry ids are reused.")
        assertEquals(4, mesh.getGeometryRangeAt(box).vertexStart)
    }

    @Test
    fun cullsAndSortsTheDrawsForTheCamera() {
        val (mesh, box, _) = batch()
        val near = mesh.addInstance(box)
        val far = mesh.addInstance(box)
        val behind = mesh.addInstance(box)
        mesh.setMatrixAt(near, Matrix4().makeTranslation(0.0, 0.0, -2.0))
        mesh.setMatrixAt(far, Matrix4().makeTranslation(0.0, 0.0, -8.0))
        mesh.setMatrixAt(behind, Matrix4().makeTranslation(0.0, 0.0, 10.0))
        val camera = PerspectiveCamera(50.0, 1.0, 0.1, 100.0)
        camera.updateMatrixWorld()
        mesh.updateMatrixWorld()
        mesh.onBeforeRender(NoRenderer, Scene(), camera, mesh.geometry, mesh.material, null)
        assertEquals(2, mesh.multiDrawCount, "The instance behind the camera is culled.")
        assertContentEquals(intArrayOf(near, far), mesh.indirectTexture.data.copyOf(2), "Opaque draws go front to back.")
        assertEquals(36, mesh.multiDrawCounts[0])
        assertEquals(0, mesh.multiDrawStarts[0])

        mesh.material.transparent = true
        mesh.onBeforeRender(NoRenderer, Scene(), camera, mesh.geometry, mesh.material, null)
        assertContentEquals(intArrayOf(far, near), mesh.indirectTexture.data.copyOf(2), "Transparent draws go back to front.")

        mesh.setCustomSort { list, _ -> list.sortBy { -it.index } }
        mesh.onBeforeRender(NoRenderer, Scene(), camera, mesh.geometry, mesh.material, null)
        assertContentEquals(intArrayOf(far, near), mesh.indirectTexture.data.copyOf(2))

        mesh.perObjectFrustumCulled = false
        mesh.sortObjects = false
        mesh.setGeometryIdAt(behind, box) // without culling and sorting, the draws are only updated after a change
        mesh.onBeforeRender(NoRenderer, Scene(), camera, mesh.geometry, mesh.material, null)
        assertContentEquals(intArrayOf(near, far, behind), mesh.indirectTexture.data.copyOf(3))
    }

    @Test
    fun raycastsEveryInstance() {
        val (mesh, box, _) = batch()
        mesh.addInstance(box)
        val moved = mesh.addInstance(box)
        mesh.setMatrixAt(moved, Matrix4().makeTranslation(3.0, 0.0, 0.0))
        mesh.updateMatrixWorld()
        val hits = Raycaster(Vector3(3.2, 0.1, 5.0), Vector3(0.0, 0.0, -1.0)).intersectObject(mesh)
        assertEquals(1, hits.size)
        assertSame(mesh, hits[0].obj)
        assertEquals(moved, hits[0].batchId)
        assertEquals(4.5, hits[0].distance, 1e-9)
    }

    @Test
    fun resizesAndCopies() {
        val (mesh, box, plane) = batch(maxInstanceCount = 2)
        val id = mesh.addInstance(plane)
        mesh.setMatrixAt(id, Matrix4().makeTranslation(1.0, 0.0, 0.0))
        mesh.setInstanceCount(20)
        assertEquals(20, mesh.maxInstanceCount)
        assertEquals(1.0, mesh.getMatrixAt(id, Matrix4()).elements[12])
        mesh.setGeometrySize(40, 60)
        assertEquals(40 - 28, mesh.unusedVertexCount)
        assertEquals(24.0, mesh.geometry.index!!.getX(36))
        assertFailsWith<IllegalArgumentException> { mesh.setGeometrySize(10, 60) }

        val clone = mesh.clone()
        assertNotSame(mesh.geometry, clone.geometry)
        assertNotSame(mesh.matricesTexture, clone.matricesTexture)
        assertEquals(1.0, clone.getMatrixAt(id, Matrix4()).elements[12])
        clone.setMatrixAt(id, Matrix4())
        assertEquals(1.0, mesh.getMatrixAt(id, Matrix4()).elements[12], "The clone has its own matrices.")
        assertEquals(box, clone.getGeometryIdAt(clone.addInstance(box)))
    }

    @Test
    fun restoresTheBatch() {
        val (mesh, box, plane) = batch()
        val id = mesh.addInstance(box)
        mesh.addInstance(plane)
        mesh.setMatrixAt(id, Matrix4().makeTranslation(0.0, 4.0, 0.0))
        mesh.setColorAt(id, Color(0.0, 0.0, 1.0))
        mesh.deleteInstance(1)
        mesh.sortObjects = false
        val root = Object3D().also { it.add(mesh) }
        val restored = Object3D()
        restored.deserialize(SerializedNode.fromBinary(root.serialize().binary()))
        val copy = assertIs<BatchedMesh>(restored.children[0])
        assertEquals(1, copy.instanceCount)
        assertEquals(4.0, copy.getMatrixAt(id, Matrix4()).elements[13])
        assertEquals(Color(0.0, 0.0, 1.0), copy.getColorAt(id, Color()))
        assertEquals(6, copy.getGeometryRangeAt(plane).count)
        assertTrue(!copy.sortObjects)
        assertEquals(1, copy.addInstance(plane), "The deleted id is still free.")
        assertEquals(24.0, copy.geometry.index!!.getX(36))
    }
}

/** A renderer that draws nothing, for calling the draw callbacks directly. */
private object NoRenderer : Renderer {
    override fun render(scene: Scene, camera: Camera) = Unit
    override fun dispose() = Unit
}

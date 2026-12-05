package com.aitorgf.threekt.objects

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.math.Vector4
import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.math.abs
import kotlin.test.*

class SkinnedMeshTest {
    private fun assertClose(expected: Double, actual: Double, message: String? = null) =
        assertTrue(abs(expected - actual) < 1e-6, "${message ?: ""} expected $expected but was $actual")

    /** Two vertices at the origin and at y = 1, each fully weighted to one of two bones. */
    private fun rig(): Pair<SkinnedMesh, Array<Bone>> {
        val geometry = BufferGeometry()
        geometry.setAttribute("position", Float32BufferAttribute(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f), 3))
        geometry.setAttribute("skinIndex", Float32BufferAttribute(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f), 4))
        geometry.setAttribute("skinWeight", Float32BufferAttribute(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f), 4))
        val root = Bone().also { it.name = "root" }
        val tip = Bone().also { it.name = "tip" }
        tip.position.y = 1.0
        root.add(tip)
        val mesh = SkinnedMesh(geometry)
        mesh.add(root)
        mesh.bind(Skeleton(arrayOf(root, tip)))
        return mesh to arrayOf(root, tip)
    }

    @Test
    fun verticesFollowTheirBones() {
        val (mesh, bones) = rig()
        val skeleton = mesh.skeleton!!
        skeleton.update()
        val identity = Matrix4().elements
        for (i in 0 until 32) assertClose(identity[i % 16], skeleton.boneMatrices[i].toDouble(), "Bind pose at $i.")

        bones[1].position.x = 2.0
        mesh.updateMatrixWorld(true)
        val vertex = mesh.getVertexPosition(1, Vector3())
        assertClose(2.0, vertex.x)
        assertClose(1.0, vertex.y)
        assertClose(0.0, mesh.getVertexPosition(0, Vector3()).x, "The other vertex keeps its bone.")
        val homogeneous = mesh.applyBoneTransform(1, Vector4(0.0, 1.0, 0.0, 1.0))
        assertClose(2.0, homogeneous.x)
        assertClose(1.0, homogeneous.w)
        mesh.computeBoundingBox()
        assertClose(2.0, mesh.boundingBox!!.max.x)

        mesh.pose()
        assertClose(0.0, bones[1].position.x, "Posing restores the bind pose.")
        assertClose(1.0, bones[1].position.y)
    }

    @Test
    fun normalizesSkinWeights() {
        val (mesh, _) = rig()
        val weights = Float32BufferAttribute(floatArrayOf(2f, 2f, 0f, 0f, 0f, 0f, 0f, 0f), 4)
        mesh.geometry.setAttribute("skinWeight", weights)
        mesh.normalizeSkinWeights()
        assertEquals(listOf(0.5f, 0.5f, 0f, 0f, 1f, 0f, 0f, 0f), weights.array.toList())
    }

    @Test
    fun skeletonFindsBonesAndChecksInverses() {
        val bones = arrayOf(Bone().also { it.name = "a" }, Bone().also { it.name = "b" })
        val skeleton = Skeleton(bones, arrayOf(Matrix4()))
        assertSame(bones[1], skeleton.getBoneByName("b"))
        assertEquals(2, skeleton.boneInverses.size, "Mismatched inverses are replaced by identities.")
        assertEquals(32, skeleton.boneMatrices.size)
        val clone = skeleton.clone()
        assertNotSame(skeleton.bones, clone.bones)
        assertSame(bones[0], clone.bones[0])
    }

    @Test
    fun cloneSharesTheSkeleton() {
        val (mesh, _) = rig()
        val clone = mesh.clone(false)
        assertSame(mesh.skeleton, clone.skeleton)
        assertEquals(mesh.bindMatrix, clone.bindMatrix)
    }

    @Test
    fun restoresSkeletonsWithTheBonesOfTheTree() {
        val (mesh, bones) = rig()
        mesh.bindMode = SkinnedMesh.BindMode.Detached
        val second = SkinnedMesh(mesh.geometry)
        second.bind(mesh.skeleton!!, mesh.bindMatrix)
        val scene = Object3D()
        scene.add(mesh, second)

        val restored = Object3D()
        restored.deserialize(SerializedNode.fromBinary(scene.serialize().binary()))
        val first = assertIs<SkinnedMesh>(restored.children[0])
        val other = assertIs<SkinnedMesh>(restored.children[1])
        assertEquals(SkinnedMesh.BindMode.Detached, first.bindMode)
        val skeleton = first.skeleton!!
        assertSame(skeleton, other.skeleton, "Skeletons with the same UUID are shared.")
        val restoredRoot = first.children[0]
        assertIs<Bone>(restoredRoot)
        assertSame(restoredRoot, skeleton.bones[0])
        assertSame(restoredRoot.children[0], skeleton.bones[1])
        assertEquals(bones.map { it.uuid }, skeleton.bones.map { it.uuid })
        assertEquals(mesh.skeleton!!.boneInverses[1], skeleton.boneInverses[1])
    }
}

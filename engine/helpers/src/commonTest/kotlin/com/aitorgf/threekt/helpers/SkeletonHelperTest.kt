package com.aitorgf.threekt.helpers

import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.objects.Bone
import com.aitorgf.threekt.scenes.Scene
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class SkeletonHelperTest {
    /** A root object holding a chain of three bones, each 1 unit above its parent. */
    private fun rig(): Pair<Object3D, Array<Bone>> {
        val root = Object3D()
        val bones = Array(3) { Bone().apply { position.y = 1.0 } }
        root.add(bones[0])
        bones[0].add(bones[1])
        bones[1].add(bones[2])
        return root to bones
    }

    @Test
    fun collectsBonesAndOneSegmentPerChildBone() {
        val (root, bones) = rig()
        val helper = SkeletonHelper(root)
        assertContentEquals(bones, helper.bones)
        assertEquals(root, helper.root)
        assertEquals(4, helper.geometry.getAttribute("position")!!.count)
        assertEquals(false, helper.matrixAutoUpdate)
        assertEquals(true, helper.material.vertexColors)
        assertEquals(false, helper.material.depthTest)
    }

    @Test
    fun colorsEachSegmentFromBoneToParent() {
        val (root, _) = rig()
        val colors = SkeletonHelper(root).setColors(Color(0xff0000), Color(0x00ff00))
            .geometry.getAttribute("color") as Float32BufferAttribute
        assertContentEquals(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 0f, 1f, 0f), colors.array)
    }

    @Test
    fun placesSegmentsInRootSpaceAndFollowsTheRoot() {
        val (root, bones) = rig()
        root.position.x = 5.0
        val helper = SkeletonHelper(root)
        val scene = Scene()
        scene.add(root, helper)
        bones[2].position.z = 1.0
        scene.updateMatrixWorld()

        val position = helper.geometry.getAttribute("position") as Float32BufferAttribute
        assertContentEquals(floatArrayOf(0f, 2f, 0f, 0f, 1f, 0f, 0f, 3f, 1f, 0f, 2f, 0f), position.array)
        assertEquals(5.0, helper.matrixWorld.elements[12])
    }
}

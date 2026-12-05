package com.aitorgf.threekt.animation

import com.aitorgf.threekt.animation.tracks.QuaternionKeyframeTrack
import com.aitorgf.threekt.animation.tracks.VectorKeyframeTrack
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.math.Quaternion
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Bone
import com.aitorgf.threekt.objects.Skeleton
import com.aitorgf.threekt.objects.SkinnedMesh
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SkeletonBindingTest {
    private fun assertClose(expected: Double, actual: Double, message: String? = null) =
        assertTrue(abs(expected - actual) < 1e-9, "${message ?: ""} expected $expected but was $actual")

    /** A skinned mesh whose skeleton bones are not part of its subtree, as with a shared skeleton. */
    private fun rig(): Triple<SkinnedMesh, Bone, Bone> {
        val hip = Bone().also { it.name = "hip" }
        val knee = Bone().also { it.name = "knee" }
        hip.add(knee)
        val mesh = SkinnedMesh(BufferGeometry())
        mesh.bind(Skeleton(arrayOf(hip, knee)))
        return Triple(mesh, hip, knee)
    }

    @Test
    fun findsNodesInTheSkeleton() {
        val (mesh, _, knee) = rig()
        assertSame(knee, PropertyBinding.findNode(mesh, "knee"))
    }

    @Test
    fun animatesBonesByNameAndByIndex() {
        val (mesh, hip, knee) = rig()
        val turn = Quaternion().setFromAxisAngle(Vector3(0.0, 0.0, 1.0), PI / 2)
        val clip = AnimationClip(
            "walk",
            -1.0,
            arrayOf(
                VectorKeyframeTrack(".bones[knee].position", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 0.0, 0.0, 0.0, 4.0, 0.0)),
                QuaternionKeyframeTrack(".bones[0].quaternion", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0, turn.x, turn.y, turn.z, turn.w)),
                VectorKeyframeTrack("hip.scale", doubleArrayOf(0.0, 1.0), doubleArrayOf(1.0, 1.0, 1.0, 3.0, 3.0, 3.0)),
            ),
        )
        val mixer = AnimationMixer(mesh)
        mixer.clipAction(clip).play()
        mixer.update(0.5)
        assertClose(2.0, knee.position.y)
        val half = Quaternion().slerp(turn, 0.5)
        assertClose(half.z, hip.quaternion.z)
        assertClose(2.0, hip.scale.x, "Track nodes are also searched in the skeleton.")
        assertTrue(knee.matrixWorldNeedsUpdate)
    }
}

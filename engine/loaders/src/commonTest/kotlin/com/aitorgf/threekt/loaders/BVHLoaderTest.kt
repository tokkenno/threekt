package com.aitorgf.threekt.loaders

import com.aitorgf.threekt.animation.AnimationMixer
import com.aitorgf.threekt.animation.tracks.QuaternionKeyframeTrack
import com.aitorgf.threekt.animation.tracks.VectorKeyframeTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BVHLoaderTest {
    private val bvh = """
        HIERARCHY
        ROOT Hips
        {
        	OFFSET 0.0 10.0 0.0
        	CHANNELS 6 Xposition Yposition Zposition Zrotation Xrotation Yrotation
        	JOINT Chest
        	{
        		OFFSET 0 5 0
        		CHANNELS 3 Zrotation Xrotation Yrotation

        		End Site
        		{
        			OFFSET 0 2 0
        		}
        	}
        }
        MOTION
        Frames: 2
        Frame Time: 0.5
        0 0 0  0 0 0   0 0 0
        1 2 3  0 0 90  90 0 0
    """.trimIndent().replace("\n", "\r\n")

    private fun assertClose(expected: Double, actual: Double) =
        assertTrue(abs(expected - actual) < 1e-9, "expected $expected but was $actual")

    @Test
    fun parsesTheHierarchyIntoBones() {
        val result = BVHLoader().parse(bvh)
        val bones = result.skeleton.bones
        assertEquals(listOf("Hips", "Chest", "ENDSITE"), bones.map { it.name })
        assertEquals(bones[0], bones[1].parent)
        assertEquals(bones[1], bones[2].parent)
        assertEquals(10.0, bones[0].position.y)
        assertEquals(5.0, bones[1].position.y)
        assertEquals(2.0, bones[2].position.y)
    }

    @Test
    fun parsesTheMotionIntoTracks() {
        val clip = BVHLoader().parse(bvh).clip
        assertEquals("animation", clip.name)
        assertEquals(0.5, clip.duration)
        assertEquals(listOf("Hips.position", "Hips.quaternion", "Chest.position", "Chest.quaternion"), clip.tracks.map { it.name })
        assertIs<VectorKeyframeTrack>(clip.tracks[0])
        assertIs<QuaternionKeyframeTrack>(clip.tracks[1])

        val hipsPosition = clip.tracks[0]
        assertEquals(listOf(0.0, 0.5), hipsPosition.times.toList())
        // channel values are added to the joint offset
        assertEquals(listOf(0.0, 10.0, 0.0, 1.0, 12.0, 3.0), hipsPosition.values.toList())
        assertEquals(listOf(0.0, 5.0, 0.0, 0.0, 5.0, 0.0), clip.tracks[2].values.toList())

        // Hips frame 1: Yrotation 90 degrees; Chest frame 1: Zrotation 90 degrees
        val s = sin(PI / 4)
        val c = cos(PI / 4)
        val hips = clip.tracks[1].values
        listOf(0.0, 0.0, 0.0, 1.0, 0.0, s, 0.0, c).forEachIndexed { i, v -> assertClose(v, hips[i]) }
        val chest = clip.tracks[3].values
        listOf(0.0, 0.0, 0.0, 1.0, 0.0, 0.0, s, c).forEachIndexed { i, v -> assertClose(v, chest[i]) }
    }

    @Test
    fun composesRotationChannelsInFileOrder() {
        val single = """
            HIERARCHY
            ROOT Hips
            {
            	OFFSET 0 0 0
            	CHANNELS 3 Zrotation Xrotation Yrotation
            	End Site
            	{
            		OFFSET 0 1 0
            	}
            }
            MOTION
            Frames: 1
            Frame Time: 0.5
            90 90 0
        """.trimIndent()
        // q = qz(90) * qx(90) = (0.5, 0.5, 0.5, 0.5); the reverse order qx(90) * qz(90) would give y = -0.5
        val q = BVHLoader().parse(single).clip.tracks[1].values
        listOf(0.5, 0.5, 0.5, 0.5).forEachIndexed { i, v -> assertClose(v, q[i]) }
    }

    @Test
    fun readsTheLeadingIntegerOfTheFrameCount() {
        val clip = BVHLoader().parse(bvh.replace("Frames: 2", "Frames: 2.0")).clip
        assertEquals(listOf(0.0, 0.5), clip.tracks[0].times.toList())
    }

    @Test
    fun omitsDisabledTracks() {
        val loader = BVHLoader()
        loader.animateBonePositions = false
        assertEquals(listOf("Hips.quaternion", "Chest.quaternion"), loader.parse(bvh).clip.tracks.map { it.name })
        loader.animateBonePositions = true
        loader.animateBoneRotations = false
        assertEquals(listOf("Hips.position", "Chest.position"), loader.parse(bvh).clip.tracks.map { it.name })
    }

    @Test
    fun mixerAnimatesTheBonesByName() {
        val result = BVHLoader().parse(bvh)
        val root = result.skeleton.bones[0]
        val mixer = AnimationMixer(root)
        mixer.clipAction(result.clip).play()
        mixer.update(0.25) // halfway, since the clip loops at 0.5
        assertClose(0.5, root.position.x)
        assertClose(11.0, root.position.y)
        assertClose(sin(PI / 8), result.skeleton.bones[1].quaternion.z)
    }

    @Test
    fun failsOnTruncatedFiles() {
        assertFailsWith<IllegalArgumentException> { BVHLoader().parse(bvh.substringBefore("MOTION")) }
        assertFailsWith<IllegalArgumentException> { BVHLoader().parse(bvh.substringBeforeLast("1 2 3")) }
    }
}

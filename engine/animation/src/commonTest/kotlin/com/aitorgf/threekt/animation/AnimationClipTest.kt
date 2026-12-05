package com.aitorgf.threekt.animation

import com.aitorgf.threekt.animation.tracks.*
import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.test.*

class AnimationClipTest {
    @Test
    fun computesTheDurationFromTheTracks() {
        val clip = AnimationClip(
            "clip",
            -1.0,
            arrayOf(
                NumberKeyframeTrack(".a", doubleArrayOf(0.0, 2.0), doubleArrayOf(0.0, 1.0)),
                NumberKeyframeTrack(".b", doubleArrayOf(0.0, 3.5), doubleArrayOf(0.0, 1.0)),
            ),
        )
        assertEquals(3.5, clip.duration)
        clip.duration = 1.0
        clip.trim()
        assertContentEquals(doubleArrayOf(0.0), clip.tracks[0].times)
        assertContentEquals(doubleArrayOf(0.0), clip.tracks[1].times)
    }

    @Test
    fun findsClipsByName() {
        val walk = AnimationClip("walk")
        val clips = arrayOf(AnimationClip("run"), walk)
        assertSame(walk, AnimationClip.findByName(clips, "walk"))
        assertNull(AnimationClip.findByName(clips, "jump"))
    }

    @Test
    fun groupsMorphTargetSequencesByName() {
        val targets = arrayOf("Walk_001", "Walk_002", "Run_001", "Run_002", "Run_003").map { name ->
            Float32BufferAttribute(FloatArray(3), 3).also { it.name = name } as BufferAttribute
        }.toTypedArray()
        val clips = AnimationClip.createClipsFromMorphTargetSequences(targets, 10.0, false)
        assertEquals(listOf("Walk_", "Run_"), clips.map { it.name })
        assertEquals(3, clips[1].tracks.size)
        assertEquals(0.3, clips[1].duration, 1e-12)
    }

    @Test
    fun cloneCopiesTracksWithANewUuid() {
        val clip = AnimationClip("clip", -1.0, arrayOf(NumberKeyframeTrack(".a", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0))))
        val clone = clip.clone()
        assertNotEquals(clip.uuid, clone.uuid)
        assertEquals(clip.duration, clone.duration)
        assertContentEquals(clip.tracks[0].values, clone.tracks[0].values)
    }

    @Test
    fun subclipKeepsTheFramesInRange() {
        val clip = AnimationClip(
            "clip",
            -1.0,
            arrayOf(
                NumberKeyframeTrack(".a", doubleArrayOf(0.0, 1.0, 2.0, 3.0), doubleArrayOf(0.0, 1.0, 2.0, 3.0)),
                NumberKeyframeTrack(".b", doubleArrayOf(0.0), doubleArrayOf(5.0)),
            ),
        )
        val sub = AnimationUtils.subclip(clip, "sub", 1.0, 3.0, 1.0)
        assertEquals("sub", sub.name)
        assertEquals(1, sub.tracks.size)
        assertContentEquals(doubleArrayOf(0.0, 1.0), sub.tracks[0].times)
        assertContentEquals(doubleArrayOf(1.0, 2.0), sub.tracks[0].values)
        assertEquals(1.0, sub.duration)
    }

    @Test
    fun serializesTracksOfEveryType() {
        val bezier = NumberKeyframeTrack(".opacity", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0), Interpolation.Bezier)
        bezier.settings = KeyframeTrack.Settings(doubleArrayOf(0.0, 0.0, 0.5, 1.0), doubleArrayOf(0.5, 0.0, 1.0, 1.0))
        val clip = AnimationClip(
            "all",
            4.0,
            arrayOf(
                bezier,
                VectorKeyframeTrack(".position", doubleArrayOf(0.0, 2.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0, 2.0, 3.0), Interpolation.Smooth),
                QuaternionKeyframeTrack(".quaternion", doubleArrayOf(0.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0)),
                BooleanKeyframeTrack(".visible", doubleArrayOf(0.0, 1.0), arrayOf(true, false)),
                StringKeyframeTrack(".name", doubleArrayOf(0.0, 1.0), arrayOf("a", "b")),
            ),
            AnimationBlendMode.Additive,
        )
        val restored = AnimationClip()
        restored.deserialize(SerializedNode.fromBinary(clip.serialize().binary()))
        assertEquals("all", restored.name)
        assertEquals(clip.uuid, restored.uuid)
        assertEquals(4.0, restored.duration)
        assertEquals(AnimationBlendMode.Additive, restored.blendMode)
        assertEquals(5, restored.tracks.size)
        val opacity = restored.tracks[0]
        assertIs<NumberKeyframeTrack>(opacity)
        assertEquals(Interpolation.Bezier, opacity.interpolation)
        assertContentEquals(bezier.settings!!.outTangents, opacity.settings!!.outTangents)
        assertEquals(Interpolation.Smooth, restored.tracks[1].interpolation)
        assertContentEquals(doubleArrayOf(0.0, 0.0, 0.0, 1.0, 2.0, 3.0), restored.tracks[1].values)
        assertIs<QuaternionKeyframeTrack>(restored.tracks[2])
        assertContentEquals(arrayOf(true, false), (restored.tracks[3] as BooleanKeyframeTrack).booleanValues)
        assertContentEquals(arrayOf("a", "b"), (restored.tracks[4] as StringKeyframeTrack).stringValues)
    }
}

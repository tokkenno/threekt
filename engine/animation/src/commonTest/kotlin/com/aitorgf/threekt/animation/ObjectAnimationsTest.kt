package com.aitorgf.threekt.animation

import com.aitorgf.threekt.animation.tracks.VectorKeyframeTrack
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.test.*

class ObjectAnimationsTest {
    private fun moveClip(name: String) = AnimationClip(
        name,
        -1.0,
        arrayOf(VectorKeyframeTrack(".position", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 0.0, 0.0, 4.0, 0.0, 0.0))),
    )

    @Test
    fun findsClipsInTheAnimationsOfAnObject() {
        val walk = moveClip("walk")
        val root = Object3D()
        root.animations = arrayOf(SerializedAnimation(walk.serialize()), moveClip("run"), walk)
        assertSame(walk, AnimationClip.findByName(root, "walk"), "Serialized animations are skipped.")
        assertNull(AnimationClip.findByName(root, "jump"))
        assertEquals(listOf("run", "walk"), AnimationClip.of(root).map { it.name })
    }

    @Test
    fun mixerFindsActionsByClipName() {
        val walk = moveClip("walk")
        val root = Object3D()
        root.animations = arrayOf(walk)
        val mixer = AnimationMixer(root)
        assertNull(mixer.existingAction("walk"))
        val action = mixer.clipAction("walk")!!
        assertSame(walk, action.getClip())
        assertSame(action, mixer.clipAction(walk))
        assertSame(action, mixer.existingAction("walk"))
        assertSame(action, mixer.clipAction(walk.uuid), "Known clips are also found by UUID.")
        assertNull(mixer.clipAction("jump"))
        action.play()
        mixer.update(0.5)
        assertEquals(2.0, root.position.x)
        mixer.uncacheAction("walk")
        assertNull(mixer.existingAction(walk))
        assertEquals(0.0, root.position.x, "Uncaching stops the action and restores the property.")
    }

    @Test
    fun restoresClipsOnceRegistered() {
        AnimationClip.registerSerializableType()
        val source = Object3D()
        source.animations = arrayOf(moveClip("walk"))
        val restored = Object3D()
        restored.deserialize(SerializedNode.fromBinary(source.serialize().binary()))
        val clip = assertIs<AnimationClip>(restored.animations[0])
        assertEquals("walk", clip.name)
        assertEquals(source.animations[0].uuid, clip.uuid)
        assertContentEquals(doubleArrayOf(0.0, 0.0, 0.0, 4.0, 0.0, 0.0), clip.tracks[0].values)
        assertTrue(AnimationClip.of(restored).isNotEmpty())
    }
}

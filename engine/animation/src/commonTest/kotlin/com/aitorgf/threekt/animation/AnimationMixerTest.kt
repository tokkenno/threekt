package com.aitorgf.threekt.animation

import com.aitorgf.threekt.animation.tracks.*
import com.aitorgf.threekt.core.*
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Quaternion
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Group
import com.aitorgf.threekt.objects.Mesh
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.*

class AnimationMixerTest {
    private fun assertClose(expected: Double, actual: Double, message: String? = null) =
        assertTrue(abs(expected - actual) < 1e-9, "${message ?: ""} expected $expected but was $actual")

    private fun positionClip(name: String = "move") = AnimationClip(
        name,
        -1.0,
        arrayOf(VectorKeyframeTrack(".position", doubleArrayOf(0.0, 1.0, 2.0), doubleArrayOf(0.0, 0.0, 0.0, 30.0, 0.0, 0.0, 0.0, 0.0, 0.0))),
    )

    @Test
    fun animatesThePositionOfTheRoot() {
        val root = Object3D()
        val mixer = AnimationMixer(root)
        val action = mixer.clipAction(positionClip())
        assertSame(action, mixer.clipAction(action.getClip()))
        assertFalse(action.isScheduled())
        action.play()
        assertTrue(action.isRunning())
        mixer.update(0.5)
        assertClose(15.0, root.position.x)
        assertTrue(root.matrixWorldNeedsUpdate)
        mixer.update(1.0)
        assertClose(15.0, root.position.x)
        mixer.update(0.75)
        assertClose(7.5, root.position.x, "The clip wraps around at its end.")
        assertEquals(1, mixer.stats.actions.inUse)
        action.stop()
        assertClose(0.0, root.position.x, "Stopping restores the original state.")
        assertEquals(0, mixer.stats.actions.inUse)
        assertEquals(0, mixer.stats.bindings.inUse)
    }

    @Test
    fun samplesAnAdditiveSingleFramePoseAfterItsWeightIsIncreased() {
        val root = Object3D()
        val mixer = AnimationMixer(root)
        val source = AnimationClip("single frame pose", -1.0, arrayOf(
            VectorKeyframeTrack(".position", doubleArrayOf(0.0, 2.0 / 30), doubleArrayOf(0.0, 0.0, 0.0, 4.0, 0.0, 0.0)),
        ))
        AnimationUtils.makeClipAdditive(source)
        val pose = AnimationUtils.subclip(source, source.name, 2.0, 3.0)
        assertEquals(0.0, pose.duration)
        val action = mixer.clipAction(pose).setEffectiveWeight(0.0).play()

        mixer.update(0.1)
        action.setEffectiveWeight(0.5)
        for (delta in listOf(0.1, 0.3, -0.5)) {
            mixer.update(delta)
            assertEquals(0.0, action.time)
            assertClose(2.0, root.position.x)
        }
    }

    @Test
    fun bindsNodesMaterialsAndTheirProperties() {
        val material = MeshBasicMaterial()
        material.transparent = true
        val mesh = Mesh(BufferGeometry(), material)
        mesh.name = "box"
        val root = Group()
        root.add(Object3D().also { it.add(mesh) })
        val turn = Quaternion().setFromAxisAngle(Vector3(1.0, 0.0, 0.0), PI)
        val clip = AnimationClip(
            "Action",
            3.0,
            arrayOf(
                QuaternionKeyframeTrack("box.quaternion", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0, turn.x, turn.y, turn.z, turn.w)),
                ColorKeyframeTrack("box.material.color", doubleArrayOf(0.0, 1.0, 2.0), doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0), Interpolation.Discrete),
                NumberKeyframeTrack("box.material.opacity", doubleArrayOf(0.0, 1.0, 2.0), doubleArrayOf(1.0, 0.0, 1.0)),
                BooleanKeyframeTrack("box.visible", doubleArrayOf(0.0, 1.5), arrayOf(true, false)),
                StringKeyframeTrack("box.name", doubleArrayOf(0.0, 1.5), arrayOf("box", "hidden box")),
                NumberKeyframeTrack("box.position[y]", doubleArrayOf(0.0, 2.0), doubleArrayOf(0.0, 4.0)),
            ),
        )
        val mixer = AnimationMixer(root)
        mixer.clipAction(clip).play()
        mixer.update(0.5)
        val expected = Quaternion().slerp(turn, 0.5)
        assertClose(expected.x, mesh.quaternion.x)
        assertClose(expected.w, mesh.quaternion.w)
        assertClose(PI / 2, mesh.rotation.x, "The rotation follows the quaternion.")
        assertEquals(Color(1.0, 0.0, 0.0), material.color)
        assertClose(0.5, material.opacity)
        assertTrue(mesh.visible)
        assertClose(1.0, mesh.position.y)
        mixer.update(1.25)
        assertEquals(Color(0.0, 1.0, 0.0), material.color)
        assertFalse(mesh.visible)
        assertEquals("hidden box", mesh.name)
    }

    @Test
    fun animatesMorphTargetInfluencesByName() {
        val geometry = BufferGeometry()
        geometry.setAttribute("position", Float32BufferAttribute(FloatArray(3), 3))
        geometry.setMorphAttribute("position", Array<BufferAttribute>(2) { i ->
            Float32BufferAttribute(FloatArray(3), 3).also { it.name = "target$i" }
        })
        val mesh = Mesh(geometry)
        val clip = AnimationClip.createFromMorphTargetSequence("morph", geometry.morphAttributes["position"]!!.toTypedArray(), 1.0, false)
        assertEquals(".morphTargetInfluences[target0]", clip.tracks[0].name)
        assertEquals(2.0, clip.duration)
        val mixer = AnimationMixer(mesh)
        mixer.clipAction(clip).play()
        mixer.update(0.25)
        assertClose(0.75, mesh.morphTargetInfluences!![0])
        assertClose(0.25, mesh.morphTargetInfluences!![1])

        val whole = AnimationClip("all", -1.0, arrayOf(NumberKeyframeTrack(".morphTargetInfluences", doubleArrayOf(0.0, 1.0), doubleArrayOf(1.0, 0.0, 0.0, 1.0))))
        val other = AnimationMixer(mesh)
        other.clipAction(whole).play()
        other.update(0.5)
        assertContentEquals(doubleArrayOf(0.5, 0.5), mesh.morphTargetInfluences)
    }

    @Test
    fun loopOnceFinishesAndDispatchesAnEvent() {
        val root = Object3D()
        val mixer = AnimationMixer(root)
        val events = mutableListOf<DispatchedEvent>()
        mixer.addEventListener("finished") { events.add(it) }
        val action = mixer.clipAction(positionClip()).setLoop(LoopMode.Once, 1.0)
        action.clampWhenFinished = true
        action.play()
        mixer.update(2.5)
        assertEquals(1, events.size)
        val event = events[0] as AnimationActionEvent
        assertSame(action, event.action)
        assertEquals(1, event.direction)
        assertTrue(action.paused)
        assertClose(0.0, root.position.x)
    }

    @Test
    fun repeatCountsLoopsAndPingPongReverses() {
        val root = Object3D()
        val mixer = AnimationMixer(root)
        var loops = 0
        mixer.addEventListener("loop") { loops += (it as AnimationActionEvent).loopDelta }
        val action = mixer.clipAction(positionClip()).setLoop(LoopMode.PingPong, Double.POSITIVE_INFINITY)
        action.play()
        mixer.update(2.5)
        assertEquals(1, loops)
        assertClose(15.0, root.position.x, "The pong round plays the clip backwards.")
    }

    @Test
    fun fadesWeightsAndBlendsActions() {
        val root = Object3D()
        val mixer = AnimationMixer(root)
        val moveX = mixer.clipAction(AnimationClip("x", -1.0, arrayOf(VectorKeyframeTrack(".position", doubleArrayOf(0.0, 1.0), doubleArrayOf(10.0, 0.0, 0.0, 10.0, 0.0, 0.0)))))
        moveX.play()
        moveX.fadeOut(1.0)
        mixer.update(0.5)
        assertClose(5.0, root.position.x, "Half the weight blends with the original value.")
        mixer.update(0.6)
        assertClose(0.0, moveX.getEffectiveWeight())
        assertFalse(moveX.enabled)

        val additive = AnimationUtils.makeClipAdditive(
            AnimationClip("up", -1.0, arrayOf(VectorKeyframeTrack(".position", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 0.0, 0.0, 0.0, 2.0, 0.0)))),
        )
        assertEquals(AnimationBlendMode.Additive, additive.blendMode)
        root.position.set(1.0, 1.0, 1.0)
        val mixer2 = AnimationMixer(root)
        mixer2.clipAction(additive).play()
        mixer2.update(0.5)
        assertClose(1.0, root.position.x)
        assertClose(2.0, root.position.y)
    }

    @Test
    fun animationObjectGroupsShareTheState() {
        val material = MeshBasicMaterial()
        val meshes = Array(3) { Mesh(BufferGeometry(), material) }
        val group = AnimationObjectGroup(meshes[0], meshes[1])
        group.add(meshes[2])
        val clip = AnimationClip("default", 3.0, arrayOf(VectorKeyframeTrack(".scale", doubleArrayOf(0.0, 1.0), doubleArrayOf(1.0, 1.0, 1.0, 3.0, 3.0, 3.0))))
        val mixer = AnimationMixer(group)
        mixer.clipAction(clip).play()
        mixer.update(0.5)
        for (mesh in meshes) assertClose(2.0, mesh.scale.x)
        assertEquals(3, group.stats.objects.inUse)
        group.remove(meshes[1])
        assertEquals(2, group.stats.objects.inUse)
        mixer.update(0.25)
        assertClose(2.5, meshes[0].scale.x)
        assertClose(2.0, meshes[1].scale.x, "Removed objects are no longer animated.")
        group.uncache(meshes[1])
        assertEquals(2, group.stats.objects.total)
        mixer.uncacheRoot(group)
        assertEquals(0, mixer.stats.bindings.total)
    }

    @Test
    fun uncacheClipForgetsActions() {
        val mixer = AnimationMixer(Object3D())
        val clip = positionClip()
        val action = mixer.clipAction(clip).play()
        mixer.uncacheClip(clip)
        assertNull(mixer.existingAction(clip))
        assertEquals(0, mixer.stats.actions.total)
        assertEquals(0, mixer.stats.bindings.total)
        action.play()
        assertEquals(1, mixer.stats.actions.inUse)
        assertEquals(1, mixer.stats.bindings.inUse)
    }

    @Test
    fun customResolversAnimateOtherProperties() {
        class Gauge : Object3D() {
            var level = 0.0
        }
        val resolver = { target: Any, name: String ->
            if (target is Gauge && name == "level") AnimatedProperty.number({ target.level }, { target.level = it }) else null
        }
        PropertyBinding.addPropertyResolver(resolver)
        try {
            val gauge = Gauge()
            val mixer = AnimationMixer(gauge)
            mixer.clipAction(AnimationClip("fill", -1.0, arrayOf(NumberKeyframeTrack(".level", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 8.0))))).play()
            mixer.update(0.25)
            assertClose(2.0, gauge.level)
        } finally {
            PropertyBinding.removePropertyResolver(resolver)
        }
    }

    @Test
    fun setTimeJumpsToAPointOfTheAnimation() {
        val root = Object3D()
        val mixer = AnimationMixer(root)
        mixer.clipAction(positionClip()).play()
        mixer.update(0.3)
        mixer.setTime(1.5)
        assertClose(15.0, root.position.x)
        assertClose(1.5, mixer.time)
    }
}

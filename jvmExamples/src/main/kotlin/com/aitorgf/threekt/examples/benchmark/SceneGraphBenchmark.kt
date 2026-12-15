package com.aitorgf.threekt.examples.benchmark

import com.aitorgf.threekt.animation.AnimationClip
import com.aitorgf.threekt.animation.AnimationMixer
import com.aitorgf.threekt.animation.tracks.QuaternionKeyframeTrack
import com.aitorgf.threekt.animation.tracks.VectorKeyframeTrack
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.core.Raycaster
import com.aitorgf.threekt.core.Usage
import com.aitorgf.threekt.extras.curves.CatmullRomCurve3
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.geometries.DodecahedronGeometry
import com.aitorgf.threekt.geometries.SphereGeometry
import com.aitorgf.threekt.geometries.TubeGeometry
import com.aitorgf.threekt.lights.DirectionalLight
import com.aitorgf.threekt.lights.HemisphereLight
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.materials.MeshLambertMaterial
import com.aitorgf.threekt.materials.MeshNormalMaterial
import com.aitorgf.threekt.materials.MeshPhongMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Quaternion
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Group
import com.aitorgf.threekt.objects.InstancedMesh
import com.aitorgf.threekt.objects.Mesh
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * CPU-side engine work: a four-level hierarchy of 3 072 meshes whose world matrices change every frame,
 * keyframe animation of 64 groups through an [AnimationMixer], 16 raycasts against the whole hierarchy per
 * frame, and a tube geometry generated again every 15 frames.
 */
class SceneGraphBenchmark : BenchmarkScene("benchmark_scene_graph", "Scene graph, animation and raycasting") {
    private val root = Group()
    private val branches = mutableListOf<Group>()
    private val twigs = mutableListOf<Group>()
    private lateinit var mixer: AnimationMixer
    private val raycaster = Raycaster()
    private val pointer = Vector2()
    private lateinit var markers: InstancedMesh
    private lateinit var tube: Mesh
    private var tubeFrame = -1
    private var previousTime = 0.0
    private val dummy = Object3D()
    private val target = Vector3(0.0, 0.0, 0.0)

    override fun setup(graphics: BenchmarkGraphics) {
        scene.background = Color(0x1a1a22)
        scene.add(HemisphereLight(Color(0xffffff), Color(0x333344), 2.0))
        val sun = DirectionalLight(0xffffff, 1.5)
        sun.position.set(10.0, 20.0, 10.0)
        scene.add(sun)

        val leafGeometries = listOf(BoxGeometry(0.5, 0.5, 0.5), DodecahedronGeometry(0.35, 0))
        val leafMaterials = listOf(MeshNormalMaterial(), MeshLambertMaterial(Color(0x88aaff)), MeshPhongMaterial(Color(0xffaa66)))
        scene.add(root)
        for (a in 0 until 8) {
            val branch = Group()
            branch.position.set(cos(a / 8.0 * PI * 2) * 14.0, 0.0, sin(a / 8.0 * PI * 2) * 14.0)
            root.add(branch)
            branches.add(branch)
            for (b in 0 until 8) {
                val twig = Group()
                twig.position.set(cos(b / 8.0 * PI * 2) * 5.0, random.range(-3.0, 3.0), sin(b / 8.0 * PI * 2) * 5.0)
                branch.add(twig)
                twigs.add(twig)
                for (c in 0 until 8) {
                    val node = Group()
                    node.position.set(cos(c / 8.0 * PI * 2) * 1.6, random.range(-0.5, 0.5), sin(c / 8.0 * PI * 2) * 1.6)
                    twig.add(node)
                    for (d in 0 until 6) {
                        val leaf = Mesh(leafGeometries[d % 2], leafMaterials[(a + b + c + d) % 3])
                        leaf.position.set(cos(d / 6.0 * PI * 2) * 0.6, (d - 2.5) * 0.15, sin(d / 6.0 * PI * 2) * 0.6)
                        node.add(leaf)
                    }
                }
            }
        }

        // Every twig plays the same two-second clip, each with its own phase.
        val axis = Vector3(0.0, 1.0, 0.0)
        val q0 = Quaternion().setFromAxisAngle(axis, 0.0)
        val q1 = Quaternion().setFromAxisAngle(axis, PI)
        val q2 = Quaternion().setFromAxisAngle(axis, PI * 2)
        val times = doubleArrayOf(0.0, 1.0, 2.0)
        val clip = AnimationClip(
            "pulse", 2.0,
            arrayOf(
                VectorKeyframeTrack(".scale", times, doubleArrayOf(1.0, 1.0, 1.0, 1.4, 0.7, 1.4, 1.0, 1.0, 1.0)),
                QuaternionKeyframeTrack(
                    ".quaternion", times,
                    doubleArrayOf(q0.x, q0.y, q0.z, q0.w, q1.x, q1.y, q1.z, q1.w, q2.x, q2.y, q2.z, q2.w),
                ),
            ),
        )
        mixer = AnimationMixer(root)
        for ((i, twig) in twigs.withIndex()) {
            val action = mixer.clipAction(clip, twig)
            action.time = i / 64.0 * 2.0
            action.play()
        }

        markers = InstancedMesh(SphereGeometry(0.2, 8, 6), MeshBasicMaterial(Color(0xff3366)), 16)
        markers.instanceMatrix.setUsage(Usage.DynamicDraw)
        markers.frustumCulled = false
        scene.add(markers)

        tube = Mesh(createTube(0.0), MeshPhongMaterial(Color(0x66ffcc)))
        scene.add(tube)
    }

    override fun update(time: Double) {
        camera.position.set(cos(time * 0.2) * 40.0, 22.0, sin(time * 0.2) * 40.0)
        camera.lookAt(target)

        root.rotation.y = time * 0.1
        for ((i, branch) in branches.withIndex()) branch.rotation.set(0.0, time * 0.5 + i, sin(time + i) * 0.2)
        mixer.update(time - previousTime)
        previousTime = time

        // Hits are searched after the world matrices of this frame are known.
        scene.updateMatrixWorld()
        for (i in 0 until 16) {
            pointer.set((i % 4 - 1.5) / 2.0, (i / 4 - 1.5) / 2.0)
            raycaster.setFromCamera(pointer, camera)
            val hit = raycaster.intersectObject(root, true).firstOrNull()
            if (hit != null) {
                dummy.position.copy(hit.point)
                dummy.scale.set(1.0, 1.0, 1.0)
            } else {
                dummy.scale.set(0.0, 0.0, 0.0)
            }
            dummy.updateMatrix()
            markers.setMatrixAt(i, dummy.matrix)
        }
        markers.instanceMatrix.markUpdated()

        val frame = (time * 60.0 + 0.5).toInt() / 15
        if (frame != tubeFrame) {
            tubeFrame = frame
            tube.geometry.dispose()
            tube.geometry = createTube(frame * 0.25)
        }
    }

    private fun createTube(phase: Double): TubeGeometry {
        val points = Array(16) { i ->
            val angle = i / 16.0 * PI * 2
            Vector3(cos(angle) * 8.0, sin(angle * 3.0 + phase) * 3.0, sin(angle) * 8.0)
        }
        return TubeGeometry(CatmullRomCurve3(points, closed = true), 400, 0.5, 16, true)
    }
}

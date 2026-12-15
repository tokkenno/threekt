package com.aitorgf.threekt.examples.benchmark

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.objects.Line
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.objects.Points
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.Texture

/**
 * One of the five benchmark scenes. Its web counterpart in `webExamples/src/benchmark` builds the same scene with
 * the same seeded random numbers, so that scores compare across platforms and renderers. Keep both in sync.
 *
 * [setup] builds the scene for [graphics], [update] moves it to [time] seconds, and [render] draws a frame. The
 * suite passes a fixed time step of 1/60 s per frame, so every device draws exactly the same frames.
 */
abstract class BenchmarkScene(val id: String, val title: String) {
    val scene = Scene()
    val camera = PerspectiveCamera(60.0, 16.0 / 9.0, 0.1, 500.0)
    protected val random = BenchmarkRandom(0x7e3779b9)
    private val textures = mutableListOf<Texture>()

    abstract fun setup(graphics: BenchmarkGraphics)

    abstract fun update(time: Double)

    open fun render(graphics: BenchmarkGraphics) = graphics.renderer.render(scene, camera)

    fun resize(width: Int, height: Int) {
        camera.aspect = width.toDouble() / height
        camera.updateProjectionMatrix()
    }

    /** Registers [texture] so that [dispose] releases it. */
    protected fun <T : Texture> track(texture: T): T = texture.also(textures::add)

    /** Releases the geometries, materials and textures of the scene. The renderer is shared and stays alive. */
    open fun dispose() {
        scene.traverse { obj -> release(obj) }
        textures.forEach(Texture::dispose)
    }

    private fun release(obj: Object3D) {
        when (obj) {
            is Mesh -> {
                obj.geometry.dispose()
                obj.material.dispose()
                obj.materials?.forEach { it.dispose() }
            }
            is Points -> {
                obj.geometry.dispose()
                obj.material.dispose()
            }
            is Line -> {
                obj.geometry.dispose()
                obj.material.dispose()
            }
        }
    }

    companion object {
        /** All benchmark scenes in suite order. */
        val factories: List<Pair<String, () -> BenchmarkScene>> = listOf(
            "benchmark_city" to ::CityBenchmark,
            "benchmark_shadows" to ::ShadowsBenchmark,
            "benchmark_pbr" to ::PbrBenchmark,
            "benchmark_particles" to ::ParticlesBenchmark,
            "benchmark_scene_graph" to ::SceneGraphBenchmark,
        )
    }
}

/**
 * The Mulberry32 generator. The web benchmark uses the same algorithm and seeds, so both platforms build
 * identical scenes.
 */
class BenchmarkRandom(seed: Int) {
    private var state = seed

    /** Returns a number in [0, 1). */
    fun next(): Double {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (1 or t)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
    }

    /** Returns a number in [min, max). */
    fun range(min: Double, max: Double) = min + (max - min) * next()

    /** Returns an integer in [0, count). */
    fun int(count: Int) = (next() * count).toInt()
}

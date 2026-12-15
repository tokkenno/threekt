package com.aitorgf.threekt.examples.benchmark

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.geometries.PlaneGeometry
import com.aitorgf.threekt.geometries.SphereGeometry
import com.aitorgf.threekt.geometries.TorusGeometry
import com.aitorgf.threekt.lights.DirectionalLight
import com.aitorgf.threekt.lights.PointLight
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.materials.MeshPhysicalMaterial
import com.aitorgf.threekt.materials.MeshStandardMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.textures.Float32DataTexture
import com.aitorgf.threekt.textures.TextureMapping
import com.aitorgf.threekt.textures.Uint8DataTexture
import com.aitorgf.threekt.textures.Wrapping
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Physically based shading: a procedural HDR environment prefiltered for 48 metallic-roughness spheres and
 * six physical tori, sorted transparent boxes, a textured floor, and a second camera that draws the scene
 * into a render target shown on a screen every frame.
 */
class PbrBenchmark : BenchmarkScene("benchmark_pbr", "PBR, environment and render to texture") {
    private val spheres = mutableListOf<Mesh>()
    private val tori = mutableListOf<Mesh>()
    private val boxes = mutableListOf<Mesh>()
    private val screenCamera = PerspectiveCamera(50.0, 1.0, 0.1, 100.0)
    private lateinit var screen: Mesh
    private lateinit var offscreen: BenchmarkGraphics.OffscreenTarget
    private val target = Vector3(0.0, 1.5, 0.0)

    override fun setup(graphics: BenchmarkGraphics) {
        scene.background = Color(0x10141c)
        val environment = track(createEnvironment())
        scene.environment = environment

        val sun = DirectionalLight(0xffffff, 1.5)
        sun.position.set(5.0, 10.0, 7.0)
        scene.add(sun)
        val lamp = PointLight(Color(0xff9944), 30.0, 0.0, 2.0)
        lamp.position.set(0.0, 4.0, 4.0)
        scene.add(lamp)

        val checker = track(createChecker())
        val floorMaterial = MeshStandardMaterial(Color(0xffffff))
        floorMaterial.map = checker
        floorMaterial.roughness = 0.8
        scene.add(Mesh(PlaneGeometry(40.0, 40.0).rotateX(-PI / 2), floorMaterial))

        val sphere = SphereGeometry(0.8, 48, 32)
        for (row in 0 until 6) {
            for (column in 0 until 8) {
                val material = MeshStandardMaterial(Color().setHSL(random.next(), 0.6, 0.55))
                material.metalness = column / 7.0
                material.roughness = row / 5.0
                val mesh = Mesh(sphere, material)
                mesh.position.set((column - 3.5) * 2.0, 1.0 + row * 1.9, -4.0)
                spheres.add(mesh)
                scene.add(mesh)
            }
        }

        val torus = TorusGeometry(0.7, 0.28, 32, 96)
        for (i in 0 until 6) {
            val material = MeshPhysicalMaterial(Color().setHSL(i / 6.0, 0.7, 0.5))
            material.roughness = 0.15
            material.metalness = 0.0
            material.ior = 1.3 + i * 0.1
            material.specularIntensity = 1.0
            val mesh = Mesh(torus, material)
            mesh.position.set((i - 2.5) * 2.5, 1.0, 2.0)
            tori.add(mesh)
            scene.add(mesh)
        }

        val box = BoxGeometry(1.0, 1.0, 1.0)
        for (i in 0 until 12) {
            val material = MeshStandardMaterial(Color().setHSL(random.next(), 0.8, 0.6))
            material.transparent = true
            material.opacity = 0.4
            material.roughness = 0.1
            val mesh = Mesh(box, material)
            mesh.position.set(random.range(-8.0, 8.0), random.range(0.5, 3.0), random.range(4.0, 8.0))
            boxes.add(mesh)
            scene.add(mesh)
        }

        offscreen = graphics.createTarget(512, 512)
        screen = Mesh(PlaneGeometry(6.0, 6.0), MeshBasicMaterial().apply { map = offscreen.texture })
        screen.position.set(-11.0, 3.5, 0.0)
        screen.rotation.y = PI / 3
        scene.add(screen)
        screenCamera.position.set(0.0, 6.0, 12.0)
    }

    override fun update(time: Double) {
        camera.position.set(cos(time * 0.25) * 14.0, 6.0 + sin(time * 0.3) * 2.0, 10.0 + sin(time * 0.25) * 4.0)
        camera.lookAt(target)
        screenCamera.position.set(sin(time * 0.6) * 10.0, 4.0, 10.0)
        screenCamera.lookAt(target)
        for ((i, mesh) in spheres.withIndex()) mesh.rotation.y = time + i * 0.1
        for ((i, mesh) in tori.withIndex()) mesh.rotation.set(time + i, time * 0.5, 0.0)
        for ((i, mesh) in boxes.withIndex()) mesh.rotation.set(time * 0.3, time * 0.6 + i, 0.0)
    }

    override fun render(graphics: BenchmarkGraphics) {
        screen.visible = false
        offscreen.render(scene, screenCamera)
        screen.visible = true
        super.render(graphics)
    }

    override fun dispose() {
        offscreen.dispose()
        super.dispose()
    }

    /** A 2:1 sky panorama in linear HDR: a gradient from horizon to zenith, a dark ground and a bright sun. */
    private fun createEnvironment(): Float32DataTexture {
        val width = 256
        val height = 128
        val data = FloatArray(width * height * 4)
        val sun = Vector3(cos(0.6) * cos(PI / 2), sin(0.6), cos(0.6) * sin(PI / 2))
        val direction = Vector3()
        for (y in 0 until height) {
            val elevation = ((y + 0.5) / height - 0.5) * PI
            for (x in 0 until width) {
                val azimuth = (x + 0.5) / width * PI * 2
                direction.set(cos(elevation) * cos(azimuth), sin(elevation), cos(elevation) * sin(azimuth))
                var r: Double
                var g: Double
                var b: Double
                if (elevation > 0) {
                    val k = elevation / (PI / 2)
                    r = 0.9 + (0.2 - 0.9) * k
                    g = 0.85 + (0.4 - 0.85) * k
                    b = 0.8 + (0.9 - 0.8) * k
                } else {
                    r = 0.25; g = 0.2; b = 0.15
                }
                if (direction.dot(sun) > cos(0.08)) {
                    r += 40.0; g += 38.0; b += 32.0
                }
                val index = (y * width + x) * 4
                data[index] = r.toFloat()
                data[index + 1] = g.toFloat()
                data[index + 2] = b.toFloat()
                data[index + 3] = 1f
            }
        }
        return Float32DataTexture(data, width, height).apply {
            mapping = TextureMapping.EquirectangularReflection
            colorSpace = ColorSpace.LinearSRGB
        }
    }

    /** A 256 × 256 checkerboard of 32-pixel squares, repeated eight times on the floor. */
    private fun createChecker(): Uint8DataTexture {
        val size = 256
        val data = ByteArray(size * size * 4)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val value = if ((x / 32 + y / 32) % 2 == 0) 0xdd else 0x44
                val index = (y * size + x) * 4
                data[index] = value.toByte()
                data[index + 1] = value.toByte()
                data[index + 2] = value.toByte()
                data[index + 3] = 0xff.toByte()
            }
        }
        return Uint8DataTexture(data, size, size).apply {
            wrapS = Wrapping.Repeat
            wrapT = Wrapping.Repeat
            repeat.set(8.0, 8.0)
            anisotropy = 4
            colorSpace = ColorSpace.SRGB
        }
    }
}

package com.aitorgf.threekt.examples.benchmark

import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.geometries.CylinderGeometry
import com.aitorgf.threekt.geometries.PlaneGeometry
import com.aitorgf.threekt.geometries.SphereGeometry
import com.aitorgf.threekt.geometries.TorusKnotGeometry
import com.aitorgf.threekt.lights.AmbientLight
import com.aitorgf.threekt.lights.DirectionalLight
import com.aitorgf.threekt.lights.PointLight
import com.aitorgf.threekt.lights.SpotLight
import com.aitorgf.threekt.materials.MeshStandardMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Mesh
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shadow mapping: 48 lit physical objects that cast and receive shadows from a directional light, two spot
 * lights and two point lights, which render the scene into the shadow atlas nine more times each frame.
 */
class ShadowsBenchmark : BenchmarkScene("benchmark_shadows", "Shadows and lights") {
    private val objects = mutableListOf<Mesh>()
    private val baseHeights = mutableListOf<Double>()
    private val spots = mutableListOf<SpotLight>()
    private val points = mutableListOf<PointLight>()
    private val target = Vector3(0.0, 1.0, 0.0)

    override fun setup(graphics: BenchmarkGraphics) {
        graphics.setShadows(true)
        scene.background = Color(0x202028)
        scene.add(AmbientLight(Color(0x404050), 0.5))

        val floorMaterial = MeshStandardMaterial(Color(0x808080))
        floorMaterial.roughness = 0.9
        val floor = Mesh(PlaneGeometry(80.0, 80.0).rotateX(-PI / 2), floorMaterial)
        floor.receiveShadow = true
        scene.add(floor)

        val sun = DirectionalLight(0xfff4e0, 1.5)
        sun.position.set(20.0, 30.0, 10.0)
        sun.castShadow = true
        sun.shadow.mapSize.set(2048.0, 2048.0)
        (sun.shadow.camera as OrthographicCamera).apply {
            left = -30.0; right = 30.0; top = 30.0; bottom = -30.0; near = 1.0; far = 100.0
            updateProjectionMatrix()
        }
        scene.add(sun)

        for (i in 0 until 2) {
            val spot = SpotLight(Color().setHSL(i * 0.5, 0.8, 0.6), 300.0, 0.0, PI / 6, 0.3)
            spot.castShadow = true
            spot.shadow.mapSize.set(1024.0, 1024.0)
            scene.add(spot)
            scene.add(spot.target)
            spots.add(spot)
        }
        for (i in 0 until 2) {
            val point = PointLight(Color().setHSL(0.25 + i * 0.5, 0.8, 0.6), 80.0, 0.0, 2.0)
            point.castShadow = true
            point.shadow.mapSize.set(512.0, 512.0)
            scene.add(point)
            points.add(point)
        }

        val geometries = listOf(
            TorusKnotGeometry(1.0, 0.35, 128, 16), SphereGeometry(1.0, 32, 16),
            BoxGeometry(1.5, 1.5, 1.5), CylinderGeometry(0.7, 0.7, 2.0, 24),
        )
        for (i in 0 until 48) {
            val material = MeshStandardMaterial(Color().setHSL(random.next(), 0.5, 0.5))
            material.roughness = random.range(0.2, 0.9)
            material.metalness = random.range(0.0, 0.6)
            val mesh = Mesh(geometries[i % geometries.size], material)
            val ring = 6.0 + (i % 3) * 6.0
            val angle = i / 48.0 * PI * 2
            val height = random.range(1.5, 4.0)
            mesh.position.set(cos(angle) * ring, height, sin(angle) * ring)
            mesh.castShadow = true
            mesh.receiveShadow = true
            objects.add(mesh)
            baseHeights.add(height)
            scene.add(mesh)
        }
    }

    override fun update(time: Double) {
        camera.position.set(cos(time * 0.15) * 30.0, 18.0, sin(time * 0.15) * 30.0)
        camera.lookAt(target)
        for ((i, spot) in spots.withIndex()) {
            val angle = time * 0.4 + i * PI
            spot.position.set(cos(angle) * 15.0, 20.0, sin(angle) * 15.0)
            spot.target.position.set(cos(angle + 1.0) * 5.0, 0.0, sin(angle + 1.0) * 5.0)
        }
        for ((i, point) in points.withIndex()) {
            val angle = -time * 0.7 + i * PI
            point.position.set(cos(angle) * 9.0, 4.0 + sin(time + i) * 1.5, sin(angle) * 9.0)
        }
        for ((i, mesh) in objects.withIndex()) {
            mesh.rotation.set(time * 0.7 + i, time * 0.4, 0.0)
            mesh.position.y = baseHeights[i] + sin(time * 1.5 + i) * 0.5
        }
    }
}

package com.aitorgf.threekt.examples.benchmark

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.core.Usage
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.geometries.ConeGeometry
import com.aitorgf.threekt.geometries.CylinderGeometry
import com.aitorgf.threekt.geometries.IcosahedronGeometry
import com.aitorgf.threekt.geometries.PlaneGeometry
import com.aitorgf.threekt.geometries.SphereGeometry
import com.aitorgf.threekt.geometries.TorusGeometry
import com.aitorgf.threekt.lights.DirectionalLight
import com.aitorgf.threekt.lights.HemisphereLight
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.materials.MeshLambertMaterial
import com.aitorgf.threekt.materials.MeshPhongMaterial
import com.aitorgf.threekt.materials.MeshStandardMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.InstancedMesh
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.scenes.Fog
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draw call and instancing throughput: 12 000 instanced buildings, 3 000 instanced cars whose matrices are
 * uploaded every frame, and 600 individual props with six geometries and four lit materials, under fog.
 */
class CityBenchmark : BenchmarkScene("benchmark_city", "Instanced city") {
    private val columns = 120
    private val rows = 100
    private val carCount = 3000
    private val propCount = 600
    private lateinit var cars: InstancedMesh
    private val carLanes = DoubleArray(carCount)
    private val carOffsets = DoubleArray(carCount)
    private val carSpeeds = DoubleArray(carCount)
    private val props = mutableListOf<Mesh>()
    private val dummy = Object3D()
    private val target = Vector3(0.0, 0.0, 0.0)

    override fun setup(graphics: BenchmarkGraphics) {
        val sky = Color(0x9fb8d0)
        scene.background = sky
        scene.fog = Fog(sky, 80.0, 260.0)
        scene.add(HemisphereLight(Color(0xdfefff), Color(0x404040), 1.5))
        val sun = DirectionalLight(0xffffff, 2.0)
        sun.position.set(50.0, 100.0, 30.0)
        scene.add(sun)

        val ground = Mesh(PlaneGeometry(400.0, 400.0).rotateX(-PI / 2), MeshLambertMaterial(Color(0x556655)))
        scene.add(ground)

        val buildingGeometry = BoxGeometry(1.0, 1.0, 1.0).translate(0.0, 0.5, 0.0)
        val buildings = InstancedMesh(buildingGeometry, MeshPhongMaterial(Color(0xffffff)), columns * rows)
        val color = Color()
        for (i in 0 until columns * rows) {
            val x = (i % columns - columns / 2) * 3.0
            val z = (i / columns - rows / 2) * 3.0
            val height = random.range(2.0, 20.0)
            dummy.position.set(x, 0.0, z)
            dummy.scale.set(2.0, height, 2.0)
            dummy.updateMatrix()
            buildings.setMatrixAt(i, dummy.matrix)
            buildings.setColorAt(i, color.setHSL(0.55 + random.next() * 0.1, 0.2, 0.4 + random.next() * 0.3))
        }
        scene.add(buildings)

        val carMaterial = MeshStandardMaterial(Color(0xffffff))
        carMaterial.roughness = 0.4
        carMaterial.metalness = 0.3
        cars = InstancedMesh(BoxGeometry(0.8, 0.5, 1.6), carMaterial, carCount)
        cars.instanceMatrix.setUsage(Usage.DynamicDraw)
        for (i in 0 until carCount) {
            carLanes[i] = (random.int(columns) - columns / 2) * 3.0 + 1.5
            carOffsets[i] = random.next() * 360.0
            carSpeeds[i] = random.range(4.0, 14.0)
            cars.setColorAt(i, color.setHSL(random.next(), 0.7, 0.5))
        }
        scene.add(cars)

        val geometries = listOf(
            SphereGeometry(1.0, 12, 8), ConeGeometry(1.0, 2.0, 10), CylinderGeometry(0.6, 0.6, 2.0, 12),
            TorusGeometry(0.8, 0.3, 8, 16), IcosahedronGeometry(1.0, 1), BoxGeometry(1.2, 1.2, 1.2),
        )
        for (i in 0 until propCount) {
            val hue = random.next()
            val material: Material = when (i % 4) {
                0 -> MeshLambertMaterial(Color().setHSL(hue, 0.6, 0.5))
                1 -> MeshPhongMaterial(Color().setHSL(hue, 0.6, 0.5)).apply { shininess = 60.0 }
                2 -> MeshStandardMaterial(Color().setHSL(hue, 0.6, 0.5)).apply { roughness = 0.5; metalness = 0.5 }
                else -> MeshBasicMaterial(Color().setHSL(hue, 0.6, 0.5))
            }
            val prop = Mesh(geometries[i % geometries.size], material)
            prop.position.set(random.range(-170.0, 170.0), random.range(22.0, 40.0), random.range(-140.0, 140.0))
            prop.scale.setScalar(random.range(1.0, 3.0))
            props.add(prop)
            scene.add(prop)
        }
    }

    override fun update(time: Double) {
        camera.position.set(cos(time * 0.2) * 120.0, 45.0 + sin(time * 0.5) * 10.0, sin(time * 0.2) * 120.0)
        camera.lookAt(target)
        for (i in 0 until carCount) {
            val z = (carOffsets[i] + time * carSpeeds[i]) % 300.0 - 150.0
            dummy.position.set(carLanes[i], 0.25, z)
            dummy.scale.set(1.0, 1.0, 1.0)
            dummy.updateMatrix()
            cars.setMatrixAt(i, dummy.matrix)
        }
        cars.instanceMatrix.markUpdated()
        for ((i, prop) in props.withIndex()) {
            prop.rotation.set(time + i, time * 0.5, 0.0)
        }
    }
}

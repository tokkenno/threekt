package com.aitorgf.threekt.examples.benchmark

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Usage
import com.aitorgf.threekt.extras.curves.CatmullRomCurve3
import com.aitorgf.threekt.materials.Blending
import com.aitorgf.threekt.materials.LineBasicMaterial
import com.aitorgf.threekt.materials.PointsMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Line
import com.aitorgf.threekt.objects.LineSegments
import com.aitorgf.threekt.objects.Points
import com.aitorgf.threekt.scenes.FogExp2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dynamic buffers and blending: 200 000 additive points and 20 000 line segments whose positions are computed
 * on the CPU and uploaded every frame, and a 4 000-point spline.
 */
class ParticlesBenchmark : BenchmarkScene("benchmark_particles", "Particles and dynamic lines") {
    private val pointCount = 200_000
    private val segmentCount = 20_000
    private val seeds = FloatArray(pointCount * 3)
    private val segmentSeeds = FloatArray(segmentCount * 2)
    private lateinit var pointPositions: Float32BufferAttribute
    private lateinit var segmentPositions: Float32BufferAttribute
    private lateinit var spiral: Line
    private val target = Vector3(0.0, 0.0, 0.0)

    override fun setup(graphics: BenchmarkGraphics) {
        scene.background = Color(0x000000)
        scene.fog = FogExp2(Color(0x000000), 0.012)

        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val color = Color()
        for (i in 0 until pointCount) {
            val radius = 5.0 + random.next() * 45.0
            val angle = random.next() * PI * 2
            val height = random.range(-1.0, 1.0)
            seeds[i * 3] = radius.toFloat()
            seeds[i * 3 + 1] = angle.toFloat()
            seeds[i * 3 + 2] = height.toFloat()
            color.setHSL(0.55 + radius / 50.0 * 0.4, 0.8, 0.5)
            colors[i * 3] = color.r.toFloat()
            colors[i * 3 + 1] = color.g.toFloat()
            colors[i * 3 + 2] = color.b.toFloat()
        }
        val pointGeometry = BufferGeometry()
        pointPositions = Float32BufferAttribute(positions, 3)
        pointPositions.setUsage(Usage.DynamicDraw)
        pointGeometry.setAttribute("position", pointPositions)
        pointGeometry.setAttribute("color", Float32BufferAttribute(colors, 3))
        val pointMaterial = PointsMaterial(Color(0xffffff))
        pointMaterial.size = 0.25
        pointMaterial.vertexColors = true
        pointMaterial.blending = Blending.Additive
        pointMaterial.transparent = true
        pointMaterial.depthWrite = false
        val points = Points(pointGeometry, pointMaterial)
        points.frustumCulled = false
        scene.add(points)

        val segmentColors = FloatArray(segmentCount * 6)
        for (i in 0 until segmentCount) {
            segmentSeeds[i * 2] = random.next().toFloat()
            segmentSeeds[i * 2 + 1] = random.next().toFloat()
            color.setHSL(segmentSeeds[i * 2].toDouble(), 0.9, 0.6)
            for (k in 0 until 2) {
                segmentColors[i * 6 + k * 3] = color.r.toFloat()
                segmentColors[i * 6 + k * 3 + 1] = color.g.toFloat()
                segmentColors[i * 6 + k * 3 + 2] = color.b.toFloat()
            }
        }
        val segmentGeometry = BufferGeometry()
        segmentPositions = Float32BufferAttribute(FloatArray(segmentCount * 6), 3)
        segmentPositions.setUsage(Usage.DynamicDraw)
        segmentGeometry.setAttribute("position", segmentPositions)
        segmentGeometry.setAttribute("color", Float32BufferAttribute(segmentColors, 3))
        val segments = LineSegments(segmentGeometry, LineBasicMaterial().apply { vertexColors = true })
        segments.frustumCulled = false
        scene.add(segments)

        val controlPoints = Array(24) { i ->
            val angle = i / 24.0 * PI * 8
            Vector3(cos(angle) * (10.0 + i), (i - 12) * 1.5, sin(angle) * (10.0 + i))
        }
        val curve = CatmullRomCurve3(controlPoints)
        spiral = Line(BufferGeometry().setFromPoints(curve.getPoints(4000)), LineBasicMaterial(Color(0xffcc66)))
        scene.add(spiral)
    }

    override fun update(time: Double) {
        camera.position.set(cos(time * 0.1) * 70.0, 25.0 + sin(time * 0.2) * 10.0, sin(time * 0.1) * 70.0)
        camera.lookAt(target)

        val positions = pointPositions.array
        for (i in 0 until pointCount) {
            val radius = seeds[i * 3]
            val angle = seeds[i * 3 + 1] + time * (8.0 / radius)
            val height = seeds[i * 3 + 2]
            positions[i * 3] = (cos(angle) * radius).toFloat()
            positions[i * 3 + 1] = (height * 4.0 + sin(angle * 3.0 + time) * 2.0).toFloat()
            positions[i * 3 + 2] = (sin(angle) * radius).toFloat()
        }
        pointPositions.markUpdated()

        val lines = segmentPositions.array
        for (i in 0 until segmentCount) {
            val a = segmentSeeds[i * 2] * PI * 2 + time * 0.3
            val b = segmentSeeds[i * 2 + 1] * PI + sin(time + i * 0.01)
            val radius = 30.0 + sin(time * 2.0 + i) * 3.0
            val x = cos(a) * sin(b) * radius
            val y = cos(b) * radius
            val z = sin(a) * sin(b) * radius
            lines[i * 6] = (x * 0.95).toFloat()
            lines[i * 6 + 1] = (y * 0.95).toFloat()
            lines[i * 6 + 2] = (z * 0.95).toFloat()
            lines[i * 6 + 3] = x.toFloat()
            lines[i * 6 + 4] = y.toFloat()
            lines[i * 6 + 5] = z.toFloat()
        }
        segmentPositions.markUpdated()

        spiral.rotation.y = time * 0.5
    }
}

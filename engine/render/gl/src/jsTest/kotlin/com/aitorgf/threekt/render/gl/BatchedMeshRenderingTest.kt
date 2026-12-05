package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.geometries.PlaneGeometry
import com.aitorgf.threekt.lights.DirectionalLight
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.materials.MeshLambertMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.objects.BatchedMesh
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.render.gl.webgl.GLContext
import com.aitorgf.threekt.render.gl.webgl.WebGL2Context
import com.aitorgf.threekt.scenes.Scene
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BatchedMeshRenderingTest {
    /** A context that reports `WEBGL_multi_draw` missing, so the renderer draws each instance on its own. */
    private class NoMultiDrawContext(context: GLContext) : GLContext by context {
        private val context = context
        override fun hasExtension(name: String): Boolean = name != "WEBGL_multi_draw" && context.hasExtension(name)
    }

    private fun withRenderer(multiDraw: Boolean, block: (renderer: WebGLRenderer, gl: dynamic) -> Unit) {
        val canvas: dynamic = js("document.createElement('canvas')")
        val gl = assertNotNull(canvas.getContext("webgl2"), "A WebGL2 context is required.")
        val context = WebGL2Context(canvas)
        val renderer = WebGLRenderer(if (multiDraw) context else NoMultiDrawContext(context))
        try {
            renderer.setSize(32, 32)
            block(renderer, gl)
            assertEquals(gl.NO_ERROR, gl.getError())
        } finally {
            renderer.dispose()
        }
    }

    private fun read(gl: dynamic, x: Int, y: Int): List<Int> {
        val pixels: dynamic = js("new Uint8Array(4)")
        gl.readPixels(x, y, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixels)
        return List(4) { pixels[it].unsafeCast<Int>() }
    }

    private fun assertNear(expected: List<Int>, actual: List<Int>, tolerance: Int = 3) {
        assertTrue(expected.indices.all { abs(expected[it] - actual[it]) <= tolerance }, "Expected $expected, got $actual")
    }

    private val black = listOf(0, 0, 0, 255)
    private val camera = OrthographicCamera().apply { position.z = 1.0 }

    /** Draws a small and a large plane, left and right, tinted red and blue, then hides the right one. */
    private fun placesTintsAndHidesInstances(multiDraw: Boolean, indexed: Boolean) = withRenderer(multiDraw) { renderer, gl ->
        val mesh = BatchedMesh(4, 16, 24, MeshBasicMaterial())
        fun plane(size: Double) = PlaneGeometry(size, size).let { if (indexed) it else it.toNonIndexed() }
        val small = mesh.addGeometry(plane(0.25))
        val large = mesh.addGeometry(plane(0.75))
        val left = mesh.addInstance(small)
        val right = mesh.addInstance(large)
        mesh.setMatrixAt(left, Matrix4().makeTranslation(-0.5, 0.0, 0.0))
        mesh.setMatrixAt(right, Matrix4().makeTranslation(0.5, 0.0, 0.0))
        val scene = Scene().apply { add(mesh) }
        renderer.render(scene, camera)
        assertNear(listOf(255, 255, 255, 255), read(gl, 8, 16))
        assertNear(black, read(gl, 8, 20), "The small plane does not reach this far.")
        assertNear(listOf(255, 255, 255, 255), read(gl, 24, 20))
        assertNear(black, read(gl, 16, 16))

        mesh.setColorAt(left, Color(1.0, 0.0, 0.0))
        mesh.setColorAt(right, Color(0.0, 0.0, 1.0))
        renderer.render(scene, camera)
        assertNear(listOf(255, 0, 0, 255), read(gl, 8, 16))
        assertNear(listOf(0, 0, 255, 255), read(gl, 24, 16))

        mesh.setVisibleAt(right, false)
        renderer.render(scene, camera)
        assertNear(listOf(255, 0, 0, 255), read(gl, 8, 16))
        assertNear(black, read(gl, 24, 16))
    }

    private fun assertNear(expected: List<Int>, actual: List<Int>, message: String) {
        assertTrue(expected.indices.all { abs(expected[it] - actual[it]) <= 3 }, "$message Expected $expected, got $actual")
    }

    @Test
    fun multiDrawPlacesTintsAndHidesInstances() = placesTintsAndHidesInstances(multiDraw = true, indexed = true)

    @Test
    fun multiDrawArraysDrawsNonIndexedGeometries() = placesTintsAndHidesInstances(multiDraw = true, indexed = false)

    @Test
    fun drawsEachInstanceWithoutMultiDraw() = placesTintsAndHidesInstances(multiDraw = false, indexed = true)

    @Test
    fun drawsNonIndexedInstancesWithoutMultiDraw() = placesTintsAndHidesInstances(multiDraw = false, indexed = false)

    @Test
    fun litMaterialsTransformTheNormals() = withRenderer(multiDraw = true) { renderer, gl ->
        val mesh = BatchedMesh(2, 8, 12, MeshLambertMaterial())
        val plane = mesh.addGeometry(PlaneGeometry(0.5, 0.5))
        val id = mesh.addInstance(plane)
        mesh.setMatrixAt(id, Matrix4().makeScale(2.0, 2.0, 1.0))
        mesh.setColorAt(id, Color(0.0, 1.0, 0.0))
        val scene = Scene().apply {
            add(mesh)
            // A frontal light of intensity π lights a white Lambert surface fully only where the normal faces it.
            add(DirectionalLight(Color(1.0, 1.0, 1.0), kotlin.math.PI).apply { position.set(0.0, 0.0, 1.0) })
        }
        renderer.render(scene, camera)
        assertNear(listOf(0, 255, 0, 255), read(gl, 22, 16))
        assertNear(black, read(gl, 26, 16))
    }

    @Test
    fun instancesCastShadowsWhereTheirMatricesPlaceThem() = withRenderer(multiDraw = true) { renderer, gl ->
        renderer.shadowMap.enabled = true
        val receiver = Mesh(PlaneGeometry(2.0, 2.0), MeshLambertMaterial()).apply { receiveShadow = true }
        val mesh = BatchedMesh(2, 24, 36, MeshBasicMaterial()).apply { castShadow = true }
        val box = mesh.addGeometry(BoxGeometry(0.2, 0.2, 0.2))
        mesh.setMatrixAt(mesh.addInstance(box), Matrix4().makeTranslation(0.0, 0.0, 0.5))
        // A light from above and in front moves the shadow of the box down by its height above the plane.
        val light = DirectionalLight(Color(1.0, 1.0, 1.0), kotlin.math.PI).apply {
            position.set(0.0, 1.0, 1.0)
            castShadow = true
        }
        val scene = Scene().apply {
            add(receiver)
            add(mesh)
            add(light)
        }
        renderer.render(scene, camera)
        assertNear(listOf(0, 0, 0, 255), read(gl, 16, 8), tolerance = 8)
        assertTrue(read(gl, 16, 24)[0] > 200, "The plane is lit away from the shadow.")
        assertTrue(read(gl, 8, 8)[0] > 200, "The plane is lit beside the shadow.")
    }
}

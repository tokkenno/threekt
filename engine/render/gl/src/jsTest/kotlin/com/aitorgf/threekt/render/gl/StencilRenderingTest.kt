package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.materials.StencilFunc
import com.aitorgf.threekt.materials.StencilOp
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.render.gl.webgl.WebGL2Context
import com.aitorgf.threekt.scenes.Scene
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Pixel tests for the material stencil and polygon-offset state. */
class StencilRenderingTest {
    private fun withRenderer(block: (renderer: WebGLRenderer, gl: dynamic) -> Unit) {
        val canvas: dynamic = js("document.createElement('canvas')")
        canvas.width = 32
        canvas.height = 32
        val context = WebGL2Context(canvas, stencil = true)
        val gl = assertNotNull(context.gl, "A WebGL2 context is required.")
        assertTrue(gl.getParameter(gl.STENCIL_BITS).unsafeCast<Int>() >= 8, "The drawing buffer needs a stencil buffer.")
        val renderer = WebGLRenderer(context)
        try {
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

    /** A triangle that covers the whole view of the default orthographic camera. */
    private fun cover(z: Float = 0f) = BufferGeometry().setAttribute(
        "position", Float32BufferAttribute(floatArrayOf(-1f, -1f, z, 3f, -1f, z, -1f, 3f, z), 3),
    )

    /** A rectangle over the left half of the view. */
    private fun leftHalf(z: Float = 0f) = BufferGeometry().setAttribute(
        "position", Float32BufferAttribute(floatArrayOf(-1f, -1f, z, 0f, -1f, z, 0f, 1f, z, -1f, -1f, z, 0f, 1f, z, -1f, 1f, z), 3),
    )

    private val camera = OrthographicCamera().apply { position.z = 1.0 }

    /** A mask material that writes [ref] where it draws, without touching color or depth. */
    private fun mask(ref: Int, zPass: StencilOp = StencilOp.Replace) = MeshBasicMaterial(0xffffff).apply {
        stencilWrite = true
        stencilRef = ref
        stencilFunc = StencilFunc.Always
        stencilZPass = zPass
        depthWrite = false
        depthTest = false
    }

    @Test
    fun maskThenTestDrawsOnlyOutsideTheMask() = withRenderer { renderer, gl ->
        val scene = Scene()
        // Mesh A writes 1 into the stencil buffer over the left half, in red.
        val a = Mesh(leftHalf(), mask(1).apply { color.setHex(0xff0000) }).apply { renderOrder = 0 }
        // Mesh B covers everything but draws only where the stencil differs from 1.
        val b = Mesh(cover(0.5f), MeshBasicMaterial(0x00ff00).apply {
            stencilWrite = true
            stencilRef = 1
            stencilFunc = StencilFunc.NotEqual
            depthTest = false
        }).apply { renderOrder = 1 }
        scene.add(a, b)
        renderer.render(scene, camera)
        assertNear(listOf(255, 0, 0, 255), read(gl, 8, 16))
        assertNear(listOf(0, 255, 0, 255), read(gl, 24, 16))

        // Without stencil writes, B covers A.
        b.material.let { (it as MeshBasicMaterial).stencilWrite = false }
        renderer.render(scene, camera)
        assertNear(listOf(0, 255, 0, 255), read(gl, 8, 16))
        assertNear(listOf(0, 255, 0, 255), read(gl, 24, 16))
    }

    @Test
    fun wrappingOperationsWrapAroundTheStencilRange() = withRenderer { renderer, gl ->
        renderer.autoClear = false
        renderer.clear()
        val scene = Scene()
        // DecrementWrap turns 0 into 255 on the left half; Equal 255 then passes only there.
        scene.add(Mesh(leftHalf(), mask(0, StencilOp.DecrementWrap).apply { colorWrite = false }))
        renderer.render(scene, camera)
        val test = Scene().apply {
            add(Mesh(cover(), MeshBasicMaterial(0x0000ff).apply {
                stencilWrite = true
                stencilRef = 0xff
                stencilFunc = StencilFunc.Equal
                depthTest = false
            }))
        }
        renderer.render(test, camera)
        assertNear(listOf(0, 0, 255, 255), read(gl, 8, 16))
        assertNear(listOf(0, 0, 0, 255), read(gl, 24, 16))

        // IncrementWrap turns 255 back into 0 on the left half and 0 into 1 on the right half.
        renderer.clear(color = true, depth = true, stencil = false)
        renderer.render(Scene().apply { add(Mesh(cover(), mask(0, StencilOp.IncrementWrap).apply { colorWrite = false })) }, camera)
        (test.children[0] as Mesh).material.let { (it as MeshBasicMaterial).stencilRef = 1 }
        renderer.render(test, camera)
        assertNear(listOf(0, 0, 0, 255), read(gl, 8, 16))
        assertNear(listOf(0, 0, 255, 255), read(gl, 24, 16))
    }

    @Test
    fun clearStencilResetsTheMask() = withRenderer { renderer, gl ->
        renderer.autoClear = false
        renderer.clear()
        renderer.render(Scene().apply { add(Mesh(cover(), mask(1).apply { colorWrite = false })) }, camera)
        val test = Scene().apply {
            add(Mesh(cover(), MeshBasicMaterial(0x00ff00).apply {
                stencilWrite = true
                stencilRef = 0
                stencilFunc = StencilFunc.Equal
                depthTest = false
            }))
        }
        renderer.render(test, camera)
        assertNear(listOf(0, 0, 0, 255), read(gl, 16, 16))

        renderer.clearStencil()
        renderer.render(test, camera)
        assertNear(listOf(0, 255, 0, 255), read(gl, 16, 16))
    }

    @Test
    fun autoClearResetsTheStencilEachFrame() = withRenderer { renderer, gl ->
        val masked = Mesh(cover(0.5f), MeshBasicMaterial(0x00ff00).apply {
            stencilWrite = true
            stencilRef = 0
            stencilFunc = StencilFunc.Equal
            stencilZPass = StencilOp.Increment
            depthTest = false
        })
        val scene = Scene().apply { add(masked) }
        // Each frame first sees a cleared stencil buffer, then increments it.
        renderer.render(scene, camera)
        assertNear(listOf(0, 255, 0, 255), read(gl, 16, 16))
        renderer.render(scene, camera)
        assertNear(listOf(0, 255, 0, 255), read(gl, 16, 16))

        renderer.autoClearStencil = false
        renderer.render(scene, camera)
        assertNear(listOf(0, 0, 0, 255), read(gl, 16, 16))
    }

    @Test
    fun polygonOffsetResolvesZFighting() = withRenderer { renderer, gl ->
        // Two coplanar, tilted quads. With equal depths the later one passes the LEQUAL depth test.
        val redMaterial = MeshBasicMaterial(0xff0000)
        val greenMaterial = MeshBasicMaterial(0x00ff00)
        val red = Mesh(cover(), redMaterial).apply { rotation.x = 0.6 }
        val green = Mesh(cover(), greenMaterial).apply { rotation.x = 0.6; renderOrder = 1 }
        val scene = Scene().apply { add(red, green) }
        renderer.render(scene, camera)
        assertNear(listOf(0, 255, 0, 255), read(gl, 16, 16))

        // Pushing the later quad away from the camera lets the earlier one win.
        greenMaterial.polygonOffset = true
        greenMaterial.polygonOffsetFactor = 1.0
        greenMaterial.polygonOffsetUnits = 4.0
        renderer.render(scene, camera)
        assertNear(listOf(255, 0, 0, 255), read(gl, 16, 16))

        // So does pulling the earlier quad towards the camera.
        greenMaterial.polygonOffset = false
        redMaterial.polygonOffset = true
        redMaterial.polygonOffsetFactor = -1.0
        redMaterial.polygonOffsetUnits = -4.0
        renderer.render(scene, camera)
        assertNear(listOf(255, 0, 0, 255), read(gl, 16, 16))
    }

    @Test
    fun polygonOffsetFollowsAReversedDepthBuffer() = withRenderer { renderer, gl ->
        val reversed = OrthographicCamera().apply { reversedDepth = true; position.z = 1.0; updateProjectionMatrix() }
        val redMaterial = MeshBasicMaterial(0xff0000)
        val greenMaterial = MeshBasicMaterial(0x00ff00).apply {
            polygonOffset = true
            polygonOffsetFactor = 1.0
            polygonOffsetUnits = 4.0
        }
        val scene = Scene().apply {
            add(Mesh(cover(), redMaterial).apply { rotation.x = 0.6 })
            add(Mesh(cover(), greenMaterial).apply { rotation.x = 0.6; renderOrder = 1 })
        }
        // A positive offset still pushes the later quad away from the camera.
        renderer.render(scene, reversed)
        assertNear(listOf(255, 0, 0, 255), read(gl, 16, 16))
    }

    @Test
    fun colorWriteOffWritesStencilAndDepthButNotColor() = withRenderer { renderer, gl ->
        renderer.autoClear = false
        renderer.clear()
        // An invisible occluder over the left half, nearer to the camera, that also marks the stencil.
        val occluder = MeshBasicMaterial(0xff0000).apply {
            colorWrite = false
            stencilWrite = true
            stencilRef = 1
            stencilZPass = StencilOp.Replace
        }
        renderer.render(Scene().apply { add(Mesh(leftHalf(0.5f), occluder)) }, camera)
        assertNear(listOf(0, 0, 0, 255), read(gl, 8, 16))

        // A farther green quad is hidden by the occluder's depth on the left only.
        renderer.render(Scene().apply { add(Mesh(cover(), MeshBasicMaterial(0x00ff00))) }, camera)
        assertNear(listOf(0, 0, 0, 255), read(gl, 8, 16))
        assertNear(listOf(0, 255, 0, 255), read(gl, 24, 16))

        // The stencil was written too: a blue quad without depth test draws only where it equals 1.
        renderer.render(Scene().apply {
            add(Mesh(cover(), MeshBasicMaterial(0x0000ff).apply {
                stencilWrite = true
                stencilRef = 1
                stencilFunc = StencilFunc.Equal
                depthTest = false
            }))
        }, camera)
        assertNear(listOf(0, 0, 255, 255), read(gl, 8, 16))
        assertNear(listOf(0, 255, 0, 255), read(gl, 24, 16))
    }

    @Test
    fun clearsRestoreColorWritesAfterAMaskedDraw() = withRenderer { renderer, gl ->
        val mask = MeshBasicMaterial(0xff0000).apply { colorWrite = false }
        val masked = Scene().apply { add(Mesh(cover(), mask)) }
        renderer.setClearColor(Color(0x00ff00))
        renderer.render(masked, camera)
        assertNear(listOf(0, 255, 0, 255), read(gl, 16, 16))

        // A manual clear after the masked draw must still write the new clear color.
        renderer.setClearColor(Color(0x0000ff))
        renderer.clear()
        assertNear(listOf(0, 0, 255, 255), read(gl, 16, 16))

        // So must the automatic clear of the next frame, and visible materials draw again.
        renderer.setClearColor(Color(0xff00ff))
        renderer.render(Scene(), camera)
        assertNear(listOf(255, 0, 255, 255), read(gl, 16, 16))
        mask.colorWrite = true
        renderer.render(masked, camera)
        assertNear(listOf(255, 0, 0, 255), read(gl, 16, 16))
    }
}

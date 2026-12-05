package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Uniform
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.render.gl.materials.GLSLVersion
import com.aitorgf.threekt.render.gl.materials.ShaderMaterial
import com.aitorgf.threekt.render.gl.webgl.WebGL2Context
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.*
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DataTextureRenderingTest {
    /** Draws a box whose fragments output [expression], computed from the uniform `map` of [sampler], and returns the center pixel. */
    private fun render(texture: Texture, sampler: String, expression: String): IntArray {
        val canvas: dynamic = js("document.createElement('canvas')")
        canvas.width = 8
        canvas.height = 8
        val gl = assertNotNull(canvas.getContext("webgl2"), "A WebGL2 context is required.")
        val renderer = WebGLRenderer(WebGL2Context(gl.canvas))
        try {
            val material = ShaderMaterial(
                """
                    void main() {
                        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
                    }
                """.trimIndent(),
                """
                    precision highp usampler2D;
                    precision highp isampler2D;
                    uniform $sampler map;
                    out vec4 outColor;
                    void main() {
                        outColor = $expression;
                    }
                """.trimIndent(),
            ).apply {
                glslVersion = GLSLVersion.GLSL3
                uniforms.set("map", Uniform(texture))
            }
            val scene = Scene()
            scene.add(Mesh(BoxGeometry(), material))
            renderer.render(scene, PerspectiveCamera().apply { position.z = 3.0 })
            val pixels: dynamic = js("new Uint8Array(4)")
            gl.readPixels(4, 4, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixels)
            assertEquals(gl.NO_ERROR, gl.getError())
            return IntArray(4) { pixels[it].unsafeCast<Int>() }
        } finally {
            renderer.dispose()
        }
    }

    private fun assertNear(expected: Int, actual: Int, message: String) =
        assertTrue(abs(expected - actual) <= 2, "$message: expected $expected but was $actual")

    @Test
    fun uploadsRedBytes() {
        val texture = Uint8DataTexture(byteArrayOf(128.toByte(), 64, 32), 3, 1, TextureFormat.Red)
        val pixel = render(texture, "sampler2D", "vec4(texelFetch(map, ivec2(0, 0), 0).r, texelFetch(map, ivec2(2, 0), 0).rgb)")
        assertNear(128, pixel[0], "red")
        assertNear(32, pixel[1], "red of the third texel")
        assertNear(0, pixel[2], "missing green")
        assertNear(0, pixel[3], "missing blue")
    }

    @Test
    fun uploadsFloatsOutsideTheByteRange() {
        val texture = Float32DataTexture(floatArrayOf(2.0f, -1.0f, 0.5f, 4.0f), 1, 1)
        val pixel = render(texture, "sampler2D", "vec4(texture(map, vec2(0.5)) / 4.0 + vec4(0.0, 0.5, 0.0, 0.0))")
        assertNear(128, pixel[0], "2 / 4")
        assertNear(64, pixel[1], "-1 / 4 + 0.5")
        assertNear(32, pixel[2], "0.5 / 4")
        assertNear(255, pixel[3], "4 / 4")
    }

    @Test
    fun uploadsHalfFloatPairs() {
        // binary16 bits of 0.25 and 0.75.
        val texture = Float16DataTexture(shortArrayOf(0x3400, 0x3A00), 1, 1, TextureFormat.RG)
        val pixel = render(texture, "sampler2D", "texture(map, vec2(0.5))")
        assertNear(64, pixel[0], "0.25")
        assertNear(191, pixel[1], "0.75")
        assertNear(255, pixel[3], "alpha of an RG texture")
    }

    @Test
    fun uploadsUnsignedAndSignedIntegers() {
        val unsigned = Uint32DataTexture(intArrayOf(-1, 100000), 2, 1, TextureFormat.RedInteger)
        val pixel = render(
            unsigned, "usampler2D",
            "vec4(texelFetch(map, ivec2(0, 0), 0).r == 4294967295u ? 1.0 : 0.0, float(texelFetch(map, ivec2(1, 0), 0).r) / 200000.0, 0.0, 1.0)",
        )
        assertNear(255, pixel[0], "the largest unsigned integer")
        assertNear(128, pixel[1], "100000 / 200000")

        val signed = Int32DataTexture(intArrayOf(-3, 5, 7, 9), 1, 1, TextureFormat.RGBAInteger)
        val signedPixel = render(signed, "isampler2D", "vec4(texelFetch(map, ivec2(0), 0)) / 10.0 + vec4(0.5, 0.0, 0.0, 0.0)")
        assertNear(51, signedPixel[0], "-3 / 10 + 0.5")
        assertNear(128, signedPixel[1], "5 / 10")
    }
}

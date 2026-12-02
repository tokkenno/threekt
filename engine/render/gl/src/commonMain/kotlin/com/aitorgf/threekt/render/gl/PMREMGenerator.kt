package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.cameras.CubeCamera
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.render.gl.shaders.PMREMShader
import com.aitorgf.threekt.render.gl.webgl.GL
import com.aitorgf.threekt.render.gl.webgl.WebGLProgram
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.CubeTexture
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport
import kotlin.math.PI
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Generates prefiltered radiance cube maps with the GGX mip schedule of Three.js. Input textures
 * can be panoramas or six-face cube textures. Threekt returns a [PMREMRenderTarget], which the caller disposes.
 */
@JsExport
class PMREMGenerator(private val renderer: WebGLRenderer) {
    private val gl get() = renderer.gl
    private var equirectangularProgram: WebGLProgram? = null
    private var cubemapProgram: WebGLProgram? = null
    private var ggxProgram: WebGLProgram? = null
    private var blurProgram: WebGLProgram? = null
    private var integrationProgram: WebGLProgram? = null

    /** Prefilters a 2:1 panorama, decoded according to its texture color space. */
    fun fromEquirectangular(texture: Texture, size: Int = 256): PMREMRenderTarget =
        generate(size, depth = false) { source ->
            val program = equirectangularProgram ?: createProgram(PMREMShader.equirectangular).also { equirectangularProgram = it }
            gl.useProgram(program.handle)
            renderer.bindEnvironmentSource(texture)
            gl.uniform1i(program.uniforms["envMap"]?.location, 0)
            drawFaces(source, program, 0)
        }

    /** Prefilters the six faces of a cube texture, using each face's color space. */
    fun fromCubemap(texture: CubeTexture, size: Int = 256): PMREMRenderTarget =
        generate(size, depth = false) { source ->
            val program = cubemapProgram ?: createProgram(PMREMShader.cubemap).also { cubemapProgram = it }
            val images = texture.images
            gl.useProgram(program.handle)
            gl.uniform1i(program.uniforms["faceMap"]?.location, 0)
            drawFaces(source, program, 0) { face -> renderer.bindEnvironmentSource(images[face.ordinal]) }
        }

    /**
     * Captures the scene from [position] and prefilters its linear radiance. A positive [sigma]
     * applies a spherical Gaussian blur before GGX filtering. Sigma is in radians, capped at π.
     * Threekt appends it to the capture parameters to preserve existing positional calls.
     */
    fun fromScene(
        scene: Scene, size: Int = 256, position: Vector3 = Vector3(), near: Double = 0.1, far: Double = 100.0,
        sigma: Double = 0.0,
    ): PMREMRenderTarget = generate(size, depth = true, sigma = sigma) { source ->
        val camera = CubeCamera(near, far)
        camera.position.copy(position)
        // Cube-map texel coordinates use the opposite horizontal and vertical axes to CubeCamera.
        for (face in CubeCamera.Face.entries) {
            camera.getCamera(face).rotateZ(PI)
        }
        val autoClear = renderer.autoClear
        renderer.autoClear = true
        try {
            renderer.renderCube(scene, camera, source)
        } finally {
            renderer.autoClear = autoClear
        }
        prepareDraw()
    }

    private fun generate(
        requestedSize: Int, depth: Boolean, sigma: Double = 0.0, capture: (WebGLCubeRenderTarget) -> Unit,
    ): PMREMRenderTarget {
        require(sigma.isFinite() && sigma >= 0.0) { "PMREM blur sigma must be finite and nonnegative." }
        require(requestedSize >= 32) { "PMREM face size must be at least 32 pixels." }
        check(gl.hasExtension("EXT_color_buffer_float") || gl.hasExtension("EXT_color_buffer_half_float")) { "PMREM requires renderable half-float textures." }
        val size = 1 shl (31 - requestedSize.countLeadingZeroBits())
        val sourceLevels = 32 - size.countLeadingZeroBits()
        val maxLod = sourceLevels - 4 // The roughest level has 8 × 8 pixels per face.
        val source = WebGLCubeRenderTarget(gl, size, sourceLevels, halfFloat = true, depth = depth)
        try {
            val result = WebGLCubeRenderTarget(gl, size, maxLod + 1, halfFloat = true, depth = false)
            try {
                renderer.withEnvironmentPass {
                    prepareDraw()
                    capture(source)
                    gl.activeTexture(GL.TEXTURE0)
                    if (sigma > 0.0) blur(source, result, sigma)
                    source.bind()
                    gl.generateMipmap(GL.TEXTURE_CUBE_MAP)
                    convolve(source, result, maxLod)
                }
                return PMREMRenderTarget(result)
            } catch (error: Throwable) {
                result.dispose()
                throw error
            }
        } finally {
            source.dispose()
        }
    }

    private fun blur(source: WebGLCubeRenderTarget, intermediate: WebGLCubeRenderTarget, sigma: Double) {
        val program = blurProgram ?: createProgram(PMREMShader.blur).also { blurProgram = it }
        gl.useProgram(program.handle)
        gl.uniform1i(program.uniforms["envMap"]?.location, 0)
        gl.uniform1f(program.uniforms["sigma"]?.location, sigma.coerceAtMost(PI) / sqrt(2.0))
        source.bind()
        drawFaces(intermediate, program, 0)
        intermediate.bind()
        drawFaces(source, program, 0)
    }

    private fun convolve(source: WebGLCubeRenderTarget, result: WebGLCubeRenderTarget, maxLod: Int) {
        val ggx = ggxProgram ?: createProgram(PMREMShader.ggx).also { ggxProgram = it }
        val integration = integrationProgram ?: createProgram(PMREMShader.integrate).also { integrationProgram = it }
        for (level in 0..maxLod) {
            val roughness = 1.0 - sqrt(1.0 - level.toDouble() / maxLod)
            val integrate = level > 0 && level > maxLod - 3
            val program = if (integrate) integration else ggx
            gl.useProgram(program.handle)
            gl.uniform1i(program.uniforms["envMap"]?.location, 0)
            gl.uniform1f(program.uniforms["roughness"]?.location, roughness)
            if (integrate) {
                gl.uniform1i(program.uniforms["sourceSize"]?.location, 16)
                gl.uniform1f(program.uniforms["sourceLod"]?.location, log2(source.size / 16.0))
            } else {
                val lodBias = if (roughness == 0.0) 0.0 else {
                    log2(source.size.toDouble()) + 0.5 * log2(6.0 / (256.0 * roughness.pow(4))) + 0.5
                }
                gl.uniform1f(program.uniforms["lodBias"]?.location, lodBias)
            }
            drawFaces(result, program, level)
        }
    }

    private fun createProgram(fragment: String) = WebGLProgram(gl, PMREMShader.vertex, fragment)

    private fun prepareDraw() {
        gl.disable(GL.BLEND)
        gl.disable(GL.CULL_FACE)
        gl.disable(GL.DEPTH_TEST)
        gl.disable(GL.SCISSOR_TEST)
    }

    private fun drawFaces(
        target: WebGLCubeRenderTarget, program: WebGLProgram, level: Int, bindFaceSource: ((CubeCamera.Face) -> Unit)? = null,
    ) {
        val size = target.size shr level
        gl.viewport(0, 0, size, size)
        val faceUniform = program.uniforms["face"]?.location
        for (face in CubeCamera.Face.entries) {
            target.bindFace(face, level)
            faceUniform?.let { gl.uniform1i(it, face.ordinal) }
            bindFaceSource?.invoke(face)
            gl.drawArrays(GL.TRIANGLES, 0, 3)
        }
    }

    /** Releases the generator programs. Generated render targets remain valid. */
    fun dispose() {
        equirectangularProgram?.dispose()
        cubemapProgram?.dispose()
        ggxProgram?.dispose()
        integrationProgram?.dispose()
        blurProgram?.dispose()
        equirectangularProgram = null
        cubemapProgram = null
        ggxProgram = null
        integrationProgram = null
        blurProgram = null
    }
}

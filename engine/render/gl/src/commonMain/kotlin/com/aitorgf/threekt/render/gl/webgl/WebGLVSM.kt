package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.render.gl.RenderTargetType
import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.render.gl.shaders.VSMShader
import com.aitorgf.threekt.textures.Texture

/**
 * Filters each tile with the two depth-moment passes from Three.js. The renderer's RGBA16F
 * attachments hold the mean and standard deviation in their first two channels.
 */
internal class WebGLVSM(
    private val gl: GLContext,
    private val textures: WebGLTextures,
    private val targets: WebGLRenderTargets,
) {
    private val intermediate = WebGLRenderTarget(type = RenderTargetType.HalfFloat, depthBuffer = false)
    private var vertical: WebGLProgram? = null
    private var horizontal: WebGLProgram? = null

    fun render(atlas: WebGLRenderTarget, views: List<WebGLShadowMap.View>) {
        intermediate.setSize(atlas.width, atlas.height)
        val verticalProgram = vertical ?: WebGLProgram(gl, VSMShader.vertex, VSMShader.vertical).also { vertical = it }
        val horizontalProgram = horizontal ?: WebGLProgram(gl, VSMShader.vertex, VSMShader.horizontal).also { horizontal = it }
        gl.disable(GL.BLEND)
        gl.disable(GL.CULL_FACE)
        gl.disable(GL.DEPTH_TEST)
        gl.disable(GL.SAMPLE_ALPHA_TO_COVERAGE)
        gl.depthMask(false)
        renderPass(intermediate, checkNotNull(atlas.depthTexture), verticalProgram, views)
        renderPass(atlas, intermediate.texture, horizontalProgram, views)
    }

    private fun renderPass(
        target: WebGLRenderTarget, source: Texture, program: WebGLProgram, views: List<WebGLShadowMap.View>,
    ) {
        gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, targets.get(target).framebuffer)
        gl.useProgram(program.handle)
        textures.bind(source, 0)
        val uniforms = program.uniforms
        gl.uniform1i(uniforms.getValue("shadow_pass").location, 0)
        val viewport = uniforms.getValue("tile").location
        val samples = uniforms.getValue("samples").location
        val radius = uniforms.getValue("radius").location
        for (view in views) {
            gl.viewport(view.x, view.y, view.width, view.height)
            gl.uniform4f(viewport, view.x.toDouble(), view.y.toDouble(), view.width.toDouble(), view.height.toDouble())
            gl.uniform1i(samples, view.shadow.blurSamples)
            gl.uniform1f(radius, view.shadow.radius)
            gl.drawArrays(GL.TRIANGLES, 0, 3)
        }
    }

    fun dispose() {
        vertical?.dispose()
        horizontal?.dispose()
        vertical = null
        horizontal = null
        intermediate.dispose()
    }
}

package com.aitorgf.threekt.render.gl.postprocessing

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Uniform
import com.aitorgf.threekt.core.Uniforms
import com.aitorgf.threekt.materials.Blending
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.render.gl.RenderTargetType
import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.render.gl.materials.ShaderMaterial
import com.aitorgf.threekt.scenes.Scene
import kotlin.js.JsExport

/**
 * Scalable ambient obscurance with a spiral sampling kernel and depth-limited Gaussian blur.
 * Threekt renders a perspective scene internally and writes the result to the active target.
 */
@JsExport
class SAOPass(val scene: Scene, val camera: PerspectiveCamera, width: Int = 256, height: Int = 256) {
    enum class Output { Default, SAO, Normal }

    var enabled = true
    var output = Output.Default
    var saoBias = 0.5
    var saoIntensity = 0.18
    var saoScale = 1.0
    var saoKernelRadius = 100.0
    var saoMinResolution = 0.0
    var saoBlur = true
    var saoBlurRadius = 8
    var saoBlurStdDev = 4.0
    var saoBlurDepthCutoff = 0.01

    private val beauty = WebGLRenderTarget(width, height)
    private val normals = WebGLRenderTarget(width, height, RenderTargetType.HalfFloat, sampleDepth = true)
    private val occlusion = WebGLRenderTarget(width, height, RenderTargetType.HalfFloat, depthBuffer = false)
    private val intermediate = WebGLRenderTarget(width, height, RenderTargetType.HalfFloat, depthBuffer = false)
    private val normalPass = NormalPass(scene, camera)
    private val resolution = Vector2(width.toDouble(), height.toDouble())
    private val step = Vector2()
    private val near = Uniform(camera.near)
    private val far = Uniform(camera.far)
    private val reversedDepth = Uniform(0.0)
    private val bias = Uniform(saoBias)
    private val intensity = Uniform(saoIntensity)
    private val scale = Uniform(saoScale)
    private val kernel = Uniform(saoKernelRadius)
    private val minResolution = Uniform(saoMinResolution)
    private val radius = Uniform(saoBlurRadius)
    private val stdDev = Uniform(saoBlurStdDev)
    private val cutoff = Uniform(saoBlurDepthCutoff)
    private val blurInput = Uniform(occlusion.texture)
    private val outputTexture = Uniform(beauty.texture)
    private val composite = Uniform(0.0)
    private val convertSRGB = Uniform(0.0)

    private fun depthUniforms() = Uniforms()
        .set("tDepth", Uniform(checkNotNull(normals.depthTexture)))
        .set("cameraInverseProjectionMatrix", Uniform(camera.projectionMatrixInverse))
        .set("cameraNear", near).set("cameraFar", far).set("reversedDepth", reversedDepth)

    private val saoMaterial = createMaterial(SAOShader.occlusion, depthUniforms()
        .set("tNormal", Uniform(normals.texture)).set("size", Uniform(resolution))
        .set("scale", scale).set("intensity", intensity).set("bias", bias)
        .set("kernelRadius", kernel).set("minResolution", minResolution))
    private val blurMaterial = createMaterial(SAOShader.blur, depthUniforms()
        .set("tDiffuse", blurInput).set("filterStep", Uniform(step))
        .set("blurRadius", radius).set("stdDev", stdDev).set("depthCutoff", cutoff))
    private val copyMaterial = createMaterial(SSAOShader.copy, Uniforms()
        .set("tDiffuse", outputTexture).set("tOcclusion", Uniform(occlusion.texture))
        .set("composite", composite).set("outputSRGB", convertSRGB))
    private val quad = FullScreenQuad(copyMaterial)

    fun setSize(width: Int, height: Int) {
        for (target in arrayOf(beauty, normals, occlusion, intermediate)) target.setSize(width, height)
        resolution.set(width.toDouble(), height.toDouble())
    }

    fun render(renderer: WebGLRenderer) {
        if (!enabled) {
            renderer.render(scene, camera)
            return
        }
        val destination = renderer.getRenderTarget()
        val destinationLayer = renderer.getActiveLayer()
        val autoClear = renderer.autoClear
        renderer.autoClear = true
        try {
            if (output == Output.Default) {
                renderer.setRenderTarget(beauty)
                renderer.render(scene, camera)
            }
            renderer.setRenderTarget(normals)
            normalPass.render(renderer)

            if (output != Output.Normal) renderOcclusion(renderer)

            outputTexture.value = when (output) {
                Output.Default -> beauty.texture
                Output.SAO -> occlusion.texture
                Output.Normal -> normals.texture
            }
            composite.value = if (output == Output.Default) 1.0 else 0.0
            convertSRGB.value = if (destination == null && output == Output.Default) 1.0 else 0.0
            renderer.setRenderTarget(destination, destinationLayer)
            quad.material = copyMaterial
            quad.render(renderer)
        } finally {
            renderer.autoClear = autoClear
            renderer.setRenderTarget(destination, destinationLayer)
        }
    }

    private fun renderOcclusion(renderer: WebGLRenderer) {
        near.value = camera.near
        far.value = camera.far
        reversedDepth.value = if (camera.reversedDepth) 1.0 else 0.0
        scale.value = saoScale
        intensity.value = saoIntensity
        bias.value = saoBias
        kernel.value = saoKernelRadius
        minResolution.value = saoMinResolution
        renderer.setRenderTarget(occlusion)
        quad.material = saoMaterial
        quad.render(renderer)

        if (saoBlur && saoBlurRadius > 0) {
            radius.value = saoBlurRadius
            stdDev.value = saoBlurStdDev.coerceAtLeast(0.001)
            cutoff.value = saoBlurDepthCutoff
            blurInput.value = occlusion.texture
            step.set(0.0, 1.0 / resolution.y)
            renderer.setRenderTarget(intermediate)
            quad.material = blurMaterial
            quad.render(renderer)
            blurInput.value = intermediate.texture
            step.set(1.0 / resolution.x, 0.0)
            renderer.setRenderTarget(occlusion)
            quad.render(renderer)
        }
    }

    fun dispose() {
        for (target in arrayOf(beauty, normals, occlusion, intermediate)) target.dispose()
        for (material in arrayOf(saoMaterial, blurMaterial, copyMaterial)) material.dispose()
        quad.dispose()
        normalPass.dispose()
    }

    private fun createMaterial(fragment: String, uniforms: Uniforms) = ShaderMaterial(SSAOShader.vertex, fragment, uniforms).apply {
        depthTest = false
        depthWrite = false
        blending = Blending.None
    }
}

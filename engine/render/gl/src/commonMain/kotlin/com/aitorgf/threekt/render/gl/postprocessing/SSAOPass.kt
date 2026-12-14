package com.aitorgf.threekt.render.gl.postprocessing

import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Uniform
import com.aitorgf.threekt.core.Uniforms
import com.aitorgf.threekt.materials.Blending
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.render.gl.RenderTargetType
import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.render.gl.materials.ShaderMaterial
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.Float32DataTexture
import com.aitorgf.threekt.textures.TextureFormat
import com.aitorgf.threekt.textures.Wrapping
import kotlin.js.JsExport
import kotlin.random.Random

/**
 * Computes screen-space ambient occlusion from view-space normals and depth, as Three.js SSAOPass.
 * Threekt renders the beauty buffer internally and writes to the renderer's current target.
 * The noise texture uses uniform random values and the shader reconstructs position by homogeneous
 * division, which works with both supported camera projections.
 */
@JsExport
class SSAOPass(
    val scene: Scene,
    val camera: Camera,
    width: Int = 512,
    height: Int = 512,
    kernelSize: Int = 32,
) {
    enum class Output { Default, SSAO, Blur, Depth, Normal }

    var enabled = true
    var output = Output.Default
    var kernelRadius = 8.0
    var minDistance = 0.005
    var maxDistance = 0.1

    init {
        require(kernelSize > 0)
        require(camera is PerspectiveCamera || camera is OrthographicCamera)
    }

    private val resolution = Vector2(width.toDouble(), height.toDouble())
    private val sceneColor = WebGLRenderTarget(width, height)
    private val normalTarget = WebGLRenderTarget(width, height, RenderTargetType.HalfFloat, sampleDepth = true)
    private val ssaoTarget = WebGLRenderTarget(width, height, RenderTargetType.HalfFloat, depthBuffer = false)
    private val blurTarget = WebGLRenderTarget(width, height, RenderTargetType.HalfFloat, depthBuffer = false)
    private val normalPass = NormalPass(scene, camera)
    private val noiseTexture = Float32DataTexture(FloatArray(16) {
        (Random.nextDouble() * 2 - 1).toFloat()
    }, 4, 4, TextureFormat.Red).apply {
        wrapS = Wrapping.Repeat
        wrapT = Wrapping.Repeat
    }
    private val radius = Uniform(kernelRadius)
    private val min = Uniform(minDistance)
    private val max = Uniform(maxDistance)
    private val near = Uniform(0.0)
    private val far = Uniform(0.0)
    private val reversedDepth = Uniform(0.0)
    private val diffuse = Uniform(sceneColor.texture)
    private val composite = Uniform(0.0)
    private val outputSRGB = Uniform(0.0)

    private fun depthUniforms() = Uniforms()
        .set("tDepth", Uniform(checkNotNull(normalTarget.depthTexture)))
        .set("cameraInverseProjectionMatrix", Uniform(camera.projectionMatrixInverse))
        .set("cameraNear", near)
        .set("cameraFar", far)
        .set("reversedDepth", reversedDepth)

    private val occlusion = material("#define KERNEL_SIZE $kernelSize\n" + SSAOShader.occlusion, depthUniforms()
        .set("tNormal", Uniform(normalTarget.texture))
        .set("tNoise", Uniform(noiseTexture))
        .set("resolution", Uniform(resolution))
        .set("cameraProjectionMatrix", Uniform(camera.projectionMatrix))
        .set("kernel", Uniform(generateSampleKernel(kernelSize)))
        .set("kernelRadius", radius)
        .set("minDistance", min)
        .set("maxDistance", max))
    private val blur = material(SSAOShader.blur, Uniforms()
        .set("tDiffuse", Uniform(ssaoTarget.texture))
        .set("resolution", Uniform(resolution)))
    private val depth = material(SSAOShader.depth, depthUniforms())
    private val copy = material(SSAOShader.copy, Uniforms()
        .set("tDiffuse", diffuse)
        .set("tOcclusion", Uniform(blurTarget.texture))
        .set("composite", composite)
        .set("outputSRGB", outputSRGB))
    private val quad = FullScreenQuad(copy)

    /** Resizes the buffers that provide color, depth, normals and occlusion. */
    fun setSize(width: Int, height: Int) {
        for (target in arrayOf(sceneColor, normalTarget, ssaoTarget, blurTarget)) target.setSize(width, height)
        resolution.set(width.toDouble(), height.toDouble())
    }

    /** Renders the selected output and restores the current render target and scene settings. */
    fun render(renderer: WebGLRenderer) {
        if (!enabled) {
            renderer.render(scene, camera)
            return
        }
        val destination = renderer.getRenderTarget()
        val destinationLayer = renderer.getActiveLayer()
        val previousAutoClear = renderer.autoClear
        renderer.autoClear = true
        try {
            if (output == Output.Default) {
                renderer.setRenderTarget(sceneColor)
                renderer.render(scene, camera)
            }
            renderer.setRenderTarget(normalTarget)
            normalPass.render(renderer)
            near.value = when (camera) {
                is PerspectiveCamera -> camera.near
                is OrthographicCamera -> camera.near
                else -> error("Unsupported camera.")
            }
            far.value = when (camera) {
                is PerspectiveCamera -> camera.far
                is OrthographicCamera -> camera.far
                else -> error("Unsupported camera.")
            }
            reversedDepth.value = if (camera.reversedDepth) 1.0 else 0.0

            if (output == Output.Default || output == Output.SSAO || output == Output.Blur) {
                radius.value = kernelRadius
                min.value = minDistance
                max.value = maxDistance
                renderQuad(renderer, occlusion, ssaoTarget)
                if (output != Output.SSAO) renderQuad(renderer, blur, blurTarget)
            }

            diffuse.value = when (output) {
                Output.Default -> sceneColor.texture
                Output.SSAO -> ssaoTarget.texture
                Output.Blur -> blurTarget.texture
                Output.Normal -> normalTarget.texture
                Output.Depth -> sceneColor.texture
            }
            composite.value = if (output == Output.Default) 1.0 else 0.0
            outputSRGB.value = if (destination == null && output == Output.Default) 1.0 else 0.0
            renderQuad(renderer, if (output == Output.Depth) depth else copy, destination, destinationLayer)
        } finally {
            renderer.autoClear = previousAutoClear
            renderer.setRenderTarget(destination, destinationLayer)
        }
    }

    private fun renderQuad(renderer: WebGLRenderer, material: ShaderMaterial, target: WebGLRenderTarget?, layer: Int = 0) {
        renderer.setRenderTarget(target, layer)
        quad.material = material
        quad.render(renderer)
    }

    /** Disposes the render targets, materials, noise texture and screen triangle owned by this pass. */
    fun dispose() {
        for (target in arrayOf(sceneColor, normalTarget, ssaoTarget, blurTarget)) target.dispose()
        normalPass.dispose()
        for (material in arrayOf(occlusion, blur, depth, copy)) material.dispose()
        noiseTexture.dispose()
        quad.dispose()
    }

    private companion object {
        fun material(fragment: String, uniforms: Uniforms) = ShaderMaterial(SSAOShader.vertex, fragment, uniforms).apply {
            depthTest = false
            depthWrite = false
            blending = Blending.None
        }

        fun generateSampleKernel(size: Int): FloatArray {
            val result = FloatArray(size * 3)
            val sample = Vector3()
            for (index in 0 until size) {
                val t = index.toDouble() / size
                sample.set(Random.nextDouble() * 2 - 1, Random.nextDouble() * 2 - 1, Random.nextDouble())
                    .normalize().multiplyScalar(0.1 + 0.9 * t * t)
                result[index * 3] = sample.x.toFloat()
                result[index * 3 + 1] = sample.y.toFloat()
                result[index * 3 + 2] = sample.z.toFloat()
            }
            return result
        }
    }
}

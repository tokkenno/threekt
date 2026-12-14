package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.render.vulkan.VulkanContext.TextureBinding
import com.aitorgf.threekt.render.vulkan.VulkanVSMShader.Pass
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureDataType

/**
 * Filters each view of a variance shadow atlas with the two depth-moment passes of Three.js, as `WebGLVSM` in the
 * WebGL renderer: a vertical pass reads the atlas depth into an intermediate half-float target, and a horizontal
 * pass writes the mean and standard deviation of the depth to the first two channels of the atlas color.
 */
internal class VulkanVSM(
    private val context: VulkanContext,
    private val textures: VulkanTextures,
    private val targets: VulkanRenderTargets,
) {
    private val intermediate = VulkanRenderTarget(type = TextureDataType.HalfFloat, depthBuffer = false)
    private var vertical: Any? = null
    private var horizontal: Any? = null
    private val data = FloatArray(Pass.SIZE)

    /** Filters the [views] of [atlas]. The caller selects its own target again afterwards. */
    fun render(atlas: VulkanRenderTarget, views: List<VulkanShadowMap.View>) {
        intermediate.setSize(atlas.width, atlas.height)
        val verticalPipeline = vertical ?: pipeline(VulkanVSMShader.vertical).also { vertical = it }
        val horizontalPipeline = horizontal ?: pipeline(VulkanVSMShader.horizontal).also { horizontal = it }
        renderPass(intermediate, checkNotNull(atlas.depthTexture), verticalPipeline, views)
        renderPass(atlas, intermediate.texture, horizontalPipeline, views)
    }

    private fun pipeline(fragment: String): Any = context.createPipeline(
        VulkanContext.PipelineDescriptor(
            VulkanVSMShader.vertex, fragment, VulkanContext.Topology.TriangleList, emptyList(), blend = null,
            colorWrite = true, output = VulkanContext.Output.HalfFloatTarget,
        ),
    )

    private fun renderPass(target: VulkanRenderTarget, source: Texture, pipeline: Any, views: List<VulkanShadowMap.View>) {
        context.setRenderTarget(targets.get(target))
        context.setScissor(0, 0, target.width, target.height)
        val unused = textures.binding(null)
        val bindings: List<TextureBinding> = listOf(textures.binding(source), unusedCube(), unused, unused)
        for (view in views) {
            context.setViewport(view.x, view.y, view.width, view.height)
            data[Pass.TILE] = view.x.toFloat()
            data[Pass.TILE + 1] = view.y.toFloat()
            data[Pass.TILE + 2] = view.width.toFloat()
            data[Pass.TILE + 3] = view.height.toFloat()
            data[Pass.PARAMETERS] = view.shadow.blurSamples.toFloat()
            data[Pass.PARAMETERS + 1] = view.shadow.radius.toFloat()
            val uniforms = context.writeUniforms(data, Pass.SIZE)
            context.draw(
                VulkanContext.DrawCall(
                    pipeline, emptyList(), null, 0, 3, 1, uniforms, uniforms, bindings,
                    VulkanContext.CullMode.None, frontFaceClockwise = false,
                    depthTest = false, depthWrite = false, depthCompare = VulkanContext.DepthCompare.LessOrEqual,
                ),
            )
        }
    }

    private fun unusedCube() = TextureBinding(textures.blackCube, context.getSampler(VulkanPMREMGenerator.CUBE_SAMPLER))

    fun dispose() {
        vertical?.let(context::destroyPipeline)
        horizontal?.let(context::destroyPipeline)
        vertical = null
        horizontal = null
        intermediate.dispose()
    }
}

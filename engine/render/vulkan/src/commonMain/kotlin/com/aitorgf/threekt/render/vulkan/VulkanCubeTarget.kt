package com.aitorgf.threekt.render.vulkan

/**
 * A prefiltered environment from [VulkanPMREMGenerator]: the cube [texture] of a [VulkanContext], with faces of
 * [size] × [size] texels and [levels] mipmap levels of increasing roughness. It stands for the
 * `PMREMRenderTarget` of the WebGL renderer; the caller releases it with [dispose].
 */
internal class VulkanCubeTarget(val texture: Any, val size: Int, val levels: Int) {
    /** The roughest level, which standard materials sample for diffuse light. */
    val maxLod: Int get() = levels - 1

    /** Releases the cube texture once the frames that use it have finished. */
    fun dispose(context: VulkanContext) = context.destroyTexture(texture)
}

package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.core.DispatchedEvent
import com.aitorgf.threekt.textures.TextureDataType

/**
 * The context images of [VulkanRenderTarget]s, as `WebGLRenderTargets` in the WebGL renderer. Images are
 * created on first use at the target's current size and released by the target's `dispose` event, which
 * `VulkanRenderTarget.setSize` also sends.
 */
internal class VulkanRenderTargets(private val context: VulkanContext) {
    private class Entry(val handle: Any, val onDispose: (DispatchedEvent) -> Unit)

    private val entries = mutableMapOf<VulkanRenderTarget, Entry>()

    /** Returns the context handle of [target], creating its images when needed. */
    fun get(target: VulkanRenderTarget): Any = entries.getOrPut(target) {
        val handle = context.createRenderTarget(target.width, target.height, formatOf(target), target.depthTexture != null)
        val onDispose: (DispatchedEvent) -> Unit = { release(target) }
        target.addEventListener("dispose", onDispose)
        Entry(handle, onDispose)
    }.handle

    /** Returns the context texture of an attachment, to bind it in a draw. */
    fun texture(texture: VulkanRenderTargetTexture): Any {
        val handle = get(texture.target)
        return if (texture.depth) context.renderTargetDepthTexture(handle)!! else context.renderTargetColorTexture(handle)
    }

    private fun release(target: VulkanRenderTarget) {
        val entry = entries.remove(target) ?: return
        target.removeEventListener("dispose", entry.onDispose)
        context.destroyRenderTarget(entry.handle)
    }

    fun dispose() {
        entries.keys.toList().forEach(::release)
    }

    companion object {
        fun formatOf(target: VulkanRenderTarget): VulkanContext.RenderTargetFormat = when (target.type) {
            TextureDataType.HalfFloat -> VulkanContext.RenderTargetFormat.RGBA16F
            TextureDataType.Float -> VulkanContext.RenderTargetFormat.RGBA32F
            else -> VulkanContext.RenderTargetFormat.RGBA8
        }
    }
}

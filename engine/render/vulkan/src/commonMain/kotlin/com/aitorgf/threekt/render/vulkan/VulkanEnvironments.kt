package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.core.DispatchedEvent
import com.aitorgf.threekt.textures.CubeTexture
import com.aitorgf.threekt.textures.Texture

/**
 * Caches prefiltered environments against their source texture's upload version, as `WebGLEnvironments` does
 * in the WebGL renderer. Cube textures are prefiltered from their six faces and other textures as 2:1
 * panoramas; a texture's `dispose` event releases its environment.
 */
internal class VulkanEnvironments(private val context: VulkanContext, textures: VulkanTextures) {
    private class Entry(
        val result: VulkanCubeTarget,
        val version: Int,
        val onDispose: (DispatchedEvent) -> Unit,
    )

    private val generator = VulkanPMREMGenerator(context, textures)
    private val cache = mutableMapOf<Texture, Entry>()

    /** Returns the prefiltered environment of [texture], generating it on first use and after updates. */
    fun get(texture: Texture): VulkanCubeTarget {
        val cached = cache[texture]
        if (cached?.version == texture.version) return cached.result
        val result = when (texture) {
            is CubeTexture -> generator.fromCubemap(texture)
            else -> generator.fromEquirectangular(texture)
        }
        release(texture)
        val onDispose: (DispatchedEvent) -> Unit = { release(texture) }
        texture.addEventListener("dispose", onDispose)
        cache[texture] = Entry(result, texture.version, onDispose)
        return result
    }

    private fun release(texture: Texture) {
        val cached = cache.remove(texture) ?: return
        texture.removeEventListener("dispose", cached.onDispose)
        cached.result.dispose(context)
    }

    fun dispose() {
        cache.keys.toList().forEach(::release)
        generator.dispose()
    }
}

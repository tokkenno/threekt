package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.core.DispatchedEvent
import com.aitorgf.threekt.render.gl.PMREMGenerator
import com.aitorgf.threekt.render.gl.PMREMRenderTarget
import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.render.gl.textures.CubeRenderTargetTexture
import com.aitorgf.threekt.textures.CubeTexture
import com.aitorgf.threekt.textures.Texture

/** Caches prefiltered environments against their source texture's upload version. */
internal class WebGLEnvironments(renderer: WebGLRenderer) {
    private class Entry(
        val result: PMREMRenderTarget,
        val version: Int,
        val onDispose: (DispatchedEvent) -> Unit,
    )

    private val generator = PMREMGenerator(renderer)
    private val cache = mutableMapOf<Texture, Entry>()

    fun get(texture: Texture): CubeRenderTargetTexture {
        if (texture is CubeRenderTargetTexture) return texture
        val cached = cache[texture]
        if (cached?.version == texture.version) return cached.result.texture as CubeRenderTargetTexture
        val result = when (texture) {
            is CubeTexture -> generator.fromCubemap(texture)
            else -> generator.fromEquirectangular(texture)
        }
        release(texture)
        val onDispose: (DispatchedEvent) -> Unit = { release(texture) }
        texture.addEventListener("dispose", onDispose)
        cache[texture] = Entry(result, texture.version, onDispose)
        return result.texture as CubeRenderTargetTexture
    }

    private fun release(texture: Texture) {
        val cached = cache.remove(texture) ?: return
        texture.removeEventListener("dispose", cached.onDispose)
        cached.result.dispose()
    }

    fun dispose() {
        cache.keys.toList().forEach(::release)
        generator.dispose()
    }
}

package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.core.DispatchedEvent
import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.render.gl.RenderTargetTexture
import com.aitorgf.threekt.render.gl.textures.HalfFloatDataTexture
import com.aitorgf.threekt.textures.DataTexture
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureFilter
import com.aitorgf.threekt.textures.Wrapping

/**
 * GPU textures for [Texture]s with an [Texture.image]. Pixels are uploaded on first use and again after
 * [Texture.markUpdated]; filtering, wrapping and anisotropy are applied whenever they change.
 */
internal class WebGLTextures(
    private val gl: GLContext, private val capabilities: WebGLCapabilities, private val targets: WebGLRenderTargets,
) {
    private class Binding(val handle: Any, var version: Int, val onDispose: ((DispatchedEvent) -> Unit)? = null) {
        var minFilter: TextureFilter? = null
        var magFilter: TextureFilter? = null
        var wrapS: Wrapping? = null
        var wrapT: Wrapping? = null
        var anisotropy = 1
    }

    private val bindings = mutableMapOf<Texture, Binding>()

    /** Binds [texture] to texture [unit], uploading pixels and sampling settings when needed. */
    fun bind(texture: Texture, unit: Int) {
        gl.activeTexture(GL.TEXTURE0 + unit)
        if (texture is RenderTargetTexture) {
            val target = targets.get(texture.target)
            val handle = if (texture.depth) requireNotNull(target.depthTexture) else target.color
            gl.bindTexture(GL.TEXTURE_2D, handle)
            applySampling(texture, Binding(handle, texture.version))
            return
        }
        val binding = bindings[texture] ?: create(texture)
        gl.bindTexture(GL.TEXTURE_2D, binding.handle)
        if (binding.version != texture.version) {
            upload(texture)
            binding.version = texture.version
        }
        applySampling(texture, binding)
    }

    private fun create(texture: Texture): Binding {
        val handle = gl.createTexture()
        try {
            gl.bindTexture(GL.TEXTURE_2D, handle)
            upload(texture)
        } catch (error: Throwable) {
            gl.deleteTexture(handle)
            throw error
        }
        val onDispose: (DispatchedEvent) -> Unit = { release(texture) }
        texture.addEventListener("dispose", onDispose)
        return Binding(handle, texture.version, onDispose).also { bindings[texture] = it }
    }

    private fun applySampling(texture: Texture, binding: Binding) {
        if (binding.minFilter != texture.minFilter) {
            gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_MIN_FILTER, WebGLUtils.convert(texture.minFilter))
            binding.minFilter = texture.minFilter
        }
        if (binding.magFilter != texture.magFilter) {
            gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_MAG_FILTER, WebGLUtils.convert(texture.magFilter))
            binding.magFilter = texture.magFilter
        }
        if (binding.wrapS != texture.wrapS) {
            gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_WRAP_S, WebGLUtils.convert(texture.wrapS))
            binding.wrapS = texture.wrapS
        }
        if (binding.wrapT != texture.wrapT) {
            gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_WRAP_T, WebGLUtils.convert(texture.wrapT))
            binding.wrapT = texture.wrapT
        }
        if (!capabilities.anisotropicFiltering) return
        val anisotropy = texture.anisotropy.coerceIn(1, capabilities.getMaxAnisotropy())
        if (binding.anisotropy != anisotropy) {
            gl.texParameterf(GL.TEXTURE_2D, GL.TEXTURE_MAX_ANISOTROPY_EXT, anisotropy.toDouble())
            binding.anisotropy = anisotropy
        }
    }

    private fun upload(texture: Texture) {
        if (texture is HalfFloatDataTexture) {
            gl.texImage2DHalfFloats(texture.width, texture.height, texture.data)
            return
        }
        val internalFormat = if (texture.colorSpace == ColorSpace.SRGB) GL.SRGB8_ALPHA8 else GL.RGBA8
        if (texture is DataTexture) {
            gl.texImage2DBytes(internalFormat, texture.width, texture.height, texture.data)
            if (texture.generateMipmaps) gl.generateMipmap(GL.TEXTURE_2D)
            return
        }
        val mipmaps = texture.mipmaps
        if (mipmaps.isNotEmpty()) {
            for ((level, image) in mipmaps.withIndex()) {
                gl.texImage2D(GL.TEXTURE_2D, level, internalFormat, GL.RGBA, GL.UNSIGNED_BYTE, image, flipY = texture.flipY)
            }
            gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_MAX_LEVEL, mipmaps.lastIndex)
            return
        }

        val image = requireNotNull(texture.image) { "The texture has no image to upload." }
        gl.texImage2D(GL.TEXTURE_2D, 0, internalFormat, GL.RGBA, GL.UNSIGNED_BYTE, image, flipY = texture.flipY)
        gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_MAX_LEVEL, if (texture.generateMipmaps) 1000 else 0)
        if (texture.generateMipmaps) gl.generateMipmap(GL.TEXTURE_2D)
    }

    private fun release(texture: Texture) {
        val binding = bindings.remove(texture) ?: return
        binding.onDispose?.let { texture.removeEventListener("dispose", it) }
        gl.deleteTexture(binding.handle)
    }

    /** Deletes every uploaded texture. */
    fun dispose() = bindings.keys.toList().forEach(::release)
}

package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.core.DispatchedEvent
import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.render.gl.RenderTargetTexture
import com.aitorgf.threekt.render.gl.WebGLArrayRenderTarget
import com.aitorgf.threekt.render.gl.textures.CubeRenderTargetTexture
import com.aitorgf.threekt.textures.*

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
        if (texture is CubeRenderTargetTexture) {
            require(texture.target.gl === gl) { "The cube texture belongs to a different WebGL context." }
            texture.target.bind()
            return
        }
        if (texture is RenderTargetTexture) {
            val target = targets.get(texture.target)
            val handle = if (texture.depth) requireNotNull(target.depthTexture) else target.colors[texture.colorIndex]
            gl.bindTexture(targetOf(texture), handle)
            applySampling(texture, Binding(handle, texture.version))
            return
        }
        val binding = bindings[texture] ?: create(texture)
        gl.bindTexture(targetOf(texture), binding.handle)
        if (binding.version != texture.version) {
            upload(texture)
            binding.version = texture.version
        }
        applySampling(texture, binding)
    }

    private fun create(texture: Texture): Binding {
        val handle = gl.createTexture()
        try {
            gl.bindTexture(targetOf(texture), handle)
            upload(texture)
        } catch (error: Throwable) {
            gl.deleteTexture(handle)
            throw error
        }
        val onDispose: (DispatchedEvent) -> Unit = { release(texture) }
        texture.addEventListener("dispose", onDispose)
        return Binding(handle, texture.version, onDispose).also { bindings[texture] = it }
    }

    private fun targetOf(texture: Texture): Int = when (texture) {
        is RenderTargetTexture -> if (texture.target is WebGLArrayRenderTarget) GL.TEXTURE_2D_ARRAY else GL.TEXTURE_2D
        is Data3DTexture -> GL.TEXTURE_3D
        is CompressedArrayTexture -> GL.TEXTURE_2D_ARRAY
        else -> GL.TEXTURE_2D
    }

    private fun applySampling(texture: Texture, binding: Binding) {
        val target = targetOf(texture)
        val floatNeedsNearest = texture is Float32DataTexture && !capabilities.floatLinearFiltering
        val minFilter = if (floatNeedsNearest) {
            when (texture.minFilter) {
                TextureFilter.Nearest, TextureFilter.Linear -> TextureFilter.Nearest
                else -> TextureFilter.NearestMipmapNearest
            }
        } else texture.minFilter
        val magFilter = if (floatNeedsNearest) TextureFilter.Nearest else texture.magFilter
        if (binding.minFilter != minFilter) {
            gl.texParameteri(target, GL.TEXTURE_MIN_FILTER, WebGLUtils.convert(minFilter))
            binding.minFilter = minFilter
        }
        if (binding.magFilter != magFilter) {
            gl.texParameteri(target, GL.TEXTURE_MAG_FILTER, WebGLUtils.convert(magFilter))
            binding.magFilter = magFilter
        }
        if (binding.wrapS != texture.wrapS) {
            gl.texParameteri(target, GL.TEXTURE_WRAP_S, WebGLUtils.convert(texture.wrapS))
            binding.wrapS = texture.wrapS
        }
        if (binding.wrapT != texture.wrapT) {
            gl.texParameteri(target, GL.TEXTURE_WRAP_T, WebGLUtils.convert(texture.wrapT))
            binding.wrapT = texture.wrapT
        }
        if (!capabilities.anisotropicFiltering) return
        val anisotropy = texture.anisotropy.coerceIn(1, capabilities.getMaxAnisotropy())
        if (binding.anisotropy != anisotropy) {
            gl.texParameterf(target, GL.TEXTURE_MAX_ANISOTROPY_EXT, anisotropy.toDouble())
            binding.anisotropy = anisotropy
        }
    }

    private fun upload(texture: Texture) {
        if (texture is CompressedTexture) {
            require(capabilities.supportsCompressedTexture(texture.format)) {
                "Texture compression ${texture.format} is unsupported on this context."
            }
            val linearFormat = WebGLUtils.convert(texture.format)
            val format = if (texture.colorSpace == ColorSpace.SRGB) when (texture.format) {
                CompressedTextureFormat.Dxt1, CompressedTextureFormat.Dxt3, CompressedTextureFormat.Dxt5 ->
                    if (gl.hasExtension("WEBGL_compressed_texture_s3tc_srgb")) linearFormat + 0x85c else linearFormat
                CompressedTextureFormat.Etc1 -> 0x9275
                CompressedTextureFormat.Etc2Rgba -> 0x9279
                CompressedTextureFormat.Bc7 -> 0x8E8D
                CompressedTextureFormat.Astc4x4, CompressedTextureFormat.Astc8x8 -> linearFormat + 0x20
                else -> linearFormat
            } else linearFormat
            texture.levels.forEachIndexed { index, level ->
                if (texture.format == CompressedTextureFormat.Rgba) {
                    val internal = if (texture.colorSpace == ColorSpace.SRGB) GL.SRGB8_ALPHA8 else GL.RGBA8
                    gl.texImage2DMipBytes(index, internal, level.width, level.height, GL.RGBA, level.data)
                } else {
                    gl.compressedTexImage2D(index, format, level.width, level.height, level.data)
                }
            }
            gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_MAX_LEVEL, texture.levels.lastIndex)
            return
        }
        if (texture is Data3DTexture) {
            val format = WebGLUtils.convert(texture.format)
            val internal = getInternalFormat(format, GL.UNSIGNED_BYTE, texture.colorSpace)
            gl.texImage3DBytes(internal, texture.width, texture.height, texture.depth, format, texture.data)
            gl.texParameteri(GL.TEXTURE_3D, GL.TEXTURE_WRAP_R, GL.CLAMP_TO_EDGE)
            gl.texParameteri(GL.TEXTURE_3D, GL.TEXTURE_MAX_LEVEL, 0)
            return
        }
        if (texture is CompressedArrayTexture) {
            gl.compressedTexImage3D(GL.COMPRESSED_RGBA8_ETC2_EAC, texture.width, texture.height, texture.depth, texture.data)
            gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_MAX_LEVEL, 0)
            return
        }
        if (texture is DataTexture) {
            uploadData(texture)
            if (texture.generateMipmaps) gl.generateMipmap(GL.TEXTURE_2D)
            return
        }
        val internalFormat = if (texture.colorSpace == ColorSpace.SRGB) GL.SRGB8_ALPHA8 else GL.RGBA8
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

    /** Uploads the texels of [texture] to level zero of the bound texture, in its format and type. */
    private fun uploadData(texture: DataTexture) {
        val glFormat = WebGLUtils.convert(texture.format)
        val glType = WebGLUtils.convert(texture.type)
        val internalFormat = getInternalFormat(glFormat, glType, texture.colorSpace)
        val width = texture.width
        val height = texture.height
        when (texture) {
            is Uint8DataTexture -> gl.texImage2DBytes(internalFormat, width, height, glFormat, texture.data)
            is Float16DataTexture -> gl.texImage2DShorts(internalFormat, width, height, glFormat, glType, texture.data)
            is Float32DataTexture -> gl.texImage2DFloats(internalFormat, width, height, glFormat, texture.data)
            is Int32DataTexture -> gl.texImage2DInts(internalFormat, width, height, glFormat, glType, texture.data)
            is Uint32DataTexture -> gl.texImage2DInts(internalFormat, width, height, glFormat, glType, texture.data)
            else -> throw IllegalArgumentException("Cannot upload a ${texture::class.simpleName}.")
        }
    }

    /**
     * Replaces the texels of the bound texture from ([x], [y]), counted from its bottom-left corner, with
     * those of [source], which must have the format and a type compatible with the destination.
     */
    fun uploadSubData(source: DataTexture, x: Int, y: Int) {
        val glFormat = WebGLUtils.convert(source.format)
        val glType = WebGLUtils.convert(source.type)
        val width = source.width
        val height = source.height
        when (source) {
            is Uint8DataTexture -> gl.texSubImage2DBytes(x, y, width, height, glFormat, source.data)
            is Float16DataTexture -> gl.texSubImage2DShorts(x, y, width, height, glFormat, glType, source.data)
            is Float32DataTexture -> gl.texSubImage2DFloats(x, y, width, height, glFormat, source.data)
            is Int32DataTexture -> gl.texSubImage2DInts(x, y, width, height, glFormat, glType, source.data)
            is Uint32DataTexture -> gl.texSubImage2DInts(x, y, width, height, glFormat, glType, source.data)
            else -> throw IllegalArgumentException("Cannot upload a ${source::class.simpleName}.")
        }
    }

    /**
     * Returns the sized internal format for texels of [glFormat] and [glType], as `getInternalFormat` does
     * in Three.js. Combinations without a sized format keep [glFormat], as Three.js does. Threekt
     * deviation: the normalized 16-bit formats of `EXT_texture_norm16` and the packed types are not ported.
     */
    private fun getInternalFormat(glFormat: Int, glType: Int, colorSpace: ColorSpace): Int {
        var internalFormat = glFormat
        if (glFormat == GL.RED) {
            if (glType == GL.FLOAT) internalFormat = GL.R32F
            if (glType == GL.HALF_FLOAT) internalFormat = GL.R16F
            if (glType == GL.UNSIGNED_BYTE) internalFormat = GL.R8
        }
        if (glFormat == GL.RED_INTEGER) {
            if (glType == GL.UNSIGNED_BYTE) internalFormat = GL.R8UI
            if (glType == GL.UNSIGNED_SHORT) internalFormat = GL.R16UI
            if (glType == GL.UNSIGNED_INT) internalFormat = GL.R32UI
            if (glType == GL.BYTE) internalFormat = GL.R8I
            if (glType == GL.SHORT) internalFormat = GL.R16I
            if (glType == GL.INT) internalFormat = GL.R32I
        }
        if (glFormat == GL.RG) {
            if (glType == GL.FLOAT) internalFormat = GL.RG32F
            if (glType == GL.HALF_FLOAT) internalFormat = GL.RG16F
            if (glType == GL.UNSIGNED_BYTE) internalFormat = GL.RG8
        }
        if (glFormat == GL.RG_INTEGER) {
            if (glType == GL.UNSIGNED_BYTE) internalFormat = GL.RG8UI
            if (glType == GL.UNSIGNED_SHORT) internalFormat = GL.RG16UI
            if (glType == GL.UNSIGNED_INT) internalFormat = GL.RG32UI
            if (glType == GL.BYTE) internalFormat = GL.RG8I
            if (glType == GL.SHORT) internalFormat = GL.RG16I
            if (glType == GL.INT) internalFormat = GL.RG32I
        }
        if (glFormat == GL.RGB_INTEGER) {
            if (glType == GL.UNSIGNED_BYTE) internalFormat = GL.RGB8UI
            if (glType == GL.UNSIGNED_SHORT) internalFormat = GL.RGB16UI
            if (glType == GL.UNSIGNED_INT) internalFormat = GL.RGB32UI
            if (glType == GL.BYTE) internalFormat = GL.RGB8I
            if (glType == GL.SHORT) internalFormat = GL.RGB16I
            if (glType == GL.INT) internalFormat = GL.RGB32I
        }
        if (glFormat == GL.RGBA_INTEGER) {
            if (glType == GL.UNSIGNED_BYTE) internalFormat = GL.RGBA8UI
            if (glType == GL.UNSIGNED_SHORT) internalFormat = GL.RGBA16UI
            if (glType == GL.UNSIGNED_INT) internalFormat = GL.RGBA32UI
            if (glType == GL.BYTE) internalFormat = GL.RGBA8I
            if (glType == GL.SHORT) internalFormat = GL.RGBA16I
            if (glType == GL.INT) internalFormat = GL.RGBA32I
        }
        if (glFormat == GL.RGBA) {
            if (glType == GL.FLOAT) internalFormat = GL.RGBA32F
            if (glType == GL.HALF_FLOAT) internalFormat = GL.RGBA16F
            if (glType == GL.UNSIGNED_BYTE) internalFormat = if (colorSpace == ColorSpace.SRGB) GL.SRGB8_ALPHA8 else GL.RGBA8
        }
        return internalFormat
    }

    private fun release(texture: Texture) {
        val binding = bindings.remove(texture) ?: return
        binding.onDispose?.let { texture.removeEventListener("dispose", it) }
        gl.deleteTexture(binding.handle)
    }

    /** Deletes every uploaded texture. */
    fun dispose() = bindings.keys.toList().forEach(::release)
}

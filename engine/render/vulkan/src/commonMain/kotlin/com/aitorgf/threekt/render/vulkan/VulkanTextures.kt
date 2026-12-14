package com.aitorgf.threekt.render.vulkan

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.core.DispatchedEvent
import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.textures.*

/**
 * GPU textures for [Texture]s, as Three.js `WebGLTextures`. Pixels are uploaded on first use and again after
 * [Texture.markUpdated], into a new image because images are immutable here; a texture's `dispose` event
 * releases its image. Platform images are decoded by the context and flipped when [Texture.flipY] is set, and
 * [Uint8DataTexture]s are uploaded as they are, expanding [TextureFormat.Red], [TextureFormat.RG],
 * [TextureFormat.RGB] and [TextureFormat.Alpha] to RGBA as WebGL samples them. [Float16DataTexture]s and
 * [Float32DataTexture]s, such as HDR panoramas, become RGBA half-float images, with 32-bit values rounded to
 * binary16 and missing channels expanded in the same way. Mipmaps are generated when
 * [Texture.generateMipmaps] is set; explicit [Texture.mipmaps] are not supported yet, so their first level is
 * used instead. Textures of [VulkanRenderTarget]s bind the target's images. Other texture types fall back to
 * [white] with an error.
 */
internal class VulkanTextures(private val context: VulkanContext, private val renderTargets: VulkanRenderTargets) {
    private class Entry(val texture: Any, var version: Int, val onDispose: (DispatchedEvent) -> Unit)

    private val entries = mutableMapOf<Texture, Entry>()
    private val reported = mutableSetOf<String>()

    /** An opaque white texel, bound when a material has no map. */
    val white: Any by lazy { context.createTexture(1, 1, byteArrayOf(-1, -1, -1, -1), srgb = false, mipmaps = false) }

    /** A one-texel cube texture of transparent black, bound when a material has no environment. */
    val blackCube: Any by lazy { context.createCubeTarget(1, 1).also { blackCubeCreated = true } }
    private var blackCubeCreated = false

    /** Returns the GPU texture of [texture], uploading its pixels when needed. */
    fun get(texture: Texture): Any {
        // Attachments of render targets live on the GPU already.
        if (texture is VulkanRenderTargetTexture) return renderTargets.texture(texture)
        val entry = entries[texture]
        if (entry != null && entry.version == texture.version) return entry.texture
        val created = create(texture) ?: return white
        if (entry == null) {
            val onDispose: (DispatchedEvent) -> Unit = { remove(texture) }
            texture.addEventListener("dispose", onDispose)
            entries[texture] = Entry(created, texture.version, onDispose)
        } else {
            context.destroyTexture(entry.texture)
            entries[texture] = Entry(created, texture.version, entry.onDispose)
        }
        return created
    }

    /** Returns the binding of [texture] with its sampler, or of [white] when it is null. */
    fun binding(texture: Texture?): VulkanContext.TextureBinding =
        VulkanContext.TextureBinding(if (texture == null) white else get(texture), sampler(texture))

    /** Returns the sampler that applies the filters and wrapping of [texture]. */
    fun sampler(texture: Texture?): Any = context.getSampler(
        if (texture == null) DEFAULT_SAMPLER else VulkanContext.SamplerDescriptor(
            texture.magFilter, texture.minFilter, texture.wrapS, texture.wrapT, texture.anisotropy,
        ),
    )

    private fun create(texture: Texture): Any? {
        val srgb = texture.colorSpace == ColorSpace.SRGB
        if (texture is Uint8DataTexture) {
            val rgba = expand(texture) ?: return unsupported("${texture.format} data textures")
            return context.createTexture(texture.width, texture.height, rgba, srgb, texture.generateMipmaps)
        }
        if (texture is Float16DataTexture) {
            val rgba = expandHalf(texture.data, texture.width * texture.height, texture.format)
                ?: return unsupported("${texture.format} half-float textures")
            return context.createHalfFloatTexture(texture.width, texture.height, rgba, texture.generateMipmaps)
        }
        if (texture is Float32DataTexture) {
            val data = texture.data
            val half = ShortArray(data.size) { halfBits(data[it]) }
            val rgba = expandHalf(half, texture.width * texture.height, texture.format)
                ?: return unsupported("${texture.format} float textures")
            return context.createHalfFloatTexture(texture.width, texture.height, rgba, texture.generateMipmaps)
        }
        if (texture is DataTexture || texture is CompressedTexture || texture is CompressedArrayTexture ||
            texture is Data3DTexture || texture is CubeTexture
        ) {
            return unsupported(texture::class.simpleName ?: "Texture")
        }
        val image = texture.mipmaps.firstOrNull() ?: texture.image ?: return unsupported("textures without an image")
        val decoded = context.decodeImage(image, texture.flipY) ?: return unsupported("${image::class.simpleName} images")
        return context.createTexture(decoded.width, decoded.height, decoded.rgba, srgb, texture.generateMipmaps || texture.mipmaps.isNotEmpty())
    }

    private fun expand(texture: Uint8DataTexture): ByteArray? {
        val data = texture.data
        val texels = texture.width * texture.height
        if (texture.format == TextureFormat.RGBA) return data
        val opaque: Byte = -1
        val result = ByteArray(texels * 4)
        for (i in 0 until texels) {
            val o = i * 4
            when (texture.format) {
                TextureFormat.RGB -> {
                    result[o] = data[i * 3]; result[o + 1] = data[i * 3 + 1]; result[o + 2] = data[i * 3 + 2]; result[o + 3] = opaque
                }
                TextureFormat.RG -> {
                    result[o] = data[i * 2]; result[o + 1] = data[i * 2 + 1]; result[o + 3] = opaque
                }
                TextureFormat.Red -> {
                    result[o] = data[i]; result[o + 3] = opaque
                }
                TextureFormat.Alpha -> result[o + 3] = data[i]
                else -> return null
            }
        }
        return result
    }

    /** Expands half-float [data] of [format] to RGBA, with zero for missing colors and one for missing alpha. */
    private fun expandHalf(data: ShortArray, texels: Int, format: TextureFormat): ShortArray? {
        val channels = when (format) {
            TextureFormat.RGBA -> return data
            TextureFormat.RGB -> 3
            TextureFormat.RG -> 2
            TextureFormat.Red -> 1
            else -> return null
        }
        val result = ShortArray(texels * 4)
        for (i in 0 until texels) {
            for (c in 0 until channels) result[i * 4 + c] = data[i * channels + c]
            result[i * 4 + 3] = HALF_ONE
        }
        return result
    }

    private fun unsupported(what: String): Any? {
        if (reported.add(what)) Logger.e(tag = TAG) { "VulkanRenderer: $what are not supported yet. Using a white texture." }
        return null
    }

    private fun remove(texture: Texture) {
        val entry = entries.remove(texture) ?: return
        texture.removeEventListener("dispose", entry.onDispose)
        context.destroyTexture(entry.texture)
    }

    /** Releases every texture. */
    fun dispose() {
        entries.keys.toList().forEach(::remove)
        if (blackCubeCreated) context.destroyTexture(blackCube)
    }

    private companion object {
        const val TAG = "engine:render:vulkan/render/vulkan/VulkanTextures"
        const val HALF_ONE: Short = 0x3c00

        /**
         * Returns the binary16 bits nearest to [value], rounding ties to even. Values beyond ±65504, the largest
         * half float, are clamped as `DataUtils.toHalfFloat` does.
         */
        fun halfBits(value: Float): Short {
            val bits = value.coerceIn(-65504f, 65504f).toRawBits()
            val sign = (bits ushr 16) and 0x8000
            val exponent = ((bits ushr 23) and 0xff) - 127 + 15
            var mantissa = bits and 0x7fffff
            if ((bits ushr 23) and 0xff == 0xff) return (sign or 0x7e00).toShort()
            if (exponent <= 0) {
                if (exponent < -10) return sign.toShort()
                mantissa = mantissa or 0x800000
                val shift = 14 - exponent
                var half = mantissa shr shift
                val remainder = mantissa and ((1 shl shift) - 1)
                val halfway = 1 shl (shift - 1)
                if (remainder > halfway || (remainder == halfway && half and 1 == 1)) half++
                return (sign or half).toShort()
            }
            var half = (exponent shl 10) or (mantissa shr 13)
            val remainder = mantissa and 0x1fff
            if (remainder > 0x1000 || (remainder == 0x1000 && half and 1 == 1)) half++
            return (sign or half).toShort()
        }
        val DEFAULT_SAMPLER = VulkanContext.SamplerDescriptor(
            TextureFilter.Nearest, TextureFilter.Nearest, Wrapping.ClampToEdge, Wrapping.ClampToEdge, 1,
        )
    }
}

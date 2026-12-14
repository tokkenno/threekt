package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.textures.CompressedTextureFormat
import kotlin.js.JsExport

/** Limits and optional features reported by a renderer's [GLContext]. */
@JsExport
class WebGLCapabilities internal constructor(private val gl: GLContext) {
    /** Whether the context supports anisotropic filtering. */
    internal val anisotropicFiltering: Boolean = gl.hasExtension("EXT_texture_filter_anisotropic")

    /** Whether `WEBGL_multi_draw` is available, which draws a `BatchedMesh` in one call. */
    internal val multiDraw: Boolean = gl.hasExtension("WEBGL_multi_draw")

    /** Whether WebGL shaders can supply a clip distance for each vertex. */
    val clipCullDistance: Boolean = gl.hasExtension("WEBGL_clip_cull_distance")

    /** Whether 32-bit floating-point textures can use linear filtering. */
    internal val floatLinearFiltering = gl.hasExtension("OES_texture_float_linear")

    /** Returns whether the current graphics context can upload this compressed format. */
    fun supportsCompressedTexture(format: CompressedTextureFormat): Boolean = when (format) {
        CompressedTextureFormat.Dxt1, CompressedTextureFormat.Dxt3, CompressedTextureFormat.Dxt5 ->
            gl.hasExtension("WEBGL_compressed_texture_s3tc") || gl.hasExtension("EXT_texture_compression_s3tc")
        CompressedTextureFormat.Bc4, CompressedTextureFormat.Bc5 -> gl.hasExtension("EXT_texture_compression_rgtc")
        CompressedTextureFormat.Bc6hSigned, CompressedTextureFormat.Bc6hUnsigned, CompressedTextureFormat.Bc7 ->
            gl.hasExtension("EXT_texture_compression_bptc")
        CompressedTextureFormat.Etc1, CompressedTextureFormat.Etc2Rgba, CompressedTextureFormat.EacRg ->
            gl.hasExtension("WEBGL_compressed_texture_etc") || gl.supportsCoreEtc2
        CompressedTextureFormat.Astc4x4, CompressedTextureFormat.Astc8x8 ->
            gl.hasExtension("WEBGL_compressed_texture_astc") || gl.hasExtension("KHR_texture_compression_astc_ldr")
        CompressedTextureFormat.Pvrtc2Rgb, CompressedTextureFormat.Pvrtc2Rgba,
        CompressedTextureFormat.Pvrtc4Rgb, CompressedTextureFormat.Pvrtc4Rgba ->
            gl.hasExtension("WEBGL_compressed_texture_pvrtc") || gl.hasExtension("IMG_texture_compression_pvrtc")
        CompressedTextureFormat.Rgba -> true
    }

    private val maxAnisotropy: Int =
        if (anisotropicFiltering) gl.getParameterFloat(GL.MAX_TEXTURE_MAX_ANISOTROPY_EXT).toInt() else 1

    /**
     * Returns the largest supported value for [com.aitorgf.threekt.textures.Texture.anisotropy], or `1`
     * when anisotropic filtering is unavailable.
     */
    fun getMaxAnisotropy(): Int = maxAnisotropy
}

package com.aitorgf.threekt.render.gl.webgl

import kotlin.js.JsExport

/** Limits and optional features reported by a renderer's [GLContext]. */
@JsExport
class WebGLCapabilities internal constructor(gl: GLContext) {
    /** Whether the context supports anisotropic filtering. */
    internal val anisotropicFiltering: Boolean = gl.hasExtension("EXT_texture_filter_anisotropic")

    /** Whether `WEBGL_multi_draw` is available, which draws a `BatchedMesh` in one call. */
    internal val multiDraw: Boolean = gl.hasExtension("WEBGL_multi_draw")

    /** Whether WebGL shaders can supply a clip distance for each vertex. */
    val clipCullDistance: Boolean = gl.hasExtension("WEBGL_clip_cull_distance")

    /** Whether 32-bit floating-point textures can use linear filtering. */
    internal val floatLinearFiltering = gl.hasExtension("OES_texture_float_linear")

    private val maxAnisotropy: Int =
        if (anisotropicFiltering) gl.getParameterFloat(GL.MAX_TEXTURE_MAX_ANISOTROPY_EXT).toInt() else 1

    /**
     * Returns the largest supported value for [com.aitorgf.threekt.textures.Texture.anisotropy], or `1`
     * when anisotropic filtering is unavailable.
     */
    fun getMaxAnisotropy(): Int = maxAnisotropy
}

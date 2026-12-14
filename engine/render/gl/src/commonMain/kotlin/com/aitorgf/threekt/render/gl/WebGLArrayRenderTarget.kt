package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.textures.TextureFormat
import kotlin.js.JsExport

/**
 * A render target backed by an array texture. Select the destination slice with
 * [WebGLRenderer.setRenderTarget]. Threekt fixes the layer count and color format on construction.
 */
@JsExport
class WebGLArrayRenderTarget(
    width: Int,
    height: Int,
    val depth: Int,
    val format: TextureFormat = TextureFormat.RGBA,
    type: RenderTargetType = RenderTargetType.UnsignedByte,
    depthBuffer: Boolean = true,
) : WebGLRenderTarget(width, height, type, depthBuffer) {
    init {
        require(depth > 0 && (format == TextureFormat.RGBA || format == TextureFormat.Red))
    }
}

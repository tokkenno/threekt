package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.core.EventDispatcher
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * A 2D RGBA render target with [count] color attachments and optional [samples].
 * Threekt declares the attachments and sampleable depth when constructing the target.
 */
@JsExport
open class WebGLRenderTarget(
    width: Int = 1,
    height: Int = 1,
    val type: RenderTargetType = RenderTargetType.UnsignedByte,
    val depthBuffer: Boolean = true,
    sampleDepth: Boolean = false,
    val count: Int = 1,
    val samples: Int = 0,
) : EventDispatcher() {
    internal var mipmapped = false

    var width: Int = width
        private set
    var height: Int = height
        private set
    init {
        require(count > 0 && samples >= 0)
    }

    /** Color attachments in fragment output location order. */
    val textures: Array<Texture> = Array(count) { RenderTargetTexture(this, false, it) }

    /** First color attachment, as in Three.js. */
    val texture: Texture get() = textures[0]
    val depthTexture: Texture? = if (sampleDepth) RenderTargetTexture(this, true) else null

    init {
        require(width > 0 && height > 0 && (!sampleDepth || depthBuffer))
    }

    /** Resizes the attachments on next use. Previous contents are discarded. */
    fun setSize(width: Int, height: Int) {
        require(width > 0 && height > 0)
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        dispose()
    }

    /** Releases cached GPU attachments. Subsequent rendering allocates fresh storage. */
    fun dispose() = dispatchEvent("dispose")
}

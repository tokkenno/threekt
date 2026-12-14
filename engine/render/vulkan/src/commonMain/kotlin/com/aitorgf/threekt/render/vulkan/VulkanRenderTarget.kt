package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.core.EventDispatcher
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureDataType

/**
 * A two-dimensional RGBA image that [VulkanRenderer.setRenderTarget] draws into instead of the color image of
 * the context, as `WebGLRenderTarget` in the WebGL renderer, whose constructor it follows. Its [texture] can
 * then be used as a material map or environment. [type] is the color precision: [TextureDataType.UnsignedByte],
 * [TextureDataType.HalfFloat] or [TextureDataType.Float]. Without [depthBuffer], draws into the target skip
 * the depth test. With `sampleDepth`, [depthTexture] exposes the depth values to shaders.
 *
 * Rows are stored from the bottom up, as in OpenGL, so texture coordinates and
 * [VulkanRenderer.readRenderTargetPixels] address the image as they do in the WebGL renderer. Unlike
 * `WebGLRenderTarget`, there is a single color attachment and no multisampling yet.
 */
open class VulkanRenderTarget(
    width: Int = 1,
    height: Int = 1,
    val type: TextureDataType = TextureDataType.UnsignedByte,
    val depthBuffer: Boolean = true,
    sampleDepth: Boolean = false,
) : EventDispatcher() {
    var width: Int = width
        private set
    var height: Int = height
        private set

    init {
        require(width > 0 && height > 0) { "A render target must have a positive size." }
        require(type == TextureDataType.UnsignedByte || type == TextureDataType.HalfFloat || type == TextureDataType.Float) {
            "Render targets hold unsigned bytes, half floats or floats."
        }
        require(!sampleDepth || depthBuffer) { "A depth texture requires a depth buffer." }
    }

    /** The color attachment. */
    val texture: Texture = VulkanRenderTargetTexture(this, false)

    /** The color attachments in fragment output order; there is only [texture] for now. */
    val textures: Array<Texture> = arrayOf(texture)

    /** The depth attachment as a texture whose red channel holds the depth, or null without `sampleDepth`. */
    val depthTexture: Texture? = if (sampleDepth) VulkanRenderTargetTexture(this, true) else null

    /** Resizes the attachments on next use. Previous contents are discarded. */
    fun setSize(width: Int, height: Int) {
        require(width > 0 && height > 0)
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        dispose()
    }

    /** Releases the GPU images. Rendering into the target again allocates fresh ones. */
    fun dispose() = dispatchEvent("dispose")
}

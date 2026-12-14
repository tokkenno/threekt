package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.cameras.CubeCamera
import com.aitorgf.threekt.render.gl.textures.CubeRenderTargetTexture
import com.aitorgf.threekt.render.gl.webgl.GL
import com.aitorgf.threekt.render.gl.webgl.GLContext
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Six cube-map faces with optional mip levels and shared depth storage. Threekt allocates
 * storage in the supplied GL context and configures the number of levels at construction.
 */
@JsExport
class WebGLCubeRenderTarget(
    internal val gl: GLContext,
    val size: Int,
    val levels: Int = 1,
    val halfFloat: Boolean = false,
    depth: Boolean = true,
) {
    internal val handle: Any
    val texture: Texture by lazy { CubeRenderTargetTexture(this) }
    private val framebuffer: Any
    private val depthBuffer: Any?
    private var disposed = false
    private var depthLevel = 0

    init {
        require(size in 1..gl.getParameterInt(GL.MAX_CUBE_MAP_TEXTURE_SIZE)) { "Cube-map size exceeds WebGL limits." }
        require(levels in 1..(32 - size.countLeadingZeroBits()))
        val previousTexture = gl.getParameterHandle(GL.TEXTURE_BINDING_CUBE_MAP)
        val previousRenderbuffer = gl.getParameterHandle(GL.RENDERBUFFER_BINDING)
        handle = gl.createTexture()
        framebuffer = gl.createFramebuffer()
        depthBuffer = if (depth) gl.createRenderbuffer() else null
        try {
            gl.bindTexture(GL.TEXTURE_CUBE_MAP, handle)
            gl.texStorage2D(GL.TEXTURE_CUBE_MAP, levels, if (halfFloat) GL.RGBA16F else GL.RGBA8, size, size)
            gl.texParameteri(GL.TEXTURE_CUBE_MAP, GL.TEXTURE_MAX_LEVEL, levels - 1)
            gl.texParameteri(GL.TEXTURE_CUBE_MAP, GL.TEXTURE_MIN_FILTER, if (levels > 1) GL.LINEAR_MIPMAP_LINEAR else GL.LINEAR)
            gl.texParameteri(GL.TEXTURE_CUBE_MAP, GL.TEXTURE_MAG_FILTER, GL.LINEAR)
            gl.texParameteri(GL.TEXTURE_CUBE_MAP, GL.TEXTURE_WRAP_S, GL.CLAMP_TO_EDGE)
            gl.texParameteri(GL.TEXTURE_CUBE_MAP, GL.TEXTURE_WRAP_T, GL.CLAMP_TO_EDGE)
            gl.texParameteri(GL.TEXTURE_CUBE_MAP, GL.TEXTURE_WRAP_R, GL.CLAMP_TO_EDGE)
            if (depthBuffer != null) {
                gl.bindRenderbuffer(GL.RENDERBUFFER, depthBuffer)
                gl.renderbufferStorage(GL.RENDERBUFFER, GL.DEPTH_COMPONENT24, size, size)
            }
        } catch (error: Throwable) {
            dispose()
            throw error
        } finally {
            gl.bindTexture(GL.TEXTURE_CUBE_MAP, previousTexture)
            gl.bindRenderbuffer(GL.RENDERBUFFER, previousRenderbuffer)
        }
    }

    /** Binds the requested face and depth storage to the drawing framebuffer. */
    internal fun bindFace(face: CubeCamera.Face, level: Int = 0) {
        check(!disposed) { "The WebGL cube render target has been disposed." }
        gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, framebuffer)
        gl.framebufferTexture2D(GL.DRAW_FRAMEBUFFER, GL.COLOR_ATTACHMENT0, GL.TEXTURE_CUBE_MAP_POSITIVE_X + face.ordinal, handle, level)
        if (depthBuffer != null) {
            if (depthLevel != level) {
                val previous = gl.getParameterHandle(GL.RENDERBUFFER_BINDING)
                gl.bindRenderbuffer(GL.RENDERBUFFER, depthBuffer)
                gl.renderbufferStorage(GL.RENDERBUFFER, GL.DEPTH_COMPONENT24, size shr level, size shr level)
                gl.bindRenderbuffer(GL.RENDERBUFFER, previous)
                depthLevel = level
            }
            gl.framebufferRenderbuffer(GL.DRAW_FRAMEBUFFER, GL.DEPTH_ATTACHMENT, GL.RENDERBUFFER, depthBuffer)
        }
        check(gl.checkFramebufferStatus(GL.DRAW_FRAMEBUFFER) == GL.FRAMEBUFFER_COMPLETE) {
            "The WebGL cube render target is incomplete."
        }
    }

    internal fun bind() {
        check(!disposed) { "The WebGL cube render target has been disposed." }
        gl.bindTexture(GL.TEXTURE_CUBE_MAP, handle)
    }

    /** Releases the cube texture, framebuffer, and depth storage. */
    fun dispose() {
        if (disposed) return
        disposed = true
        gl.deleteTexture(handle)
        gl.deleteFramebuffer(framebuffer)
        depthBuffer?.let(gl::deleteRenderbuffer)
    }
}

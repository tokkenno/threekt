package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.core.DispatchedEvent
import com.aitorgf.threekt.render.gl.RenderTargetType
import com.aitorgf.threekt.render.gl.WebGLArrayRenderTarget
import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.textures.TextureFormat

/** Framebuffer and attachment storage shared by rendering, sampling and readback. */
internal class WebGLRenderTargets(private val gl: GLContext) {
    class Binding(
        val framebuffer: Any,
        val colors: Array<Any>,
        val multisampleFramebuffer: Any?,
        val multisampleColors: Array<Any>,
        val multisampleDepth: Any?,
        val depthTexture: Any?,
        val depthBuffer: Any?,
        val onDispose: (DispatchedEvent) -> Unit,
    ) {
        var layer: Int = 0
        val color: Any get() = colors[0]
        val drawFramebuffer: Any get() = multisampleFramebuffer ?: framebuffer
    }

    private val bindings = mutableMapOf<WebGLRenderTarget, Binding>()

    fun get(target: WebGLRenderTarget): Binding = bindings.getOrPut(target) { create(target) }

    fun bind(target: WebGLRenderTarget, layer: Int): Binding {
        val binding = get(target)
        gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, binding.drawFramebuffer)
        if (target is WebGLArrayRenderTarget && binding.layer != layer) {
            gl.framebufferTextureLayer(GL.DRAW_FRAMEBUFFER, GL.COLOR_ATTACHMENT0, binding.color, 0, layer)
            binding.layer = layer
        }
        return binding
    }

    private fun create(target: WebGLRenderTarget): Binding {
        if (target.type == RenderTargetType.Float) {
            check(gl.hasExtension("EXT_color_buffer_float")) { "Float render targets require EXT_color_buffer_float." }
        }
        if (target.type == RenderTargetType.HalfFloat) {
            check(gl.hasExtension("EXT_color_buffer_float") || gl.hasExtension("EXT_color_buffer_half_float")) {
                "Half-float render targets require a renderable half-float format."
            }
        }
        val previousFramebuffer = gl.getParameterHandle(GL.DRAW_FRAMEBUFFER_BINDING)
        val previousTexture = gl.getParameterHandle(GL.TEXTURE_BINDING_2D)
        val previousArrayTexture = if (target is WebGLArrayRenderTarget) {
            require(target.depth <= gl.getParameterInt(GL.MAX_ARRAY_TEXTURE_LAYERS))
            gl.getParameterHandle(GL.TEXTURE_BINDING_2D_ARRAY)
        } else null
        val previousRenderbuffer = gl.getParameterHandle(GL.RENDERBUFFER_BINDING)
        require(target.count <= minOf(gl.getParameterInt(GL.MAX_DRAW_BUFFERS), gl.getParameterInt(GL.MAX_COLOR_ATTACHMENTS))) {
            "Too many color attachments for this context."
        }
        val samples = minOf(target.samples, gl.getParameterInt(GL.MAX_SAMPLES))
        val multisampled = samples > 0
        val binding = Binding(
            gl.createFramebuffer(), Array(target.count) { gl.createTexture() },
            if (multisampled) gl.createFramebuffer() else null,
            if (multisampled) Array(target.count) { gl.createRenderbuffer() } else emptyArray(),
            if (multisampled && target.depthBuffer) gl.createRenderbuffer() else null,
            if (target.depthTexture != null) gl.createTexture() else null,
            if (target.depthBuffer && target.depthTexture == null) gl.createRenderbuffer() else null,
            { release(target) },
        )
        try {
            gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, binding.framebuffer)
            val format = when (target.type) {
                RenderTargetType.UnsignedByte -> GL.RGBA8
                RenderTargetType.Float -> GL.RGBA32F
                RenderTargetType.HalfFloat -> GL.RGBA16F
            }
            val points = colorAttachments(target)
            binding.colors.forEachIndexed { index, color -> attach(target, color, format, points[index]) }
            gl.drawBuffers(points)
            binding.depthTexture?.let { attach(target, it, GL.DEPTH_COMPONENT24, GL.DEPTH_ATTACHMENT) }
            binding.depthBuffer?.let {
                gl.bindRenderbuffer(GL.RENDERBUFFER, it)
                gl.renderbufferStorage(GL.RENDERBUFFER, GL.DEPTH_COMPONENT24, target.width, target.height)
                gl.framebufferRenderbuffer(GL.DRAW_FRAMEBUFFER, GL.DEPTH_ATTACHMENT, GL.RENDERBUFFER, it)
            }
            requireComplete()
            binding.multisampleFramebuffer?.let { multisample ->
                gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, multisample)
                binding.multisampleColors.forEachIndexed { index, color ->
                    attachRenderbuffer(target, color, points[index], format, samples)
                }
                binding.multisampleDepth?.let { attachRenderbuffer(target, it, GL.DEPTH_ATTACHMENT, GL.DEPTH_COMPONENT24, samples) }
                gl.drawBuffers(points)
                requireComplete()
            }
            target.addEventListener("dispose", binding.onDispose)
        } catch (error: Throwable) {
            delete(binding)
            throw error
        } finally {
            gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, previousFramebuffer)
            gl.bindTexture(GL.TEXTURE_2D, previousTexture)
            if (target is WebGLArrayRenderTarget) gl.bindTexture(GL.TEXTURE_2D_ARRAY, previousArrayTexture)
            gl.bindRenderbuffer(GL.RENDERBUFFER, previousRenderbuffer)
        }
        return binding
    }

    private fun colorAttachments(target: WebGLRenderTarget): IntArray =
        IntArray(target.count) { GL.COLOR_ATTACHMENT0 + it }

    private fun requireComplete() {
        check(gl.checkFramebufferStatus(GL.DRAW_FRAMEBUFFER) == GL.FRAMEBUFFER_COMPLETE) {
            "The WebGL render target is incomplete."
        }
    }

    private fun attachRenderbuffer(target: WebGLRenderTarget, handle: Any, point: Int, format: Int, samples: Int) {
        gl.bindRenderbuffer(GL.RENDERBUFFER, handle)
        gl.renderbufferStorageMultisample(GL.RENDERBUFFER, samples, format, target.width, target.height)
        gl.framebufferRenderbuffer(GL.DRAW_FRAMEBUFFER, point, GL.RENDERBUFFER, handle)
    }

    /** Resolves each color attachment and depth after drawing to multisample storage. */
    fun resolve(target: WebGLRenderTarget) {
        val binding = get(target)
        val multisample = binding.multisampleFramebuffer ?: return
        val previousRead = gl.getParameterHandle(GL.READ_FRAMEBUFFER_BINDING)
        val previousDraw = gl.getParameterHandle(GL.DRAW_FRAMEBUFFER_BINDING)
        val scissor = gl.getParameterInt(GL.SCISSOR_TEST) != 0
        try {
            gl.bindFramebuffer(GL.READ_FRAMEBUFFER, multisample)
            gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, binding.framebuffer)
            if (scissor) gl.disable(GL.SCISSOR_TEST)
            val points = colorAttachments(target)
            for ((index, point) in points.withIndex()) {
                gl.readBuffer(point)
                gl.drawBuffers(IntArray(target.count) { if (it == index) point else 0 })
                val depth = if (index == 0 && target.depthBuffer) GL.DEPTH_BUFFER_BIT else 0
                gl.blitFramebuffer(target.width, target.height, GL.COLOR_BUFFER_BIT or depth)
            }
            gl.drawBuffers(points)
        } finally {
            if (scissor) gl.enable(GL.SCISSOR_TEST)
            gl.bindFramebuffer(GL.READ_FRAMEBUFFER, previousRead)
            gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, previousDraw)
        }
    }

    private fun attach(target: WebGLRenderTarget, handle: Any, format: Int, point: Int) {
        if (target is WebGLArrayRenderTarget) {
            val arrayFormat = if (target.format == TextureFormat.Red) when (target.type) {
                RenderTargetType.UnsignedByte -> GL.R8
                RenderTargetType.HalfFloat -> GL.R16F
                RenderTargetType.Float -> GL.R32F
            } else format
            gl.bindTexture(GL.TEXTURE_2D_ARRAY, handle)
            gl.texStorage3D(GL.TEXTURE_2D_ARRAY, 1, arrayFormat, target.width, target.height, target.depth)
            gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_MAX_LEVEL, 0)
            gl.framebufferTextureLayer(GL.DRAW_FRAMEBUFFER, point, handle, 0, 0)
            return
        }
        gl.bindTexture(GL.TEXTURE_2D, handle)
        val levels = if (target.mipmapped && point >= GL.COLOR_ATTACHMENT0) {
            32 - maxOf(target.width, target.height).countLeadingZeroBits()
        } else 1
        gl.texStorage2D(GL.TEXTURE_2D, levels, format, target.width, target.height)
        gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_MAX_LEVEL, levels - 1)
        gl.framebufferTexture2D(GL.DRAW_FRAMEBUFFER, point, GL.TEXTURE_2D, handle, 0)
    }

    private fun release(target: WebGLRenderTarget) {
        val binding = bindings.remove(target) ?: return
        target.removeEventListener("dispose", binding.onDispose)
        delete(binding)
    }

    private fun delete(binding: Binding) {
        gl.deleteFramebuffer(binding.framebuffer)
        binding.colors.forEach(gl::deleteTexture)
        binding.multisampleFramebuffer?.let(gl::deleteFramebuffer)
        binding.multisampleColors.forEach(gl::deleteRenderbuffer)
        binding.multisampleDepth?.let(gl::deleteRenderbuffer)
        binding.depthTexture?.let(gl::deleteTexture)
        binding.depthBuffer?.let(gl::deleteRenderbuffer)
    }

    fun dispose() = bindings.keys.toList().forEach(::release)
}

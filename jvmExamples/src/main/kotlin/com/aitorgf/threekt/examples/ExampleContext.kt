package com.aitorgf.threekt.examples

import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.render.gl.webgl.GLContext
import com.aitorgf.threekt.render.vulkan.VulkanContext
import com.aitorgf.threekt.render.vulkan.VulkanRenderer

/** The graphics context an example runs in, for the [RendererBackend] chosen in the menu or on the command line. */
sealed interface ExampleContext {
    val backend: RendererBackend

    /** Creates the renderer of [backend] for this context. */
    fun createRenderer(): ExampleRenderer

    /** An OpenGL ES 3.0 context, drawn with `WebGLRenderer`. */
    class Gl(val context: GLContext) : ExampleContext {
        override val backend get() = RendererBackend.OpenGLES

        override fun createRenderer(): ExampleRenderer = WebGLRenderer(context).let { ExampleRenderer(it, it::setSize) }
    }

    /** A Vulkan context, drawn with `VulkanRenderer`. */
    class Vulkan(val context: VulkanContext) : ExampleContext {
        override val backend get() = RendererBackend.Vulkan

        override fun createRenderer(): ExampleRenderer = VulkanRenderer(context).let { ExampleRenderer(it, it::setSize) }
    }
}

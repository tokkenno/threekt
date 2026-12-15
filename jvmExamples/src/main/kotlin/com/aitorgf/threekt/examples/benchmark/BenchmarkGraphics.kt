package com.aitorgf.threekt.examples.benchmark

import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.examples.ExampleContext
import com.aitorgf.threekt.examples.RendererBackend
import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.render.vulkan.LwjglVulkanContext
import com.aitorgf.threekt.render.vulkan.VulkanRenderTarget
import com.aitorgf.threekt.render.vulkan.VulkanRenderer
import com.aitorgf.threekt.renderers.Renderer
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.Texture
import org.lwjgl.opengles.GLES20

/**
 * The renderer features the benchmark scenes need beyond [Renderer]: shadows, render-to-texture, a fixed drawing
 * buffer size and a way to wait until the GPU finishes, which `WebGLRenderer` and `VulkanRenderer` offer with
 * different classes.
 */
sealed class BenchmarkGraphics {
    abstract val renderer: Renderer
    abstract val backend: RendererBackend

    /** The GPU, its driver and its limits, as the graphics API reports them. */
    abstract val gpu: BenchmarkGpu

    abstract fun setSize(width: Int, height: Int, pixelRatio: Double)

    abstract fun setShadows(enabled: Boolean)

    abstract fun createTarget(width: Int, height: Int): OffscreenTarget

    /** Blocks until the GPU has executed every command issued so far, so that frame times include GPU work. */
    abstract fun sync()

    fun dispose() = renderer.dispose()

    /** A color image that scenes draw into and then sample through [texture]. */
    interface OffscreenTarget {
        val texture: Texture
        fun render(scene: Scene, camera: Camera)
        fun dispose()
    }

    private class Gl(context: ExampleContext.Gl) : BenchmarkGraphics() {
        override val renderer = WebGLRenderer(context.context)
        override val backend = RendererBackend.OpenGLES
        override val gpu = BenchmarkGpu.fromGl()

        override fun setSize(width: Int, height: Int, pixelRatio: Double) = renderer.setSize(width, height, pixelRatio)

        override fun setShadows(enabled: Boolean) {
            renderer.shadowMap.enabled = enabled
        }

        override fun createTarget(width: Int, height: Int): OffscreenTarget = object : OffscreenTarget {
            val target = WebGLRenderTarget(width, height)
            override val texture get() = target.texture
            override fun render(scene: Scene, camera: Camera) {
                renderer.setRenderTarget(target)
                renderer.render(scene, camera)
                renderer.setRenderTarget(null)
            }
            override fun dispose() = target.dispose()
        }

        override fun sync() = GLES20.glFinish()
    }

    private class Vulkan(context: ExampleContext.Vulkan) : BenchmarkGraphics() {
        private val context = context.context
        private val pixel = ByteArray(4)
        override val renderer = VulkanRenderer(this.context)
        override val backend = RendererBackend.Vulkan
        override val gpu = (this.context as? LwjglVulkanContext)?.let { BenchmarkGpu.fromVulkan(it.physicalDevice) }
            ?: BenchmarkGpu(null, "Unknown", null, "Vulkan", "SPIR-V", null, null, null, emptyMap(), emptyList())

        override fun setSize(width: Int, height: Int, pixelRatio: Double) = renderer.setSize(width, height, pixelRatio)

        override fun setShadows(enabled: Boolean) {
            renderer.shadowMap.enabled = enabled
        }

        override fun createTarget(width: Int, height: Int): OffscreenTarget = object : OffscreenTarget {
            val target = VulkanRenderTarget(width, height)
            override val texture get() = target.texture
            override fun render(scene: Scene, camera: Camera) {
                renderer.setRenderTarget(target)
                renderer.render(scene, camera)
                renderer.setRenderTarget(null)
            }
            override fun dispose() = target.dispose()
        }

        // Reading a pixel submits the pending commands and waits for their fence.
        override fun sync() = context.readPixels(0, 0, 1, 1, pixel)
    }

    companion object {
        fun create(context: ExampleContext): BenchmarkGraphics = when (context) {
            is ExampleContext.Gl -> Gl(context)
            is ExampleContext.Vulkan -> Vulkan(context)
        }
    }
}

package com.aitorgf.threekt.examples

import com.aitorgf.threekt.input.Cursor
import com.aitorgf.threekt.input.InputListener
import com.aitorgf.threekt.input.InputSurface
import com.aitorgf.threekt.render.gl.EglHeadlessContext
import com.aitorgf.threekt.render.vulkan.LwjglVulkanContext
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * Renders one frame of [entry] off screen with [backend] and saves it. With OpenGL ES it uses an EGL context,
 * with [software] Mesa's renderer and with [angleDirectory] ANGLE; with Vulkan it renders into the color image
 * of a context without surface, preferring Mesa's lavapipe when [software] is set. [gpu] chooses the EGL or Vulkan
 * device with that index in [Gpus.list]. [runBenchmark] instead draws
 * frames until a benchmark entry finishes.
 */
internal class HeadlessExample(
    private val entry: ExampleEntry,
    private val backend: RendererBackend,
    private val width: Int,
    private val height: Int,
    private val seconds: Double,
    private val software: Boolean,
    private val angleDirectory: Path?,
    private val gpu: Int? = null,
) {
    fun save(screenshot: File) {
        require(backend in entry.backends) { "${entry.id} cannot draw with ${backend.title}." }
        System.setProperty("java.awt.headless", "true")
        val image = when (backend) {
            RendererBackend.OpenGLES -> renderGl()
            RendererBackend.Vulkan -> renderVulkan()
        }
        check(ImageIO.write(image, "png", screenshot)) { "No PNG writer available." }
    }

    /** Draws frames of a benchmark [entry] until it reports that it has finished. */
    fun runBenchmark() {
        require(entry.benchmark) { "${entry.id} is not a benchmark." }
        require(backend in entry.backends) { "${entry.id} cannot draw with ${backend.title}." }
        System.setProperty("java.awt.headless", "true")
        when (backend) {
            RendererBackend.OpenGLES -> EglHeadlessContext(width, height, software, angleDirectory, gpu).use { egl ->
                println("OpenGL ES renderer: ${egl.driver}")
                loop(ExampleContext.Gl(egl.context)) {}
            }
            RendererBackend.Vulkan -> {
                require(angleDirectory == null) { "--angle-dir applies only to OpenGL ES." }
                if (software) System.setProperty("threekt.vulkan.device", "llvmpipe")
                LwjglVulkanContext(width, height, deviceIndex = gpu).use { context ->
                    println("Vulkan device: ${context.deviceName}")
                    loop(ExampleContext.Vulkan(context), context::present)
                }
            }
        }
    }

    private fun loop(context: ExampleContext, present: () -> Unit) {
        val example = entry.create(context, OffscreenInput(width.toDouble(), height.toDouble()))
        try {
            example.resize(width, height, 1.0)
            val start = System.nanoTime()
            while (!example.finished) {
                example.render((System.nanoTime() - start) / 1e9)
                present()
            }
        } finally {
            example.dispose()
        }
    }

    private fun renderGl(): BufferedImage = EglHeadlessContext(width, height, software, angleDirectory, gpu).use { egl ->
        println("OpenGL ES renderer: ${egl.driver}")
        draw(ExampleContext.Gl(egl.context)) {
            val glError = egl.context.getError()
            check(glError == 0) { "Rendering failed (OpenGL ES error 0x${glError.toString(16)})." }
            val image = egl.readImage()
            val readError = egl.context.getError()
            check(readError == 0) { "Reading pixels failed (OpenGL ES error 0x${readError.toString(16)})." }
            image
        }
    }

    private fun renderVulkan(): BufferedImage {
        require(angleDirectory == null) { "--angle-dir applies only to OpenGL ES." }
        if (software) System.setProperty("threekt.vulkan.device", "llvmpipe")
        return LwjglVulkanContext(width, height, deviceIndex = gpu).use { context ->
            println("Vulkan device: ${context.deviceName}")
            draw(ExampleContext.Vulkan(context)) { context.readImage(includeAlpha = false) }
        }
    }

    private fun draw(context: ExampleContext, read: () -> BufferedImage): BufferedImage {
        val example = entry.create(context, OffscreenInput(width.toDouble(), height.toDouble()))
        try {
            example.resize(width, height, 1.0)
            example.render(seconds)
            return read()
        } finally {
            example.dispose()
        }
    }

    private class OffscreenInput(override val width: Double, override val height: Double) : InputSurface {
        override val left = 0.0
        override val top = 0.0
        override var cursor = Cursor.Auto
        override val pointerLocked = false
        override fun addInputListener(listener: InputListener) = Unit
        override fun removeInputListener(listener: InputListener) = Unit
        override fun requestPointerLock() = Unit
        override fun exitPointerLock() = Unit
    }
}

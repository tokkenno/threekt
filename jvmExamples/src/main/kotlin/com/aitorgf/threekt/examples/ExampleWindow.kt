package com.aitorgf.threekt.examples

import com.aitorgf.threekt.examples.benchmark.BenchmarkSettings
import com.aitorgf.threekt.input.GlfwInputSurface
import com.aitorgf.threekt.render.gl.webgl.GLES30Context
import com.aitorgf.threekt.render.vulkan.LwjglVulkanContext
import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWErrorCallback
import org.lwjgl.glfw.GLFWVulkan
import org.lwjgl.opengles.GLES
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.vulkan.VK10
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Shows [entry] in a GLFW window until the window is closed, drawing with [backend]: an OpenGL ES 3.0 context, or
 * a Vulkan surface. Must run on the main thread. When [screenshot] is set, the window closes after
 * [screenshotDelay] seconds and saves the last frame there as a PNG. [gpu] is the index of the Vulkan device to
 * use, from [Gpus.list]; OpenGL ES windows use the GPU the system assigns.
 */
class ExampleWindow(
    private val entry: ExampleEntry,
    private val backend: RendererBackend = RendererBackend.OpenGLES,
    private val screenshot: File? = null,
    private val screenshotDelay: Double = 2.0,
    private val gpu: Int? = null,
) {
    fun run() {
        require(backend in entry.backends) { "${entry.id} cannot draw with ${backend.title}." }
        require(gpu == null || backend == RendererBackend.Vulkan) { Gpus.GL_WINDOW_HINT }
        GLFWErrorCallback.createPrint(System.err).set()
        check(GLFW.glfwInit()) { "GLFW could not be initialized." }
        try {
            GLFW.glfwDefaultWindowHints()
            // Benchmarks draw a fixed number of pixels, so their window neither scales nor resizes.
            GLFW.glfwWindowHint(GLFW.GLFW_SCALE_TO_MONITOR, if (entry.benchmark) GLFW.GLFW_FALSE else GLFW.GLFW_TRUE)
            if (entry.benchmark) GLFW.glfwWindowHint(GLFW.GLFW_RESIZABLE, GLFW.GLFW_FALSE)
            when (backend) {
                RendererBackend.OpenGLES -> runGl()
                RendererBackend.Vulkan -> runVulkan()
            }
        } finally {
            GLFW.glfwTerminate()
            GLFW.glfwSetErrorCallback(null)?.free()
        }
    }

    private fun createWindow(): Long {
        val (width, height) = if (entry.benchmark) BenchmarkSettings.WIDTH to BenchmarkSettings.HEIGHT else 960 to 640
        val window = GLFW.glfwCreateWindow(width, height, "${entry.id} · ${backend.title} · Threekt", MemoryUtil.NULL, MemoryUtil.NULL)
        check(window != MemoryUtil.NULL) { "The ${backend.title} window could not be created." }
        return window
    }

    private fun runGl() {
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_OPENGL_ES_API)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_EGL_CONTEXT_API)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 0)
        GLFW.glfwWindowHint(GLFW.GLFW_STENCIL_BITS, 8)
        val window = createWindow()
        try {
            GLFW.glfwMakeContextCurrent(window)
            GLES.createCapabilities()
            GLFW.glfwSwapInterval(if (entry.benchmark) 0 else 1)
            val (framebufferWidth, framebufferHeight) = framebufferSize(window)
            val context = GLES30Context(framebufferWidth, framebufferHeight)
            GlfwInputSurface(window).use { input ->
                loop(window, input, ExampleContext.Gl(context), { GLFW.glfwSwapBuffers(window) }) { context.readImage(includeAlpha = false) }
            }
        } finally {
            GLES.setCapabilities(null)
            GLFW.glfwDestroyWindow(window)
        }
    }

    private fun runVulkan() {
        check(GLFWVulkan.glfwVulkanSupported()) { "GLFW found no Vulkan loader." }
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_NO_API)
        val window = createWindow()
        try {
            val required = checkNotNull(GLFWVulkan.glfwGetRequiredInstanceExtensions()) { "GLFW cannot present with Vulkan." }
            val extensions = List(required.remaining()) { required.getStringUTF8(it) }
            val (framebufferWidth, framebufferHeight) = framebufferSize(window)
            val context = LwjglVulkanContext(
                maxOf(1, framebufferWidth), maxOf(1, framebufferHeight), extensions,
                createSurface = { instance ->
                    MemoryStack.stackPush().use { stack ->
                        val surface = stack.mallocLong(1)
                        val result = GLFWVulkan.glfwCreateWindowSurface(instance, window, null, surface)
                        check(result == VK10.VK_SUCCESS) { "The Vulkan window surface could not be created (VkResult $result)." }
                        surface[0]
                    }
                },
                vsync = !entry.benchmark,
                deviceIndex = gpu,
            )
            context.use {
                GlfwInputSurface(window).use { input ->
                    loop(window, input, ExampleContext.Vulkan(context), context::present) { context.readImage(includeAlpha = false) }
                }
            }
        } finally {
            GLFW.glfwDestroyWindow(window)
        }
    }

    /** Runs the example until the window closes, calling [present] after each frame and [readImage] for the screenshot. */
    private fun loop(window: Long, input: GlfwInputSurface, context: ExampleContext, present: () -> Unit, readImage: () -> BufferedImage) {
        val example = entry.create(context, input)
        try {
            val start = System.nanoTime()
            var size = IntArray(0)
            while (!GLFW.glfwWindowShouldClose(window)) {
                GLFW.glfwPollEvents()
                val current = windowSize(window) + framebufferSize(window)
                if (!current.contentEquals(size) && current.none { it == 0 }) {
                    size = current
                    input.resize(current[0], current[1])
                    example.resize(current[0], current[1], current[2].toDouble() / current[0])
                }
                val seconds = (System.nanoTime() - start) / 1e9
                if (size.isNotEmpty()) example.render(seconds)
                if (example.finished) GLFW.glfwSetWindowShouldClose(window, true)
                if (screenshot != null && seconds >= screenshotDelay) {
                    ImageIO.write(readImage(), "png", screenshot)
                    GLFW.glfwSetWindowShouldClose(window, true)
                }
                present()
            }
        } finally {
            example.dispose()
        }
    }

    private fun windowSize(window: Long): IntArray = MemoryStack.stackPush().use { stack ->
        val width = stack.mallocInt(1)
        val height = stack.mallocInt(1)
        GLFW.glfwGetWindowSize(window, width, height)
        intArrayOf(width[0], height[0])
    }

    private fun framebufferSize(window: Long): IntArray = MemoryStack.stackPush().use { stack ->
        val width = stack.mallocInt(1)
        val height = stack.mallocInt(1)
        GLFW.glfwGetFramebufferSize(window, width, height)
        intArrayOf(width[0], height[0])
    }
}

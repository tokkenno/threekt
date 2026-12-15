package com.aitorgf.threekt.examples

import com.aitorgf.threekt.render.gl.eglHeadlessDevices
import com.aitorgf.threekt.render.vulkan.LwjglVulkanDevices

/** A GPU to draw with. [index] is what the backend's context takes; [label] names it in menus and listings. */
data class GpuOption(val index: Int, val label: String) {
    override fun toString() = label
}

/**
 * The GPUs a backend can choose between. Vulkan lists its devices in a window and off screen. OpenGL ES can choose
 * only off screen on Linux, through EGL devices; a window gets the GPU that the system assigns to the process,
 * which `DRI_PRIME=1` or `__NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia` change on Linux and the
 * graphics settings change on Windows.
 */
object Gpus {
    const val GL_WINDOW_HINT =
        "OpenGL ES in a window uses the GPU the system assigns: on Linux start with DRI_PRIME=1 (Mesa) or " +
            "__NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia (NVIDIA); on Windows, use the graphics settings."

    fun list(backend: RendererBackend, headless: Boolean): List<GpuOption> = when (backend) {
        RendererBackend.Vulkan -> LwjglVulkanDevices.list().filter { it.supported }.map { device ->
            val type = when (device.type) {
                "discrete" -> "dedicated"
                "integrated" -> "integrated"
                "cpu" -> "software"
                else -> device.type
            }
            GpuOption(device.index, "${device.name} ($type)")
        }
        RendererBackend.OpenGLES -> if (headless) eglHeadlessDevices().map { GpuOption(it.index, it.name) } else emptyList()
    }

    /** Finds the GPU that `--gpu` names, by the index that [list] shows or by part of its name. */
    fun resolve(value: String, options: List<GpuOption>): GpuOption {
        value.toIntOrNull()?.let { index ->
            return options.firstOrNull { it.index == index } ?: error("There is no GPU $index. ${describe(options)}")
        }
        val matches = options.filter { it.label.contains(value, ignoreCase = true) }
        return matches.singleOrNull() ?: error(
            (if (matches.isEmpty()) "No GPU matches '$value'. " else "'$value' matches several GPUs; use its number. ") + describe(options),
        )
    }

    fun describe(options: List<GpuOption>): String =
        if (options.isEmpty()) "No GPU can be chosen." else "Available:\n" + options.joinToString("\n") { "  ${it.index}: ${it.label}" }
}

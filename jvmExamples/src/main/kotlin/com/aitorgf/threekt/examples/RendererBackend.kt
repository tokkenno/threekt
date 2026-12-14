package com.aitorgf.threekt.examples

/** Graphics API that an example draws with: OpenGL ES 3.0 through `WebGLRenderer`, or Vulkan through `VulkanRenderer`. */
enum class RendererBackend(val id: String, val title: String) {
    OpenGLES("gl", "OpenGL ES 3.0"),
    Vulkan("vulkan", "Vulkan"),
    ;

    override fun toString() = title

    companion object {
        /** Returns the backend with the command-line [id], `gl` or `vulkan`. */
        fun fromId(id: String): RendererBackend =
            entries.firstOrNull { it.id == id } ?: error("Unknown renderer '$id'. Use ${entries.joinToString(" or ") { it.id }}.")
    }
}

package com.aitorgf.threekt.render.vulkan

import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.shaderc.Shaderc.*
import java.nio.ByteBuffer

/**
 * Compiles GLSL 4.50 sources to SPIR-V for Vulkan 1.3 with shaderc. The shaderc natives must be on the
 * runtime classpath, for example `org.lwjgl:lwjgl-shaderc` with the classifier of the platform.
 */
internal class LwjglShaderCompiler : AutoCloseable {
    private val compiler = shaderc_compiler_initialize().also { check(it != MemoryUtil.NULL) { "shaderc could not be initialized." } }
    private val options = shaderc_compile_options_initialize().also {
        shaderc_compile_options_set_source_language(it, shaderc_source_language_glsl)
        shaderc_compile_options_set_target_env(it, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_3)
        shaderc_compile_options_set_optimization_level(it, shaderc_optimization_level_performance)
    }

    /**
     * Returns the SPIR-V of [source] for the [vertex] or fragment stage in a buffer allocated with
     * `MemoryUtil.memAlloc`, which the caller frees. Throws with the compiler log when the source is invalid.
     */
    fun compile(source: String, vertex: Boolean, name: String): ByteBuffer {
        val kind = if (vertex) shaderc_vertex_shader else shaderc_fragment_shader
        val result = shaderc_compile_into_spv(compiler, source, kind, name, "main", options)
        check(result != MemoryUtil.NULL) { "shaderc could not compile $name." }
        try {
            check(shaderc_result_get_compilation_status(result) == shaderc_compilation_status_success) {
                val numbered = source.lineSequence().mapIndexed { i, line -> "${i + 1}: $line" }.joinToString("\n")
                "Shader $name failed to compile:\n${shaderc_result_get_error_message(result)}\n$numbered"
            }
            val bytes = checkNotNull(shaderc_result_get_bytes(result))
            return MemoryUtil.memAlloc(bytes.remaining()).put(bytes).flip()
        } finally {
            shaderc_result_release(result)
        }
    }

    override fun close() {
        shaderc_compile_options_release(options)
        shaderc_compiler_release(compiler)
    }
}

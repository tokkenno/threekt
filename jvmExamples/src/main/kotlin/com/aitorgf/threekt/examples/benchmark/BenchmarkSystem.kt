package com.aitorgf.threekt.examples.benchmark

import org.lwjgl.opengles.GLES20
import org.lwjgl.opengles.GLES30
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceProperties2
import org.lwjgl.vulkan.VkExtensionProperties
import org.lwjgl.vulkan.VkPhysicalDevice
import org.lwjgl.vulkan.VkPhysicalDeviceDriverProperties
import org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties
import org.lwjgl.vulkan.VkPhysicalDeviceProperties2
import java.io.File
import java.lang.management.ManagementFactory
import java.util.concurrent.TimeUnit

/** The processor. [model] is null when the system does not tell it. */
class BenchmarkCpu(val model: String?, val cores: Int, val arch: String?) {
    fun toJson() = mapOf("model" to model, "cores" to cores, "arch" to arch)
}

/** Memory sizes in MiB. [approximate] is true when the platform rounds them, as browsers do. */
class BenchmarkMemory(val systemMB: Long?, val heapMB: Long?, val approximate: Boolean = false) {
    fun toJson() = mapOf("systemMB" to systemMB, "heapMB" to heapMB, "approximate" to approximate)
}

/** The display the window is on, in physical pixels. */
class BenchmarkDisplay(val width: Int, val height: Int, val pixelRatio: Double, val refreshRate: Int?) {
    fun toJson() = mapOf("width" to width, "height" to height, "pixelRatio" to pixelRatio, "refreshRate" to refreshRate)
}

/**
 * The GPU as the graphics API describes it. [limits] uses the same keys for OpenGL ES, Vulkan and WebGL, so that
 * reports compare. [memoryMB] is the video memory and [memorySource] tells where it comes from,
 * since each API and driver exposes it differently, if at all. Integrated GPUs share the system memory.
 */
class BenchmarkGpu(
    val vendor: String?,
    val device: String,
    val type: String?,
    val api: String?,
    val shadingLanguage: String?,
    val driver: String?,
    val memoryMB: Long?,
    val memorySource: String?,
    val limits: Map<String, Any?>,
    val extensions: List<String>,
) {
    fun toJson() = mapOf(
        "vendor" to vendor, "device" to device, "type" to type, "api" to api, "shadingLanguage" to shadingLanguage,
        "driver" to driver, "architecture" to null, "memoryMB" to memoryMB, "memorySource" to memorySource,
        "limits" to limits, "extensions" to extensions,
    )

    companion object {
        /** Reads the GPU of the current OpenGL ES context. */
        fun fromGl(): BenchmarkGpu {
            val extensions = (0 until GLES20.glGetInteger(GLES30.GL_NUM_EXTENSIONS)).mapNotNull { index ->
                val name: String? = GLES30.glGetStringi(GLES20.GL_EXTENSIONS, index)
                name?.ifEmpty { null }
            }
            val rendererName: String? = GLES20.glGetString(GLES20.GL_RENDERER)
            val renderer = rendererName ?: "Unknown"
            val viewport = IntArray(2).also { GLES20.glGetIntegerv(GLES20.GL_MAX_VIEWPORT_DIMS, it) }
            val anisotropy = if ("GL_EXT_texture_filter_anisotropic" in extensions) GLES20.glGetFloat(GL_MAX_TEXTURE_MAX_ANISOTROPY) else null
            val limits = mapOf(
                "maxTextureSize" to GLES20.glGetInteger(GLES20.GL_MAX_TEXTURE_SIZE),
                "maxCubeMapSize" to GLES20.glGetInteger(GLES20.GL_MAX_CUBE_MAP_TEXTURE_SIZE),
                "max3DTextureSize" to GLES20.glGetInteger(GLES30.GL_MAX_3D_TEXTURE_SIZE),
                "maxArrayLayers" to GLES20.glGetInteger(GLES30.GL_MAX_ARRAY_TEXTURE_LAYERS),
                "maxRenderbufferSize" to GLES20.glGetInteger(GLES20.GL_MAX_RENDERBUFFER_SIZE),
                "maxViewport" to viewport.toList(),
                "maxSamples" to GLES20.glGetInteger(GLES30.GL_MAX_SAMPLES),
                "maxAnisotropy" to anisotropy?.toDouble(),
                "maxTextureUnits" to GLES20.glGetInteger(GLES20.GL_MAX_TEXTURE_IMAGE_UNITS),
                "maxVertexAttributes" to GLES20.glGetInteger(GLES20.GL_MAX_VERTEX_ATTRIBS),
                "maxUniformBlockSize" to GLES20.glGetInteger(GLES30.GL_MAX_UNIFORM_BLOCK_SIZE).toLong(),
                "maxDrawBuffers" to GLES20.glGetInteger(GLES30.GL_MAX_DRAW_BUFFERS),
            )
            var memoryMB: Long? = null
            var memorySource: String? = null
            if ("GL_NVX_gpu_memory_info" in extensions) {
                memoryMB = GLES20.glGetInteger(GL_GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX) / 1024L
                memorySource = "GL_NVX_gpu_memory_info (dedicated)"
            } else if ("GL_ATI_meminfo" in extensions) {
                val info = IntArray(4).also { GLES20.glGetIntegerv(GL_TEXTURE_FREE_MEMORY_ATI, it) }
                memoryMB = info[0] / 1024L
                memorySource = "GL_ATI_meminfo (free)"
            } else {
                linuxVideoMemory()?.let { memoryMB = it; memorySource = "sysfs (amdgpu)" }
            }
            // Leave no error from the queries above to the renderer.
            while (GLES20.glGetError() != GLES20.GL_NO_ERROR) Unit
            return BenchmarkGpu(
                vendor = GLES20.glGetString(GLES20.GL_VENDOR),
                device = renderer,
                type = if (isSoftware(renderer)) "cpu" else null,
                api = GLES20.glGetString(GLES20.GL_VERSION),
                shadingLanguage = GLES20.glGetString(GLES20.GL_SHADING_LANGUAGE_VERSION),
                driver = null,
                memoryMB = memoryMB,
                memorySource = memorySource,
                limits = limits,
                extensions = extensions,
            )
        }

        /** Reads the properties, limits, memory heaps and extensions of a Vulkan [physical] device. */
        fun fromVulkan(physical: VkPhysicalDevice): BenchmarkGpu = MemoryStack.stackPush().use { stack ->
            val driverProperties = VkPhysicalDeviceDriverProperties.calloc(stack).`sType$Default`()
            val properties2 = VkPhysicalDeviceProperties2.calloc(stack).`sType$Default`().pNext(driverProperties.address())
            vkGetPhysicalDeviceProperties2(physical, properties2)
            val properties = properties2.properties()
            val limits = properties.limits()

            val memory = VkPhysicalDeviceMemoryProperties.malloc(stack)
            vkGetPhysicalDeviceMemoryProperties(physical, memory)
            var deviceLocal = 0L
            for (i in 0 until memory.memoryHeapCount()) {
                val heap = memory.memoryHeaps(i)
                if (heap.flags() and VK_MEMORY_HEAP_DEVICE_LOCAL_BIT != 0) deviceLocal += heap.size()
            }

            val count = stack.mallocInt(1)
            vkEnumerateDeviceExtensionProperties(physical, null as CharSequence?, count, null)
            val extensions = VkExtensionProperties.malloc(count[0], stack).let { list ->
                vkEnumerateDeviceExtensionProperties(physical, null as CharSequence?, count, list)
                List(count[0]) { list[it].extensionNameString() }.sorted()
            }

            val type = when (properties.deviceType()) {
                VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU -> "discrete"
                VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU -> "integrated"
                VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU -> "virtual"
                VK_PHYSICAL_DEVICE_TYPE_CPU -> "cpu"
                else -> null
            }
            val api = properties.apiVersion()
            val conformance = driverProperties.conformanceVersion()
            BenchmarkGpu(
                vendor = vendorName(properties.vendorID()),
                device = properties.deviceNameString(),
                type = type,
                api = "Vulkan ${VK_API_VERSION_MAJOR(api)}.${VK_API_VERSION_MINOR(api)}.${VK_API_VERSION_PATCH(api)}",
                shadingLanguage = "SPIR-V",
                driver = listOf(driverProperties.driverNameString(), driverProperties.driverInfoString())
                    .filter { it.isNotBlank() }.joinToString(" ")
                    .ifEmpty { null }
                    ?.let { "$it (conformance ${conformance.major()}.${conformance.minor()}.${conformance.subminor()})" },
                memoryMB = deviceLocal / (1024 * 1024),
                memorySource = if (type == "discrete") "Vulkan device-local heaps" else "Vulkan device-local heaps, shared with the system",
                limits = mapOf(
                    "maxTextureSize" to limits.maxImageDimension2D(),
                    "maxCubeMapSize" to limits.maxImageDimensionCube(),
                    "max3DTextureSize" to limits.maxImageDimension3D(),
                    "maxArrayLayers" to limits.maxImageArrayLayers(),
                    "maxRenderbufferSize" to minOf(limits.maxFramebufferWidth(), limits.maxFramebufferHeight()),
                    "maxViewport" to listOf(limits.maxViewportDimensions(0), limits.maxViewportDimensions(1)),
                    "maxSamples" to Integer.highestOneBit(limits.framebufferColorSampleCounts() and limits.framebufferDepthSampleCounts()),
                    "maxAnisotropy" to limits.maxSamplerAnisotropy().toDouble(),
                    "maxTextureUnits" to limits.maxPerStageDescriptorSamplers().toUInt().toLong(),
                    "maxVertexAttributes" to limits.maxVertexInputAttributes(),
                    "maxUniformBlockSize" to limits.maxUniformBufferRange().toUInt().toLong(),
                    "maxDrawBuffers" to limits.maxColorAttachments(),
                ),
                extensions = extensions,
            )
        }

        private const val GL_MAX_TEXTURE_MAX_ANISOTROPY = 0x84FF
        private const val GL_GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX = 0x9047
        private const val GL_TEXTURE_FREE_MEMORY_ATI = 0x87FC

        private fun isSoftware(renderer: String) =
            listOf("llvmpipe", "softpipe", "swiftshader", "lavapipe", "software").any { renderer.contains(it, ignoreCase = true) }

        private fun vendorName(id: Int) = when (id) {
            0x10DE -> "NVIDIA"
            0x1002 -> "AMD"
            0x8086 -> "Intel"
            0x13B5 -> "ARM"
            0x5143 -> "Qualcomm"
            0x1010 -> "Imagination"
            0x106B -> "Apple"
            0x10005 -> "Mesa"
            else -> "0x" + id.toString(16)
        }

        /** The VRAM that amdgpu reports, the largest when there are several cards. */
        private fun linuxVideoMemory(): Long? = runCatching {
            File("/sys/class/drm").listFiles { file -> file.name.matches(Regex("card\\d+")) }
                ?.mapNotNull { File(it, "device/mem_info_vram_total").takeIf(File::canRead)?.readText()?.trim()?.toLongOrNull() }
                ?.maxOrNull()?.let { it / (1024 * 1024) }
        }.getOrNull()
    }
}

/** The processor, memory and operating system of the machine the JVM runs on. */
object BenchmarkSystem {
    private val osName = System.getProperty("os.name") ?: ""

    fun cpu() = BenchmarkCpu(cpuModel(), Runtime.getRuntime().availableProcessors(), System.getProperty("os.arch"))

    fun memory(): BenchmarkMemory {
        val total = (ManagementFactory.getOperatingSystemMXBean() as? com.sun.management.OperatingSystemMXBean)?.totalMemorySize
        return BenchmarkMemory(total?.let { it / (1024 * 1024) }, Runtime.getRuntime().maxMemory() / (1024 * 1024))
    }

    /** The distribution or product name where the system has one, with the kernel or build version. */
    fun os(): String {
        val version = System.getProperty("os.version")
        val arch = System.getProperty("os.arch")
        val pretty = if (osName.startsWith("Linux")) {
            runCatching {
                File("/etc/os-release").readLines().firstOrNull { it.startsWith("PRETTY_NAME=") }
                    ?.substringAfter('=')?.trim('"')
            }.getOrNull()
        } else if (osName.startsWith("Mac")) {
            command("sw_vers", "-productVersion")?.let { "macOS $it" }
        } else null
        return if (pretty != null) "$pretty ($osName $version, $arch)" else "$osName $version ($arch)"
    }

    private fun cpuModel(): String? = when {
        osName.startsWith("Linux") -> runCatching {
            val lines = File("/proc/cpuinfo").readLines()
            // x86 has "model name"; ARM boards often have only "Hardware" or "Model".
            listOf("model name", "Hardware", "Model", "cpu model").firstNotNullOfOrNull { key ->
                lines.firstOrNull { it.substringBefore(':').trim() == key }?.substringAfter(':')?.trim()?.ifEmpty { null }
            }
        }.getOrNull()
        osName.startsWith("Mac") -> command("sysctl", "-n", "machdep.cpu.brand_string")
        osName.startsWith("Windows") ->
            command("reg", "query", "HKLM\\HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0", "/v", "ProcessorNameString")
                ?.lineSequence()?.firstOrNull { "ProcessorNameString" in it }?.substringAfter("REG_SZ")?.trim()
                ?: System.getenv("PROCESSOR_IDENTIFIER")
        else -> null
    }?.replace(Regex("\\s+"), " ")

    /** Runs a short system command and returns its trimmed output, or null when it fails. */
    private fun command(vararg arguments: String): String? = runCatching {
        val process = ProcessBuilder(*arguments).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) null else output.trim().ifEmpty { null }
    }.getOrNull()
}

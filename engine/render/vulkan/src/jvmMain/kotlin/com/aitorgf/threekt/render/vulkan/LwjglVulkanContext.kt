package com.aitorgf.threekt.render.vulkan

import co.touchlab.kermit.Logger
import org.lwjgl.PointerBuffer
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.EXTDebugUtils.*
import org.lwjgl.vulkan.KHRSurface.*
import org.lwjgl.vulkan.KHRSwapchain.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.*
import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * A [VulkanContext] on the JVM with LWJGL. It creates a Vulkan 1.3 instance and device, an RGBA color image and
 * a depth image of [width] × [height] pixels, and records up to two frames ahead of the GPU.
 *
 * Without [createSurface] the context renders off screen; read the result with [readPixels] or [readImage].
 * To show the image in a window, pass the instance extensions the window system needs in [instanceExtensions]
 * and a [createSurface] function that creates a `VkSurfaceKHR` for the window on the given instance, for
 * example with GLFW:
 *
 * ```kotlin
 * val context = LwjglVulkanContext(
 *     width, height,
 *     instanceExtensions = glfwRequiredInstanceExtensions(),
 *     createSurface = { instance -> glfwCreateWindowSurface(instance, window) },
 * )
 * ```
 *
 * [present] then copies the color image to the next swapchain image, scaling it when the window size differs,
 * and presents it with vertical synchronization, or without it when [vsync] is false and the surface supports
 * the mailbox or immediate present mode, as benchmarks need. The swapchain follows the size of the window surface, or the
 * size of the color image where the window system leaves it to the application.
 *
 * The device is chosen among those that support Vulkan 1.3 with dynamic rendering, preferring discrete GPUs.
 * Pass the index of a device in [LwjglVulkanDevices.list] as [deviceIndex] to use that one, or set the system property
 * `threekt.vulkan.device` to part of a device name to prefer it, for example `llvmpipe` for Mesa's software
 * renderer. With [validation], or the system property
 * `threekt.vulkan.validation=true`, the Khronos validation layer is enabled when it is installed and its
 * messages are logged. Each buffer and image has its own memory allocation, and textures are uploaded and cube
 * targets drawn synchronously. All methods must be called from the thread that created the context.
 */
class LwjglVulkanContext(
    width: Int,
    height: Int,
    instanceExtensions: List<String> = emptyList(),
    createSurface: ((VkInstance) -> Long)? = null,
    validation: Boolean = System.getProperty("threekt.vulkan.validation") == "true",
    private val vsync: Boolean = true,
    private val deviceIndex: Int? = null,
) : VulkanContext, AutoCloseable {
    private val instance: VkInstance
    private var debugMessenger = VK_NULL_HANDLE
    private var debugCallback: VkDebugUtilsMessengerCallbackEXT? = null
    private val surface: Long
    /** The physical device the context renders with, for querying its properties, limits and memory heaps. */
    val physicalDevice: VkPhysicalDevice
    private val device: VkDevice
    private val queue: VkQueue
    private val queueFamily: Int
    private val memoryProperties = VkPhysicalDeviceMemoryProperties.calloc()
    private val minUniformAlignment: Int
    private val maxAnisotropy: Float
    override val maxTextureSize: Int
    private val anisotropyEnabled: Boolean
    private val depthFormat: Int
    private val depthHasStencil: Boolean
    private val commandPool: Long
    private val uniformLayout: Long
    private val samplerLayout: Long
    private val pipelineLayout: Long
    private val descriptorPools = mutableListOf<Long>()
    private val setPools = mutableMapOf<Long, Long>()
    private val textureSets = mutableMapOf<List<VulkanContext.TextureBinding>, Long>()
    private val shaderCompiler = LwjglShaderCompiler()
    private val shaderModules = mutableMapOf<String, Long>()
    private val samplers = mutableMapOf<VulkanContext.SamplerDescriptor, Long>()

    /** Name of the Vulkan device, as the driver reports it. */
    val deviceName: String

    override var drawingBufferWidth = width
        private set
    override var drawingBufferHeight = height
        private set

    private var colorImage = Image.NONE
    private var depthImage = Image.NONE
    private var colorLayout = VK_IMAGE_LAYOUT_UNDEFINED
    private var depthLayout = VK_IMAGE_LAYOUT_UNDEFINED
    private var contentValid = false

    /** The render target that clears and draws go to, or null for the frame. */
    private var target: RenderTarget? = null
    private val targetWidth get() = target?.width ?: drawingBufferWidth
    private val targetHeight get() = target?.height ?: drawingBufferHeight

    private val slots: List<Slot>
    private var slotIndex = 0
    private var recording = false
    private var rendering = false
    private var boundPipeline = VK_NULL_HANDLE
    private var submitted = 0L
    private var completed = 0L
    private val garbage = ArrayDeque<Pair<Long, () -> Unit>>()

    private val viewport = intArrayOf(0, 0, width, height)
    private val scissor = intArrayOf(0, 0, width, height)

    private var swapchain: Swapchain? = null
    private var readback: Buffer? = null
    private var disposed = false

    init {
        require(width > 0 && height > 0) { "The drawing buffer must have a positive size." }
        val created = MemoryStack.stackPush().use { stack -> createInstance(stack, instanceExtensions, validation) }
        instance = created
        if (validation) createDebugMessenger()
        surface = createSurface?.invoke(instance) ?: VK_NULL_HANDLE
        val (physical, family) = MemoryStack.stackPush().use { stack -> choosePhysicalDevice(stack) }
        physicalDevice = physical
        queueFamily = family
        vkGetPhysicalDeviceMemoryProperties(physicalDevice, memoryProperties)
        var anisotropySupported = false
        var largePoints = false
        MemoryStack.stackPush().use { stack ->
            val properties = VkPhysicalDeviceProperties.malloc(stack)
            vkGetPhysicalDeviceProperties(physicalDevice, properties)
            deviceName = properties.deviceNameString()
            minUniformAlignment = properties.limits().minUniformBufferOffsetAlignment().toInt().coerceAtLeast(16)
            maxAnisotropy = properties.limits().maxSamplerAnisotropy()
            maxTextureSize = properties.limits().maxImageDimension2D()
            val features = VkPhysicalDeviceFeatures.malloc(stack)
            vkGetPhysicalDeviceFeatures(physicalDevice, features)
            anisotropySupported = features.samplerAnisotropy()
            largePoints = features.largePoints()
        }
        anisotropyEnabled = anisotropySupported
        device = MemoryStack.stackPush().use { stack -> createDevice(stack, anisotropySupported, largePoints) }
        queue = MemoryStack.stackPush().use { stack ->
            val pointer = stack.mallocPointer(1)
            vkGetDeviceQueue(device, queueFamily, 0, pointer)
            VkQueue(pointer[0], device)
        }
        val (format, stencil) = chooseDepthFormat()
        depthFormat = format
        depthHasStencil = stencil

        MemoryStack.stackPush().use { stack ->
            val poolInfo = VkCommandPoolCreateInfo.calloc(stack).`sType$Default`()
                .flags(VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT).queueFamilyIndex(queueFamily)
            val pointer = stack.mallocLong(1)
            check(vkCreateCommandPool(device, poolInfo, null, pointer), "vkCreateCommandPool")
            commandPool = pointer[0]

            uniformLayout = createSetLayout(stack, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC, VK_SHADER_STAGE_VERTEX_BIT or VK_SHADER_STAGE_FRAGMENT_BIT)
            samplerLayout = createSetLayout(
                stack, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, VK_SHADER_STAGE_FRAGMENT_BIT, VulkanContext.TEXTURE_BINDINGS,
            )
            val pushConstants = VkPushConstantRange.calloc(1, stack)
            pushConstants[0].stageFlags(PUSH_CONSTANT_STAGES).offset(0).size(VulkanContext.PUSH_CONSTANT_FLOATS * 4)
            val layoutInfo = VkPipelineLayoutCreateInfo.calloc(stack).`sType$Default`()
                .pSetLayouts(stack.longs(uniformLayout, uniformLayout, samplerLayout)).pPushConstantRanges(pushConstants)
            check(vkCreatePipelineLayout(device, layoutInfo, null, pointer), "vkCreatePipelineLayout")
            pipelineLayout = pointer[0]
        }
        slots = List(FRAMES_IN_FLIGHT) { Slot() }
        createAttachments()
        if (surface != VK_NULL_HANDLE) swapchain = Swapchain()
        Logger.i(tag = TAG) { "LwjglVulkanContext: Using ${deviceName}." }
    }

    // Setup.

    private fun createInstance(stack: MemoryStack, requested: List<String>, validation: Boolean): VkInstance {
        val count = stack.mallocInt(1)
        check(vkEnumerateInstanceExtensionProperties(null as ByteBuffer?, count, null), "vkEnumerateInstanceExtensionProperties")
        // Extension and layer lists can exceed the 64 KiB of the LWJGL stack, so they live on the heap.
        val available = VkExtensionProperties.malloc(count[0]).use { properties ->
            check(vkEnumerateInstanceExtensionProperties(null as ByteBuffer?, count, properties), "vkEnumerateInstanceExtensionProperties")
            properties.map { it.extensionNameString() }.toSet()
        }
        val extensions = LinkedHashSet(requested)
        var flags = 0
        if (PORTABILITY_ENUMERATION in available) {
            extensions += PORTABILITY_ENUMERATION
            flags = flags or KHRPortabilityEnumeration.VK_INSTANCE_CREATE_ENUMERATE_PORTABILITY_BIT_KHR
        }
        val enabledLayers = mutableListOf<String>()
        if (validation) {
            check(vkEnumerateInstanceLayerProperties(count, null), "vkEnumerateInstanceLayerProperties")
            val layers = VkLayerProperties.malloc(count[0]).use { layerProperties ->
                check(vkEnumerateInstanceLayerProperties(count, layerProperties), "vkEnumerateInstanceLayerProperties")
                layerProperties.map { it.layerNameString() }
            }
            if (VALIDATION_LAYER in layers) {
                enabledLayers += VALIDATION_LAYER
                if (VK_EXT_DEBUG_UTILS_EXTENSION_NAME in available) extensions += VK_EXT_DEBUG_UTILS_EXTENSION_NAME
            } else {
                Logger.w(tag = TAG) { "LwjglVulkanContext: The validation layer $VALIDATION_LAYER is not installed." }
            }
        }
        val missing = extensions - available
        require(missing.isEmpty()) { "The Vulkan instance lacks the extensions $missing." }
        val application = VkApplicationInfo.calloc(stack).`sType$Default`()
            .pApplicationName(stack.UTF8("Threekt")).pEngineName(stack.UTF8("Threekt"))
            .apiVersion(VK_API_VERSION_1_3)
        val info = VkInstanceCreateInfo.calloc(stack).`sType$Default`().flags(flags)
            .pApplicationInfo(application)
            .ppEnabledExtensionNames(strings(stack, extensions))
            .ppEnabledLayerNames(strings(stack, enabledLayers))
        val pointer = stack.mallocPointer(1)
        check(vkCreateInstance(info, null, pointer), "vkCreateInstance")
        return VkInstance(pointer[0], info)
    }

    private fun createDebugMessenger() {
        if (!instance.capabilities.VK_EXT_debug_utils) return
        MemoryStack.stackPush().use { stack ->
            val callback = VkDebugUtilsMessengerCallbackEXT.create { severity, _, data, _ ->
                val message = VkDebugUtilsMessengerCallbackDataEXT.create(data).pMessageString() ?: ""
                when {
                    severity and VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT != 0 -> Logger.e(tag = TAG) { message }
                    severity and VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT != 0 -> Logger.w(tag = TAG) { message }
                    else -> Logger.d(tag = TAG) { message }
                }
                VK_FALSE
            }
            debugCallback = callback
            val info = VkDebugUtilsMessengerCreateInfoEXT.calloc(stack).`sType$Default`()
                .messageSeverity(VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT or VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT)
                .messageType(
                    VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT or VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT or
                        VK_DEBUG_UTILS_MESSAGE_TYPE_PERFORMANCE_BIT_EXT,
                )
                .pfnUserCallback(callback)
            val pointer = stack.mallocLong(1)
            check(vkCreateDebugUtilsMessengerEXT(instance, info, null, pointer), "vkCreateDebugUtilsMessengerEXT")
            debugMessenger = pointer[0]
        }
    }

    private fun choosePhysicalDevice(stack: MemoryStack): Pair<VkPhysicalDevice, Int> {
        val count = stack.mallocInt(1)
        check(vkEnumeratePhysicalDevices(instance, count, null), "vkEnumeratePhysicalDevices")
        val pointers = stack.mallocPointer(count[0])
        check(vkEnumeratePhysicalDevices(instance, count, pointers), "vkEnumeratePhysicalDevices")
        val preferred = System.getProperty("threekt.vulkan.device")?.lowercase()
        var best: Triple<VkPhysicalDevice, Int, Int>? = null
        val rejected = mutableListOf<String>()
        for (i in 0 until pointers.capacity()) MemoryStack.stackPush().use { frame ->
            val candidate = VkPhysicalDevice(pointers[i], instance)
            val properties = VkPhysicalDeviceProperties.malloc(frame)
            vkGetPhysicalDeviceProperties(candidate, properties)
            val name = properties.deviceNameString()
            if (deviceIndex != null && i != deviceIndex) return@use
            val reason = unsupportedReason(frame, candidate, properties)
            if (reason != null) {
                rejected += "$name ($reason)"
                return@use
            }
            if (surface != VK_NULL_HANDLE && !hasDeviceExtension(candidate, VK_KHR_SWAPCHAIN_EXTENSION_NAME)) {
                rejected += "$name (no swapchain)"
                return@use
            }
            val family = graphicsQueueFamily(frame, candidate)
            if (family < 0) {
                rejected += "$name (no graphics queue${if (surface != VK_NULL_HANDLE) " that presents" else ""})"
                return@use
            }
            var score = when (properties.deviceType()) {
                VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU -> 4
                VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU -> 3
                VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU -> 2
                VK_PHYSICAL_DEVICE_TYPE_CPU -> 1
                else -> 0
            }
            if (preferred != null && name.lowercase().contains(preferred)) score += 100
            if (best == null || score > best.third) best = Triple(candidate, family, score)
        }
        require(deviceIndex == null || deviceIndex in 0 until pointers.capacity()) {
            "There is no Vulkan device $deviceIndex; the driver lists ${pointers.capacity()}."
        }
        val chosen = best ?: throw IllegalStateException(
            if (deviceIndex != null) "The Vulkan device $deviceIndex cannot be used: ${rejected.joinToString()}."
            else "No Vulkan 1.3 device with dynamic rendering is available. Rejected: ${rejected.ifEmpty { listOf("none found") }}.",
        )
        return chosen.first to chosen.second
    }

    private fun hasDeviceExtension(physical: VkPhysicalDevice, name: String): Boolean = MemoryStack.stackPush().use { stack ->
        val count = stack.mallocInt(1)
        check(vkEnumerateDeviceExtensionProperties(physical, null as ByteBuffer?, count, null), "vkEnumerateDeviceExtensionProperties")
        // Desktop GPUs list around 250 extensions of 260 bytes each, more than the LWJGL stack holds.
        VkExtensionProperties.malloc(count[0]).use { properties ->
            check(vkEnumerateDeviceExtensionProperties(physical, null as ByteBuffer?, count, properties), "vkEnumerateDeviceExtensionProperties")
            properties.any { it.extensionNameString() == name }
        }
    }

    private fun graphicsQueueFamily(stack: MemoryStack, physical: VkPhysicalDevice): Int {
        val count = stack.mallocInt(1)
        vkGetPhysicalDeviceQueueFamilyProperties(physical, count, null)
        val families = VkQueueFamilyProperties.malloc(count[0], stack)
        vkGetPhysicalDeviceQueueFamilyProperties(physical, count, families)
        val supported = stack.mallocInt(1)
        for (index in 0 until families.capacity()) {
            if (families[index].queueFlags() and VK_QUEUE_GRAPHICS_BIT == 0) continue
            if (surface != VK_NULL_HANDLE) {
                check(vkGetPhysicalDeviceSurfaceSupportKHR(physical, index, surface, supported), "vkGetPhysicalDeviceSurfaceSupportKHR")
                if (supported[0] == VK_FALSE) continue
            }
            return index
        }
        return -1
    }

    private fun createDevice(stack: MemoryStack, anisotropy: Boolean, largePoints: Boolean): VkDevice {
        val queueInfo = VkDeviceQueueCreateInfo.calloc(1, stack)
        queueInfo[0].`sType$Default`().queueFamilyIndex(queueFamily).pQueuePriorities(stack.floats(1f))
        val features13 = VkPhysicalDeviceVulkan13Features.calloc(stack).`sType$Default`()
            .dynamicRendering(true).synchronization2(true)
        val features = VkPhysicalDeviceFeatures2.calloc(stack).`sType$Default`().pNext(features13.address())
        features.features().samplerAnisotropy(anisotropy).largePoints(largePoints)
        val extensions = mutableListOf<String>()
        if (surface != VK_NULL_HANDLE) extensions += VK_KHR_SWAPCHAIN_EXTENSION_NAME
        // Implementations layered over other APIs, such as MoltenVK, require the portability subset.
        if (hasDeviceExtension(physicalDevice, PORTABILITY_SUBSET)) extensions += PORTABILITY_SUBSET
        val info = VkDeviceCreateInfo.calloc(stack).`sType$Default`().pNext(features.address())
            .pQueueCreateInfos(queueInfo)
            .ppEnabledExtensionNames(strings(stack, extensions))
        val pointer = stack.mallocPointer(1)
        check(vkCreateDevice(physicalDevice, info, null, pointer), "vkCreateDevice")
        return VkDevice(pointer[0], physicalDevice, info)
    }

    private fun chooseDepthFormat(): Pair<Int, Boolean> = MemoryStack.stackPush().use { stack ->
        val properties = VkFormatProperties.malloc(stack)
        for ((format, stencil) in listOf(
            VK_FORMAT_D32_SFLOAT to false, VK_FORMAT_D24_UNORM_S8_UINT to true, VK_FORMAT_D16_UNORM to false,
        )) {
            vkGetPhysicalDeviceFormatProperties(physicalDevice, format, properties)
            if (properties.optimalTilingFeatures() and VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT != 0) {
                return@use format to stencil
            }
        }
        throw IllegalStateException("The Vulkan device supports no depth format.")
    }

    private fun createSetLayout(stack: MemoryStack, type: Int, stages: Int, count: Int = 1): Long {
        val binding = VkDescriptorSetLayoutBinding.calloc(count, stack)
        for (i in 0 until count) binding[i].binding(i).descriptorType(type).descriptorCount(1).stageFlags(stages)
        val info = VkDescriptorSetLayoutCreateInfo.calloc(stack).`sType$Default`().pBindings(binding)
        val pointer = stack.mallocLong(1)
        check(vkCreateDescriptorSetLayout(device, info, null, pointer), "vkCreateDescriptorSetLayout")
        return pointer[0]
    }

    private fun createAttachments() {
        val usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT or VK_IMAGE_USAGE_TRANSFER_SRC_BIT or VK_IMAGE_USAGE_TRANSFER_DST_BIT
        colorImage = createImage(drawingBufferWidth, drawingBufferHeight, 1, COLOR_FORMAT, usage, VK_IMAGE_ASPECT_COLOR_BIT)
        var depthAspect = VK_IMAGE_ASPECT_DEPTH_BIT
        if (depthHasStencil) depthAspect = depthAspect or VK_IMAGE_ASPECT_STENCIL_BIT
        depthImage = createImage(drawingBufferWidth, drawingBufferHeight, 1, depthFormat, VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT, depthAspect)
        colorLayout = VK_IMAGE_LAYOUT_UNDEFINED
        depthLayout = VK_IMAGE_LAYOUT_UNDEFINED
        contentValid = false
    }

    // Memory.

    private class Buffer(val handle: Long, val memory: Long, val size: Long, val mapped: Long)

    /** An image with [layers] array layers, six for cube images, whose [view] covers every level and layer. */
    private class Image(val handle: Long, val memory: Long, val view: Long, val aspect: Int, val levels: Int, val layers: Int = 1) {
        companion object {
            val NONE = Image(VK_NULL_HANDLE, VK_NULL_HANDLE, VK_NULL_HANDLE, 0, 0)
        }
    }

    private open class Texture(val image: Image)

    /** A cube texture that full-screen passes draw into, one face and level at a time. */
    private class CubeTarget(image: Image, val size: Int) : Texture(image) {
        /** Two-dimensional views of single faces and levels, by `face * 32 + level`. */
        val faceViews = mutableMapOf<Int, Long>()
    }

    /**
     * A render target. Between passes its color image, and its depth image when [sampleDepth] is set, wait in
     * `SHADER_READ_ONLY_OPTIMAL` so that draws can sample them; otherwise the depth image stays an attachment.
     */
    private class RenderTarget(
        val color: Image, val depth: Image, val format: Int, val width: Int, val height: Int, val sampleDepth: Boolean,
        depthView: Long,
    ) {
        val colorTexture = Texture(color)

        /** The depth image through a view of its depth aspect only, as samplers require. */
        val depthTexture: Texture? = if (sampleDepth) {
            Texture(Image(depth.handle, VK_NULL_HANDLE, depthView, VK_IMAGE_ASPECT_DEPTH_BIT, 1))
        } else {
            null
        }

        val depthIdleLayout = if (sampleDepth) VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL else VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL
    }

    private class Pipeline(val handle: Long)

    private class UniformSlice(val set: Long, val offset: Int)

    private fun memoryType(typeBits: Int, required: Int, preferred: Int = 0): Int {
        for (wanted in listOf(required or preferred, required)) {
            for (i in 0 until memoryProperties.memoryTypeCount()) {
                if (typeBits and (1 shl i) != 0 && memoryProperties.memoryTypes(i).propertyFlags() and wanted == wanted) return i
            }
        }
        throw IllegalStateException("The Vulkan device has no memory type with properties $required.")
    }

    private fun createBuffer(size: Long, usage: Int, hostVisible: Boolean): Buffer = MemoryStack.stackPush().use { stack ->
        val info = VkBufferCreateInfo.calloc(stack).`sType$Default`().size(max(size, 4L)).usage(usage)
            .sharingMode(VK_SHARING_MODE_EXCLUSIVE)
        val pointer = stack.mallocLong(1)
        check(vkCreateBuffer(device, info, null, pointer), "vkCreateBuffer")
        val handle = pointer[0]
        val requirements = VkMemoryRequirements.malloc(stack)
        vkGetBufferMemoryRequirements(device, handle, requirements)
        val type = if (hostVisible) {
            memoryType(requirements.memoryTypeBits(), VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT or VK_MEMORY_PROPERTY_HOST_COHERENT_BIT, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)
        } else {
            memoryType(requirements.memoryTypeBits(), VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)
        }
        val allocation = VkMemoryAllocateInfo.calloc(stack).`sType$Default`().allocationSize(requirements.size()).memoryTypeIndex(type)
        check(vkAllocateMemory(device, allocation, null, pointer), "vkAllocateMemory")
        val memory = pointer[0]
        check(vkBindBufferMemory(device, handle, memory, 0), "vkBindBufferMemory")
        var mapped = MemoryUtil.NULL
        if (hostVisible) {
            val address = stack.mallocPointer(1)
            check(vkMapMemory(device, memory, 0, VK_WHOLE_SIZE, 0, address), "vkMapMemory")
            mapped = address[0]
        }
        Buffer(handle, memory, size, mapped)
    }

    private fun freeBuffer(buffer: Buffer) {
        vkDestroyBuffer(device, buffer.handle, null)
        vkFreeMemory(device, buffer.memory, null)
    }

    private fun createImage(
        width: Int, height: Int, levels: Int, format: Int, usage: Int, aspect: Int, cube: Boolean = false,
    ): Image = MemoryStack.stackPush().use { stack ->
        val layers = if (cube) 6 else 1
        val info = VkImageCreateInfo.calloc(stack).`sType$Default`().imageType(VK_IMAGE_TYPE_2D).format(format)
            .flags(if (cube) VK_IMAGE_CREATE_CUBE_COMPATIBLE_BIT else 0).mipLevels(levels).arrayLayers(layers).samples(VK_SAMPLE_COUNT_1_BIT).tiling(VK_IMAGE_TILING_OPTIMAL)
            .usage(usage).sharingMode(VK_SHARING_MODE_EXCLUSIVE).initialLayout(VK_IMAGE_LAYOUT_UNDEFINED)
        info.extent().set(width, height, 1)
        val pointer = stack.mallocLong(1)
        check(vkCreateImage(device, info, null, pointer), "vkCreateImage")
        val handle = pointer[0]
        val requirements = VkMemoryRequirements.malloc(stack)
        vkGetImageMemoryRequirements(device, handle, requirements)
        val allocation = VkMemoryAllocateInfo.calloc(stack).`sType$Default`().allocationSize(requirements.size())
            .memoryTypeIndex(memoryType(requirements.memoryTypeBits(), VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT))
        check(vkAllocateMemory(device, allocation, null, pointer), "vkAllocateMemory")
        val memory = pointer[0]
        check(vkBindImageMemory(device, handle, memory, 0), "vkBindImageMemory")
        val viewInfo = VkImageViewCreateInfo.calloc(stack).`sType$Default`().image(handle)
            .viewType(if (cube) VK_IMAGE_VIEW_TYPE_CUBE else VK_IMAGE_VIEW_TYPE_2D).format(format)
        viewInfo.subresourceRange().aspectMask(aspect).baseMipLevel(0).levelCount(levels).baseArrayLayer(0).layerCount(layers)
        check(vkCreateImageView(device, viewInfo, null, pointer), "vkCreateImageView")
        Image(handle, memory, pointer[0], aspect, levels, layers)
    }

    private fun freeImage(image: Image) {
        if (image.handle == VK_NULL_HANDLE) return
        vkDestroyImageView(device, image.view, null)
        vkDestroyImage(device, image.handle, null)
        vkFreeMemory(device, image.memory, null)
    }

    /** Runs [action] once the GPU has finished every command recorded so far, including the current frame. */
    private fun destroyLater(action: () -> Unit) {
        val serial = if (recording) submitted + 1 else submitted
        if (serial <= completed) action() else garbage.addLast(serial to action)
    }

    private fun collectGarbage() {
        while (garbage.isNotEmpty() && garbage.first().first <= completed) garbage.removeFirst().second()
    }

    // Descriptors.

    private fun allocateSet(layout: Long): Long = MemoryStack.stackPush().use { stack ->
        val pointer = stack.mallocLong(1)
        for (pool in descriptorPools.asReversed()) {
            val info = VkDescriptorSetAllocateInfo.calloc(stack).`sType$Default`().descriptorPool(pool).pSetLayouts(stack.longs(layout))
            if (vkAllocateDescriptorSets(device, info, pointer) == VK_SUCCESS) {
                setPools[pointer[0]] = pool
                return@use pointer[0]
            }
        }
        val sizes = VkDescriptorPoolSize.calloc(2, stack)
        sizes[0].type(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC).descriptorCount(SETS_PER_POOL)
        sizes[1].type(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(SETS_PER_POOL * VulkanContext.TEXTURE_BINDINGS)
        val poolInfo = VkDescriptorPoolCreateInfo.calloc(stack).`sType$Default`()
            .flags(VK_DESCRIPTOR_POOL_CREATE_FREE_DESCRIPTOR_SET_BIT).maxSets(SETS_PER_POOL).pPoolSizes(sizes)
        check(vkCreateDescriptorPool(device, poolInfo, null, pointer), "vkCreateDescriptorPool")
        val pool = pointer[0]
        descriptorPools += pool
        val info = VkDescriptorSetAllocateInfo.calloc(stack).`sType$Default`().descriptorPool(pool).pSetLayouts(stack.longs(layout))
        check(vkAllocateDescriptorSets(device, info, pointer), "vkAllocateDescriptorSets")
        setPools[pointer[0]] = pool
        pointer[0]
    }

    private fun freeSet(set: Long) {
        val pool = setPools.remove(set) ?: return
        MemoryStack.stackPush().use { stack -> vkFreeDescriptorSets(device, pool, stack.longs(set)) }
    }

    /** Returns the descriptor set that binds [bindings] in order, creating it on first use. */
    private fun textureSet(bindings: List<VulkanContext.TextureBinding>): Long = textureSets.getOrPut(bindings) {
        require(bindings.size == VulkanContext.TEXTURE_BINDINGS) { "Draws bind ${VulkanContext.TEXTURE_BINDINGS} textures." }
        val set = allocateSet(samplerLayout)
        MemoryStack.stackPush().use { stack ->
            val write = VkWriteDescriptorSet.calloc(bindings.size, stack)
            bindings.forEachIndexed { index, binding ->
                val imageInfo = VkDescriptorImageInfo.calloc(1, stack)
                imageInfo[0].sampler(binding.sampler as Long).imageView((binding.texture as Texture).image.view)
                    .imageLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
                write[index].`sType$Default`().dstSet(set).dstBinding(index).descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                    .descriptorCount(1).pImageInfo(imageInfo)
            }
            vkUpdateDescriptorSets(device, write, null)
        }
        set
    }

    // Frames.

    private inner class UniformChunk {
        val buffer = createBuffer(UNIFORM_CHUNK_BYTES + MAX_UNIFORM_BLOCK_BYTES, VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT, hostVisible = true)
        val set = allocateSet(uniformLayout).also { set ->
            MemoryStack.stackPush().use { stack ->
                val bufferInfo = VkDescriptorBufferInfo.calloc(1, stack)
                bufferInfo[0].buffer(buffer.handle).offset(0).range(MAX_UNIFORM_BLOCK_BYTES)
                val write = VkWriteDescriptorSet.calloc(1, stack)
                write[0].`sType$Default`().dstSet(set).dstBinding(0).descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC)
                    .descriptorCount(1).pBufferInfo(bufferInfo)
                vkUpdateDescriptorSets(device, write, null)
            }
        }
    }

    private inner class Slot {
        val commandBuffer: VkCommandBuffer
        val fence: Long
        val acquired: Long
        var serial = 0L
        val chunks = mutableListOf<UniformChunk>()
        var chunk = 0
        var offset = 0

        init {
            MemoryStack.stackPush().use { stack ->
                val info = VkCommandBufferAllocateInfo.calloc(stack).`sType$Default`().commandPool(commandPool)
                    .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1)
                val pointer = stack.mallocPointer(1)
                check(vkAllocateCommandBuffers(device, info, pointer), "vkAllocateCommandBuffers")
                commandBuffer = VkCommandBuffer(pointer[0], device)
                val handle = stack.mallocLong(1)
                val fenceInfo = VkFenceCreateInfo.calloc(stack).`sType$Default`().flags(VK_FENCE_CREATE_SIGNALED_BIT)
                check(vkCreateFence(device, fenceInfo, null, handle), "vkCreateFence")
                fence = handle[0]
                val semaphoreInfo = VkSemaphoreCreateInfo.calloc(stack).`sType$Default`()
                check(vkCreateSemaphore(device, semaphoreInfo, null, handle), "vkCreateSemaphore")
                acquired = handle[0]
            }
        }
    }

    private val slot: Slot get() = slots[slotIndex]

    private fun beginCommands() {
        check(!disposed) { "The Vulkan context has been disposed." }
        if (recording) return
        val current = slot
        check(vkWaitForFences(device, current.fence, true, -1L), "vkWaitForFences")
        completed = max(completed, current.serial)
        collectGarbage()
        check(vkResetFences(device, current.fence), "vkResetFences")
        check(vkResetCommandBuffer(current.commandBuffer, 0), "vkResetCommandBuffer")
        MemoryStack.stackPush().use { stack ->
            val info = VkCommandBufferBeginInfo.calloc(stack).`sType$Default`().flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)
            check(vkBeginCommandBuffer(current.commandBuffer, info), "vkBeginCommandBuffer")
        }
        current.chunk = 0
        current.offset = 0
        recording = true
        boundPipeline = VK_NULL_HANDLE
    }

    private fun beginRendering() {
        beginCommands()
        if (rendering) return
        val commands = slot.commandBuffer
        val current = target
        val colorAttachment = current?.color ?: colorImage
        val depthAttachment = current?.depth ?: depthImage
        MemoryStack.stackPush().use { stack ->
            if (current == null) {
                barrier(stack, commands, colorImage, if (contentValid) colorLayout else VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
                barrier(stack, commands, depthImage, if (contentValid) depthLayout else VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
            } else {
                barrier(stack, commands, current.color, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
                barrier(stack, commands, current.depth, current.depthIdleLayout, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
            }
            // Render targets always keep their contents; the frame starts cleared.
            val load = if (current != null || contentValid) VK_ATTACHMENT_LOAD_OP_LOAD else VK_ATTACHMENT_LOAD_OP_CLEAR
            val color = VkRenderingAttachmentInfo.calloc(1, stack)
            color[0].`sType$Default`().imageView(colorAttachment.view).imageLayout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
                .loadOp(load).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
            color[0].clearValue().color().float32(0, 0f).float32(1, 0f).float32(2, 0f).float32(3, 0f)
            val depth = VkRenderingAttachmentInfo.calloc(stack).`sType$Default`().imageView(depthAttachment.view)
                .imageLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL).loadOp(load).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
            depth.clearValue().depthStencil().depth(1f).stencil(0)
            val info = VkRenderingInfo.calloc(stack).`sType$Default`().layerCount(1)
                .pColorAttachments(color).pDepthAttachment(depth)
            if (depthHasStencil) info.pStencilAttachment(depth)
            info.renderArea().offset().set(0, 0)
            info.renderArea().extent().set(targetWidth, targetHeight)
            vkCmdBeginRendering(commands, info)
        }
        if (current == null) {
            colorLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL
            depthLayout = VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL
            contentValid = true
        }
        rendering = true
        boundPipeline = VK_NULL_HANDLE
        applyViewport()
        applyScissor()
    }

    /** Ends the current pass, returning the images of a render target to the layouts that draws sample. */
    private fun endRendering() {
        if (!rendering) return
        val commands = slot.commandBuffer
        vkCmdEndRendering(commands)
        rendering = false
        val current = target ?: return
        MemoryStack.stackPush().use { stack ->
            barrier(stack, commands, current.color, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
            if (current.sampleDepth) {
                barrier(stack, commands, current.depth, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
            }
        }
    }

    /** Submits the commands recorded so far, so that work submitted next runs after them. The frame stays open. */
    private fun flushFrame() {
        if (!recording) return
        val wasValid = contentValid
        submit()
        contentValid = wasValid
    }

    /** Submits the current commands, waiting for [wait] and signaling [signal] when they are not null handles. */
    private fun submit(wait: Long = VK_NULL_HANDLE, signal: Long = VK_NULL_HANDLE) {
        if (!recording) return
        endRendering()
        val current = slot
        check(vkEndCommandBuffer(current.commandBuffer), "vkEndCommandBuffer")
        MemoryStack.stackPush().use { stack ->
            val commandInfo = VkCommandBufferSubmitInfo.calloc(1, stack)
            commandInfo[0].`sType$Default`().commandBuffer(current.commandBuffer)
            val info = VkSubmitInfo2.calloc(1, stack)
            info[0].`sType$Default`().pCommandBufferInfos(commandInfo)
            if (wait != VK_NULL_HANDLE) {
                val waitInfo = VkSemaphoreSubmitInfo.calloc(1, stack)
                waitInfo[0].`sType$Default`().semaphore(wait).stageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)
                info[0].pWaitSemaphoreInfos(waitInfo)
            }
            if (signal != VK_NULL_HANDLE) {
                val signalInfo = VkSemaphoreSubmitInfo.calloc(1, stack)
                signalInfo[0].`sType$Default`().semaphore(signal).stageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)
                info[0].pSignalSemaphoreInfos(signalInfo)
            }
            check(vkQueueSubmit2(queue, info, current.fence), "vkQueueSubmit2")
        }
        submitted++
        current.serial = submitted
        recording = false
        slotIndex = (slotIndex + 1) % slots.size
    }

    private fun waitIdle() {
        submit()
        check(vkDeviceWaitIdle(device), "vkDeviceWaitIdle")
        completed = submitted
        collectGarbage()
    }

    /** Records a full barrier that moves all levels of [image] from [from] to [to]. */
    private fun barrier(stack: MemoryStack, commands: VkCommandBuffer, image: Image, from: Int, to: Int, level: Int = 0, levels: Int = image.levels) {
        barrier(stack, commands, image.handle, image.aspect, from, to, level, levels, 0, image.layers)
    }

    private fun barrier(
        stack: MemoryStack, commands: VkCommandBuffer, image: Long, aspect: Int, from: Int, to: Int, level: Int, levels: Int,
        layer: Int = 0, layers: Int = 1,
    ) {
        val barrier = VkImageMemoryBarrier2.calloc(1, stack)
        barrier[0].`sType$Default`()
            .srcStageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT).srcAccessMask(VK_ACCESS_2_MEMORY_WRITE_BIT)
            .dstStageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT).dstAccessMask(VK_ACCESS_2_MEMORY_READ_BIT or VK_ACCESS_2_MEMORY_WRITE_BIT)
            .oldLayout(from).newLayout(to)
            .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
            .image(image)
        barrier[0].subresourceRange().aspectMask(aspect).baseMipLevel(level).levelCount(levels).baseArrayLayer(layer).layerCount(layers)
        val dependency = VkDependencyInfo.calloc(stack).`sType$Default`().pImageMemoryBarriers(barrier)
        vkCmdPipelineBarrier2(commands, dependency)
    }

    /** Records commands with [record] into a separate command buffer, submits it and waits for it. */
    private fun immediate(record: (MemoryStack, VkCommandBuffer) -> Unit) = MemoryStack.stackPush().use { stack ->
        val info = VkCommandBufferAllocateInfo.calloc(stack).`sType$Default`().commandPool(commandPool)
            .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1)
        val pointer = stack.mallocPointer(1)
        check(vkAllocateCommandBuffers(device, info, pointer), "vkAllocateCommandBuffers")
        val commands = VkCommandBuffer(pointer[0], device)
        val fence = stack.mallocLong(1)
        check(vkCreateFence(device, VkFenceCreateInfo.calloc(stack).`sType$Default`(), null, fence), "vkCreateFence")
        try {
            val begin = VkCommandBufferBeginInfo.calloc(stack).`sType$Default`().flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)
            check(vkBeginCommandBuffer(commands, begin), "vkBeginCommandBuffer")
            record(stack, commands)
            check(vkEndCommandBuffer(commands), "vkEndCommandBuffer")
            val commandInfo = VkCommandBufferSubmitInfo.calloc(1, stack)
            commandInfo[0].`sType$Default`().commandBuffer(commands)
            val submit = VkSubmitInfo2.calloc(1, stack)
            submit[0].`sType$Default`().pCommandBufferInfos(commandInfo)
            check(vkQueueSubmit2(queue, submit, fence[0]), "vkQueueSubmit2")
            check(vkWaitForFences(device, fence[0], true, -1L), "vkWaitForFences")
        } finally {
            vkDestroyFence(device, fence[0], null)
            vkFreeCommandBuffers(device, commandPool, commands)
        }
    }

    // VulkanContext.

    override fun resizeDrawingBuffer(width: Int, height: Int) {
        require(width > 0 && height > 0) { "The drawing buffer must have a positive size." }
        if (width == drawingBufferWidth && height == drawingBufferHeight) return
        waitIdle()
        freeImage(colorImage)
        freeImage(depthImage)
        drawingBufferWidth = width
        drawingBufferHeight = height
        createAttachments()
        if (target == null) resetViewport()
    }

    override fun createVertexBuffer(data: FloatArray): Any {
        val buffer = createBuffer(data.size * 4L, VK_BUFFER_USAGE_VERTEX_BUFFER_BIT, hostVisible = true)
        MemoryUtil.memFloatBuffer(buffer.mapped, data.size).put(data)
        return buffer
    }

    override fun createIndexBuffer(data: IntArray): Any {
        val buffer = createBuffer(data.size * 4L, VK_BUFFER_USAGE_INDEX_BUFFER_BIT, hostVisible = true)
        MemoryUtil.memIntBuffer(buffer.mapped, data.size).put(data)
        return buffer
    }

    override fun destroyBuffer(buffer: Any) {
        val handle = buffer as Buffer
        destroyLater { freeBuffer(handle) }
    }

    override fun decodeImage(image: Any, flipY: Boolean): VulkanContext.DecodedImage? {
        if (image !is BufferedImage) return null
        val width = image.width
        val height = image.height
        val argb = image.getRGB(0, 0, width, height, null, 0, width)
        val rgba = ByteArray(width * height * 4)
        for (row in 0 until height) {
            val sourceRow = if (flipY) height - 1 - row else row
            for (column in 0 until width) {
                val pixel = argb[sourceRow * width + column]
                val o = (row * width + column) * 4
                rgba[o] = (pixel shr 16).toByte()
                rgba[o + 1] = (pixel shr 8).toByte()
                rgba[o + 2] = pixel.toByte()
                rgba[o + 3] = (pixel ushr 24).toByte()
            }
        }
        return VulkanContext.DecodedImage(width, height, rgba)
    }

    override fun createTexture(width: Int, height: Int, rgba: ByteArray, srgb: Boolean, mipmaps: Boolean): Any {
        require(width > 0 && height > 0 && rgba.size >= width * height * 4) { "The texture data does not match its size." }
        val format = if (srgb) VK_FORMAT_R8G8B8A8_SRGB else VK_FORMAT_R8G8B8A8_UNORM
        return uploadTexture(width, height, format, 4, mipmaps) { it.put(rgba, 0, width * height * 4) }
    }

    override fun createHalfFloatTexture(width: Int, height: Int, rgba: ShortArray, mipmaps: Boolean): Any {
        require(width > 0 && height > 0 && rgba.size >= width * height * 4) { "The texture data does not match its size." }
        return uploadTexture(width, height, HALF_FLOAT_FORMAT, 8, mipmaps) { it.asShortBuffer().put(rgba, 0, width * height * 4) }
    }

    /** Creates a sampled image and fills its first level with [fill], which writes [texelBytes] per texel. */
    private fun uploadTexture(width: Int, height: Int, format: Int, texelBytes: Int, mipmaps: Boolean, fill: (ByteBuffer) -> Unit): Any {
        val levels = if (mipmaps) 32 - Integer.numberOfLeadingZeros(max(width, height)) else 1
        val bytes = width * height * texelBytes
        val usage = VK_IMAGE_USAGE_SAMPLED_BIT or VK_IMAGE_USAGE_TRANSFER_DST_BIT or VK_IMAGE_USAGE_TRANSFER_SRC_BIT
        val image = createImage(width, height, levels, format, usage, VK_IMAGE_ASPECT_COLOR_BIT)
        val staging = createBuffer(bytes.toLong(), VK_BUFFER_USAGE_TRANSFER_SRC_BIT, hostVisible = true)
        try {
            fill(MemoryUtil.memByteBuffer(staging.mapped, bytes))
            immediate { stack, commands ->
                barrier(stack, commands, image, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
                val region = VkBufferImageCopy.calloc(1, stack)
                region[0].imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1)
                region[0].imageExtent().set(width, height, 1)
                vkCmdCopyBufferToImage(commands, staging.handle, image.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region)
                // Generate each level by halving the previous one with a linear blit.
                var levelWidth = width
                var levelHeight = height
                for (level in 1 until levels) {
                    barrier(stack, commands, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, level - 1, 1)
                    val nextWidth = max(1, levelWidth / 2)
                    val nextHeight = max(1, levelHeight / 2)
                    val blit = VkImageBlit.calloc(1, stack)
                    blit[0].srcSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(level - 1).baseArrayLayer(0).layerCount(1)
                    blit[0].srcOffsets(1).set(levelWidth, levelHeight, 1)
                    blit[0].dstSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(level).baseArrayLayer(0).layerCount(1)
                    blit[0].dstOffsets(1).set(nextWidth, nextHeight, 1)
                    vkCmdBlitImage(
                        commands, image.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                        blit, VK_FILTER_LINEAR,
                    )
                    barrier(stack, commands, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, level - 1, 1)
                    levelWidth = nextWidth
                    levelHeight = nextHeight
                }
                barrier(stack, commands, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, levels - 1, 1)
            }
        } finally {
            freeBuffer(staging)
        }
        return Texture(image)
    }

    override fun destroyTexture(texture: Any) {
        val handle = texture as Texture
        val sets = textureSets.keys.filter { key -> key.any { it.texture === handle } }.map { textureSets.remove(it)!! }
        destroyLater {
            sets.forEach(::freeSet)
            if (handle is CubeTarget) handle.faceViews.values.forEach { vkDestroyImageView(device, it, null) }
            freeImage(handle.image)
        }
    }

    override fun createCubeTarget(size: Int, levels: Int): Any {
        require(size > 0 && levels in 1..(32 - Integer.numberOfLeadingZeros(size))) { "Invalid cube target size or levels." }
        val usage = VK_IMAGE_USAGE_SAMPLED_BIT or VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT or
            VK_IMAGE_USAGE_TRANSFER_SRC_BIT or VK_IMAGE_USAGE_TRANSFER_DST_BIT
        val image = createImage(size, size, levels, HALF_FLOAT_FORMAT, usage, VK_IMAGE_ASPECT_COLOR_BIT, cube = true)
        immediate { stack, commands ->
            barrier(stack, commands, image, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
            val range = VkImageSubresourceRange.calloc(1, stack)
            range[0].aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).baseMipLevel(0).levelCount(levels).baseArrayLayer(0).layerCount(6)
            vkCmdClearColorImage(commands, image.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VkClearColorValue.calloc(stack), range)
            barrier(stack, commands, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
        }
        return CubeTarget(image, size)
    }

    override fun renderCubeFace(pass: VulkanContext.CubeFacePass) {
        val target = pass.target as CubeTarget
        require(pass.face in 0 until 6 && pass.level in 0 until target.image.levels) { "Invalid cube face or level." }
        require(pass.constants.size <= VulkanContext.PUSH_CONSTANT_FLOATS) { "Too many push constants." }
        require(pass.textures.none { it.texture === target }) { "A pass cannot sample the cube it draws into." }
        val size = max(1, target.size shr pass.level)
        val view = target.faceViews.getOrPut(pass.face * 32 + pass.level) {
            MemoryStack.stackPush().use { stack ->
                val info = VkImageViewCreateInfo.calloc(stack).`sType$Default`().image(target.image.handle)
                    .viewType(VK_IMAGE_VIEW_TYPE_2D).format(HALF_FLOAT_FORMAT)
                info.subresourceRange().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).baseMipLevel(pass.level).levelCount(1)
                    .baseArrayLayer(pass.face).layerCount(1)
                val pointer = stack.mallocLong(1)
                check(vkCreateImageView(device, info, null, pointer), "vkCreateImageView")
                pointer[0]
            }
        }
        val set = textureSet(pass.textures)
        val pipeline = (pass.pipeline as Pipeline).handle
        val image = target.image.handle
        // The sources may be render targets that the open frame draws into: run those draws first.
        flushFrame()
        immediate { stack, commands ->
            barrier(
                stack, commands, image, VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, pass.level, 1, pass.face, 1,
            )
            val color = VkRenderingAttachmentInfo.calloc(1, stack)
            color[0].`sType$Default`().imageView(view).imageLayout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
                .loadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
            val info = VkRenderingInfo.calloc(stack).`sType$Default`().layerCount(1).pColorAttachments(color)
            info.renderArea().extent().set(size, size)
            vkCmdBeginRendering(commands, info)
            vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline)
            // Without the flip of frame draws, the bottom of clip space is the first row of the face, as in OpenGL.
            val viewportValue = VkViewport.calloc(1, stack)
            viewportValue[0].x(0f).y(0f).width(size.toFloat()).height(size.toFloat()).minDepth(0f).maxDepth(1f)
            vkCmdSetViewport(commands, 0, viewportValue)
            val rect = VkRect2D.calloc(1, stack)
            rect[0].extent().set(size, size)
            vkCmdSetScissor(commands, 0, rect)
            vkCmdSetCullMode(commands, VK_CULL_MODE_NONE)
            vkCmdSetFrontFace(commands, VK_FRONT_FACE_COUNTER_CLOCKWISE)
            vkCmdSetDepthTestEnable(commands, false)
            vkCmdSetDepthWriteEnable(commands, false)
            vkCmdSetDepthCompareOp(commands, VK_COMPARE_OP_ALWAYS)
            vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout, 2, stack.longs(set), null)
            val constants = stack.callocFloat(VulkanContext.PUSH_CONSTANT_FLOATS)
            constants.put(pass.constants).rewind()
            vkCmdPushConstants(commands, pipelineLayout, PUSH_CONSTANT_STAGES, 0, constants)
            vkCmdDraw(commands, 3, 1, 0, 0)
            vkCmdEndRendering(commands)
            barrier(
                stack, commands, image, VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
                VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, pass.level, 1, pass.face, 1,
            )
        }
    }

    override fun generateCubeMipmaps(target: Any) {
        val cube = target as CubeTarget
        val image = cube.image
        immediate { stack, commands ->
            var size = cube.size
            for (level in 1 until image.levels) {
                val next = max(1, size / 2)
                barrier(stack, commands, image, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, level - 1, 1)
                barrier(stack, commands, image, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, level, 1)
                val blit = VkImageBlit.calloc(1, stack)
                blit[0].srcSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(level - 1).baseArrayLayer(0).layerCount(6)
                blit[0].srcOffsets(1).set(size, size, 1)
                blit[0].dstSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(level).baseArrayLayer(0).layerCount(6)
                blit[0].dstOffsets(1).set(next, next, 1)
                vkCmdBlitImage(
                    commands, image.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                    blit, VK_FILTER_LINEAR,
                )
                barrier(stack, commands, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, level - 1, 1)
                barrier(stack, commands, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, level, 1)
                size = next
            }
        }
    }

    override fun createRenderTarget(width: Int, height: Int, format: VulkanContext.RenderTargetFormat, sampleDepth: Boolean): Any {
        require(width > 0 && height > 0) { "A render target must have a positive size." }
        val colorFormat = when (format) {
            VulkanContext.RenderTargetFormat.RGBA8 -> COLOR_FORMAT
            VulkanContext.RenderTargetFormat.RGBA16F -> HALF_FLOAT_FORMAT
            VulkanContext.RenderTargetFormat.RGBA32F -> FLOAT_FORMAT
        }
        val colorUsage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT or VK_IMAGE_USAGE_SAMPLED_BIT or
            VK_IMAGE_USAGE_TRANSFER_SRC_BIT or VK_IMAGE_USAGE_TRANSFER_DST_BIT
        val color = createImage(width, height, 1, colorFormat, colorUsage, VK_IMAGE_ASPECT_COLOR_BIT)
        var depthAspect = VK_IMAGE_ASPECT_DEPTH_BIT
        if (depthHasStencil) depthAspect = depthAspect or VK_IMAGE_ASPECT_STENCIL_BIT
        var depthUsage = VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT or VK_IMAGE_USAGE_TRANSFER_DST_BIT
        if (sampleDepth) depthUsage = depthUsage or VK_IMAGE_USAGE_SAMPLED_BIT
        val depth = createImage(width, height, 1, depthFormat, depthUsage, depthAspect)
        var depthView = VK_NULL_HANDLE
        if (sampleDepth) MemoryStack.stackPush().use { stack ->
            val info = VkImageViewCreateInfo.calloc(stack).`sType$Default`().image(depth.handle)
                .viewType(VK_IMAGE_VIEW_TYPE_2D).format(depthFormat)
            info.subresourceRange().aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT).baseMipLevel(0).levelCount(1).baseArrayLayer(0).layerCount(1)
            val pointer = stack.mallocLong(1)
            check(vkCreateImageView(device, info, null, pointer), "vkCreateImageView")
            depthView = pointer[0]
        }
        val result = RenderTarget(color, depth, colorFormat, width, height, sampleDepth, depthView)
        immediate { stack, commands ->
            barrier(stack, commands, color, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
            val colorRange = VkImageSubresourceRange.calloc(1, stack)
            colorRange[0].aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).baseMipLevel(0).levelCount(1).baseArrayLayer(0).layerCount(1)
            vkCmdClearColorImage(commands, color.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VkClearColorValue.calloc(stack), colorRange)
            barrier(stack, commands, color, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
            barrier(stack, commands, depth, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
            val depthRange = VkImageSubresourceRange.calloc(1, stack)
            depthRange[0].aspectMask(depthAspect).baseMipLevel(0).levelCount(1).baseArrayLayer(0).layerCount(1)
            val depthValue = VkClearDepthStencilValue.calloc(stack).depth(1f).stencil(0)
            vkCmdClearDepthStencilImage(commands, depth.handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, depthValue, depthRange)
            barrier(stack, commands, depth, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, result.depthIdleLayout)
        }
        return result
    }

    override fun renderTargetColorTexture(target: Any): Any = (target as RenderTarget).colorTexture

    override fun renderTargetDepthTexture(target: Any): Any? = (target as RenderTarget).depthTexture

    override fun destroyRenderTarget(target: Any) {
        val handle = target as RenderTarget
        if (handle === this.target) setRenderTarget(null)
        val textures = listOfNotNull(handle.colorTexture, handle.depthTexture)
        val sets = textureSets.keys.filter { key -> key.any { it.texture in textures } }.map { textureSets.remove(it)!! }
        destroyLater {
            sets.forEach(::freeSet)
            handle.depthTexture?.let { vkDestroyImageView(device, it.image.view, null) }
            freeImage(handle.color)
            freeImage(handle.depth)
        }
    }

    override fun setRenderTarget(target: Any?) {
        val next = target as RenderTarget?
        if (next !== this.target) {
            endRendering()
            this.target = next
        }
        resetViewport()
        if (rendering) {
            applyViewport()
            applyScissor()
        }
    }

    override fun readRenderTargetPixels(target: Any, x: Int, y: Int, width: Int, height: Int, buffer: FloatArray) {
        val source = target as RenderTarget
        require(x >= 0 && y >= 0 && width >= 0 && height >= 0 && x + width <= source.width && y + height <= source.height) {
            "The rectangle lies outside the render target."
        }
        require(buffer.size >= width * height * 4) { "The buffer is too small." }
        if (width == 0 || height == 0) return
        val texelBytes = when (source.format) {
            FLOAT_FORMAT -> 16
            HALF_FLOAT_FORMAT -> 8
            else -> 4
        }
        val size = width.toLong() * height * texelBytes
        val staging = readback?.takeIf { it.size >= size } ?: run {
            readback?.let { old -> destroyLater { freeBuffer(old) } }
            createBuffer(size, VK_BUFFER_USAGE_TRANSFER_DST_BIT, hostVisible = true).also { readback = it }
        }
        beginCommands()
        // Ending the pass returns the target to its sampling layout.
        endRendering()
        MemoryStack.stackPush().use { stack ->
            val commands = slot.commandBuffer
            barrier(stack, commands, source.color, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
            val region = VkBufferImageCopy.calloc(1, stack)
            region[0].imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1)
            region[0].imageOffset().set(x, y, 0)
            region[0].imageExtent().set(width, height, 1)
            vkCmdCopyImageToBuffer(commands, source.color.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, staging.handle, region)
            barrier(stack, commands, source.color, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
        }
        val submittedSlot = slot
        flushFrame()
        check(vkWaitForFences(device, submittedSlot.fence, true, -1L), "vkWaitForFences")
        completed = max(completed, submittedSlot.serial)
        val values = width * height * 4
        when (texelBytes) {
            16 -> MemoryUtil.memFloatBuffer(staging.mapped, values).get(buffer, 0, values)
            8 -> {
                val halves = MemoryUtil.memShortBuffer(staging.mapped, values)
                for (i in 0 until values) buffer[i] = halfToFloat(halves[i].toInt() and 0xffff)
            }
            else -> {
                val bytes = MemoryUtil.memByteBuffer(staging.mapped, values)
                for (i in 0 until values) buffer[i] = (bytes[i].toInt() and 0xff) / 255f
            }
        }
    }

    override fun getSampler(descriptor: VulkanContext.SamplerDescriptor): Any = samplers.getOrPut(descriptor) {
        MemoryStack.stackPush().use { stack ->
            val mipmaps = LwjglVulkanFormats.usesMipmaps(descriptor.minFilter)
            val anisotropy = min(descriptor.anisotropy.toFloat(), maxAnisotropy)
            val info = VkSamplerCreateInfo.calloc(stack).`sType$Default`()
                .magFilter(LwjglVulkanFormats.magFilter(descriptor.magFilter))
                .minFilter(LwjglVulkanFormats.minFilter(descriptor.minFilter))
                .mipmapMode(LwjglVulkanFormats.mipmapMode(descriptor.minFilter))
                .addressModeU(LwjglVulkanFormats.addressMode(descriptor.wrapS))
                .addressModeV(LwjglVulkanFormats.addressMode(descriptor.wrapT))
                .addressModeW(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                .anisotropyEnable(anisotropyEnabled && anisotropy > 1f).maxAnisotropy(max(1f, anisotropy))
                .minLod(0f).maxLod(if (mipmaps) VK_LOD_CLAMP_NONE else 0f)
                .borderColor(VK_BORDER_COLOR_FLOAT_TRANSPARENT_BLACK)
            val pointer = stack.mallocLong(1)
            check(vkCreateSampler(device, info, null, pointer), "vkCreateSampler")
            pointer[0]
        }
    }

    private fun shaderModule(source: String, vertex: Boolean): Long = shaderModules.getOrPut(source) {
        val code = shaderCompiler.compile(source, vertex, if (vertex) "vertex.glsl" else "fragment.glsl")
        try {
            MemoryStack.stackPush().use { stack ->
                val info = VkShaderModuleCreateInfo.calloc(stack).`sType$Default`().pCode(code)
                val pointer = stack.mallocLong(1)
                check(vkCreateShaderModule(device, info, null, pointer), "vkCreateShaderModule")
                pointer[0]
            }
        } finally {
            MemoryUtil.memFree(code)
        }
    }

    override fun createPipeline(descriptor: VulkanContext.PipelineDescriptor): Any = MemoryStack.stackPush().use { stack ->
        val stages = VkPipelineShaderStageCreateInfo.calloc(2, stack)
        val main = stack.UTF8("main")
        stages[0].`sType$Default`().stage(VK_SHADER_STAGE_VERTEX_BIT).module(shaderModule(descriptor.vertexShader, true)).pName(main)
        stages[1].`sType$Default`().stage(VK_SHADER_STAGE_FRAGMENT_BIT).module(shaderModule(descriptor.fragmentShader, false)).pName(main)

        val bindings = VkVertexInputBindingDescription.calloc(descriptor.vertexBuffers.size, stack)
        val attributeCount = descriptor.vertexBuffers.sumOf { it.attributes.size }
        val attributes = VkVertexInputAttributeDescription.calloc(attributeCount, stack)
        var attributeIndex = 0
        descriptor.vertexBuffers.forEachIndexed { binding, layout ->
            bindings[binding].binding(binding).stride(layout.stride)
                .inputRate(if (layout.perInstance) VK_VERTEX_INPUT_RATE_INSTANCE else VK_VERTEX_INPUT_RATE_VERTEX)
            for (attribute in layout.attributes) {
                attributes[attributeIndex++].location(attribute.location).binding(binding)
                    .format(LwjglVulkanFormats.vertexFormat(attribute.components)).offset(attribute.offset)
            }
        }
        val vertexInput = VkPipelineVertexInputStateCreateInfo.calloc(stack).`sType$Default`()
            .pVertexBindingDescriptions(bindings).pVertexAttributeDescriptions(attributes)
        val inputAssembly = VkPipelineInputAssemblyStateCreateInfo.calloc(stack).`sType$Default`()
            .topology(LwjglVulkanFormats.topology(descriptor.topology))
        val viewportState = VkPipelineViewportStateCreateInfo.calloc(stack).`sType$Default`().viewportCount(1).scissorCount(1)
        val rasterization = VkPipelineRasterizationStateCreateInfo.calloc(stack).`sType$Default`()
            .polygonMode(VK_POLYGON_MODE_FILL).lineWidth(1f)
        val multisample = VkPipelineMultisampleStateCreateInfo.calloc(stack).`sType$Default`()
            .rasterizationSamples(VK_SAMPLE_COUNT_1_BIT)
        val depthStencil = VkPipelineDepthStencilStateCreateInfo.calloc(stack).`sType$Default`()
        val attachment = VkPipelineColorBlendAttachmentState.calloc(1, stack)
        attachment[0].colorWriteMask(
            if (descriptor.colorWrite) VK_COLOR_COMPONENT_R_BIT or VK_COLOR_COMPONENT_G_BIT or VK_COLOR_COMPONENT_B_BIT or VK_COLOR_COMPONENT_A_BIT else 0,
        )
        descriptor.blend?.let { blend ->
            attachment[0].blendEnable(true)
                .colorBlendOp(LwjglVulkanFormats.blendOperation(blend.colorOperation))
                .srcColorBlendFactor(LwjglVulkanFormats.blendFactor(blend.srcColor))
                .dstColorBlendFactor(LwjglVulkanFormats.blendFactor(blend.dstColor))
                .alphaBlendOp(LwjglVulkanFormats.blendOperation(blend.alphaOperation))
                .srcAlphaBlendFactor(LwjglVulkanFormats.blendFactor(blend.srcAlpha))
                .dstAlphaBlendFactor(LwjglVulkanFormats.blendFactor(blend.dstAlpha))
        }
        val colorBlend = VkPipelineColorBlendStateCreateInfo.calloc(stack).`sType$Default`().pAttachments(attachment)
        val dynamicState = VkPipelineDynamicStateCreateInfo.calloc(stack).`sType$Default`().pDynamicStates(
            stack.ints(
                VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR, VK_DYNAMIC_STATE_CULL_MODE, VK_DYNAMIC_STATE_FRONT_FACE,
                VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE, VK_DYNAMIC_STATE_DEPTH_WRITE_ENABLE, VK_DYNAMIC_STATE_DEPTH_COMPARE_OP,
            ),
        )
        val rendering = VkPipelineRenderingCreateInfo.calloc(stack).`sType$Default`().colorAttachmentCount(1)
        val colorFormat = when (descriptor.output) {
            VulkanContext.Output.Frame -> COLOR_FORMAT
            VulkanContext.Output.HalfFloatTarget, VulkanContext.Output.CubeTarget -> HALF_FLOAT_FORMAT
            VulkanContext.Output.FloatTarget -> FLOAT_FORMAT
        }
        rendering.pColorAttachmentFormats(stack.ints(colorFormat))
        if (descriptor.output != VulkanContext.Output.CubeTarget) {
            rendering.depthAttachmentFormat(depthFormat)
            if (depthHasStencil) rendering.stencilAttachmentFormat(depthFormat)
        }
        val info = VkGraphicsPipelineCreateInfo.calloc(1, stack)
        info[0].`sType$Default`().pNext(rendering.address()).pStages(stages)
            .pVertexInputState(vertexInput).pInputAssemblyState(inputAssembly).pViewportState(viewportState)
            .pRasterizationState(rasterization).pMultisampleState(multisample).pDepthStencilState(depthStencil)
            .pColorBlendState(colorBlend).pDynamicState(dynamicState).layout(pipelineLayout)
        val pointer = stack.mallocLong(1)
        check(vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, info, null, pointer), "vkCreateGraphicsPipelines")
        Pipeline(pointer[0])
    }

    override fun destroyPipeline(pipeline: Any) {
        val handle = (pipeline as Pipeline).handle
        destroyLater { vkDestroyPipeline(device, handle, null) }
    }

    override fun writeUniforms(data: FloatArray, count: Int): Any {
        require(count in 0..VulkanContext.MAX_UNIFORM_BLOCK_FLOATS && count <= data.size)
        beginCommands()
        val current = slot
        var offset = (current.offset + minUniformAlignment - 1) / minUniformAlignment * minUniformAlignment
        if (current.chunks.isEmpty() || offset > UNIFORM_CHUNK_BYTES) {
            if (current.chunks.isNotEmpty()) current.chunk++
            offset = 0
        }
        if (current.chunk == current.chunks.size) current.chunks += UniformChunk()
        val chunk = current.chunks[current.chunk]
        MemoryUtil.memFloatBuffer(chunk.buffer.mapped + offset, count).put(data, 0, count)
        current.offset = offset + count * 4
        return UniformSlice(chunk.set, offset)
    }

    override fun setViewport(x: Int, y: Int, width: Int, height: Int) {
        viewport[0] = x; viewport[1] = y; viewport[2] = width; viewport[3] = height
        if (rendering) applyViewport()
    }

    override fun setScissor(x: Int, y: Int, width: Int, height: Int) {
        scissor[0] = x; scissor[1] = y; scissor[2] = width; scissor[3] = height
        if (rendering) applyScissor()
    }

    private fun applyViewport() = MemoryStack.stackPush().use { stack ->
        val value = VkViewport.calloc(1, stack)
        if (target == null) {
            // A negative height flips the Y axis so that clip space keeps the OpenGL orientation.
            value[0].x(viewport[0].toFloat()).y((viewport[1] + viewport[3]).toFloat())
                .width(viewport[2].toFloat()).height(-viewport[3].toFloat()).minDepth(0f).maxDepth(1f)
        } else {
            // Render targets store rows from the bottom up, so the first row is the bottom of clip space.
            value[0].x(viewport[0].toFloat()).y(viewport[1].toFloat())
                .width(viewport[2].toFloat()).height(viewport[3].toFloat()).minDepth(0f).maxDepth(1f)
        }
        vkCmdSetViewport(slot.commandBuffer, 0, value)
    }

    private fun resetViewport() {
        viewport[0] = 0; viewport[1] = 0; viewport[2] = targetWidth; viewport[3] = targetHeight
        scissor[0] = 0; scissor[1] = 0; scissor[2] = targetWidth; scissor[3] = targetHeight
    }

    private fun applyScissor() = MemoryStack.stackPush().use { stack ->
        val left = scissor[0].coerceIn(0, targetWidth)
        val top = scissor[1].coerceIn(0, targetHeight)
        val right = (scissor[0] + scissor[2]).coerceIn(left, targetWidth)
        val bottom = (scissor[1] + scissor[3]).coerceIn(top, targetHeight)
        val rect = VkRect2D.calloc(1, stack)
        rect[0].offset().set(left, top)
        rect[0].extent().set(right - left, bottom - top)
        vkCmdSetScissor(slot.commandBuffer, 0, rect)
    }

    override fun clear(color: FloatArray?, depth: Double?, x: Int, y: Int, width: Int, height: Int) {
        if (color == null && depth == null) return
        val left = x.coerceIn(0, targetWidth)
        val top = y.coerceIn(0, targetHeight)
        val right = (x + width).coerceIn(left, targetWidth)
        val bottom = (y + height).coerceIn(top, targetHeight)
        if (right == left || bottom == top) return
        beginRendering()
        MemoryStack.stackPush().use { stack ->
            val attachments = VkClearAttachment.calloc(if (color != null && depth != null) 2 else 1, stack)
            var index = 0
            if (color != null) {
                attachments[index].aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).colorAttachment(0)
                attachments[index++].clearValue().color().float32(0, color[0]).float32(1, color[1]).float32(2, color[2]).float32(3, color[3])
            }
            if (depth != null) {
                attachments[index].aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT)
                attachments[index].clearValue().depthStencil().depth(depth.toFloat()).stencil(0)
            }
            val rect = VkClearRect.calloc(1, stack)
            rect[0].baseArrayLayer(0).layerCount(1)
            rect[0].rect().offset().set(left, top)
            rect[0].rect().extent().set(right - left, bottom - top)
            vkCmdClearAttachments(slot.commandBuffer, attachments, rect)
        }
    }

    override fun draw(call: VulkanContext.DrawCall) {
        if (call.count <= 0 || call.instanceCount <= 0) return
        beginRendering()
        val commands = slot.commandBuffer
        val pipeline = (call.pipeline as Pipeline).handle
        if (pipeline != boundPipeline) {
            vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline)
            boundPipeline = pipeline
        }
        vkCmdSetCullMode(commands, LwjglVulkanFormats.cullMode(call.cullMode))
        // Without the flip of the frame, render targets see the winding of clip space mirrored.
        val clockwise = call.frontFaceClockwise != (target != null)
        vkCmdSetFrontFace(commands, if (clockwise) VK_FRONT_FACE_CLOCKWISE else VK_FRONT_FACE_COUNTER_CLOCKWISE)
        vkCmdSetDepthTestEnable(commands, call.depthTest)
        vkCmdSetDepthWriteEnable(commands, call.depthWrite)
        vkCmdSetDepthCompareOp(commands, LwjglVulkanFormats.compareOperation(call.depthCompare))
        val view = call.viewUniforms as UniformSlice
        val draw = call.drawUniforms as UniformSlice
        val texture = textureSet(call.textures)
        MemoryStack.stackPush().use { stack ->
            vkCmdBindDescriptorSets(
                commands, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout, 0,
                stack.longs(view.set, draw.set, texture), stack.ints(view.offset, draw.offset),
            )
            // Full-screen passes generate their vertices and bind no buffers.
            if (call.vertexBuffers.isNotEmpty()) {
                val buffers = stack.mallocLong(call.vertexBuffers.size)
                for (buffer in call.vertexBuffers) buffers.put((buffer as Buffer).handle)
                buffers.flip()
                vkCmdBindVertexBuffers(commands, 0, buffers, stack.callocLong(call.vertexBuffers.size))
            }
        }
        val index = call.indexBuffer as Buffer?
        if (index != null) {
            vkCmdBindIndexBuffer(commands, index.handle, 0, VK_INDEX_TYPE_UINT32)
            vkCmdDrawIndexed(commands, call.count, call.instanceCount, call.first, 0, 0)
        } else {
            vkCmdDraw(commands, call.count, call.instanceCount, call.first, 0)
        }
    }

    override fun present() {
        val swap = swapchain
        if (swap == null) {
            submit()
            contentValid = false
            return
        }
        beginCommands()
        endRendering()
        if (!swap.prepare()) {
            submit()
            contentValid = false
            return
        }
        val current = slot
        val image = MemoryStack.stackPush().use { stack ->
            val index = stack.mallocInt(1)
            val result = vkAcquireNextImageKHR(device, swap.handle, -1L, current.acquired, VK_NULL_HANDLE, index)
            if (result == VK_ERROR_OUT_OF_DATE_KHR) -1 else {
                if (result != VK_SUBOPTIMAL_KHR) check(result, "vkAcquireNextImageKHR")
                index[0]
            }
        }
        if (image < 0) {
            swap.outdated = true
            submit()
            contentValid = false
            return
        }
        MemoryStack.stackPush().use { stack ->
            val commands = current.commandBuffer
            barrier(stack, commands, colorImage, if (contentValid) colorLayout else VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
            colorLayout = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL
            val target = swap.images[image]
            barrier(stack, commands, target, VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 0, 1)
            val blit = VkImageBlit.calloc(1, stack)
            blit[0].srcSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1)
            blit[0].srcOffsets(1).set(drawingBufferWidth, drawingBufferHeight, 1)
            blit[0].dstSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1)
            blit[0].dstOffsets(1).set(swap.width, swap.height, 1)
            val sameSize = swap.width == drawingBufferWidth && swap.height == drawingBufferHeight
            vkCmdBlitImage(
                commands, colorImage.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, target, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                blit, if (sameSize) VK_FILTER_NEAREST else VK_FILTER_LINEAR,
            )
            barrier(stack, commands, target, VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR, 0, 1)
        }
        val finished = swap.finished[image]
        submit(current.acquired, finished)
        contentValid = false
        MemoryStack.stackPush().use { stack ->
            val info = VkPresentInfoKHR.calloc(stack).`sType$Default`()
                .pWaitSemaphores(stack.longs(finished)).swapchainCount(1)
                .pSwapchains(stack.longs(swap.handle)).pImageIndices(stack.ints(image))
            val result = vkQueuePresentKHR(queue, info)
            if (result == VK_ERROR_OUT_OF_DATE_KHR || result == VK_SUBOPTIMAL_KHR) swap.outdated = true else check(result, "vkQueuePresentKHR")
        }
    }

    override fun readPixels(x: Int, y: Int, width: Int, height: Int, buffer: ByteArray) {
        require(x >= 0 && y >= 0 && width >= 0 && height >= 0 && x + width <= drawingBufferWidth && y + height <= drawingBufferHeight) {
            "The rectangle lies outside the drawing buffer."
        }
        require(buffer.size >= width * height * 4) { "The buffer is too small." }
        if (width == 0 || height == 0) return
        val size = width.toLong() * height * 4
        val target = readback?.takeIf { it.size >= size } ?: run {
            readback?.let { old -> destroyLater { freeBuffer(old) } }
            createBuffer(size, VK_BUFFER_USAGE_TRANSFER_DST_BIT, hostVisible = true).also { readback = it }
        }
        beginCommands()
        endRendering()
        MemoryStack.stackPush().use { stack ->
            val commands = slot.commandBuffer
            barrier(stack, commands, colorImage, if (contentValid) colorLayout else VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
            colorLayout = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL
            val region = VkBufferImageCopy.calloc(1, stack)
            region[0].imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1)
            region[0].imageOffset().set(x, y, 0)
            region[0].imageExtent().set(width, height, 1)
            vkCmdCopyImageToBuffer(commands, colorImage.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, target.handle, region)
        }
        // Keep the image: the frame continues after the copy.
        val wasValid = contentValid
        val submittedSlot = slot
        submit()
        contentValid = wasValid
        check(vkWaitForFences(device, submittedSlot.fence, true, -1L), "vkWaitForFences")
        completed = max(completed, submittedSlot.serial)
        MemoryUtil.memByteBuffer(target.mapped, size.toInt()).get(buffer, 0, size.toInt())
    }

    /** Reads the whole color image into a new image of type `TYPE_INT_ARGB`, or `TYPE_INT_RGB` without [includeAlpha]. */
    fun readImage(includeAlpha: Boolean = true): BufferedImage {
        val width = drawingBufferWidth
        val height = drawingBufferHeight
        val pixels = ByteArray(width * height * 4)
        readPixels(0, 0, width, height, pixels)
        val image = BufferedImage(width, height, if (includeAlpha) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
        val argb = IntArray(width * height) { i ->
            val o = i * 4
            ((pixels[o + 3].toInt() and 0xff) shl 24) or ((pixels[o].toInt() and 0xff) shl 16) or
                ((pixels[o + 1].toInt() and 0xff) shl 8) or (pixels[o + 2].toInt() and 0xff)
        }
        image.setRGB(0, 0, width, height, argb, 0, width)
        return image
    }

    override fun dispose() {
        if (disposed) return
        waitIdle()
        disposed = true
        swapchain?.destroy()
        readback?.let(::freeBuffer)
        for (current in slots) {
            current.chunks.forEach { freeBuffer(it.buffer) }
            vkDestroyFence(device, current.fence, null)
            vkDestroySemaphore(device, current.acquired, null)
        }
        freeImage(colorImage)
        freeImage(depthImage)
        samplers.values.forEach { vkDestroySampler(device, it, null) }
        shaderModules.values.forEach { vkDestroyShaderModule(device, it, null) }
        shaderCompiler.close()
        descriptorPools.forEach { vkDestroyDescriptorPool(device, it, null) }
        vkDestroyPipelineLayout(device, pipelineLayout, null)
        vkDestroyDescriptorSetLayout(device, uniformLayout, null)
        vkDestroyDescriptorSetLayout(device, samplerLayout, null)
        vkDestroyCommandPool(device, commandPool, null)
        vkDestroyDevice(device, null)
        if (surface != VK_NULL_HANDLE) vkDestroySurfaceKHR(instance, surface, null)
        if (debugMessenger != VK_NULL_HANDLE) vkDestroyDebugUtilsMessengerEXT(instance, debugMessenger, null)
        debugCallback?.free()
        vkDestroyInstance(instance, null)
        memoryProperties.free()
    }

    override fun close() = dispose()

    /** The swapchain of [surface], recreated when the window size changes. */
    private inner class Swapchain {
        var handle = VK_NULL_HANDLE
        var images = LongArray(0)
        var finished = LongArray(0)
        var width = 0
        var height = 0
        var outdated = true

        /** Recreates the swapchain when it is out of date. Returns false while the window has no area. */
        fun prepare(): Boolean = MemoryStack.stackPush().use { stack ->
            val capabilities = VkSurfaceCapabilitiesKHR.malloc(stack)
            check(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(physicalDevice, surface, capabilities), "vkGetPhysicalDeviceSurfaceCapabilitiesKHR")
            val current = capabilities.currentExtent()
            val undefined = current.width() == -1
            val extentWidth = if (undefined) drawingBufferWidth else current.width()
            val extentHeight = if (undefined) drawingBufferHeight else current.height()
            if (extentWidth == 0 || extentHeight == 0) return@use false
            if (!outdated && extentWidth == width && extentHeight == height) return@use true
            recreate(stack, capabilities, extentWidth, extentHeight)
            true
        }

        private fun recreate(stack: MemoryStack, capabilities: VkSurfaceCapabilitiesKHR, extentWidth: Int, extentHeight: Int) {
            // The current frame is recording; finish earlier frames before the old swapchain goes away.
            check(vkQueueWaitIdle(queue), "vkQueueWaitIdle")
            val count = stack.mallocInt(1)
            check(vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, surface, count, null), "vkGetPhysicalDeviceSurfaceFormatsKHR")
            val formats = VkSurfaceFormatKHR.malloc(count[0], stack)
            check(vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, surface, count, formats), "vkGetPhysicalDeviceSurfaceFormatsKHR")
            // The color image holds sRGB-encoded values already, so prefer formats that store them unchanged.
            val format = formats.firstOrNull { it.format() == VK_FORMAT_B8G8R8A8_UNORM && it.colorSpace() == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR }
                ?: formats.firstOrNull { it.format() == VK_FORMAT_R8G8B8A8_UNORM && it.colorSpace() == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR }
                ?: formats[0]
            val imageCount = (capabilities.minImageCount() + 1).let {
                if (capabilities.maxImageCount() > 0) min(it, capabilities.maxImageCount()) else it
            }
            val alpha = listOf(
                VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR, VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR,
                VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR, VK_COMPOSITE_ALPHA_POST_MULTIPLIED_BIT_KHR,
            ).first { capabilities.supportedCompositeAlpha() and it != 0 }
            check(capabilities.supportedUsageFlags() and VK_IMAGE_USAGE_TRANSFER_DST_BIT != 0) {
                "The window surface cannot be the destination of a copy."
            }
            val old = handle
            val info = VkSwapchainCreateInfoKHR.calloc(stack).`sType$Default`().surface(surface)
                .minImageCount(imageCount).imageFormat(format.format()).imageColorSpace(format.colorSpace())
                .imageArrayLayers(1).imageUsage(VK_IMAGE_USAGE_TRANSFER_DST_BIT or VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT)
                .imageSharingMode(VK_SHARING_MODE_EXCLUSIVE).preTransform(capabilities.currentTransform())
                .compositeAlpha(alpha).presentMode(presentMode(stack)).clipped(true).oldSwapchain(old)
            info.imageExtent().set(extentWidth, extentHeight)
            val pointer = stack.mallocLong(1)
            check(vkCreateSwapchainKHR(device, info, null, pointer), "vkCreateSwapchainKHR")
            destroy()
            handle = pointer[0]
            check(vkGetSwapchainImagesKHR(device, handle, count, null), "vkGetSwapchainImagesKHR")
            val handles = stack.mallocLong(count[0])
            check(vkGetSwapchainImagesKHR(device, handle, count, handles), "vkGetSwapchainImagesKHR")
            images = LongArray(count[0]) { handles[it] }
            finished = LongArray(count[0]) {
                val semaphore = stack.mallocLong(1)
                check(vkCreateSemaphore(device, VkSemaphoreCreateInfo.calloc(stack).`sType$Default`(), null, semaphore), "vkCreateSemaphore")
                semaphore[0]
            }
            width = extentWidth
            height = extentHeight
            outdated = false
        }

        /** FIFO with [vsync]; otherwise mailbox or immediate when the surface supports them. FIFO is always available. */
        private fun presentMode(stack: MemoryStack): Int {
            if (vsync) return VK_PRESENT_MODE_FIFO_KHR
            val count = stack.mallocInt(1)
            check(vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice, surface, count, null), "vkGetPhysicalDeviceSurfacePresentModesKHR")
            val modes = stack.mallocInt(count[0])
            check(vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice, surface, count, modes), "vkGetPhysicalDeviceSurfacePresentModesKHR")
            val supported = List(count[0]) { modes[it] }
            return listOf(VK_PRESENT_MODE_MAILBOX_KHR, VK_PRESENT_MODE_IMMEDIATE_KHR).firstOrNull { it in supported } ?: VK_PRESENT_MODE_FIFO_KHR
        }

        fun destroy() {
            finished.forEach { vkDestroySemaphore(device, it, null) }
            finished = LongArray(0)
            if (handle != VK_NULL_HANDLE) vkDestroySwapchainKHR(device, handle, null)
            handle = VK_NULL_HANDLE
        }
    }

    private companion object {
        const val TAG = "engine:render:vulkan/render/vulkan/LwjglVulkanContext"
        const val FRAMES_IN_FLIGHT = 2
        const val COLOR_FORMAT = VK_FORMAT_R8G8B8A8_UNORM
        const val HALF_FLOAT_FORMAT = VK_FORMAT_R16G16B16A16_SFLOAT
        const val FLOAT_FORMAT = VK_FORMAT_R32G32B32A32_SFLOAT
        const val PUSH_CONSTANT_STAGES = VK_SHADER_STAGE_VERTEX_BIT or VK_SHADER_STAGE_FRAGMENT_BIT
        const val SETS_PER_POOL = 256
        const val MAX_UNIFORM_BLOCK_BYTES = VulkanContext.MAX_UNIFORM_BLOCK_FLOATS * 4L
        const val UNIFORM_CHUNK_BYTES = 1 shl 20
        const val VALIDATION_LAYER = "VK_LAYER_KHRONOS_validation"
        const val PORTABILITY_ENUMERATION = "VK_KHR_portability_enumeration"
        const val PORTABILITY_SUBSET = "VK_KHR_portability_subset"

        /** Returns the value of the binary16 [bits]. */
        fun halfToFloat(bits: Int): Float {
            val sign = if (bits and 0x8000 != 0) -1f else 1f
            val exponent = (bits shr 10) and 0x1f
            val mantissa = bits and 0x3ff
            return sign * when (exponent) {
                0 -> mantissa / 1024f * 2f.pow(-14)
                31 -> if (mantissa == 0) Float.POSITIVE_INFINITY else Float.NaN
                else -> (1f + mantissa / 1024f) * 2f.pow(exponent - 15)
            }
        }

        fun check(result: Int, call: String) {
            check(result == VK_SUCCESS) { "$call failed with VkResult $result." }
        }

        fun strings(stack: MemoryStack, values: Collection<String>): PointerBuffer? {
            if (values.isEmpty()) return null
            val pointers = stack.mallocPointer(values.size)
            for (value in values) pointers.put(stack.UTF8(value))
            return pointers.flip()
        }
    }
}

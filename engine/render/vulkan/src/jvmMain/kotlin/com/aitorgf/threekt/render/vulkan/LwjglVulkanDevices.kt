package com.aitorgf.threekt.render.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.KHRPortabilityEnumeration
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK11
import org.lwjgl.vulkan.VK13.VK_API_VERSION_1_3
import org.lwjgl.vulkan.VkApplicationInfo
import org.lwjgl.vulkan.VkExtensionProperties
import org.lwjgl.vulkan.VkInstance
import org.lwjgl.vulkan.VkInstanceCreateInfo
import org.lwjgl.vulkan.VkPhysicalDevice
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures2
import org.lwjgl.vulkan.VkPhysicalDeviceProperties
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan13Features
import java.nio.ByteBuffer

/**
 * A Vulkan physical device. [index] is its position in the driver's list, which the `device` parameter of
 * [LwjglVulkanContext] takes. [type] is `discrete`, `integrated`, `virtual`, `cpu` or `other`.
 * [unsupportedReason] tells why [LwjglVulkanContext] cannot render with it, or is null when it can.
 */
data class VulkanDeviceInfo(val index: Int, val name: String, val type: String, val unsupportedReason: String?) {
    val supported: Boolean get() = unsupportedReason == null
}

/** Lists the Vulkan devices of the machine, to let users choose one when there are several. */
object LwjglVulkanDevices {
    /**
     * Returns every physical device in the driver's order, including those [LwjglVulkanContext] cannot use, or
     * an empty list when no Vulkan driver is installed. It creates and destroys a Vulkan instance of its own.
     */
    fun list(): List<VulkanDeviceInfo> = runCatching {
        MemoryStack.stackPush().use { stack ->
            val count = stack.mallocInt(1)
            vkEnumerateInstanceExtensionProperties(null as ByteBuffer?, count, null)
            val portability = VkExtensionProperties.malloc(count[0]).use { properties ->
                vkEnumerateInstanceExtensionProperties(null as ByteBuffer?, count, properties)
                properties.any { it.extensionNameString() == "VK_KHR_portability_enumeration" }
            }
            val application = VkApplicationInfo.calloc(stack).`sType$Default`().apiVersion(VK_API_VERSION_1_3)
            val info = VkInstanceCreateInfo.calloc(stack).`sType$Default`().pApplicationInfo(application)
            if (portability) {
                info.flags(KHRPortabilityEnumeration.VK_INSTANCE_CREATE_ENUMERATE_PORTABILITY_BIT_KHR)
                    .ppEnabledExtensionNames(stack.pointers(stack.UTF8("VK_KHR_portability_enumeration")))
            }
            val pointer = stack.mallocPointer(1)
            if (vkCreateInstance(info, null, pointer) != VK_SUCCESS) return emptyList()
            val instance = VkInstance(pointer[0], info)
            try {
                vkEnumeratePhysicalDevices(instance, count, null)
                val devices = stack.mallocPointer(count[0])
                vkEnumeratePhysicalDevices(instance, count, devices)
                List(count[0]) { index ->
                    MemoryStack.stackPush().use { frame ->
                        val device = VkPhysicalDevice(devices[index], instance)
                        val properties = VkPhysicalDeviceProperties.malloc(frame)
                        vkGetPhysicalDeviceProperties(device, properties)
                        VulkanDeviceInfo(
                            index, properties.deviceNameString(), deviceTypeName(properties.deviceType()),
                            unsupportedReason(frame, device, properties),
                        )
                    }
                }
            } finally {
                vkDestroyInstance(instance, null)
            }
        }
    }.getOrElse { emptyList() }
}

internal fun deviceTypeName(type: Int): String = when (type) {
    VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU -> "discrete"
    VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU -> "integrated"
    VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU -> "virtual"
    VK_PHYSICAL_DEVICE_TYPE_CPU -> "cpu"
    else -> "other"
}

/** Why [device] lacks the Vulkan 1.3 features [LwjglVulkanContext] needs, or null when it has them. */
internal fun unsupportedReason(stack: MemoryStack, device: VkPhysicalDevice, properties: VkPhysicalDeviceProperties): String? {
    val api = properties.apiVersion()
    if (api < VK_API_VERSION_1_3) return "Vulkan ${VK_API_VERSION_MAJOR(api)}.${VK_API_VERSION_MINOR(api)}"
    val features13 = VkPhysicalDeviceVulkan13Features.calloc(stack).`sType$Default`()
    val features = VkPhysicalDeviceFeatures2.calloc(stack).`sType$Default`().pNext(features13.address())
    VK11.vkGetPhysicalDeviceFeatures2(device, features)
    return if (!features13.dynamicRendering() || !features13.synchronization2()) "no dynamic rendering" else null
}

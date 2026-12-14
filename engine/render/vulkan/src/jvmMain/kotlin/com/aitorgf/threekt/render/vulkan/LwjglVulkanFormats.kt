package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.materials.BlendEquation
import com.aitorgf.threekt.materials.BlendFactor
import com.aitorgf.threekt.textures.TextureFilter
import com.aitorgf.threekt.textures.Wrapping
import org.lwjgl.vulkan.VK10.*

/** Translates the renderer-neutral enums of the core and [VulkanContext] to Vulkan constants, as `WebGLUtils.convert()` does for WebGL. */
internal object LwjglVulkanFormats {
    fun blendFactor(factor: BlendFactor): Int = when (factor) {
        BlendFactor.Zero -> VK_BLEND_FACTOR_ZERO
        BlendFactor.One -> VK_BLEND_FACTOR_ONE
        BlendFactor.SrcColor -> VK_BLEND_FACTOR_SRC_COLOR
        BlendFactor.OneMinusSrcColor -> VK_BLEND_FACTOR_ONE_MINUS_SRC_COLOR
        BlendFactor.SrcAlpha -> VK_BLEND_FACTOR_SRC_ALPHA
        BlendFactor.OneMinusSrcAlpha -> VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA
        BlendFactor.DstAlpha -> VK_BLEND_FACTOR_DST_ALPHA
        BlendFactor.OneMinusDstAlpha -> VK_BLEND_FACTOR_ONE_MINUS_DST_ALPHA
        BlendFactor.DstColor -> VK_BLEND_FACTOR_DST_COLOR
        BlendFactor.OneMinusDstColor -> VK_BLEND_FACTOR_ONE_MINUS_DST_COLOR
        BlendFactor.SrcAlphaSaturate -> VK_BLEND_FACTOR_SRC_ALPHA_SATURATE
    }

    fun blendOperation(equation: BlendEquation): Int = when (equation) {
        BlendEquation.Add -> VK_BLEND_OP_ADD
        BlendEquation.Subtract -> VK_BLEND_OP_SUBTRACT
        BlendEquation.ReverseSubtract -> VK_BLEND_OP_REVERSE_SUBTRACT
        BlendEquation.Min -> VK_BLEND_OP_MIN
        BlendEquation.Max -> VK_BLEND_OP_MAX
    }

    fun topology(topology: VulkanContext.Topology): Int = when (topology) {
        VulkanContext.Topology.TriangleList -> VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST
        VulkanContext.Topology.LineList -> VK_PRIMITIVE_TOPOLOGY_LINE_LIST
        VulkanContext.Topology.LineStrip -> VK_PRIMITIVE_TOPOLOGY_LINE_STRIP
        VulkanContext.Topology.PointList -> VK_PRIMITIVE_TOPOLOGY_POINT_LIST
    }

    fun vertexFormat(components: Int): Int = when (components) {
        1 -> VK_FORMAT_R32_SFLOAT
        2 -> VK_FORMAT_R32G32_SFLOAT
        3 -> VK_FORMAT_R32G32B32_SFLOAT
        else -> VK_FORMAT_R32G32B32A32_SFLOAT
    }

    fun cullMode(mode: VulkanContext.CullMode): Int = when (mode) {
        VulkanContext.CullMode.None -> VK_CULL_MODE_NONE
        VulkanContext.CullMode.Front -> VK_CULL_MODE_FRONT_BIT
        VulkanContext.CullMode.Back -> VK_CULL_MODE_BACK_BIT
    }

    fun compareOperation(compare: VulkanContext.DepthCompare): Int = when (compare) {
        VulkanContext.DepthCompare.LessOrEqual -> VK_COMPARE_OP_LESS_OR_EQUAL
        VulkanContext.DepthCompare.GreaterOrEqual -> VK_COMPARE_OP_GREATER_OR_EQUAL
    }

    fun magFilter(filter: TextureFilter): Int =
        if (filter == TextureFilter.Nearest) VK_FILTER_NEAREST else VK_FILTER_LINEAR

    fun minFilter(filter: TextureFilter): Int = when (filter) {
        TextureFilter.Nearest, TextureFilter.NearestMipmapNearest, TextureFilter.NearestMipmapLinear -> VK_FILTER_NEAREST
        else -> VK_FILTER_LINEAR
    }

    fun mipmapMode(filter: TextureFilter): Int = when (filter) {
        TextureFilter.NearestMipmapLinear, TextureFilter.LinearMipmapLinear -> VK_SAMPLER_MIPMAP_MODE_LINEAR
        else -> VK_SAMPLER_MIPMAP_MODE_NEAREST
    }

    /** Whether [filter] samples the mipmaps; other filters read only the base level, as in WebGL. */
    fun usesMipmaps(filter: TextureFilter): Boolean = filter != TextureFilter.Nearest && filter != TextureFilter.Linear

    fun addressMode(wrapping: Wrapping): Int = when (wrapping) {
        Wrapping.Repeat -> VK_SAMPLER_ADDRESS_MODE_REPEAT
        Wrapping.ClampToEdge -> VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE
        Wrapping.MirroredRepeat -> VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT
    }
}

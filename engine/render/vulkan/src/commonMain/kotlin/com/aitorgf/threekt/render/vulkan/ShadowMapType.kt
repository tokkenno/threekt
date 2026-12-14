package com.aitorgf.threekt.render.vulkan

/**
 * Sampling of the depth shadow map of [VulkanRenderer], with the values of the WebGL renderer's
 * `ShadowMapType`, which lives in that renderer's module.
 */
enum class ShadowMapType {
    /** One depth comparison per shaded fragment. */
    Basic,

    /** Percentage-closer filtering for soft edges. */
    PCF,

    /** Filtered depth moments in a half-float atlas. Point lights cast no shadow with it, as in the WebGL renderer. */
    VSM,

    /** Percentage-closer soft shadows, the filter of the upstream demo. */
    PCSS,
}

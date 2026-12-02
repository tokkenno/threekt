package com.aitorgf.threekt.render.gl.webgl

import kotlin.js.JsExport

/** Sampling of a depth shadow map. */
@JsExport
enum class ShadowMapType {
    /** One depth comparison per shaded fragment. */
    Basic,

    /** Percentage-closer filtering for soft edges. */
    PCF,

    /** Filtered depth moments for directional and spot lights. */
    VSM,
}

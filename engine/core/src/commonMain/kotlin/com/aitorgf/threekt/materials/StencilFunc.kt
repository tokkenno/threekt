package com.aitorgf.threekt.materials

import kotlin.js.JsExport

/**
 * Comparison between a material's stencil reference and the stored stencil value, as the Three.js
 * `*StencilFunc` constants. Renderers translate it to their graphics API; the names drop the upstream
 * `StencilFunc` suffix.
 */
@JsExport
enum class StencilFunc {
    /** Never passes. */
    Never,
    /** Passes if the reference is less than the stored value. */
    Less,
    /** Passes if the reference equals the stored value. */
    Equal,
    /** Passes if the reference is less than or equal to the stored value. */
    LessEqual,
    /** Passes if the reference is greater than the stored value. */
    Greater,
    /** Passes if the reference differs from the stored value. */
    NotEqual,
    /** Passes if the reference is greater than or equal to the stored value. */
    GreaterEqual,
    /** Always passes. */
    Always,
}

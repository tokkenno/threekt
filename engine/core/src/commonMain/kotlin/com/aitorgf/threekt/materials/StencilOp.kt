package com.aitorgf.threekt.materials

import kotlin.js.JsExport

/**
 * Update applied to the stored stencil value after a stencil or depth test, as the Three.js `*StencilOp`
 * constants. Renderers translate it to their graphics API; the names drop the upstream `StencilOp` suffix.
 */
@JsExport
enum class StencilOp {
    /** Sets the value to zero. */
    Zero,
    /** Keeps the current value. */
    Keep,
    /** Sets the value to the material's stencil reference. */
    Replace,
    /** Increments the value, clamping at the maximum. */
    Increment,
    /** Decrements the value, clamping at zero. */
    Decrement,
    /** Increments the value, wrapping to zero after the maximum. */
    IncrementWrap,
    /** Decrements the value, wrapping to the maximum below zero. */
    DecrementWrap,
    /** Inverts the bits of the value. */
    Invert,
}

package com.aitorgf.threekt.animation

import kotlin.js.JsExport

/**
 * How an animation combines with the others playing on the same properties. Replaces the Three.js constants
 * `NormalAnimationBlendMode` and `AdditiveAnimationBlendMode`.
 */
@JsExport
enum class AnimationBlendMode {
    /** Blends the animated values by the weights of the actions. */
    Normal,

    /** Adds the animated values, scaled by the weight of the action, on top of the normal result. */
    Additive,
}

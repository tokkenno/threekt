package com.aitorgf.threekt.animation

import kotlin.js.JsExport

/**
 * How a [KeyframeTrack] interpolates between its keyframes. Replaces the Three.js constants
 * `InterpolateDiscrete`, `InterpolateLinear`, `InterpolateSmooth` and `InterpolateBezier`.
 */
@JsExport
enum class Interpolation {
    /** Keeps the value of the previous keyframe until the next one is reached. */
    Discrete,

    /** Blends linearly between neighboring keyframes, or spherically for quaternions. */
    Linear,

    /** Follows a cubic spline through the keyframes. */
    Smooth,

    /** Follows cubic Bézier curves whose control points are the tangents in [KeyframeTrack.settings]. */
    Bezier,
}

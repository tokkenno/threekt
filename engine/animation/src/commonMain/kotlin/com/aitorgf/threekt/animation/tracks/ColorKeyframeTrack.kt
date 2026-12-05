package com.aitorgf.threekt.animation.tracks

import com.aitorgf.threekt.animation.Interpolation
import com.aitorgf.threekt.animation.KeyframeTrack
import kotlin.js.JsExport

/** A track for color keyframe values, as linear `[r, g, b]` components per keyframe. */
@JsExport
class ColorKeyframeTrack(
    name: String,
    times: DoubleArray,
    values: DoubleArray,
    interpolation: Interpolation? = null,
) : KeyframeTrack(name, times, values, interpolation) {
    /** `color`. */
    override val valueTypeName: String get() = "color"

    override fun create(name: String, times: DoubleArray, values: DoubleArray): KeyframeTrack =
        ColorKeyframeTrack(name, times, values)

    override fun clone(): ColorKeyframeTrack = super.clone() as ColorKeyframeTrack
}

package com.aitorgf.threekt.animation.tracks

import com.aitorgf.threekt.animation.Interpolation
import com.aitorgf.threekt.animation.KeyframeTrack
import kotlin.js.JsExport

/** A track for numeric keyframe values. */
@JsExport
class NumberKeyframeTrack(
    name: String,
    times: DoubleArray,
    values: DoubleArray,
    interpolation: Interpolation? = null,
) : KeyframeTrack(name, times, values, interpolation) {
    /** `number`. */
    override val valueTypeName: String get() = "number"

    override fun create(name: String, times: DoubleArray, values: DoubleArray): KeyframeTrack =
        NumberKeyframeTrack(name, times, values)

    override fun clone(): NumberKeyframeTrack = super.clone() as NumberKeyframeTrack
}

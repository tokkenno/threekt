package com.aitorgf.threekt.animation.tracks

import com.aitorgf.threekt.animation.Interpolation
import com.aitorgf.threekt.animation.KeyframeTrack
import kotlin.js.JsExport

/** A track for vector keyframe values. */
@JsExport
class VectorKeyframeTrack(
    name: String,
    times: DoubleArray,
    values: DoubleArray,
    interpolation: Interpolation? = null,
) : KeyframeTrack(name, times, values, interpolation) {
    /** `vector`. */
    override val valueTypeName: String get() = "vector"

    override fun create(name: String, times: DoubleArray, values: DoubleArray): KeyframeTrack =
        VectorKeyframeTrack(name, times, values)

    override fun clone(): VectorKeyframeTrack = super.clone() as VectorKeyframeTrack
}

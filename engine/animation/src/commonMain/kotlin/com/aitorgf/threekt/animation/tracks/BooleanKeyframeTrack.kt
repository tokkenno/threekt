package com.aitorgf.threekt.animation.tracks

import com.aitorgf.threekt.animation.Interpolation
import com.aitorgf.threekt.animation.KeyframeTrack
import kotlin.js.JsExport

/**
 * A track for boolean keyframe values. The interpolation is always discrete, so the constructor takes none.
 *
 * Deviation from Three.js: [values] holds `1` for `true` and `0` for `false`, so that boolean tracks are
 * mixed in the same number buffers as other tracks; [booleanValues] returns them as booleans.
 */
@JsExport
class BooleanKeyframeTrack(
    name: String,
    times: DoubleArray,
    values: Array<Boolean>,
) : KeyframeTrack(name, times, DoubleArray(values.size) { if (values[it]) 1.0 else 0.0 }) {

    /** `bool`. */
    override val valueTypeName: String get() = "bool"

    /** [Interpolation.Discrete]. */
    override val defaultInterpolation: Interpolation get() = Interpolation.Discrete

    /** The keyframe values as booleans. */
    val booleanValues: Array<Boolean> get() = Array(values.size) { values[it] != 0.0 }

    override fun supportsInterpolation(interpolation: Interpolation): Boolean =
        interpolation != Interpolation.Linear && interpolation != Interpolation.Smooth

    override fun create(name: String, times: DoubleArray, values: DoubleArray): KeyframeTrack =
        BooleanKeyframeTrack(name, times, emptyArray()).also { it.values = values }

    override fun clone(): BooleanKeyframeTrack = super.clone() as BooleanKeyframeTrack
}

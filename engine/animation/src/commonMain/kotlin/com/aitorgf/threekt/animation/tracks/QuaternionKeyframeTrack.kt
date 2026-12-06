package com.aitorgf.threekt.animation.tracks

import com.aitorgf.threekt.animation.Interpolation
import com.aitorgf.threekt.animation.KeyframeTrack
import com.aitorgf.threekt.math.Interpolant
import com.aitorgf.threekt.math.interpolants.BezierInterpolant
import com.aitorgf.threekt.math.interpolants.QuaternionLinearInterpolant
import kotlin.js.JsExport

/**
 * A track for quaternion keyframe values, as `[x, y, z, w]` per keyframe. Linear interpolation uses
 * spherical linear interpolation; [Interpolation.Smooth] is not supported.
 */
@JsExport
class QuaternionKeyframeTrack(
    name: String,
    times: DoubleArray,
    values: DoubleArray,
    interpolation: Interpolation? = null,
) : KeyframeTrack(name, times, values, interpolation) {
    /** `quaternion`. */
    override val valueTypeName: String get() = "quaternion"

    /** Creates a quaternion based interpolant. */
    override fun interpolantFactoryMethodLinear(result: DoubleArray?): Interpolant =
        QuaternionLinearInterpolant(times, values, getValueSize(), result ?: DoubleArray(getValueSize()))

    /** Samples cubic quaternion components and normalizes the interpolated result. */
    override fun interpolantFactoryMethodBezier(result: DoubleArray?): Interpolant {
        val tangents = settings ?: return super.interpolantFactoryMethodBezier(result)
        return BezierInterpolant(times, values, getValueSize(), result ?: DoubleArray(getValueSize()), normalizeQuaternion = true).apply {
            inTangents = tangents.inTangents
            outTangents = tangents.outTangents
        }
    }

    override fun supportsInterpolation(interpolation: Interpolation): Boolean = interpolation != Interpolation.Smooth

    override fun create(name: String, times: DoubleArray, values: DoubleArray): KeyframeTrack =
        QuaternionKeyframeTrack(name, times, values)

    override fun clone(): QuaternionKeyframeTrack = super.clone() as QuaternionKeyframeTrack
}

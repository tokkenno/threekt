package com.aitorgf.threekt.animation.tracks

import com.aitorgf.threekt.animation.Interpolation
import com.aitorgf.threekt.animation.KeyframeTrack
import com.aitorgf.threekt.animation.StringValues
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * A track for string keyframe values. The interpolation is always discrete, so the constructor takes none.
 *
 * Deviation from Three.js: [values] holds a number that identifies each string, so that string tracks are
 * mixed in the same number buffers as other tracks; [stringValues] returns the strings. The numbers are
 * shared by all string tracks and stay valid while the application runs.
 */
@JsExport
class StringKeyframeTrack(
    name: String,
    times: DoubleArray,
    values: Array<String>,
) : KeyframeTrack(name, times, DoubleArray(values.size) { StringValues.indexOf(values[it]) }) {

    /** `string`. */
    override val valueTypeName: String get() = "string"

    /** [Interpolation.Discrete]. */
    override val defaultInterpolation: Interpolation get() = Interpolation.Discrete

    /** The keyframe values as strings. */
    val stringValues: Array<String> get() = Array(values.size) { StringValues[values[it]] }

    override fun supportsInterpolation(interpolation: Interpolation): Boolean =
        interpolation != Interpolation.Linear && interpolation != Interpolation.Smooth

    override fun create(name: String, times: DoubleArray, values: DoubleArray): KeyframeTrack =
        StringKeyframeTrack(name, times, emptyArray()).also { it.values = values }

    override fun clone(): StringKeyframeTrack = super.clone() as StringKeyframeTrack

    override fun serializeValues(): ValueNode<Any> = ValueNode("values", stringValues)

    override fun deserializeValues(node: ObjectNode) {
        node.strings("values")?.let { strings -> values = DoubleArray(strings.size) { StringValues.indexOf(strings[it]) } }
    }
}

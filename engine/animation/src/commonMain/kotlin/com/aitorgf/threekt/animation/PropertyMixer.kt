package com.aitorgf.threekt.animation

import com.aitorgf.threekt.math.Quaternion
import kotlin.js.JsExport

/** How a [PropertyMixer] blends values, chosen from the value type of its tracks. */
private enum class Mix { Slerp, Select, Lerp }

/**
 * Buffered scene graph property that allows weighted accumulation; used internally by [AnimationMixer].
 *
 * Deviation from Three.js: the buffer of boolean and string tracks holds numbers too, as their keyframe
 * values do; see [tracks.BooleanKeyframeTrack] and [tracks.StringKeyframeTrack].
 *
 * @param binding The binding of the property.
 * @param typeName The [KeyframeTrack.valueTypeName] of the tracks, which selects how values are mixed.
 * @param valueSize The number of values of the property.
 */
@JsExport
class PropertyMixer(
    val binding: AnimationBinding,
    typeName: String,
    val valueSize: Int,
) {
    // buffer layout: [ incoming | accu0 | accu1 | orig | addAccu | (optional work) ]
    //
    // interpolators can use .buffer as their .result
    // the data then goes to 'incoming'
    //
    // 'accu0' and 'accu1' are used frame-interleaved for
    // the cumulative result and are compared to detect
    // changes
    //
    // 'orig' stores the original state of the property
    //
    // 'add' is used for additive cumulative results
    //
    // 'work' is optional and is only present for quaternion types. It is used
    // to store intermediate quaternion multiplication results
    private val mix: Mix = when (typeName) {
        "quaternion" -> Mix.Slerp
        "string", "bool" -> Mix.Select
        else -> Mix.Lerp
    }

    /** The buffer of the incoming value, the two accumulators, the original value and the additive accumulator. */
    val buffer = DoubleArray(valueSize * if (mix == Mix.Slerp) 6 else 5)

    private val workIndex = 5
    private val origIndex = 3
    private val addIndex = 4

    /** Accumulated weight of the property binding. */
    var cumulativeWeight = 0.0

    /** Accumulated additive weight of the property binding. */
    var cumulativeWeightAdditive = 0.0

    /** Number of active keyframe tracks currently using this property binding. */
    var useCount = 0

    /** Number of keyframe tracks referencing this property binding. */
    var referenceCount = 0

    /** The position of this mixer in the cache of its [AnimationMixer], or null when it is not cached. */
    internal var cacheIndex: Int? = null

    /** The UUID of the root the mixer caches this binding for. */
    internal var cacheRootUuid = ""

    /** The track name the mixer caches this binding for. */
    internal var cacheTrackName = ""

    /** Accumulates the `incoming` region into the accumulator [accuIndex] with [weight]. */
    fun accumulate(accuIndex: Int, weight: Double) {
        // note: happily accumulating nothing when weight = 0, the caller knows
        // the weight and shouldn't have made the call in the first place
        val buffer = buffer
        val stride = valueSize
        val offset = accuIndex * stride + stride
        var currentWeight = cumulativeWeight
        if (currentWeight == 0.0) {
            // accuN := incoming * weight
            for (i in 0 until stride) buffer[offset + i] = buffer[i]
            currentWeight = weight
        } else {
            // accuN := accuN + incoming * weight
            currentWeight += weight
            val mix = weight / currentWeight
            mixBufferRegion(buffer, offset, 0, mix, stride)
        }
        cumulativeWeight = currentWeight
    }

    /** Accumulates the `incoming` region into the additive accumulator with [weight]. */
    fun accumulateAdditive(weight: Double) {
        val buffer = buffer
        val stride = valueSize
        val offset = stride * addIndex
        if (cumulativeWeightAdditive == 0.0) {
            // add = identity
            setIdentity()
        }
        // add := add + incoming * weight
        mixBufferRegionAdditive(buffer, offset, 0, weight, stride)
        cumulativeWeightAdditive += weight
    }

    /**
     * Completes the accumulator [accuIndex] with the original value, for the weight that is missing, and
     * the additive result, and sets the property when the result differs from the previous one.
     */
    fun apply(accuIndex: Int) {
        val stride = valueSize
        val buffer = buffer
        val offset = accuIndex * stride + stride
        val weight = cumulativeWeight
        val weightAdditive = cumulativeWeightAdditive
        val binding = binding
        cumulativeWeight = 0.0
        cumulativeWeightAdditive = 0.0
        if (weight < 1) {
            // accuN := accuN + original * ( 1 - cumulativeWeight )
            val originalValueOffset = stride * origIndex
            mixBufferRegion(buffer, offset, originalValueOffset, 1 - weight, stride)
        }
        if (weightAdditive > 0) {
            // accuN := accuN + additive accuN
            mixBufferRegionAdditive(buffer, offset, addIndex * stride, 1.0, stride)
        }
        for (i in stride until stride + stride) {
            if (buffer[i] != buffer[i + stride]) {
                // value has changed -> update scene graph
                binding.setValue(buffer, offset)
                break
            }
        }
    }

    /** Remembers the state of the bound property and copies it to both accumulators. */
    fun saveOriginalState() {
        val binding = binding
        val buffer = buffer
        val stride = valueSize
        val originalValueOffset = stride * origIndex
        binding.getValue(buffer, originalValueOffset)
        // accu[0..1] := orig -- initially detect changes against the original
        for (i in stride until originalValueOffset) buffer[i] = buffer[originalValueOffset + (i % stride)]
        // Add to identity for additive
        setIdentity()
        cumulativeWeight = 0.0
        cumulativeWeightAdditive = 0.0
    }

    /** Sets the property back to the state taken by [saveOriginalState]. */
    fun restoreOriginalState() {
        val originalValueOffset = valueSize * 3
        binding.setValue(buffer, originalValueOffset)
    }

    // internals

    private fun setIdentity() = when (mix) {
        Mix.Slerp -> setAdditiveIdentityQuaternion()
        Mix.Select -> setAdditiveIdentityOther()
        Mix.Lerp -> setAdditiveIdentityNumeric()
    }

    private fun setAdditiveIdentityNumeric() {
        val startIndex = addIndex * valueSize
        val endIndex = startIndex + valueSize
        for (i in startIndex until endIndex) buffer[i] = 0.0
    }

    private fun setAdditiveIdentityQuaternion() {
        setAdditiveIdentityNumeric()
        buffer[addIndex * valueSize + 3] = 1.0
    }

    private fun setAdditiveIdentityOther() {
        val startIndex = origIndex * valueSize
        val targetIndex = addIndex * valueSize
        for (i in 0 until valueSize) buffer[targetIndex + i] = buffer[startIndex + i]
    }

    // mix functions

    private fun mixBufferRegion(buffer: DoubleArray, dstOffset: Int, srcOffset: Int, t: Double, stride: Int) = when (mix) {
        Mix.Slerp -> slerp(buffer, dstOffset, srcOffset, t)
        Mix.Select -> select(buffer, dstOffset, srcOffset, t, stride)
        Mix.Lerp -> lerp(buffer, dstOffset, srcOffset, t, stride)
    }

    // Use the regular mix function and for additive on these types,
    // additive is not relevant for non-numeric types
    private fun mixBufferRegionAdditive(buffer: DoubleArray, dstOffset: Int, srcOffset: Int, t: Double, stride: Int) =
        when (mix) {
            Mix.Slerp -> slerpAdditive(buffer, dstOffset, srcOffset, t, stride)
            Mix.Select -> select(buffer, dstOffset, srcOffset, t, stride)
            Mix.Lerp -> lerpAdditive(buffer, dstOffset, srcOffset, t, stride)
        }

    private fun select(buffer: DoubleArray, dstOffset: Int, srcOffset: Int, t: Double, stride: Int) {
        if (t >= 0.5) {
            for (i in 0 until stride) buffer[dstOffset + i] = buffer[srcOffset + i]
        }
    }

    private fun slerp(buffer: DoubleArray, dstOffset: Int, srcOffset: Int, t: Double) {
        Quaternion.slerpFlat(buffer, dstOffset, buffer, dstOffset, buffer, srcOffset, t)
    }

    private fun slerpAdditive(buffer: DoubleArray, dstOffset: Int, srcOffset: Int, t: Double, stride: Int) {
        val workOffset = workIndex * stride
        // Store result in intermediate buffer offset
        Quaternion.multiplyQuaternionsFlat(buffer, workOffset, buffer, dstOffset, buffer, srcOffset)
        // Slerp to the intermediate result
        Quaternion.slerpFlat(buffer, dstOffset, buffer, dstOffset, buffer, workOffset, t)
    }

    private fun lerp(buffer: DoubleArray, dstOffset: Int, srcOffset: Int, t: Double, stride: Int) {
        val s = 1 - t
        for (i in 0 until stride) {
            val j = dstOffset + i
            buffer[j] = buffer[j] * s + buffer[srcOffset + i] * t
        }
    }

    private fun lerpAdditive(buffer: DoubleArray, dstOffset: Int, srcOffset: Int, t: Double, stride: Int) {
        for (i in 0 until stride) {
            val j = dstOffset + i
            buffer[j] = buffer[j] + buffer[srcOffset + i] * t
        }
    }
}

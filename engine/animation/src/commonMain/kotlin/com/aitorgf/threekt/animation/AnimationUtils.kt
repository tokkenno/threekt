package com.aitorgf.threekt.animation

import com.aitorgf.threekt.math.Quaternion
import kotlin.js.JsExport

/**
 * Helpers for building and editing animation clips.
 *
 * Deviation from Three.js: `convertArray()`, `isTypedArray()` and `flattenJSON()` are not ported, because
 * tracks always store `DoubleArray`s and clips are restored from serialized nodes instead of untyped JSON.
 * `hasTangents()` is replaced by the nullable [KeyframeTrack.settings]. [makeClipAdditive] does not skip the
 * tangents of glTF cubic spline tracks, because no loader creates them yet.
 */
@JsExport
object AnimationUtils {
    /** Returns the indices of [times] in the order that sorts them, for [sortedArray]. */
    fun getKeyframeOrder(times: DoubleArray): IntArray =
        times.indices.sortedWith { i, j -> times[i].compareTo(times[j]) }.toIntArray()

    /** Returns a copy of [values], with [stride] values per keyframe, sorted by the [order] from [getKeyframeOrder]. */
    fun sortedArray(values: DoubleArray, stride: Int, order: IntArray): DoubleArray {
        val nValues = values.size
        val result = DoubleArray(nValues)
        var i = 0
        var dstOffset = 0
        while (dstOffset != nValues) {
            val srcOffset = order[i] * stride
            for (j in 0 until stride) result[dstOffset++] = values[srcOffset + j]
            ++i
        }
        return result
    }

    /**
     * Returns a new clip called [name] that contains only the keyframes of [sourceClip] from [startFrame] up
     * to, but not including, [endFrame], counted at [fps] frames per second. The keyframes are shifted so that
     * the new clip starts at time zero, and tracks without keyframes in the range are dropped.
     */
    fun subclip(sourceClip: AnimationClip, name: String, startFrame: Double, endFrame: Double, fps: Double = 30.0): AnimationClip {
        val clip = sourceClip.clone()
        clip.name = name
        val tracks = ArrayList<KeyframeTrack>()
        for (track in clip.tracks) {
            val valueSize = track.getValueSize()
            val times = ArrayList<Double>()
            val values = ArrayList<Double>()
            for (j in track.times.indices) {
                val frame = track.times[j] * fps
                if (frame < startFrame || frame >= endFrame) continue
                times.add(track.times[j])
                for (k in 0 until valueSize) values.add(track.values[j * valueSize + k])
            }
            if (times.isEmpty()) continue
            track.times = times.toDoubleArray()
            track.values = values.toDoubleArray()
            tracks.add(track)
        }
        clip.tracks = tracks.toTypedArray()
        // find minimum .times value across all tracks in the trimmed clip
        var minStartTime = Double.POSITIVE_INFINITY
        for (track in clip.tracks) {
            if (minStartTime > track.times[0]) minStartTime = track.times[0]
        }
        // shift all tracks such that clip begins at t=0
        for (track in clip.tracks) track.shift(-minStartTime)
        clip.resetDuration()
        return clip
    }

    /**
     * Converts the keyframes of [targetClip] to an additive format, by making the values of each numeric
     * track relative to the value of the track with the same name and type of [referenceClip] at
     * [referenceFrame], counted at [fps] frames per second. Quaternions are multiplied by the conjugate of
     * the reference instead. Sets [AnimationClip.blendMode] to [AnimationBlendMode.Additive] and returns
     * [targetClip], which is changed in place.
     */
    fun makeClipAdditive(
        targetClip: AnimationClip,
        referenceFrame: Double = 0.0,
        referenceClip: AnimationClip = targetClip,
        fps: Double = 30.0,
    ): AnimationClip {
        val framesPerSecond = if (fps <= 0) 30.0 else fps
        val referenceTime = referenceFrame / framesPerSecond
        // Make each track's values relative to the values at the reference frame
        for (referenceTrack in referenceClip.tracks) {
            val referenceTrackType = referenceTrack.valueTypeName
            // Skip this track if it's non-numeric
            if (referenceTrackType == "bool" || referenceTrackType == "string") continue
            // Find the track in the target clip whose name and type matches the reference track
            val targetTrack = targetClip.tracks.find {
                it.name == referenceTrack.name && it.valueTypeName == referenceTrackType
            } ?: continue
            val referenceOffset = 0
            val referenceValueSize = referenceTrack.getValueSize()
            val targetOffset = 0
            val targetValueSize = targetTrack.getValueSize()
            val lastIndex = referenceTrack.times.size - 1
            // Find the value to subtract out of the track
            val referenceValue = if (referenceTime <= referenceTrack.times[0]) {
                // Reference frame is earlier than the first keyframe, so just use the first keyframe
                referenceTrack.values.copyOfRange(referenceOffset, referenceValueSize - referenceOffset)
            } else if (referenceTime >= referenceTrack.times[lastIndex]) {
                // Reference frame is after the last keyframe, so just use the last keyframe
                val startIndex = lastIndex * referenceValueSize + referenceOffset
                referenceTrack.values.copyOfRange(startIndex, startIndex + referenceValueSize - referenceOffset)
            } else {
                // Interpolate to the reference value
                val interpolant = referenceTrack.createInterpolant()
                interpolant.evaluate(referenceTime)
                interpolant.resultBuffer.copyOf()
            }
            // Conjugate the quaternion
            if (referenceTrackType == "quaternion") {
                Quaternion().fromArray(referenceValue).normalize().conjugate().toArray(referenceValue)
            }
            // Subtract the reference value from all of the track values
            val numTimes = targetTrack.times.size
            for (j in 0 until numTimes) {
                val valueStart = j * targetValueSize + targetOffset
                if (referenceTrackType == "quaternion") {
                    // Multiply the conjugate for quaternion track types
                    Quaternion.multiplyQuaternionsFlat(
                        targetTrack.values, valueStart, targetTrack.values, valueStart, referenceValue, 0,
                    )
                } else {
                    val valueEnd = targetValueSize - targetOffset * 2
                    // Subtract each value for all other numeric track types
                    for (k in 0 until valueEnd) targetTrack.values[valueStart + k] -= referenceValue[k]
                }
            }
        }
        targetClip.blendMode = AnimationBlendMode.Additive
        return targetClip
    }
}

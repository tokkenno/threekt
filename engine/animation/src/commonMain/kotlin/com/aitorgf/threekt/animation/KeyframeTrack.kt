package com.aitorgf.threekt.animation

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.math.Interpolant
import com.aitorgf.threekt.math.interpolants.BezierInterpolant
import com.aitorgf.threekt.math.interpolants.CubicInterpolant
import com.aitorgf.threekt.math.interpolants.DiscreteInterpolant
import com.aitorgf.threekt.math.interpolants.LinearInterpolant
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.Serializable
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * Represents a timed sequence of keyframes, which are composed of lists of times and related values, and
 * which are used to animate a specific property of an object.
 *
 * Deviations from Three.js:
 * - [times] and [values] are always `DoubleArray`s (`Float64Array` in JavaScript) instead of `Float32Array`s.
 *   Boolean and string tracks store their values as numbers too; see [BooleanKeyframeTrack] and
 *   [StringKeyframeTrack].
 * - [interpolation] replaces `getInterpolation()`, and the [Interpolation] enum replaces the `Interpolate*`
 *   constants. The interpolant factory methods are protected, and track types report the interpolations they
 *   do not support through [supportsInterpolation], where Three.js sets the factory methods to `undefined`.
 * - [serialize] and [deserialize] replace the static `toJSON()` and the parsing in `AnimationClip.parse()`.
 *   The node is named after the class of the track instead of carrying a `type`.
 * - Sample times must be sorted when an interpolant is created, because the Threekt interpolants check
 *   them.
 *
 * @param name The track's name, which refers to the animated property. See [PropertyBinding.parseTrackName]
 * for the forms it can take.
 * @param times The keyframe times. Must not be empty.
 * @param values The keyframe values, [getValueSize] consecutive values per keyframe.
 * @param interpolation The interpolation type, or null for [defaultInterpolation].
 * @throws IllegalArgumentException if [times] is empty.
 */
@JsExport
abstract class KeyframeTrack(
    var name: String,
    times: DoubleArray,
    values: DoubleArray,
    interpolation: Interpolation? = null,
) : Serializable {
    /** Bezier tangents of a track, as `[time, value]` pairs per keyframe and component. */
    class Settings(
        /** Incoming control points. */
        var inTangents: DoubleArray,
        /** Outgoing control points. */
        var outTangents: DoubleArray,
    )

    /** The keyframe times. [trim] and [optimize] replace the array. */
    var times: DoubleArray = times

    /** The keyframe values. [trim] and [optimize] replace the array. */
    var values: DoubleArray = values

    /** Tangents used by [Interpolation.Bezier], or null when the track has none. */
    var settings: Settings? = null

    /** The value type name used to choose how values are mixed, such as `quaternion` or `bool`. */
    abstract val valueTypeName: String

    /** The interpolation used when none is given to the constructor. */
    open val defaultInterpolation: Interpolation get() = Interpolation.Linear

    /** The interpolation type, set with [setInterpolation]. Replaces `getInterpolation()`. */
    var interpolation: Interpolation = Interpolation.Linear
        private set

    private var interpolationSet = false

    init {
        require(times.isNotEmpty()) { "THREE.KeyframeTrack: no keyframes in track named $name" }
        setInterpolation(interpolation ?: defaultInterpolation)
    }

    /** Creates a new discrete interpolant writing into [result], or a new buffer when it is null. */
    protected open fun interpolantFactoryMethodDiscrete(result: DoubleArray?): Interpolant =
        DiscreteInterpolant(times, values, getValueSize(), result ?: DoubleArray(getValueSize()))

    /** Creates a new linear interpolant writing into [result], or a new buffer when it is null. */
    protected open fun interpolantFactoryMethodLinear(result: DoubleArray?): Interpolant =
        LinearInterpolant(times, values, getValueSize(), result ?: DoubleArray(getValueSize()))

    /** Creates a new cubic interpolant writing into [result], or a new buffer when it is null. */
    protected open fun interpolantFactoryMethodSmooth(result: DoubleArray?): Interpolant =
        CubicInterpolant(times, values, getValueSize(), result ?: DoubleArray(getValueSize()))

    /**
     * Creates a new Bézier interpolant writing into [result], with the tangents of [settings]. Without
     * tangents, the interpolant blends linearly.
     */
    protected open fun interpolantFactoryMethodBezier(result: DoubleArray?): Interpolant {
        val interpolant = BezierInterpolant(times, values, getValueSize(), result ?: DoubleArray(getValueSize()))
        settings?.let {
            interpolant.inTangents = it.inTangents
            interpolant.outTangents = it.outTangents
        }
        return interpolant
    }

    private fun factory(interpolation: Interpolation, result: DoubleArray?): Interpolant = when (interpolation) {
        Interpolation.Discrete -> interpolantFactoryMethodDiscrete(result)
        Interpolation.Linear -> interpolantFactoryMethodLinear(result)
        Interpolation.Smooth -> interpolantFactoryMethodSmooth(result)
        Interpolation.Bezier -> interpolantFactoryMethodBezier(result)
    }

    /** Whether the track type has an interpolant factory for [interpolation]. */
    protected open fun supportsInterpolation(interpolation: Interpolation): Boolean = true

    /**
     * Creates a new interpolant for the current [interpolation] that samples this track into [result], or
     * into a new buffer when it is null. Loaders can override it to provide custom interpolants.
     */
    open fun createInterpolant(result: DoubleArray? = null): Interpolant = factory(interpolation, result)

    /**
     * Sets the interpolation type. An interpolation the track type does not support is reported, and the track
     * keeps its interpolation, or falls back to [defaultInterpolation] when it has none yet. Returns this track.
     */
    fun setInterpolation(interpolation: Interpolation): KeyframeTrack {
        if (!supportsInterpolation(interpolation)) {
            val message = "unsupported interpolation for $valueTypeName keyframe track named $name"
            if (!interpolationSet) {
                check(interpolation != defaultInterpolation) { "THREE.KeyframeTrack: $message" }
                setInterpolation(defaultInterpolation)
            }
            Logger.w(tag = "engine:animation/KeyframeTrack") { message }
            return this
        }
        this.interpolation = interpolation
        interpolationSet = true
        return this
    }

    /** Returns the number of values per keyframe. */
    fun getValueSize(): Int = values.size / times.size

    /** Moves all keyframes, and the tangents, forward or backward in time by [timeOffset]. Returns this track. */
    fun shift(timeOffset: Double): KeyframeTrack {
        if (timeOffset != 0.0) {
            for (i in times.indices) times[i] += timeOffset
            settings?.let {
                shiftTangentTimes(it.inTangents, timeOffset)
                shiftTangentTimes(it.outTangents, timeOffset)
            }
        }
        return this
    }

    /** Scales all keyframe times, and the tangents, by [timeScale], as for frame to seconds conversions. Returns this track. */
    fun scale(timeScale: Double): KeyframeTrack {
        if (timeScale != 1.0) {
            for (i in times.indices) times[i] *= timeScale
            settings?.let {
                scaleTangentTimes(it.inTangents, timeScale)
                scaleTangentTimes(it.outTangents, timeScale)
            }
        }
        return this
    }

    /**
     * Removes keyframes before [startTime] and after [endTime] without changing any values within the range.
     * Keys are not shifted to the start of the track, because that would change interpolated values. At
     * least one keyframe is kept. Returns this track.
     */
    fun trim(startTime: Double, endTime: Double): KeyframeTrack {
        val times = times
        val nKeys = times.size
        var from = 0
        var to = nKeys - 1
        while (from != nKeys && times[from] < startTime) ++from
        while (to != -1 && times[to] > endTime) --to
        ++to // inclusive -> exclusive bound
        if (from != 0 || to != nKeys) {
            // empty tracks are forbidden, so keep at least one keyframe
            if (from >= to) {
                to = maxOf(to, 1)
                from = to - 1
            }
            val stride = getValueSize()
            this.times = times.copyOfRange(from, to)
            this.values = values.copyOfRange(from * stride, to * stride)
            settings?.let { tangents ->
                val first = from * stride * 2
                val last = to * stride * 2
                if (tangents.inTangents.size >= last) tangents.inTangents = tangents.inTangents.copyOfRange(first, last)
                if (tangents.outTangents.size >= last) tangents.outTangents = tangents.outTangents.copyOfRange(first, last)
            }
        }
        return this
    }

    /**
     * Performs minimal validation of the keyframes and reports the first problem found. Returns whether the
     * value size is whole, the track is not empty, and the times and values are numbers with sorted times.
     */
    fun validate(): Boolean {
        var valid = true
        if (times.isEmpty() || values.size % times.size != 0) {
            Logger.e(tag = "engine:animation/KeyframeTrack") { "Invalid value size in track $name." }
            valid = false
        }
        if (times.isEmpty()) {
            Logger.e(tag = "engine:animation/KeyframeTrack") { "Track is empty: $name." }
            valid = false
        }
        var prevTime: Double? = null
        for (i in times.indices) {
            val currTime = times[i]
            if (currTime.isNaN()) {
                Logger.e(tag = "engine:animation/KeyframeTrack") { "Time is not a valid number in track $name at $i." }
                valid = false
                break
            }
            if (prevTime != null && prevTime > currTime) {
                Logger.e(tag = "engine:animation/KeyframeTrack") { "Out of order keys in track $name at $i: $currTime after $prevTime." }
                valid = false
                break
            }
            prevTime = currTime
        }
        for (i in values.indices) {
            if (values[i].isNaN()) {
                Logger.e(tag = "engine:animation/KeyframeTrack") { "Value is not a valid number in track $name at $i." }
                valid = false
                break
            }
        }
        return valid
    }

    /**
     * Removes equivalent sequential keys, which are common in morph target sequences, and adjacent keys at
     * the same time. The arrays are replaced, because they may be shared with other tracks. Returns this track.
     */
    fun optimize(): KeyframeTrack {
        if (interpolation == Interpolation.Bezier && settings != null) return this
        // (0,0,0,0,1,1,1,0,0,0,0,0,0,0) --> (0,0,1,1,0,0)
        val times = times.copyOf()
        val values = values.copyOf()
        val stride = getValueSize()
        val smoothInterpolation = interpolation == Interpolation.Smooth
        val lastIndex = times.size - 1
        var writeIndex = 1
        for (i in 1 until lastIndex) {
            var keep = false
            val time = times[i]
            val timeNext = times[i + 1]
            // remove adjacent keyframes scheduled at the same time
            if (time != timeNext && (i != 1 || time != times[0])) {
                if (!smoothInterpolation) {
                    // remove unnecessary keyframes same as their neighbors
                    val offset = i * stride
                    val offsetP = offset - stride
                    val offsetN = offset + stride
                    for (j in 0 until stride) {
                        val value = values[offset + j]
                        if (value != values[offsetP + j] || value != values[offsetN + j]) {
                            keep = true
                            break
                        }
                    }
                } else {
                    keep = true
                }
            }
            // in-place compaction
            if (keep) {
                if (i != writeIndex) {
                    times[writeIndex] = times[i]
                    val readOffset = i * stride
                    val writeOffset = writeIndex * stride
                    for (j in 0 until stride) values[writeOffset + j] = values[readOffset + j]
                }
                ++writeIndex
            }
        }
        // flush last keyframe (compaction looks ahead)
        if (lastIndex > 0) {
            times[writeIndex] = times[lastIndex]
            val readOffset = lastIndex * stride
            val writeOffset = writeIndex * stride
            for (j in 0 until stride) values[writeOffset + j] = values[readOffset + j]
            ++writeIndex
        }
        if (writeIndex != times.size) {
            this.times = times.copyOfRange(0, writeIndex)
            this.values = values.copyOfRange(0, writeIndex * stride)
        } else {
            this.times = times
            this.values = values
        }
        return this
    }

    /** Creates a track of the same class with [name], [times] and [values], for [clone] and deserialization. */
    protected abstract fun create(name: String, times: DoubleArray, values: DoubleArray): KeyframeTrack

    /** Returns a new track of the same class with copies of the keyframes, interpolation and tangents. */
    open fun clone(): KeyframeTrack {
        val track = create(name, times.copyOf(), values.copyOf())
        track.interpolation = interpolation
        settings?.let { track.settings = Settings(it.inTangents.copyOf(), it.outTangents.copyOf()) }
        return track
    }

    /** Writes the values property; [StringKeyframeTrack] writes its strings instead of their numbers. */
    internal open fun serializeValues(): ValueNode<Any> = ValueNode("values", values.copyOf())

    /** Reads the values property written by [serializeValues]. */
    internal open fun deserializeValues(node: ObjectNode) {
        node.doubles("values")?.let { values = it.copyOf() }
    }

    override fun serialize(): ObjectNode {
        val tangents = settings
        return ObjectNode(
            this::class.simpleName ?: "KeyframeTrack",
            listOfNotNull(
                ValueNode("name", name),
                ValueNode("times", times.copyOf()),
                serializeValues(),
                if (interpolation != defaultInterpolation) ValueNode("interpolation", interpolation.name) else null,
                tangents?.let { ValueNode("inTangents", it.inTangents.copyOf()) },
                tangents?.let { ValueNode("outTangents", it.outTangents.copyOf()) },
            ),
        )
    }

    override fun deserialize(node: SerializedNode) {
        val o = ObjectNode.of(node)
        name = o.read("name", name)
        o.doubles("times")?.takeIf { it.isNotEmpty() }?.let { times = it.copyOf() }
        deserializeValues(o)
        setInterpolation(o.enum("interpolation", defaultInterpolation))
        val inTangents = o.doubles("inTangents")
        val outTangents = o.doubles("outTangents")
        settings = if (inTangents != null && outTangents != null) Settings(inTangents.copyOf(), outTangents.copyOf()) else null
    }

    internal companion object {
        /**
         * Creates an empty track of the class named [name], or null when it is not a keyframe track class.
         * Replaces `getTrackTypeForValueTypeName()`, which maps the `type` of the JSON format.
         */
        fun forClass(name: String): KeyframeTrack? {
            val times = doubleArrayOf(0.0)
            return when (name) {
                "NumberKeyframeTrack" -> com.aitorgf.threekt.animation.tracks.NumberKeyframeTrack("", times, doubleArrayOf(0.0))
                "VectorKeyframeTrack" -> com.aitorgf.threekt.animation.tracks.VectorKeyframeTrack("", times, doubleArrayOf(0.0))
                "ColorKeyframeTrack" -> com.aitorgf.threekt.animation.tracks.ColorKeyframeTrack("", times, doubleArrayOf(0.0))
                "QuaternionKeyframeTrack" -> com.aitorgf.threekt.animation.tracks.QuaternionKeyframeTrack("", times, doubleArrayOf(0.0))
                "BooleanKeyframeTrack" -> com.aitorgf.threekt.animation.tracks.BooleanKeyframeTrack("", times, arrayOf(false))
                "StringKeyframeTrack" -> com.aitorgf.threekt.animation.tracks.StringKeyframeTrack("", times, arrayOf(""))
                else -> null
            }
        }
    }
}

// tangents are [ time, value ] pairs, so only every second entry is a time
private fun shiftTangentTimes(tangents: DoubleArray, timeOffset: Double) {
    for (i in tangents.indices step 2) tangents[i] += timeOffset
}

private fun scaleTangentTimes(tangents: DoubleArray, timeScale: Double) {
    for (i in tangents.indices step 2) tangents[i] *= timeScale
}

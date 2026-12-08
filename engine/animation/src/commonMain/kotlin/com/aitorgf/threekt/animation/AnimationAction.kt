package com.aitorgf.threekt.animation

import com.aitorgf.threekt.math.Interpolant
import com.aitorgf.threekt.math.interpolants.CubicInterpolant
import kotlin.js.JsExport
import kotlin.math.abs
import kotlin.math.floor

/**
 * Schedules the playback of an [AnimationClip] on the objects of an [AnimationMixer]. Create actions with
 * [AnimationMixer.clipAction] instead of the constructor, so that the mixer binds and caches them.
 *
 * Deviations from Three.js:
 * - [LoopMode] and [AnimationBlendMode] replace the numeric constants.
 * - [repetitions] is a `Double`, so that it can be [Double.POSITIVE_INFINITY].
 * - The `finished` and `loop` events dispatched by the mixer are [AnimationActionEvent]s.
 *
 * @param mixer The mixer that controls this action.
 * @param clip The clip that holds the animation data.
 * @param localRoot The root object on which this action is performed, or null for the root of the mixer.
 * @param blendMode How the animation combines with others playing at the same time.
 */
@JsExport
class AnimationAction(
    private val mixer: AnimationMixer,
    private val clip: AnimationClip,
    internal val localRoot: Any? = null,
    /** How the animation is combined with others when two or more animations are played at the same time. */
    var blendMode: AnimationBlendMode = clip.blendMode,
) {
    private var interpolantSettings = Interpolant.Settings()

    /** One interpolant per track of the clip, bound to the buffers of [propertyBindings] by the mixer. */
    internal val interpolants: Array<Interpolant> = Array(clip.tracks.size) { clip.tracks[it].createInterpolant(null) }

    /** One property mixer per track of the clip, managed by the mixer. */
    internal val propertyBindings = arrayOfNulls<PropertyMixer>(clip.tracks.size)

    /** The position of this action in the cache of the mixer, or null when it is not cached. */
    internal var cacheIndex: Int? = null

    /** The position of this action among the known actions for its clip, or null when it is not cached. */
    internal var byClipCacheIndex: Int? = null

    private var timeScaleInterpolant: Interpolant? = null
    private var restoreTimeScale: Double? = null
    private var weightInterpolant: Interpolant? = null

    /** The loop mode, set with [setLoop]. */
    var loop = LoopMode.Repeat

    private var loopCount = -1

    // global mixer time when the action is to be started
    // it's set back to 'null' upon start of the action
    private var startTime: Double? = null

    /**
     * The local time of this action in seconds, starting with `0`. It is clamped or wrapped to
     * `[0, clip.duration]` according to the loop state. Threekt keeps repeating zero-duration poses at
     * time zero because they have no interval to wrap.
     */
    var time = 0.0

    /**
     * Scaling factor for [time]. A value of `0` pauses the animation, and negative values play it backwards.
     */
    var timeScale = 1.0

    private var effectiveTimeScale = 1.0

    /**
     * The degree of influence of this action, from `0` (no impact) to `1` (full impact). Values in between
     * blend between several actions.
     */
    var weight = 1.0

    private var effectiveWeight = 1.0

    /**
     * The number of repetitions of the clip over the course of this action, set with [setLoop]. It has no
     * effect when [loop] is [LoopMode.Once].
     */
    var repetitions = Double.POSITIVE_INFINITY

    /** Whether the playback of the action is paused. */
    var paused = false

    /**
     * Whether the action has any impact. When it is enabled again, the animation continues from its current
     * [time]: disabling it does not reset it.
     */
    var enabled = true

    /**
     * Whether the animation pauses on its last frame when its last loop has finished. Otherwise [enabled] is
     * set to `false` then, so that the action has no further impact. It has no effect when the action is
     * interrupted.
     */
    var clampWhenFinished = false

    /** Whether a smooth interpolation has a zero slope at the start, without separate clips for start, loop and end. */
    var zeroSlopeAtStart = true

    /** Whether a smooth interpolation has a zero slope at the end, without separate clips for start, loop and end. */
    var zeroSlopeAtEnd = true

    /** Starts the playback of the animation. Returns this action. */
    fun play(): AnimationAction {
        mixer.activateAction(this)
        return this
    }

    /** Stops the playback of the animation and resets it. Returns this action. */
    fun stop(): AnimationAction {
        mixer.deactivateAction(this)
        return reset()
    }

    /**
     * Resets the playback of the animation: unpauses and enables it, restarts the clip, forgets previous
     * loops and the scheduled start, and stops fading and warping. Returns this action.
     */
    fun reset(): AnimationAction {
        paused = false
        enabled = true
        time = 0.0 // restart clip
        loopCount = -1 // forget previous loops
        startTime = null // forget scheduling
        return stopFading().stopWarping()
    }

    /** Returns whether the animation is running: enabled, not paused, with a time scale and started. */
    fun isRunning(): Boolean =
        enabled && !paused && timeScale != 0.0 && startTime == null && mixer.isActiveAction(this)

    /** Returns whether [play] has been called. */
    fun isScheduled(): Boolean = mixer.isActiveAction(this)

    /** Sets the mixer time, in seconds, at which the animation starts. Returns this action. */
    fun startAt(time: Double): AnimationAction {
        startTime = time
        return this
    }

    /** Sets the [loop] mode and the number of [repetitions]. Returns this action. */
    fun setLoop(mode: LoopMode, repetitions: Double): AnimationAction {
        loop = mode
        this.repetitions = repetitions
        return this
    }

    /**
     * Sets [weight] and stops fading. The effective weight is zero while the action is disabled. Returns this
     * action.
     */
    fun setEffectiveWeight(weight: Double): AnimationAction {
        this.weight = weight
        // note: same logic as when updated at runtime
        effectiveWeight = if (enabled) weight else 0.0
        return stopFading()
    }

    /** Returns the weight resulting from [weight], fading and [enabled] at the last update. */
    fun getEffectiveWeight(): Double = effectiveWeight

    /** Fades the animation in by increasing its weight from `0` to `1` within [duration] seconds. Returns this action. */
    fun fadeIn(duration: Double): AnimationAction = scheduleFading(duration, 0.0, 1.0)

    /** Fades the animation out by decreasing its weight from `1` to `0` within [duration] seconds. Returns this action. */
    fun fadeOut(duration: Double): AnimationAction = scheduleFading(duration, 1.0, 0.0)

    /**
     * Fades this action in and [fadeOutAction] out within [duration] seconds. With [warp], the time scales of
     * both actions are also warped so that their clip durations match during the fade. Returns this action.
     */
    fun crossFadeFrom(fadeOutAction: AnimationAction, duration: Double, warp: Boolean = false): AnimationAction {
        fadeOutAction.fadeOut(duration)
        fadeIn(duration)
        if (warp) {
            val fadeInDuration = clip.duration
            val fadeOutDuration = fadeOutAction.clip.duration
            val startEndRatio = fadeOutDuration / fadeInDuration
            val endStartRatio = fadeInDuration / fadeOutDuration
            fadeOutAction.restoreTimeScale = fadeOutAction.timeScale
            restoreTimeScale = timeScale
            fadeOutAction.warp(1.0, startEndRatio, duration)
            this.warp(endStartRatio, 1.0, duration)
        }
        return this
    }

    /** Fades this action out and [fadeInAction] in within [duration] seconds, as [crossFadeFrom]. Returns this action. */
    fun crossFadeTo(fadeInAction: AnimationAction, duration: Double, warp: Boolean = false): AnimationAction =
        fadeInAction.crossFadeFrom(this, duration, warp)

    /** Stops any fading applied to this action. Returns this action. */
    fun stopFading(): AnimationAction {
        val interpolant = weightInterpolant
        if (interpolant != null) {
            weightInterpolant = null
            mixer.takeBackControlInterpolant(interpolant)
        }
        return this
    }

    /**
     * Sets [timeScale] and stops warping. The effective time scale is zero while the action is paused.
     * Returns this action.
     */
    fun setEffectiveTimeScale(timeScale: Double): AnimationAction {
        this.timeScale = timeScale
        effectiveTimeScale = if (paused) 0.0 else timeScale
        return stopWarping()
    }

    /** Returns the time scale resulting from [timeScale], warping and [paused] at the last update. */
    fun getEffectiveTimeScale(): Double = effectiveTimeScale

    /** Sets [timeScale] so that a single loop of the clip lasts [duration] seconds, and stops warping. Returns this action. */
    fun setDuration(duration: Double): AnimationAction {
        timeScale = clip.duration / duration
        return stopWarping()
    }

    /** Copies the [time] and [timeScale] of [action] and stops warping. Returns this action. */
    fun syncWith(action: AnimationAction): AnimationAction {
        time = action.time
        timeScale = action.timeScale
        return stopWarping()
    }

    /** Decelerates the animation to a stop within [duration] seconds. Returns this action. */
    fun halt(duration: Double): AnimationAction = warp(effectiveTimeScale, 0.0, duration)

    /**
     * Changes the playback speed within [duration] seconds, by changing [timeScale] gradually from
     * [startTimeScale] to [endTimeScale]. Returns this action.
     */
    fun warp(startTimeScale: Double, endTimeScale: Double, duration: Double): AnimationAction {
        val now = mixer.time
        val timeScale = timeScale
        val interpolant = timeScaleInterpolant ?: mixer.lendControlInterpolant().also { timeScaleInterpolant = it }
        val times = interpolant.parameterPositions
        val values = interpolant.sampleValues
        times[0] = now
        times[1] = now + duration
        values[0] = startTimeScale / timeScale
        values[1] = endTimeScale / timeScale
        return this
    }

    /** Stops any warping applied to this action. Returns this action. */
    fun stopWarping(): AnimationAction {
        val interpolant = timeScaleInterpolant
        if (interpolant != null) {
            timeScaleInterpolant = null
            mixer.takeBackControlInterpolant(interpolant)
        }
        restoreTimeScale = null
        return this
    }

    /** Returns the mixer that controls this action. */
    fun getMixer(): AnimationMixer = mixer

    /** Returns the clip that holds the animation data of this action. */
    fun getClip(): AnimationClip = clip

    /** Returns the root object on which this action is performed: an `Object3D` or an [AnimationObjectGroup]. */
    fun getRoot(): Any = localRoot ?: mixer.getRoot()

    // Internal

    /** Advances the action to the mixer [time] and accumulates its values; called by the mixer. */
    internal fun update(time: Double, deltaTime: Double, timeDirection: Double, accuIndex: Int) {
        if (!enabled) {
            // call updateWeight() to update effectiveWeight
            updateWeight(time)
            return
        }
        var delta = deltaTime
        val startTime = startTime
        if (startTime != null) {
            // check for scheduled start of action
            val timeRunning = (time - startTime) * timeDirection
            if (timeRunning < 0 || timeDirection == 0.0) {
                delta = 0.0
            } else {
                this.startTime = null // unschedule
                delta = timeDirection * timeRunning
            }
        }
        // apply time scale and advance time
        delta *= updateTimeScale(time)
        val clipTime = updateTime(delta)
        // note: updateTime may disable the action resulting in
        // an effective weight of 0
        val weight = updateWeight(time)
        if (weight > 0) {
            val interpolants = interpolants
            val propertyMixers = propertyBindings
            when (blendMode) {
                AnimationBlendMode.Additive -> for (j in interpolants.indices) {
                    interpolants[j].evaluate(clipTime)
                    propertyMixers[j]!!.accumulateAdditive(weight)
                }
                AnimationBlendMode.Normal -> for (j in interpolants.indices) {
                    interpolants[j].evaluate(clipTime)
                    propertyMixers[j]!!.accumulate(accuIndex, weight)
                }
            }
        }
    }

    private fun updateWeight(time: Double): Double {
        var weight = 0.0
        if (enabled) {
            weight = this.weight
            val interpolant = weightInterpolant
            if (interpolant != null) {
                val interpolantValue = interpolant.evaluate(time)[0]
                weight *= interpolantValue
                if (time > interpolant.parameterPositions[1]) {
                    stopFading()
                    if (interpolantValue == 0.0) {
                        // faded out, disable
                        enabled = false
                    }
                }
            }
        }
        effectiveWeight = weight
        return weight
    }

    private fun updateTimeScale(time: Double): Double {
        var timeScale = 0.0
        if (!paused) {
            timeScale = this.timeScale
            val interpolant = timeScaleInterpolant
            if (interpolant != null) {
                val interpolantValue = interpolant.evaluate(time)[0]
                timeScale *= interpolantValue
                if (time > interpolant.parameterPositions[1]) {
                    if (timeScale == 0.0) {
                        // motion has halted, pause
                        paused = true
                    } else {
                        restoreTimeScale?.let { timeScale = it }
                        // warp done - apply final time scale
                        this.timeScale = timeScale
                    }
                    stopWarping()
                }
            }
        }
        effectiveTimeScale = timeScale
        return timeScale
    }

    private fun updateTime(deltaTime: Double): Double {
        val duration = clip.duration
        val loop = loop
        // A single-frame pose has no loop interval. Keep sampling its only time instead of wrapping by zero.
        if (duration == 0.0 && loop != LoopMode.Once) {
            time = 0.0
            return 0.0
        }
        var time = this.time + deltaTime
        var loopCount = loopCount
        val pingPong = loop == LoopMode.PingPong

        if (deltaTime == 0.0) {
            if (loopCount == -1) return time
            return if (pingPong && (loopCount and 1) == 1) duration - time else time
        }

        if (loop == LoopMode.Once) {
            if (loopCount == -1) {
                // just started
                this.loopCount = 0
                setEndings(atStart = true, atEnd = true, pingPong = false)
            }
            val stopped = when {
                time >= duration -> {
                    time = duration
                    true
                }
                time < 0 -> {
                    time = 0.0
                    true
                }
                else -> {
                    this.time = time
                    false
                }
            }
            if (stopped) {
                if (clampWhenFinished) paused = true else enabled = false
                this.time = time
                mixer.dispatchEvent(AnimationActionEvent.finished(this, if (deltaTime < 0) -1 else 1))
            }
        } else { // repetitive Repeat or PingPong
            if (loopCount == -1) {
                // just started
                if (deltaTime >= 0) {
                    loopCount = 0
                    setEndings(atStart = true, atEnd = repetitions == 0.0, pingPong = pingPong)
                } else {
                    // when looping in reverse direction, the initial
                    // transition through zero counts as a repetition,
                    // so leave loopCount at -1
                    setEndings(atStart = repetitions == 0.0, atEnd = true, pingPong = pingPong)
                }
            }
            if (time !in 0.0..<duration) {
                // wrap around
                val loopDelta = floor(time / duration) // signed
                time -= duration * loopDelta
                loopCount += abs(loopDelta).toInt()
                val pending = repetitions - loopCount
                if (pending <= 0) {
                    // have to stop (switch state, clamp time, fire event)
                    if (clampWhenFinished) paused = true else enabled = false
                    time = if (deltaTime > 0) duration else 0.0
                    this.time = time
                    mixer.dispatchEvent(AnimationActionEvent.finished(this, if (deltaTime > 0) 1 else -1))
                } else {
                    // keep running
                    if (pending == 1.0) {
                        // entering the last round
                        val atStart = deltaTime < 0
                        setEndings(atStart, !atStart, pingPong)
                    } else {
                        setEndings(atStart = false, atEnd = false, pingPong = pingPong)
                    }
                    this.loopCount = loopCount
                    this.time = time
                    mixer.dispatchEvent(AnimationActionEvent.loop(this, loopDelta.toInt()))
                }
            } else {
                this.loopCount = loopCount
                this.time = time
            }
            if (pingPong && (loopCount and 1) == 1) {
                // invert time for the "pong round"
                return duration - time
            }
        }
        return time
    }

    private fun setEndings(atStart: Boolean, atEnd: Boolean, pingPong: Boolean) {
        val settings = if (pingPong) {
            Interpolant.Settings(Interpolant.Ending.ZeroSlope, Interpolant.Ending.ZeroSlope)
        } else {
            // assuming for LoopOnce atStart == atEnd == true
            Interpolant.Settings(
                endingStart = when {
                    !atStart -> Interpolant.Ending.WrapAround
                    zeroSlopeAtStart -> Interpolant.Ending.ZeroSlope
                    else -> Interpolant.Ending.ZeroCurvature
                },
                endingEnd = when {
                    !atEnd -> Interpolant.Ending.WrapAround
                    zeroSlopeAtEnd -> Interpolant.Ending.ZeroSlope
                    else -> Interpolant.Ending.ZeroCurvature
                },
            )
        }
        // Three.js shares one settings object with the interpolants; Threekt assigns it to the cubic ones.
        if (settings == interpolantSettings) return
        interpolantSettings = settings
        for (interpolant in interpolants) if (interpolant is CubicInterpolant) interpolant.settings = settings
    }

    private fun scheduleFading(duration: Double, weightNow: Double, weightThen: Double): AnimationAction {
        val now = mixer.time
        val interpolant = weightInterpolant ?: mixer.lendControlInterpolant().also { weightInterpolant = it }
        val times = interpolant.parameterPositions
        val values = interpolant.sampleValues
        times[0] = now
        values[0] = weightNow
        times[1] = now + duration
        values[1] = weightThen
        return this
    }
}

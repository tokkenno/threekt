package com.aitorgf.threekt.animation

import kotlin.js.JsExport

/**
 * How an [AnimationAction] repeats its clip. Replaces the Three.js constants `LoopOnce`, `LoopRepeat` and
 * `LoopPingPong`.
 */
@JsExport
enum class LoopMode {
    /** Plays the clip once. */
    Once,

    /** Plays the clip [AnimationAction.repetitions] times, jumping from the end back to the start. */
    Repeat,

    /** Plays the clip [AnimationAction.repetitions] times, alternating forward and backward. */
    PingPong,
}

package com.aitorgf.threekt.animation

import com.aitorgf.threekt.core.DispatchedEvent
import kotlin.js.JsExport

/**
 * The `finished` and `loop` events that an [AnimationMixer] dispatches for its [action]. Three.js dispatches
 * plain objects with the same fields.
 */
@JsExport
class AnimationActionEvent(
    type: String,
    /** The action that finished or looped. */
    val action: AnimationAction,
    /** For `finished`, `1` when the action played forward and `-1` when it played backward; otherwise `0`. */
    val direction: Int = 0,
    /** For `loop`, the signed number of loops completed in the update; otherwise `0`. */
    val loopDelta: Int = 0,
) : DispatchedEvent(type) {
    internal companion object {
        fun finished(action: AnimationAction, direction: Int) = AnimationActionEvent("finished", action, direction = direction)

        fun loop(action: AnimationAction, loopDelta: Int) = AnimationActionEvent("loop", action, loopDelta = loopDelta)
    }
}

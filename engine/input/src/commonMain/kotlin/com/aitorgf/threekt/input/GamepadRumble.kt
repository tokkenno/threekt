package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Vibration effect for [GamepadSource.vibrate], with the parameters of the browser's `dual-rumble` and
 * `trigger-rumble` effects, which SDL's rumble functions also take. Magnitudes go from 0 to 1 and are clamped:
 * [strongMagnitude] drives the low-frequency motor, [weakMagnitude] the high-frequency one, and [leftTrigger] and
 * [rightTrigger] the motors in the triggers of controllers that have them, such as Xbox One and Series pads.
 * The effect lasts [durationMs] milliseconds after [startDelayMs].
 */
@JsExport
class GamepadRumble(
    durationMs: Double,
    strongMagnitude: Double = 0.0,
    weakMagnitude: Double = 0.0,
    leftTrigger: Double = 0.0,
    rightTrigger: Double = 0.0,
    startDelayMs: Double = 0.0,
) {
    val durationMs: Double = durationMs.coerceAtLeast(0.0)
    val strongMagnitude: Double = strongMagnitude.coerceIn(0.0, 1.0)
    val weakMagnitude: Double = weakMagnitude.coerceIn(0.0, 1.0)
    val leftTrigger: Double = leftTrigger.coerceIn(0.0, 1.0)
    val rightTrigger: Double = rightTrigger.coerceIn(0.0, 1.0)
    val startDelayMs: Double = startDelayMs.coerceAtLeast(0.0)

    /** Whether the effect drives the trigger motors. */
    val usesTriggers: Boolean get() = leftTrigger > 0.0 || rightTrigger > 0.0
}

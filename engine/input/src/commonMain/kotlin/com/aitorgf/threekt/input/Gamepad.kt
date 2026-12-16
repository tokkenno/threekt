package com.aitorgf.threekt.input

import kotlin.js.JsExport
import kotlin.math.sqrt

/**
 * State of a gamepad after a [GamepadSource.update]. [index] is its slot, which stays the same while it is
 * connected. [id] identifies the model, as the browser's `Gamepad.id` or GLFW's joystick GUID, and [name] is
 * readable.
 *
 * When [mapped] is true the platform knows the gamepad and arranges it in the standard layout that
 * [GamepadButton] and [GamepadAxis] describe. Otherwise only [rawButtons] and [rawAxes], in the device's own order,
 * carry its input, as for flight sticks and wheels.
 */
@JsExport
class Gamepad internal constructor(
    val index: Int,
    val id: String,
    val name: String,
    val mapped: Boolean,
    val connected: Boolean,
    /** Whether [GamepadSource.vibrate] can drive its two main motors. */
    val canRumble: Boolean,
    /** Whether [GamepadSource.vibrate] can drive motors in its triggers. */
    val canRumbleTriggers: Boolean,
    private val values: DoubleArray,
    private val pressed: BooleanArray,
    private val previous: BooleanArray,
    private val sticks: DoubleArray,
    /** Every axis as the device reports it, from -1 to 1, without the dead zone. */
    val rawAxes: DoubleArray,
    /** Every button as the device reports it, from 0 to 1. */
    val rawButtons: DoubleArray,
) {
    /** How far [button] is pressed, from 0 to 1; analog only for the triggers on most gamepads. */
    fun value(button: GamepadButton): Double = values[button.ordinal]

    /** Whether [button] is held. */
    fun isPressed(button: GamepadButton): Boolean = pressed[button.ordinal]

    /** Whether [button] went down since the previous update. */
    fun wasPressed(button: GamepadButton): Boolean = pressed[button.ordinal] && !previous[button.ordinal]

    /** Whether [button] went up since the previous update. */
    fun wasReleased(button: GamepadButton): Boolean = !pressed[button.ordinal] && previous[button.ordinal]

    /** The position of [axis], from -1 to 1, with [GamepadSource.stickDeadzone] applied. */
    fun axis(axis: GamepadAxis): Double = sticks[axis.ordinal]

    internal fun pressedButtons(): BooleanArray = pressed

    internal fun disconnected(): Gamepad = Gamepad(
        index, id, name, mapped, false, canRumble, canRumbleTriggers, values, pressed, pressed, sticks, rawAxes, rawButtons,
    )

    companion object {
        /** The value from which the triggers of platforms that report only their position count as pressed. */
        const val TRIGGER_THRESHOLD: Double = 0.12
    }
}

/**
 * Rescales the stick at ([x], [y]) so that the circle of radius [deadzone] reads zero and the edge still reads one,
 * keeping its direction. Writes the result to [target] at [offset].
 */
internal fun applyRadialDeadzone(x: Double, y: Double, deadzone: Double, target: DoubleArray, offset: Int) {
    val magnitude = sqrt(x * x + y * y)
    if (magnitude <= deadzone || magnitude == 0.0) {
        target[offset] = 0.0
        target[offset + 1] = 0.0
        return
    }
    val scale = ((minOf(magnitude, 1.0) - deadzone) / (1.0 - deadzone)) / magnitude
    target[offset] = x * scale
    target[offset + 1] = y * scale
}

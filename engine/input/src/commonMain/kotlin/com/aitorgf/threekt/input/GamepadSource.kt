package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Delivers the gamepads of a platform, such as `DomGamepadSource` in the browser or `GlfwGamepadSource` on the JVM.
 * Platforms report gamepads by polling, so call [update] once per frame, before reading [gamepads]; it also tells
 * the [GamepadListener]s what changed since the previous call.
 */
@JsExport
interface GamepadSource {
    /** The connected gamepads after the latest [update], by increasing [Gamepad.index]. */
    val gamepads: Array<Gamepad>

    /**
     * Radius of the circle around each stick's centre that reads as zero, from 0 to 1, against the noise of sticks
     * at rest. The rest of the range is rescaled to start at zero. Defaults to 0.1.
     */
    var stickDeadzone: Double

    /** Reads every gamepad and notifies the listeners of the changes. */
    fun update()

    /** The connected gamepad in slot [index] after the latest [update], or null. */
    fun getGamepad(index: Int): Gamepad?

    /** Starts notifying [listener]. Adding the same listener twice has no effect. */
    fun addGamepadListener(listener: GamepadListener)

    /** Stops notifying [listener]. */
    fun removeGamepadListener(listener: GamepadListener)

    /**
     * Plays [rumble] on the gamepad in slot [index], replacing the effect playing. Returns false when the gamepad is
     * missing or cannot vibrate, as [Gamepad.canRumble] and [Gamepad.canRumbleTriggers] tell; trigger motors are
     * skipped on gamepads without them.
     */
    fun vibrate(index: Int, rumble: GamepadRumble): Boolean

    /** Stops the vibration of the gamepad in slot [index]. */
    fun stopVibration(index: Int)
}

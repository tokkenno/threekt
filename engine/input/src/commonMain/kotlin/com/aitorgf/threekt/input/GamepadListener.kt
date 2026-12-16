package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Receives the changes a [GamepadSource] finds on each [GamepadSource.update]. Every method does nothing by default.
 * Sticks and trigger values change continuously, so they have no events: read them from [Gamepad] each frame.
 */
@JsExport
interface GamepadListener {
    /** A gamepad appeared. Browsers expose a gamepad only after one of its buttons is pressed. */
    fun onGamepadConnected(gamepad: Gamepad) {}

    /**
     * A gamepad was disconnected. [gamepad] is its last state, with [Gamepad.connected] false; its held buttons get no
     * up events, so listeners should forget them.
     */
    fun onGamepadDisconnected(gamepad: Gamepad) {}

    /** A button of a gamepad with the standard layout was pressed. */
    fun onGamepadButtonDown(gamepad: Gamepad, button: GamepadButton) {}

    /** A button of a gamepad with the standard layout was released. */
    fun onGamepadButtonUp(gamepad: Gamepad, button: GamepadButton) {}
}

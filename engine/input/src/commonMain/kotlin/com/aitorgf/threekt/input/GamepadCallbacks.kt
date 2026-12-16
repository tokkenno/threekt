package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * [GamepadListener] that forwards each event to a function, for JavaScript and TypeScript, which cannot implement
 * Kotlin interfaces. Unset functions ignore their events.
 */
@JsExport
class GamepadCallbacks : GamepadListener {
    var connected: ((Gamepad) -> Unit)? = null
    var disconnected: ((Gamepad) -> Unit)? = null
    var buttonDown: ((Gamepad, GamepadButton) -> Unit)? = null
    var buttonUp: ((Gamepad, GamepadButton) -> Unit)? = null

    override fun onGamepadConnected(gamepad: Gamepad) { connected?.invoke(gamepad) }
    override fun onGamepadDisconnected(gamepad: Gamepad) { disconnected?.invoke(gamepad) }
    override fun onGamepadButtonDown(gamepad: Gamepad, button: GamepadButton) { buttonDown?.invoke(gamepad, button) }
    override fun onGamepadButtonUp(gamepad: Gamepad, button: GamepadButton) { buttonUp?.invoke(gamepad, button) }
}

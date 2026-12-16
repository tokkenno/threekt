package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Platform-independent key event. [code] names the physical key by its place on a US keyboard, as the browser's
 * `KeyboardEvent.code` does, such as `KeyW` or `ArrowLeft`, whatever the layout: use it for game and camera keys.
 * [key] is what the key means with the current layout and modifiers, as `KeyboardEvent.key`, such as `w`, `W`,
 * `Enter` or `Shift`, or empty when the platform cannot tell. [repeat] is true for the key-downs that a held key
 * repeats.
 */
@JsExport
class KeyInput(
    val code: String,
    val ctrlKey: Boolean = false,
    val metaKey: Boolean = false,
    val shiftKey: Boolean = false,
    val altKey: Boolean = false,
    val key: String = "",
    val repeat: Boolean = false,
) {
    /** Whether Ctrl, Meta, or Shift was held. Alt is left out, as the camera controls ignore it. */
    val hasModifier: Boolean get() = ctrlKey || metaKey || shiftKey
}

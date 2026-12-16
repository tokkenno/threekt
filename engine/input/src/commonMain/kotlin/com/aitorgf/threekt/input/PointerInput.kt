package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Platform-independent pointer event. [x] and [y] are in the same coordinate space as [InputSurface.left] and
 * [InputSurface.top].
 *
 * [button] is the button that changed: `0` for the primary, `1` for the middle, `2` for the secondary, `3` for back
 * and `4` for forward, or `-1` for moves that change no button, as in the browser. [buttons] holds every button
 * pressed after the event, as a bit mask: `1` primary, `2` secondary, `4` middle, `8` back and `16` forward, as the
 * browser's `PointerEvent.buttons`.
 *
 * [movementX] and [movementY] are the distance moved since the previous move of this pointer, in the same units.
 * They keep changing while the pointer is locked, when [x] and [y] stay still.
 */
@JsExport
class PointerInput(
    val pointerId: Int,
    val pointerType: PointerType,
    val x: Double,
    val y: Double,
    val button: Int = 0,
    val ctrlKey: Boolean = false,
    val metaKey: Boolean = false,
    val shiftKey: Boolean = false,
    val altKey: Boolean = false,
    val buttons: Int = 0,
    val movementX: Double = 0.0,
    val movementY: Double = 0.0,
) {
    /** Whether Ctrl, Meta, or Shift was held, which swaps rotation and panning. */
    val hasModifier: Boolean get() = ctrlKey || metaKey || shiftKey

    /** Whether [button], one of the [button] numbers, is held according to [buttons]. */
    fun isPressed(button: Int): Boolean = buttons and buttonMask(button) != 0

    companion object {
        /** The bit of [buttons] for a [button] number, or 0 for an unknown button. */
        fun buttonMask(button: Int): Int = when (button) {
            0 -> 1
            1 -> 4
            2 -> 2
            3 -> 8
            4 -> 16
            else -> 0
        }
    }
}

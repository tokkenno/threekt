package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Rectangular area, such as a canvas or a window, that delivers pointer and wheel input. Its bounds use the same
 * coordinate space as [PointerInput.x] and [PointerInput.y]. While it has listeners, it captures pressed pointers
 * and disables platform gestures such as touch scrolling.
 */
@JsExport
interface InputSurface : InputSource {
    /** Left edge of the surface. */
    val left: Double
    /** Top edge of the surface. */
    val top: Double
    /** Width of the surface. */
    val width: Double
    /** Height of the surface. */
    val height: Double
    /** Cursor shown over the surface. */
    var cursor: Cursor

    /** Whether the pointer is locked to the surface. */
    val pointerLocked: Boolean

    /**
     * Hides the pointer and locks it to the surface, so that moves report only [PointerInput.movementX] and
     * [PointerInput.movementY], without limits, as first-person cameras need. Listeners hear
     * [InputListener.onPointerLockChange] when it takes effect. Browsers grant it only after a click or key press
     * and release it when the user presses Escape; GLFW does the same on Escape and when the window loses focus.
     */
    fun requestPointerLock()

    /** Releases the pointer locked by [requestPointerLock]. Has no effect when it is not locked. */
    fun exitPointerLock()
}

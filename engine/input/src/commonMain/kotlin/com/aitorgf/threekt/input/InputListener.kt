package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Receives input from an [InputSource]. Every method does nothing by default, so listeners override only the events
 * they use. Methods that return a Boolean report whether the event was handled, in which case the source suppresses
 * the platform's default action, such as scrolling.
 */
@JsExport
interface InputListener {
    /** A pointer was pressed on the surface. The surface keeps delivering its moves until it is released. */
    fun onPointerDown(input: PointerInput) {}

    /**
     * A pointer moved: over the surface, or anywhere while it is pressed. Pressing or releasing a second button
     * while another is held also arrives as a move, with the new [PointerInput.buttons]. While the pointer is
     * locked, only [PointerInput.movementX] and [PointerInput.movementY] change.
     */
    fun onPointerMove(input: PointerInput) {}

    /** A pointer was released or its gesture was cancelled. */
    fun onPointerUp(input: PointerInput) {}

    /** A pointer that was not pressed left the surface. */
    fun onPointerLeave(input: PointerInput) {}

    /** The wheel moved over the surface. */
    fun onWheel(input: WheelInput): Boolean = false

    /** The platform is about to show a context menu over the surface. */
    fun onContextMenu(): Boolean = false

    /** A key was pressed, or repeated while held, in which case [KeyInput.repeat] is true. */
    fun onKeyDown(input: KeyInput): Boolean = false

    /** A key was released. */
    fun onKeyUp(input: KeyInput): Boolean = false

    /** The pointer was locked to the surface, or released from it, as [InputSurface.requestPointerLock] describes. */
    fun onPointerLockChange(locked: Boolean) {}

    /**
     * The source gained or lost the keyboard focus. Keys and buttons held when it is lost are released without
     * their up events, so listeners that track held keys should forget them.
     */
    fun onFocusChange(focused: Boolean) {}
}

package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * [InputListener] that forwards each event to a function, for JavaScript and TypeScript, which cannot implement
 * Kotlin interfaces, and for short Kotlin listeners. Unset functions ignore their events; the functions that return
 * a Boolean report whether they handled the event, as the [InputListener] methods do.
 *
 * ```ts
 * const callbacks = new InputCallbacks();
 * callbacks.keyDown = input => input.code === 'Space';
 * surface.addInputListener(callbacks);
 * ```
 */
@JsExport
class InputCallbacks : InputListener {
    var pointerDown: ((PointerInput) -> Unit)? = null
    var pointerMove: ((PointerInput) -> Unit)? = null
    var pointerUp: ((PointerInput) -> Unit)? = null
    var pointerLeave: ((PointerInput) -> Unit)? = null
    var wheel: ((WheelInput) -> Boolean)? = null
    var contextMenu: (() -> Boolean)? = null
    var keyDown: ((KeyInput) -> Boolean)? = null
    var keyUp: ((KeyInput) -> Boolean)? = null
    var pointerLockChange: ((Boolean) -> Unit)? = null
    var focusChange: ((Boolean) -> Unit)? = null

    override fun onPointerDown(input: PointerInput) { pointerDown?.invoke(input) }
    override fun onPointerMove(input: PointerInput) { pointerMove?.invoke(input) }
    override fun onPointerUp(input: PointerInput) { pointerUp?.invoke(input) }
    override fun onPointerLeave(input: PointerInput) { pointerLeave?.invoke(input) }
    // JavaScript callbacks may return nothing, which counts as not handled.
    override fun onWheel(input: WheelInput): Boolean = wheel?.invoke(input) == true
    override fun onContextMenu(): Boolean = contextMenu?.invoke() == true
    override fun onKeyDown(input: KeyInput): Boolean = keyDown?.invoke(input) == true
    override fun onKeyUp(input: KeyInput): Boolean = keyUp?.invoke(input) == true
    override fun onPointerLockChange(locked: Boolean) { pointerLockChange?.invoke(locked) }
    override fun onFocusChange(focused: Boolean) { focusChange?.invoke(focused) }
}

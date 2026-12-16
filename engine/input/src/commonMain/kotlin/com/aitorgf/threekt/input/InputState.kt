package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Keeps the state of the input that its sources deliver, for code that polls it once per frame instead of
 * reacting to events, such as first-person and fly cameras: which keys and buttons are held, where the pointer is,
 * and how far the pointer and the wheel moved since [endFrame].
 *
 * Add it as a listener to an [InputSurface] and, for keys in the browser, to a `DomInputSource`:
 * `surface.addInputListener(state)`. It forgets held keys and buttons when a source loses the focus, since their up
 * events never arrive. It handles no event unless [handleKeys] is true, so the platform keeps its default actions.
 */
@JsExport
class InputState : InputListener {
    private val keys = linkedSetOf<String>()

    /** Whether key events are reported as handled, which stops the browser from scrolling with arrows and Space. */
    var handleKeys = false

    /** Whether a pointer is over the surface or pressed. */
    var pointerInside = false
        private set
    /** The pointer position after the latest event, in surface coordinates. */
    var pointerX = 0.0
        private set
    /** The pointer position after the latest event, in surface coordinates. */
    var pointerY = 0.0
        private set
    /** The buttons held, as the [PointerInput.buttons] bit mask. */
    var buttons = 0
        private set
    /** Whether the pointer is locked to the surface. */
    var pointerLocked = false
        private set

    /** Pointer movement since [endFrame], in surface units; it keeps counting while the pointer is locked. */
    var movementX = 0.0
        private set
    /** Pointer movement since [endFrame], in surface units; it keeps counting while the pointer is locked. */
    var movementY = 0.0
        private set
    /** Horizontal wheel movement since [endFrame], in pixels, positive to the right. */
    var wheelX = 0.0
        private set
    /** Vertical wheel movement since [endFrame], in pixels, positive down. */
    var wheelY = 0.0
        private set

    /** The [KeyInput.code] of every held key, in the order they were pressed. */
    val pressedKeys: Array<String> get() = keys.toTypedArray()

    /** Whether the key with this [KeyInput.code], such as `KeyW`, is held. */
    fun isKeyDown(code: String): Boolean = code in keys

    /** Whether the button with this [PointerInput.button] number is held. */
    fun isButtonDown(button: Int): Boolean = buttons and PointerInput.buttonMask(button) != 0

    /** Clears the movement and wheel counted since the previous call. Call it after reading them each frame. */
    fun endFrame() {
        movementX = 0.0
        movementY = 0.0
        wheelX = 0.0
        wheelY = 0.0
    }

    /** Forgets every held key and button and the counted movement. */
    fun reset() {
        keys.clear()
        buttons = 0
        endFrame()
    }

    override fun onPointerDown(input: PointerInput) = pointer(input, inside = true)

    override fun onPointerMove(input: PointerInput) {
        pointer(input, inside = true)
        movementX += input.movementX
        movementY += input.movementY
    }

    override fun onPointerUp(input: PointerInput) = pointer(input, inside = true)

    override fun onPointerLeave(input: PointerInput) = pointer(input, inside = false)

    override fun onWheel(input: WheelInput): Boolean {
        wheelX += input.deltaX
        wheelY += input.deltaY
        return false
    }

    override fun onKeyDown(input: KeyInput): Boolean {
        keys.add(input.code)
        return handleKeys
    }

    override fun onKeyUp(input: KeyInput): Boolean {
        keys.remove(input.code)
        return handleKeys
    }

    override fun onPointerLockChange(locked: Boolean) {
        pointerLocked = locked
    }

    override fun onFocusChange(focused: Boolean) {
        if (!focused) {
            keys.clear()
            buttons = 0
        }
    }

    private fun pointer(input: PointerInput, inside: Boolean) {
        pointerX = input.x
        pointerY = input.y
        buttons = input.buttons
        pointerInside = inside || buttons != 0
    }
}

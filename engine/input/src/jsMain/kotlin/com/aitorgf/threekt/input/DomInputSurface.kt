package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Adapts the pointer, wheel, context-menu and pointer-lock events of a DOM [element], usually a canvas, to an
 * [InputSurface]. Coordinates are client (viewport) pixels. DOM listeners are attached while the surface has at
 * least one [InputListener]; during that time touch scrolling is disabled on the element and each pressed pointer
 * is captured so that moves outside the element are still delivered.
 *
 * Keys arrive through a [DomInputSource], usually on `window`. The surface reports the window's focus changes, so
 * listeners can release the buttons held when the user switches away.
 */
@JsExport
class DomInputSurface(private val element: dynamic) : InputSurface {
    private val listeners = InputListenerList()
    private val pressed = mutableListOf<Int>()
    private val document: dynamic = element.ownerDocument
    private val window: dynamic = document.defaultView
    private var controlActive = false
    private var previousTouchAction = ""

    override val left: Double
        get() = element.getBoundingClientRect().left.unsafeCast<Double>() + element.clientLeft.unsafeCast<Double>()
    override val top: Double
        get() = element.getBoundingClientRect().top.unsafeCast<Double>() + element.clientTop.unsafeCast<Double>()
    override val width: Double get() = element.clientWidth.unsafeCast<Double>()
    override val height: Double get() = element.clientHeight.unsafeCast<Double>()

    override var cursor = Cursor.Auto
        set(value) {
            field = value
            element.style.cursor = cssCursor(value)
        }

    override val pointerLocked: Boolean get() = document.pointerLockElement === element

    override fun requestPointerLock() {
        if (pointerLocked) return
        // Newer browsers return a promise that rejects without a user gesture; older ones return nothing.
        val result: dynamic = element.requestPointerLock()
        if (result != null && result.catch != undefined) result.catch { _: dynamic -> }
    }

    override fun exitPointerLock() {
        if (pointerLocked) document.exitPointerLock()
    }

    override fun addInputListener(listener: InputListener) {
        val wasEmpty = listeners.isEmpty
        if (listeners.add(listener) && wasEmpty) attach()
    }

    override fun removeInputListener(listener: InputListener) {
        if (listeners.remove(listener) && listeners.isEmpty) detach()
    }

    private fun attach() {
        element.addEventListener("pointerdown", onPointerDown)
        element.addEventListener("pointermove", onHover)
        element.addEventListener("pointerleave", onPointerLeave)
        element.addEventListener("pointercancel", onPointerUp)
        element.addEventListener("contextmenu", onContextMenu)
        element.addEventListener("wheel", onWheel, js("({ passive: false })"))
        document.addEventListener("keydown", onControlKey, js("({ passive: true, capture: true })"))
        document.addEventListener("keyup", onControlKey, js("({ passive: true, capture: true })"))
        document.addEventListener("pointerlockchange", onPointerLockChange)
        window?.addEventListener("blur", onBlur)
        window?.addEventListener("focus", onFocus)
        previousTouchAction = element.style.touchAction.unsafeCast<String>()
        element.style.touchAction = "none"
    }

    private fun detach() {
        element.removeEventListener("pointerdown", onPointerDown)
        element.removeEventListener("pointermove", onHover)
        element.removeEventListener("pointerleave", onPointerLeave)
        element.removeEventListener("pointercancel", onPointerUp)
        element.removeEventListener("contextmenu", onContextMenu)
        element.removeEventListener("wheel", onWheel)
        document.removeEventListener("keydown", onControlKey, js("({ capture: true })"))
        document.removeEventListener("keyup", onControlKey, js("({ capture: true })"))
        document.removeEventListener("pointerlockchange", onPointerLockChange)
        window?.removeEventListener("blur", onBlur)
        window?.removeEventListener("focus", onFocus)
        stopTracking()
        pressed.clear()
        controlActive = false
        exitPointerLock()
        element.style.touchAction = previousTouchAction
    }

    private fun stopTracking() {
        document.removeEventListener("pointermove", onPointerMove)
        document.removeEventListener("pointerup", onPointerUp)
    }

    private fun pointerInput(event: dynamic) = PointerInput(
        pointerId = event.pointerId.unsafeCast<Int>(),
        pointerType = when (event.pointerType) {
            "touch" -> PointerType.Touch
            "pen" -> PointerType.Pen
            else -> PointerType.Mouse
        },
        x = event.clientX.unsafeCast<Double>(),
        y = event.clientY.unsafeCast<Double>(),
        button = event.button.unsafeCast<Int>(),
        ctrlKey = event.ctrlKey == true,
        metaKey = event.metaKey == true,
        shiftKey = event.shiftKey == true,
        altKey = event.altKey == true,
        buttons = (event.buttons ?: 0).unsafeCast<Int>(),
        movementX = (event.movementX ?: 0).unsafeCast<Double>(),
        movementY = (event.movementY ?: 0).unsafeCast<Double>(),
    )

    private val onPointerDown: (dynamic) -> Unit = { event ->
        val input = pointerInput(event)
        if (input.pointerId !in pressed) {
            if (pressed.isEmpty()) {
                element.setPointerCapture(input.pointerId)
                document.addEventListener("pointermove", onPointerMove)
                document.addEventListener("pointerup", onPointerUp)
            }
            pressed.add(input.pointerId)
            listeners.forEach { it.onPointerDown(input) }
        }
    }

    // Moves of pressed pointers reach the document listener, which also hears them outside the element.
    private val onHover: (dynamic) -> Unit = { event ->
        if (event.pointerId.unsafeCast<Int>() !in pressed) {
            val input = pointerInput(event)
            listeners.forEach { it.onPointerMove(input) }
        }
    }

    private val onPointerMove: (dynamic) -> Unit = { event ->
        val input = pointerInput(event)
        if (input.pointerId in pressed) listeners.forEach { it.onPointerMove(input) }
    }

    private val onPointerUp: (dynamic) -> Unit = { event ->
        val input = pointerInput(event)
        if (pressed.remove(input.pointerId)) {
            if (pressed.isEmpty()) {
                if (element.hasPointerCapture(input.pointerId) == true) element.releasePointerCapture(input.pointerId)
                stopTracking()
            }
            listeners.forEach { it.onPointerUp(input) }
        }
    }

    private val onPointerLeave: (dynamic) -> Unit = { event ->
        if (event.pointerId.unsafeCast<Int>() !in pressed) {
            val input = pointerInput(event)
            listeners.forEach { it.onPointerLeave(input) }
        }
    }

    private val onWheel: (dynamic) -> Unit = { event ->
        val scale = when (event.deltaMode.unsafeCast<Int>()) {
            1 -> 16.0 // Lines.
            2 -> 100.0 // Pages.
            else -> 1.0
        }
        // Browsers report a trackpad pinch as a wheel event with Ctrl set but no Control key held.
        val input = WheelInput(
            x = event.clientX.unsafeCast<Double>(),
            y = event.clientY.unsafeCast<Double>(),
            deltaY = event.deltaY.unsafeCast<Double>() * scale,
            pinch = event.ctrlKey == true && !controlActive,
            deltaX = event.deltaX.unsafeCast<Double>() * scale,
            ctrlKey = event.ctrlKey == true && controlActive,
            metaKey = event.metaKey == true,
            shiftKey = event.shiftKey == true,
            altKey = event.altKey == true,
        )
        if (listeners.anyHandled { it.onWheel(input) }) event.preventDefault()
    }

    private val onContextMenu: (dynamic) -> Unit = { event ->
        if (listeners.anyHandled { it.onContextMenu() }) event.preventDefault()
    }

    private val onControlKey: (dynamic) -> Unit = { event ->
        if (event.key == "Control") controlActive = event.type == "keydown"
    }

    private val onPointerLockChange: (dynamic) -> Unit = {
        val locked = pointerLocked
        listeners.forEach { it.onPointerLockChange(locked) }
    }

    private val onBlur: (dynamic) -> Unit = {
        controlActive = false
        listeners.forEach { it.onFocusChange(false) }
    }

    private val onFocus: (dynamic) -> Unit = {
        listeners.forEach { it.onFocusChange(true) }
    }
}

/** The CSS `cursor` value of [cursor]. */
internal fun cssCursor(cursor: Cursor): String = when (cursor) {
    Cursor.Auto -> "auto"
    Cursor.Default -> "default"
    Cursor.None -> "none"
    Cursor.Pointer -> "pointer"
    Cursor.Text -> "text"
    Cursor.Crosshair -> "crosshair"
    Cursor.Move -> "move"
    Cursor.Grab -> "grab"
    Cursor.Grabbing -> "grabbing"
    Cursor.NotAllowed -> "not-allowed"
    Cursor.ResizeEW -> "ew-resize"
    Cursor.ResizeNS -> "ns-resize"
    Cursor.ResizeNESW -> "nesw-resize"
    Cursor.ResizeNWSE -> "nwse-resize"
}

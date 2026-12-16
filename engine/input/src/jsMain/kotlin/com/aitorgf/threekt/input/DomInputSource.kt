package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Adapts the `keydown`, `keyup`, `blur` and `focus` events of a DOM [target], usually `window`, to an [InputSource].
 * A handled key prevents the browser's default action, such as scrolling with the arrow keys. The DOM listeners are
 * attached while the source has at least one [InputListener].
 */
@JsExport
class DomInputSource(private val target: dynamic) : InputSource {
    private val listeners = InputListenerList()

    override fun addInputListener(listener: InputListener) {
        val wasEmpty = listeners.isEmpty
        if (listeners.add(listener) && wasEmpty) {
            target.addEventListener("keydown", onKeyDown)
            target.addEventListener("keyup", onKeyUp)
            target.addEventListener("blur", onBlur)
            target.addEventListener("focus", onFocus)
        }
    }

    override fun removeInputListener(listener: InputListener) {
        if (listeners.remove(listener) && listeners.isEmpty) {
            target.removeEventListener("keydown", onKeyDown)
            target.removeEventListener("keyup", onKeyUp)
            target.removeEventListener("blur", onBlur)
            target.removeEventListener("focus", onFocus)
        }
    }

    private fun keyInput(event: dynamic) = KeyInput(
        code = event.code.unsafeCast<String>(),
        ctrlKey = event.ctrlKey == true,
        metaKey = event.metaKey == true,
        shiftKey = event.shiftKey == true,
        altKey = event.altKey == true,
        key = (event.key ?: "").unsafeCast<String>(),
        repeat = event.repeat == true,
    )

    private val onKeyDown: (dynamic) -> Unit = { event ->
        val input = keyInput(event)
        if (listeners.anyHandled { it.onKeyDown(input) }) event.preventDefault()
    }

    private val onKeyUp: (dynamic) -> Unit = { event ->
        val input = keyInput(event)
        if (listeners.anyHandled { it.onKeyUp(input) }) event.preventDefault()
    }

    private val onBlur: (dynamic) -> Unit = { listeners.forEach { it.onFocusChange(false) } }

    private val onFocus: (dynamic) -> Unit = { listeners.forEach { it.onFocusChange(true) } }
}

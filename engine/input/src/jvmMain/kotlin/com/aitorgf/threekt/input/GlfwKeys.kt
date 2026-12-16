package com.aitorgf.threekt.input

import org.lwjgl.glfw.GLFW.*

/**
 * Translates GLFW input to the browser's conventions. [code] names keys as `KeyboardEvent.code` does, such as `KeyA`,
 * `Digit1`, `ArrowLeft` or `ShiftLeft`: both name the physical key by its place on a US keyboard, whatever the
 * layout, and keys without a `code` are `Unidentified`. [key] gives `KeyboardEvent.key`, [button] the
 * `PointerEvent.button` number and [cursorShape] the GLFW standard cursor of a [Cursor].
 */
object GlfwKeys {
    // The GLFW_KEY_* values are compile-time constants, so this object does not load GLFW or its natives.
    private val named = mapOf(
        GLFW_KEY_SPACE to "Space", GLFW_KEY_APOSTROPHE to "Quote", GLFW_KEY_COMMA to "Comma",
        GLFW_KEY_MINUS to "Minus", GLFW_KEY_PERIOD to "Period", GLFW_KEY_SLASH to "Slash",
        GLFW_KEY_SEMICOLON to "Semicolon", GLFW_KEY_EQUAL to "Equal", GLFW_KEY_LEFT_BRACKET to "BracketLeft",
        GLFW_KEY_BACKSLASH to "Backslash", GLFW_KEY_RIGHT_BRACKET to "BracketRight", GLFW_KEY_GRAVE_ACCENT to "Backquote",
        GLFW_KEY_WORLD_1 to "IntlBackslash",
        GLFW_KEY_ESCAPE to "Escape", GLFW_KEY_ENTER to "Enter", GLFW_KEY_TAB to "Tab", GLFW_KEY_BACKSPACE to "Backspace",
        GLFW_KEY_INSERT to "Insert", GLFW_KEY_DELETE to "Delete",
        GLFW_KEY_RIGHT to "ArrowRight", GLFW_KEY_LEFT to "ArrowLeft", GLFW_KEY_DOWN to "ArrowDown", GLFW_KEY_UP to "ArrowUp",
        GLFW_KEY_PAGE_UP to "PageUp", GLFW_KEY_PAGE_DOWN to "PageDown", GLFW_KEY_HOME to "Home", GLFW_KEY_END to "End",
        GLFW_KEY_CAPS_LOCK to "CapsLock", GLFW_KEY_SCROLL_LOCK to "ScrollLock", GLFW_KEY_NUM_LOCK to "NumLock",
        GLFW_KEY_PRINT_SCREEN to "PrintScreen", GLFW_KEY_PAUSE to "Pause",
        GLFW_KEY_KP_DECIMAL to "NumpadDecimal", GLFW_KEY_KP_DIVIDE to "NumpadDivide",
        GLFW_KEY_KP_MULTIPLY to "NumpadMultiply", GLFW_KEY_KP_SUBTRACT to "NumpadSubtract", GLFW_KEY_KP_ADD to "NumpadAdd",
        GLFW_KEY_KP_ENTER to "NumpadEnter", GLFW_KEY_KP_EQUAL to "NumpadEqual",
        GLFW_KEY_LEFT_SHIFT to "ShiftLeft", GLFW_KEY_LEFT_CONTROL to "ControlLeft", GLFW_KEY_LEFT_ALT to "AltLeft",
        GLFW_KEY_LEFT_SUPER to "MetaLeft", GLFW_KEY_RIGHT_SHIFT to "ShiftRight", GLFW_KEY_RIGHT_CONTROL to "ControlRight",
        GLFW_KEY_RIGHT_ALT to "AltRight", GLFW_KEY_RIGHT_SUPER to "MetaRight", GLFW_KEY_MENU to "ContextMenu",
    )

    /** The `KeyboardEvent.code` of the GLFW [key], one of the `GLFW_KEY_*` values. */
    fun code(key: Int): String = when (key) {
        in GLFW_KEY_A..GLFW_KEY_Z -> "Key" + ('A' + (key - GLFW_KEY_A))
        in GLFW_KEY_0..GLFW_KEY_9 -> "Digit${key - GLFW_KEY_0}"
        in GLFW_KEY_KP_0..GLFW_KEY_KP_9 -> "Numpad${key - GLFW_KEY_KP_0}"
        in GLFW_KEY_F1..GLFW_KEY_F25 -> "F${key - GLFW_KEY_F1 + 1}"
        else -> named[key] ?: "Unidentified"
    }

    // KeyboardEvent.key of the keys that type nothing, by their code.
    private val namedKeys = mapOf(
        "Escape" to "Escape", "Enter" to "Enter", "NumpadEnter" to "Enter", "Tab" to "Tab", "Backspace" to "Backspace",
        "Delete" to "Delete", "Insert" to "Insert", "ArrowLeft" to "ArrowLeft", "ArrowRight" to "ArrowRight",
        "ArrowUp" to "ArrowUp", "ArrowDown" to "ArrowDown", "PageUp" to "PageUp", "PageDown" to "PageDown",
        "Home" to "Home", "End" to "End", "CapsLock" to "CapsLock", "ScrollLock" to "ScrollLock", "NumLock" to "NumLock",
        "PrintScreen" to "PrintScreen", "Pause" to "Pause", "ContextMenu" to "ContextMenu", "Space" to " ",
        "ShiftLeft" to "Shift", "ShiftRight" to "Shift", "ControlLeft" to "Control", "ControlRight" to "Control",
        "AltLeft" to "Alt", "AltRight" to "Alt", "MetaLeft" to "Meta", "MetaRight" to "Meta",
    )

    /**
     * The `KeyboardEvent.key` of the key with this [code]. [printable] is what `glfwGetKeyName` returns for the key
     * with the current layout, the unshifted character of keys that type one, or null for the others. Letters follow
     * [shift] and [capsLock]; other shifted characters, such as `!` for `1`, depend on the layout and stay
     * unshifted, so text entry should not rely on it.
     */
    fun key(code: String, printable: String?, shift: Boolean, capsLock: Boolean): String {
        namedKeys[code]?.let { return it }
        if (code.length in 2..3 && code[0] == 'F' && code.drop(1).all(Char::isDigit)) return code
        if (printable.isNullOrEmpty()) return "Unidentified"
        return if (printable.length == 1 && printable[0].isLetter() && shift != capsLock) printable.uppercase() else printable
    }

    /** The `PointerEvent.button` number of a GLFW mouse button, or -1 for buttons that browsers do not report. */
    fun button(glfwButton: Int): Int = when (glfwButton) {
        GLFW_MOUSE_BUTTON_LEFT -> 0
        GLFW_MOUSE_BUTTON_MIDDLE -> 1
        GLFW_MOUSE_BUTTON_RIGHT -> 2
        GLFW_MOUSE_BUTTON_4 -> 3
        GLFW_MOUSE_BUTTON_5 -> 4
        else -> -1
    }

    /** The GLFW standard cursor shape that draws [cursor], or 0 for the default arrow. */
    fun cursorShape(cursor: Cursor): Int = when (cursor) {
        Cursor.Auto, Cursor.Default, Cursor.None -> 0
        Cursor.Pointer, Cursor.Grab, Cursor.Grabbing -> GLFW_POINTING_HAND_CURSOR
        Cursor.Text -> GLFW_IBEAM_CURSOR
        Cursor.Crosshair -> GLFW_CROSSHAIR_CURSOR
        Cursor.Move -> GLFW_RESIZE_ALL_CURSOR
        Cursor.NotAllowed -> GLFW_NOT_ALLOWED_CURSOR
        Cursor.ResizeEW -> GLFW_RESIZE_EW_CURSOR
        Cursor.ResizeNS -> GLFW_RESIZE_NS_CURSOR
        Cursor.ResizeNESW -> GLFW_RESIZE_NESW_CURSOR
        Cursor.ResizeNWSE -> GLFW_RESIZE_NWSE_CURSOR
    }
}

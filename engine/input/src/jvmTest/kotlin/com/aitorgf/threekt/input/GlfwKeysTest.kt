package com.aitorgf.threekt.input

import org.lwjgl.glfw.GLFW
import kotlin.test.Test
import kotlin.test.assertEquals

class GlfwKeysTest {
    @Test
    fun namesKeysAsKeyboardEventCode() {
        assertEquals("KeyA", GlfwKeys.code(GLFW.GLFW_KEY_A))
        assertEquals("KeyZ", GlfwKeys.code(GLFW.GLFW_KEY_Z))
        assertEquals("Digit0", GlfwKeys.code(GLFW.GLFW_KEY_0))
        assertEquals("Digit9", GlfwKeys.code(GLFW.GLFW_KEY_9))
        assertEquals("Numpad7", GlfwKeys.code(GLFW.GLFW_KEY_KP_7))
        assertEquals("F1", GlfwKeys.code(GLFW.GLFW_KEY_F1))
        assertEquals("F12", GlfwKeys.code(GLFW.GLFW_KEY_F12))
        assertEquals("ArrowLeft", GlfwKeys.code(GLFW.GLFW_KEY_LEFT))
        assertEquals("ShiftRight", GlfwKeys.code(GLFW.GLFW_KEY_RIGHT_SHIFT))
        assertEquals("Space", GlfwKeys.code(GLFW.GLFW_KEY_SPACE))
        assertEquals("Unidentified", GlfwKeys.code(GLFW.GLFW_KEY_UNKNOWN))
    }

    @Test
    fun namesKeysAsKeyboardEventKey() {
        assertEquals("a", GlfwKeys.key("KeyA", "a", shift = false, capsLock = false))
        assertEquals("A", GlfwKeys.key("KeyA", "a", shift = true, capsLock = false))
        assertEquals("A", GlfwKeys.key("KeyA", "a", shift = false, capsLock = true))
        assertEquals("a", GlfwKeys.key("KeyA", "a", shift = true, capsLock = true))
        // A French layout puts Q where a US keyboard has A.
        assertEquals("q", GlfwKeys.key("KeyA", "q", shift = false, capsLock = false))
        assertEquals("1", GlfwKeys.key("Digit1", "1", shift = true, capsLock = false))
        assertEquals("Enter", GlfwKeys.key("NumpadEnter", null, shift = false, capsLock = false))
        assertEquals(" ", GlfwKeys.key("Space", null, shift = false, capsLock = false))
        assertEquals("Shift", GlfwKeys.key("ShiftLeft", null, shift = true, capsLock = false))
        assertEquals("F5", GlfwKeys.key("F5", null, shift = false, capsLock = false))
        assertEquals("Unidentified", GlfwKeys.key("Unidentified", null, shift = false, capsLock = false))
    }

    @Test
    fun numbersButtonsAsPointerEvents() {
        assertEquals(
            listOf(0, 2, 1, 3, 4, -1),
            listOf(
                GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_MOUSE_BUTTON_MIDDLE,
                GLFW.GLFW_MOUSE_BUTTON_4, GLFW.GLFW_MOUSE_BUTTON_5, GLFW.GLFW_MOUSE_BUTTON_6,
            ).map(GlfwKeys::button),
        )
    }

    @Test
    fun drawsCursorsWithStandardShapes() {
        assertEquals(0, GlfwKeys.cursorShape(Cursor.Auto))
        assertEquals(0, GlfwKeys.cursorShape(Cursor.None))
        assertEquals(GLFW.GLFW_POINTING_HAND_CURSOR, GlfwKeys.cursorShape(Cursor.Grab))
        assertEquals(GLFW.GLFW_IBEAM_CURSOR, GlfwKeys.cursorShape(Cursor.Text))
        assertEquals(GLFW.GLFW_RESIZE_NWSE_CURSOR, GlfwKeys.cursorShape(Cursor.ResizeNWSE))
    }
}

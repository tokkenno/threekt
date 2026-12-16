package com.aitorgf.threekt.input

import org.lwjgl.glfw.GLFW
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlfwGamepadLayoutTest {
    @Test
    fun arrangesGlfwGamepadsInTheStandardLayout() {
        val buttons = ByteArray(GLFW.GLFW_GAMEPAD_BUTTON_LAST + 1)
        buttons[GLFW.GLFW_GAMEPAD_BUTTON_A] = GLFW.GLFW_PRESS.toByte()
        buttons[GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT] = GLFW.GLFW_PRESS.toByte()
        buttons[GLFW.GLFW_GAMEPAD_BUTTON_GUIDE] = GLFW.GLFW_PRESS.toByte()
        val axes = FloatArray(GLFW.GLFW_GAMEPAD_AXIS_LAST + 1)
        axes[GLFW.GLFW_GAMEPAD_AXIS_LEFT_X] = 0.25f
        axes[GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y] = -1f
        axes[GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER] = -1f
        axes[GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER] = 0f

        val reading = GlfwGamepadLayout.reading(3, "guid", "Xbox Controller", buttons, axes, floatArrayOf(0.5f), byteArrayOf(1, 0))
        assertTrue(reading.mapped)
        val pressed = GamepadButton.entries.filter { reading.pressed[it.ordinal] }
        assertEquals(listOf(GamepadButton.South, GamepadButton.RightTrigger, GamepadButton.DPadRight, GamepadButton.Guide), pressed)
        assertEquals(0.0, reading.buttons[GamepadButton.LeftTrigger.ordinal])
        assertEquals(0.5, reading.buttons[GamepadButton.RightTrigger.ordinal])
        assertEquals(0.25, reading.axes[GamepadAxis.LeftX.ordinal])
        assertEquals(-1.0, reading.axes[GamepadAxis.RightY.ordinal])
        assertContentEquals(doubleArrayOf(1.0, 0.0), reading.rawButtons)
        assertFalse(reading.canRumble)
    }

    @Test
    fun joysticksWithoutAMappingOnlyCarryRawValues() {
        val reading = GlfwGamepadLayout.reading(0, "guid", "Flight stick", null, null, floatArrayOf(-0.5f, 1f), byteArrayOf(0, 1, 1))
        assertFalse(reading.mapped)
        assertTrue(reading.pressed.none { it })
        assertContentEquals(doubleArrayOf(-0.5, 1.0), reading.rawAxes)
        assertContentEquals(doubleArrayOf(0.0, 1.0, 1.0), reading.rawButtons)
    }
}

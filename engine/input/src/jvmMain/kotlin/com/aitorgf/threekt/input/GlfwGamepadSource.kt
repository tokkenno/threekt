package com.aitorgf.threekt.input

import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWGamepadState
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/**
 * [GamepadSource] over GLFW's joysticks. GLFW arranges the gamepads it recognizes in the standard layout through the
 * SDL game controller database it embeds, and [updateMappings] adds newer entries; other joysticks only fill the raw
 * values. Slots are GLFW's joystick ids, from 0 to 15.
 *
 * GLFW must be initialized, and the source used on the thread that initialized it, which is also where
 * `glfwPollEvents` runs. GLFW cannot vibrate gamepads, so [Gamepad.canRumble] is false and [vibrate] does nothing;
 * vibration on the JVM needs SDL.
 */
class GlfwGamepadSource : GamepadSource {
    private val tracker = GamepadTracker()

    override val gamepads: Array<Gamepad> get() = tracker.gamepads

    override var stickDeadzone: Double
        get() = tracker.stickDeadzone
        set(value) {
            tracker.stickDeadzone = value
        }

    override fun update() {
        val readings = mutableListOf<GamepadReading>()
        MemoryStack.stackPush().use { stack ->
            val state = GLFWGamepadState.malloc(stack)
            for (jid in GLFW.GLFW_JOYSTICK_1..GLFW.GLFW_JOYSTICK_LAST) {
                if (!GLFW.glfwJoystickPresent(jid)) continue
                val gamepad = GLFW.glfwJoystickIsGamepad(jid) && GLFW.glfwGetGamepadState(jid, state)
                val axes: FloatBuffer? = GLFW.glfwGetJoystickAxes(jid)
                val buttons: ByteBuffer? = GLFW.glfwGetJoystickButtons(jid)
                val guid: String? = GLFW.glfwGetJoystickGUID(jid)
                val gamepadName: String? = if (gamepad) GLFW.glfwGetGamepadName(jid) else null
                val joystickName: String? = GLFW.glfwGetJoystickName(jid)
                readings += GlfwGamepadLayout.reading(
                    index = jid,
                    id = guid ?: "",
                    name = gamepadName ?: joystickName ?: "Joystick ${jid + 1}",
                    gamepadButtons = if (gamepad) ByteArray(GLFW.GLFW_GAMEPAD_BUTTON_LAST + 1) { state.buttons(it) } else null,
                    gamepadAxes = if (gamepad) FloatArray(GLFW.GLFW_GAMEPAD_AXIS_LAST + 1) { state.axes(it) } else null,
                    rawAxes = FloatArray(axes?.remaining() ?: 0) { axes!!.get(axes.position() + it) },
                    rawButtons = ByteArray(buttons?.remaining() ?: 0) { buttons!!.get(buttons.position() + it) },
                )
            }
        }
        tracker.update(readings)
    }

    override fun getGamepad(index: Int): Gamepad? = tracker.get(index)

    override fun addGamepadListener(listener: GamepadListener) = tracker.add(listener)

    override fun removeGamepadListener(listener: GamepadListener) = tracker.remove(listener)

    /** Does nothing and returns false: GLFW cannot vibrate gamepads. */
    override fun vibrate(index: Int, rumble: GamepadRumble): Boolean = false

    override fun stopVibration(index: Int) = Unit

    /**
     * Adds or replaces gamepad mappings in the format of the SDL game controller database, one per line, such as the
     * `gamecontrollerdb.txt` of the community database, for controllers newer than GLFW's own copy. Returns whether
     * GLFW accepted them.
     */
    fun updateMappings(mappings: String): Boolean {
        val text = MemoryUtil.memUTF8(mappings, true)
        try {
            return GLFW.glfwUpdateGamepadMappings(text)
        } finally {
            MemoryUtil.memFree(text)
        }
    }
}

/** Arranges GLFW's gamepad state in the standard layout of [GamepadButton] and [GamepadAxis]. */
internal object GlfwGamepadLayout {
    // GLFW's gamepad button for each GamepadButton; the triggers are axes in GLFW.
    private val buttonOrder = mapOf(
        GamepadButton.South to GLFW.GLFW_GAMEPAD_BUTTON_A,
        GamepadButton.East to GLFW.GLFW_GAMEPAD_BUTTON_B,
        GamepadButton.West to GLFW.GLFW_GAMEPAD_BUTTON_X,
        GamepadButton.North to GLFW.GLFW_GAMEPAD_BUTTON_Y,
        GamepadButton.LeftBumper to GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER,
        GamepadButton.RightBumper to GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER,
        GamepadButton.Back to GLFW.GLFW_GAMEPAD_BUTTON_BACK,
        GamepadButton.Start to GLFW.GLFW_GAMEPAD_BUTTON_START,
        GamepadButton.LeftStick to GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB,
        GamepadButton.RightStick to GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_THUMB,
        GamepadButton.DPadUp to GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP,
        GamepadButton.DPadDown to GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN,
        GamepadButton.DPadLeft to GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT,
        GamepadButton.DPadRight to GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT,
        GamepadButton.Guide to GLFW.GLFW_GAMEPAD_BUTTON_GUIDE,
    )

    /**
     * A reading from GLFW's values: [gamepadButtons] and [gamepadAxes] come from `glfwGetGamepadState`, or are null
     * when GLFW does not recognize the joystick as a gamepad. GLFW reports the triggers as axes from -1 at rest to 1,
     * which become buttons from 0 to 1.
     */
    fun reading(
        index: Int,
        id: String,
        name: String,
        gamepadButtons: ByteArray?,
        gamepadAxes: FloatArray?,
        rawAxes: FloatArray,
        rawButtons: ByteArray,
    ): GamepadReading {
        val buttons = DoubleArray(GamepadTracker.BUTTONS)
        val pressed = BooleanArray(GamepadTracker.BUTTONS)
        val axes = DoubleArray(GamepadTracker.AXES)
        val mapped = gamepadButtons != null && gamepadAxes != null
        if (mapped) {
            for ((button, glfwButton) in buttonOrder) {
                val down = gamepadButtons!![glfwButton].toInt() == GLFW.GLFW_PRESS
                buttons[button.ordinal] = if (down) 1.0 else 0.0
                pressed[button.ordinal] = down
            }
            for ((button, glfwAxis) in listOf(
                GamepadButton.LeftTrigger to GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER,
                GamepadButton.RightTrigger to GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER,
            )) {
                val value = ((gamepadAxes!![glfwAxis] + 1.0) / 2.0).coerceIn(0.0, 1.0)
                buttons[button.ordinal] = value
                pressed[button.ordinal] = value > Gamepad.TRIGGER_THRESHOLD
            }
            axes[GamepadAxis.LeftX.ordinal] = gamepadAxes!![GLFW.GLFW_GAMEPAD_AXIS_LEFT_X].toDouble()
            axes[GamepadAxis.LeftY.ordinal] = gamepadAxes[GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y].toDouble()
            axes[GamepadAxis.RightX.ordinal] = gamepadAxes[GLFW.GLFW_GAMEPAD_AXIS_RIGHT_X].toDouble()
            axes[GamepadAxis.RightY.ordinal] = gamepadAxes[GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y].toDouble()
        }
        return GamepadReading(
            index, id, name, mapped, buttons, pressed, axes,
            rawAxes = DoubleArray(rawAxes.size) { rawAxes[it].toDouble() },
            rawButtons = DoubleArray(rawButtons.size) { if (rawButtons[it].toInt() == GLFW.GLFW_PRESS) 1.0 else 0.0 },
        )
    }
}

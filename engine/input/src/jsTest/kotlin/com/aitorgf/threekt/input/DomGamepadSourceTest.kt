package com.aitorgf.threekt.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomGamepadSourceTest {
    // A navigator whose getGamepads returns `pads`, which the tests change between updates.
    private val pads: dynamic = js("[]")
    private val navigator: dynamic = js("({})")
    private val played = mutableListOf<String>()

    init {
        navigator.getGamepads = { pads }
    }

    private fun pad(index: Int, pressedButton: Int = -1, trigger: Double = 0.0, mapping: String = "standard", effects: Array<String>? = arrayOf("dual-rumble", "trigger-rumble")): dynamic {
        val pad: dynamic = js("({ connected: true })")
        pad.index = index
        pad.id = "Xbox Wireless Controller (STANDARD GAMEPAD Vendor: 045e Product: 0b13)"
        pad.mapping = mapping
        pad.buttons = Array<Any?>(17) {
            val button: dynamic = js("({})")
            button.value = if (it == pressedButton) 1.0 else if (it == 7) trigger else 0.0
            button.pressed = it == pressedButton || (it == 7 && trigger > 0.5)
            button
        }
        pad.axes = arrayOf(0.0, -1.0, 0.05, 0.05)
        if (effects != null) {
            val actuator: dynamic = js("({})")
            actuator.effects = effects
            actuator.playEffect = { effect: String, parameters: dynamic ->
                played += "$effect ${parameters.duration} ${parameters.strongMagnitude} ${parameters.rightTrigger}"
                js("Promise.resolve('complete')")
            }
            actuator.reset = { played += "reset"; js("Promise.resolve('complete')") }
            pad.vibrationActuator = actuator
        }
        return pad
    }

    @Test
    fun readsStandardGamepadsAndTheirEdges() {
        val source = DomGamepadSource(navigator)
        assertTrue(source.available)
        val events = mutableListOf<String>()
        val callbacks = GamepadCallbacks()
        callbacks.connected = { events += "connected ${it.index} ${it.name}" }
        callbacks.buttonDown = { _, button -> events += "down $button" }
        callbacks.buttonUp = { _, button -> events += "up $button" }
        callbacks.disconnected = { events += "disconnected ${it.index}" }
        source.addGamepadListener(callbacks)

        pads[1] = pad(1, pressedButton = 0, trigger = 0.75)
        source.update()
        val gamepad = source.getGamepad(1)!!
        assertTrue(gamepad.mapped)
        assertTrue(gamepad.isPressed(GamepadButton.South))
        assertEquals(0.75, gamepad.value(GamepadButton.RightTrigger))
        assertTrue(gamepad.isPressed(GamepadButton.RightTrigger))
        assertEquals(-1.0, gamepad.axis(GamepadAxis.LeftY), 1e-9)
        // The right stick rests inside the dead zone.
        assertEquals(0.0, gamepad.axis(GamepadAxis.RightY))
        assertEquals(17, gamepad.rawButtons.size)

        pads[1] = pad(1)
        source.update()
        pads.length = 0
        source.update()
        assertNull(source.getGamepad(1))
        assertEquals(
            listOf("connected 1 Xbox Wireless Controller", "down South", "down RightTrigger", "up South", "up RightTrigger", "disconnected 1"),
            events,
        )
    }

    @Test
    fun vibratesThroughTheActuator() {
        val source = DomGamepadSource(navigator)
        pads[0] = pad(0)
        pads[1] = pad(1, effects = arrayOf("dual-rumble"))
        pads[2] = pad(2, effects = null)
        source.update()
        assertTrue(source.getGamepad(0)!!.canRumbleTriggers)
        assertFalse(source.getGamepad(1)!!.canRumbleTriggers)
        assertFalse(source.getGamepad(2)!!.canRumble)

        assertTrue(source.vibrate(0, GamepadRumble(200.0, strongMagnitude = 1.0, rightTrigger = 0.5)))
        // Without trigger motors the trigger parameters are dropped and the main motors still play.
        assertTrue(source.vibrate(1, GamepadRumble(100.0, strongMagnitude = 0.5, rightTrigger = 0.5)))
        assertFalse(source.vibrate(2, GamepadRumble(100.0, strongMagnitude = 0.5)))
        assertFalse(source.vibrate(7, GamepadRumble(100.0, strongMagnitude = 0.5)))
        source.stopVibration(0)
        assertEquals(listOf("trigger-rumble 200 1 0.5", "dual-rumble 100 0.5 undefined", "reset"), played)
    }

    @Test
    fun nonStandardGamepadsOnlyFillRawValues() {
        val source = DomGamepadSource(navigator)
        pads[0] = pad(0, pressedButton = 3, mapping = "")
        source.update()
        val gamepad = source.getGamepad(0)!!
        assertFalse(gamepad.mapped)
        assertFalse(gamepad.isPressed(GamepadButton.North))
        assertEquals(1.0, gamepad.rawButtons[3])
        assertEquals(-1.0, gamepad.rawAxes[1])
    }

    @Test
    fun anInsecureContextHasNoGamepads() {
        val source = DomGamepadSource(js("({})"))
        assertFalse(source.available)
        source.update()
        assertEquals(0, source.gamepads.size)
    }

    @Test
    fun keepsTheReadablePartOfIds() {
        assertEquals("Xbox Wireless Controller", readableName("Xbox Wireless Controller (STANDARD GAMEPAD Vendor: 045e Product: 0b13)"))
        assertEquals("DualSense Wireless Controller", readableName("DualSense Wireless Controller (Vendor: 054c Product: 0ce6)"))
        assertEquals("Wireless Controller", readableName("54c-ce6-Wireless Controller"))
        assertEquals("Something else", readableName("Something else"))
    }
}

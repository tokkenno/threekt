package com.aitorgf.threekt.input

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GamepadTrackerTest {
    private fun reading(
        index: Int = 0,
        id: String = "pad",
        pressed: Set<GamepadButton> = emptySet(),
        axes: DoubleArray = DoubleArray(4),
        trigger: Double = 0.0,
        mapped: Boolean = true,
    ): GamepadReading {
        val buttons = DoubleArray(GamepadTracker.BUTTONS) { if (GamepadButton.entries[it] in pressed) 1.0 else 0.0 }
        buttons[GamepadButton.RightTrigger.ordinal] = trigger
        return GamepadReading(
            index, id, "Pad $index", mapped, buttons,
            BooleanArray(GamepadTracker.BUTTONS) { GamepadButton.entries[it] in pressed }, axes,
            rawAxes = axes.copyOf(), rawButtons = buttons.copyOf(), canRumble = true,
        )
    }

    private class Recorder : GamepadListener {
        val events = mutableListOf<String>()
        override fun onGamepadConnected(gamepad: Gamepad) { events += "connected ${gamepad.index} ${gamepad.id}" }
        override fun onGamepadDisconnected(gamepad: Gamepad) { events += "disconnected ${gamepad.index} ${gamepad.connected}" }
        override fun onGamepadButtonDown(gamepad: Gamepad, button: GamepadButton) { events += "down ${gamepad.index} $button" }
        override fun onGamepadButtonUp(gamepad: Gamepad, button: GamepadButton) { events += "up ${gamepad.index} $button" }
    }

    @Test
    fun reportsConnectionsAndButtonEdges() {
        val tracker = GamepadTracker()
        val recorder = Recorder()
        tracker.add(recorder)
        tracker.add(recorder)

        tracker.update(listOf(reading(pressed = setOf(GamepadButton.South))))
        val pad = tracker.get(0)!!
        assertTrue(pad.isPressed(GamepadButton.South))
        assertTrue(pad.wasPressed(GamepadButton.South))
        assertTrue(pad.canRumble)

        tracker.update(listOf(reading(pressed = setOf(GamepadButton.South, GamepadButton.Start))))
        assertFalse(tracker.get(0)!!.wasPressed(GamepadButton.South))
        assertTrue(tracker.get(0)!!.wasPressed(GamepadButton.Start))

        tracker.update(listOf(reading(pressed = setOf(GamepadButton.Start))))
        assertTrue(tracker.get(0)!!.wasReleased(GamepadButton.South))

        tracker.update(emptyList())
        assertNull(tracker.get(0))
        assertEquals(0, tracker.gamepads.size)
        assertEquals(
            listOf("connected 0 pad", "down 0 South", "down 0 Start", "up 0 South", "disconnected 0 false"),
            recorder.events,
        )
    }

    @Test
    fun replacesAGamepadThatChangedInItsSlotAndSortsSlots() {
        val tracker = GamepadTracker()
        val recorder = Recorder()
        tracker.add(recorder)
        tracker.update(listOf(reading(index = 2, id = "b"), reading(index = 0, id = "a")))
        assertEquals(listOf(0, 2), tracker.gamepads.map { it.index })
        tracker.update(listOf(reading(index = 0, id = "c"), reading(index = 2, id = "b")))
        assertEquals(listOf("connected 0 a", "connected 2 b", "disconnected 0 false", "connected 0 c"), recorder.events)

        tracker.remove(recorder)
        tracker.update(emptyList())
        assertEquals(4, recorder.events.size)
    }

    @Test
    fun appliesARadialDeadzoneToTheSticks() {
        val tracker = GamepadTracker()
        tracker.stickDeadzone = 0.2
        tracker.update(listOf(reading(axes = doubleArrayOf(0.1, -0.1, 1.0, 0.0))))
        val pad = tracker.get(0)!!
        assertEquals(0.0, pad.axis(GamepadAxis.LeftX))
        assertEquals(0.0, pad.axis(GamepadAxis.LeftY))
        assertEquals(1.0, pad.axis(GamepadAxis.RightX), 1e-12)
        assertEquals(-0.1, pad.rawAxes[1])

        // Halfway between the dead zone and the edge, along a diagonal, reads half and keeps the direction.
        val half = (0.2 + 0.8 / 2) / sqrt(2.0)
        tracker.update(listOf(reading(axes = doubleArrayOf(half, half, 0.0, 0.0))))
        val x = tracker.get(0)!!.axis(GamepadAxis.LeftX)
        assertEquals(0.5 / sqrt(2.0), x, 1e-12)
        assertEquals(x, tracker.get(0)!!.axis(GamepadAxis.LeftY), 1e-12)
    }

    @Test
    fun unmappedGamepadsOnlyCarryRawValues() {
        val tracker = GamepadTracker()
        val recorder = Recorder()
        tracker.add(recorder)
        tracker.update(listOf(reading(pressed = setOf(GamepadButton.South), axes = doubleArrayOf(1.0, 0.0, 0.0, 0.0), mapped = false)))
        val pad = tracker.get(0)!!
        assertFalse(pad.mapped)
        assertEquals(0.0, pad.axis(GamepadAxis.LeftX))
        assertEquals(1.0, pad.rawAxes[0])
        assertEquals(listOf("connected 0 pad"), recorder.events)
    }

    @Test
    fun triggersHaveAnalogValues() {
        val tracker = GamepadTracker()
        tracker.update(listOf(reading(trigger = 0.4)))
        assertEquals(0.4, tracker.get(0)!!.value(GamepadButton.RightTrigger))
    }

    @Test
    fun rumbleClampsItsParametersAndCallbacksForward() {
        val rumble = GamepadRumble(-5.0, strongMagnitude = 2.0, weakMagnitude = -1.0, rightTrigger = 0.5)
        assertEquals(0.0, rumble.durationMs)
        assertEquals(1.0, rumble.strongMagnitude)
        assertEquals(0.0, rumble.weakMagnitude)
        assertTrue(rumble.usesTriggers)
        assertFalse(GamepadRumble(100.0, strongMagnitude = 1.0).usesTriggers)

        val tracker = GamepadTracker()
        val callbacks = GamepadCallbacks()
        val seen = mutableListOf<String>()
        callbacks.connected = { seen += "connected ${it.name}" }
        callbacks.buttonDown = { _, button -> seen += "down $button" }
        tracker.add(callbacks)
        tracker.update(listOf(reading(pressed = setOf(GamepadButton.Guide))))
        assertEquals(listOf("connected Pad 0", "down Guide"), seen)
    }
}

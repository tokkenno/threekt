package com.aitorgf.threekt.input

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InputStateTest {
    private fun pointer(x: Double, y: Double, buttons: Int = 0, movementX: Double = 0.0, movementY: Double = 0.0) =
        PointerInput(1, PointerType.Mouse, x, y, buttons = buttons, movementX = movementX, movementY = movementY)

    @Test
    fun tracksHeldKeysUntilReleasedOrFocusIsLost() {
        val state = InputState()
        assertFalse(state.onKeyDown(KeyInput("KeyW")))
        state.onKeyDown(KeyInput("ShiftLeft"))
        state.onKeyDown(KeyInput("KeyW", repeat = true))
        assertTrue(state.isKeyDown("KeyW"))
        assertTrue(state.isKeyDown("ShiftLeft"))
        assertContentEquals(arrayOf("KeyW", "ShiftLeft"), state.pressedKeys)

        state.onKeyUp(KeyInput("KeyW"))
        assertFalse(state.isKeyDown("KeyW"))
        state.onFocusChange(false)
        assertEquals(0, state.pressedKeys.size)

        state.handleKeys = true
        assertTrue(state.onKeyDown(KeyInput("Space")))
    }

    @Test
    fun countsMovementAndWheelUntilTheFrameEnds() {
        val state = InputState()
        state.onPointerMove(pointer(10.0, 20.0, movementX = 3.0, movementY = -1.0))
        state.onPointerMove(pointer(12.0, 18.0, movementX = 2.0, movementY = -2.0))
        state.onWheel(WheelInput(0.0, 0.0, deltaY = 100.0, deltaX = -50.0))
        assertEquals(5.0, state.movementX)
        assertEquals(-3.0, state.movementY)
        assertEquals(100.0, state.wheelY)
        assertEquals(-50.0, state.wheelX)
        assertEquals(12.0, state.pointerX)
        assertTrue(state.pointerInside)

        state.endFrame()
        assertEquals(0.0, state.movementX)
        assertEquals(0.0, state.wheelY)
        assertEquals(12.0, state.pointerX)
    }

    @Test
    fun followsButtonsLeavingAndPointerLock() {
        val state = InputState()
        state.onPointerDown(pointer(5.0, 5.0, buttons = 1))
        state.onPointerMove(pointer(6.0, 5.0, buttons = 1 or 2))
        assertTrue(state.isButtonDown(0))
        assertTrue(state.isButtonDown(2))
        assertFalse(state.isButtonDown(1))
        state.onPointerUp(pointer(6.0, 5.0))
        assertFalse(state.isButtonDown(0))

        state.onPointerLeave(pointer(-1.0, 5.0))
        assertFalse(state.pointerInside)
        state.onPointerLockChange(true)
        assertTrue(state.pointerLocked)
    }

    @Test
    fun buttonMasksFollowPointerEvents() {
        assertEquals(listOf(1, 4, 2, 8, 16, 0), listOf(0, 1, 2, 3, 4, 7).map(PointerInput::buttonMask))
        val input = PointerInput(1, PointerType.Mouse, 0.0, 0.0, buttons = 4 or 16)
        assertTrue(input.isPressed(1))
        assertTrue(input.isPressed(4))
        assertFalse(input.isPressed(0))
    }

    @Test
    fun callbacksForwardEventsAndTreatMissingResultsAsUnhandled() {
        val callbacks = InputCallbacks()
        assertFalse(callbacks.onKeyDown(KeyInput("KeyA")))
        val seen = mutableListOf<String>()
        callbacks.keyDown = { seen += it.code; it.code == "Space" }
        callbacks.pointerLockChange = { seen += "locked $it" }
        callbacks.wheel = { seen += "wheel ${it.deltaY.toInt()}"; false }
        assertTrue(callbacks.onKeyDown(KeyInput("Space")))
        assertFalse(callbacks.onKeyDown(KeyInput("KeyA")))
        callbacks.onPointerLockChange(true)
        assertFalse(callbacks.onWheel(WheelInput(0.0, 0.0, 10.0)))
        callbacks.onPointerMove(pointer(1.0, 1.0))
        assertEquals(listOf("Space", "KeyA", "locked true", "wheel 10"), seen)
    }
}

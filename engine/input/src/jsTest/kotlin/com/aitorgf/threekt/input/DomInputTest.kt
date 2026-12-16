package com.aitorgf.threekt.input

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DomInputTest {
    private var element: dynamic = null

    @BeforeTest
    fun createElement() {
        element = js("document.createElement('div')")
        element.style.width = "200px"
        element.style.height = "100px"
        js("document.body").appendChild(element)
    }

    @AfterTest
    fun removeElement() {
        element.remove()
    }

    private class Recorder(private val handle: Boolean) : InputListener {
        val events = mutableListOf<String>()
        override fun onPointerDown(input: PointerInput) { events += "down ${input.x},${input.y} ${input.button} ${input.buttons} ${input.pointerType}" }
        override fun onPointerMove(input: PointerInput) { events += "move ${input.x} ${input.buttons} ${input.movementX},${input.movementY}" }
        override fun onPointerUp(input: PointerInput) { events += "up ${input.x} ${input.buttons}" }
        override fun onPointerLeave(input: PointerInput) { events += "leave" }
        override fun onWheel(input: WheelInput): Boolean { events += "wheel ${input.deltaX},${input.deltaY} ${input.shiftKey}"; return handle }
        override fun onContextMenu(): Boolean = handle
        override fun onKeyDown(input: KeyInput): Boolean {
            events += "keydown ${input.code} ${input.key} ${input.shiftKey} ${input.altKey} ${input.repeat}"
            return handle
        }
        override fun onKeyUp(input: KeyInput): Boolean { events += "keyup ${input.code}"; return handle }
        override fun onFocusChange(focused: Boolean) { events += "focus $focused" }
    }

    private fun pointer(type: String, x: Int, button: Int = 0, buttons: Int = 0, movementX: Int = 0): dynamic {
        val options: dynamic = js("({ pointerId: 1, pointerType: 'pen', clientY: 50, bubbles: true })")
        options.clientX = x
        options.button = button
        options.buttons = buttons
        options.movementX = movementX
        return js("new PointerEvent(type, options)")
    }

    @Test
    fun surfaceDeliversPointerAndWheelInputWhileItHasListeners() {
        val surface = DomInputSurface(element)
        val recorder = Recorder(handle = true)
        surface.addInputListener(recorder)
        assertEquals("none", element.style.touchAction)
        assertFalse(surface.pointerLocked)

        element.dispatchEvent(pointer("pointerdown", 10, button = 2, buttons = 2))
        js("document").dispatchEvent(pointer("pointermove", 300, button = -1, buttons = 2 or 1, movementX = 290))
        js("document").dispatchEvent(pointer("pointerup", 300, buttons = 0))
        val wheel = js("new WheelEvent('wheel', { deltaX: 2, deltaY: 3, deltaMode: 1, shiftKey: true, cancelable: true })")
        element.dispatchEvent(wheel)
        assertTrue(wheel.defaultPrevented == true)
        assertEquals(
            listOf("down 10,50 2 2 Pen", "move 300 3 290,0", "up 300 0", "wheel 32,48 true"),
            recorder.events,
        )

        surface.removeInputListener(recorder)
        assertEquals("", element.style.touchAction)
        element.dispatchEvent(pointer("pointerdown", 10))
        assertEquals(4, recorder.events.size)
    }

    @Test
    fun surfaceDeliversHoverMovesOnceAndLeavesOnlyUnpressedPointers() {
        val surface = DomInputSurface(element)
        val recorder = Recorder(handle = false)
        surface.addInputListener(recorder)

        element.dispatchEvent(pointer("pointermove", 20, button = -1, movementX = 4))
        element.dispatchEvent(pointer("pointerleave", 20))
        element.dispatchEvent(pointer("pointerdown", 30, buttons = 1))
        // A pressed pointer's move bubbles from the element to the document; it must arrive once.
        element.dispatchEvent(pointer("pointermove", 40, button = -1, buttons = 1))
        element.dispatchEvent(pointer("pointerleave", 40, buttons = 1))
        js("document").dispatchEvent(pointer("pointerup", 40))
        js("window").dispatchEvent(js("new Event('blur')"))
        assertEquals(
            listOf("move 20 0 4,0", "leave", "down 30,50 0 1 Pen", "move 40 1 0,0", "up 40 0", "focus false"),
            recorder.events,
        )
        surface.removeInputListener(recorder)
    }

    @Test
    fun surfaceMapsEveryCursor() {
        val surface = DomInputSurface(element)
        for (cursor in Cursor.entries) {
            surface.cursor = cursor
            assertEquals(cssCursor(cursor), element.style.cursor)
        }
        surface.cursor = Cursor.ResizeNWSE
        assertEquals("nwse-resize", element.style.cursor)
    }

    @Test
    fun sourceDeliversKeysAndPreventsTheDefaultOnlyWhenHandled() {
        val source = DomInputSource(element)
        val ignoring = Recorder(handle = false)
        source.addInputListener(ignoring)
        val key = js("new KeyboardEvent('keydown', { code: 'KeyW', key: 'W', shiftKey: true, repeat: true, cancelable: true })")
        element.dispatchEvent(key)
        assertFalse(key.defaultPrevented == true)
        element.dispatchEvent(js("new KeyboardEvent('keyup', { code: 'KeyW', key: 'W' })"))
        element.dispatchEvent(js("new FocusEvent('blur')"))
        assertEquals(listOf("keydown KeyW W true false true", "keyup KeyW", "focus false"), ignoring.events)

        val handling = Recorder(handle = true)
        source.addInputListener(handling)
        val handled = js("new KeyboardEvent('keydown', { code: 'Space', key: ' ', altKey: true, cancelable: true })")
        element.dispatchEvent(handled)
        assertTrue(handled.defaultPrevented == true)
        val released = js("new KeyboardEvent('keyup', { code: 'Space', key: ' ', cancelable: true })")
        element.dispatchEvent(released)
        assertTrue(released.defaultPrevented == true)

        source.removeInputListener(ignoring)
        source.removeInputListener(handling)
        element.dispatchEvent(js("new KeyboardEvent('keydown', { code: 'KeyA' })"))
        assertEquals(5, ignoring.events.size)
    }
}

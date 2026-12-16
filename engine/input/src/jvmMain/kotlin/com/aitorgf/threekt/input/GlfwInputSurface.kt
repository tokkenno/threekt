package com.aitorgf.threekt.input

import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWCursorEnterCallback
import org.lwjgl.glfw.GLFWCursorPosCallback
import org.lwjgl.glfw.GLFWKeyCallback
import org.lwjgl.glfw.GLFWMouseButtonCallback
import org.lwjgl.glfw.GLFWScrollCallback
import org.lwjgl.glfw.GLFWWindowFocusCallback

/**
 * [InputSurface] for a GLFW [window], in logical window coordinates. It delivers the mouse, the wheel, key presses
 * and releases and focus changes, as `DomInputSurface` and `DomInputSource` do in the browser: keys are named by
 * `KeyboardEvent.code` and `KeyboardEvent.key` through [GlfwKeys], buttons and wheel deltas follow the browser's
 * conventions, and Escape or losing the focus releases a locked pointer. Call [resize] with the window size when it
 * changes. Use it on the thread that runs the GLFW event loop.
 *
 * The surface installs the window's cursor position, cursor enter, mouse button, scroll, key and focus callbacks,
 * and [close] puts back the ones it replaced. The application needs LWJGL's `lwjgl-glfw` module and its natives:
 * this module only compiles against it.
 */
class GlfwInputSurface(private val window: Long) : InputSurface, AutoCloseable {
    override val left = 0.0
    override val top = 0.0
    override var width = 0.0
        private set
    override var height = 0.0
        private set

    private val listeners = InputListenerList()
    private val position = DoubleArray(2)
    private val x = DoubleArray(1)
    private val y = DoubleArray(1)
    private var tracking = false
    private var buttons = 0
    private val cursors = mutableMapOf<Cursor, Long>()
    private val previousLockKeyMods = GLFW.glfwGetInputMode(window, GLFW.GLFW_LOCK_KEY_MODS)

    override var cursor = Cursor.Auto
        set(value) {
            if (field == value) return
            field = value
            applyCursor()
        }

    override var pointerLocked = false
        private set

    override fun requestPointerLock() {
        if (pointerLocked) return
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED)
        if (GLFW.glfwRawMouseMotionSupported()) GLFW.glfwSetInputMode(window, GLFW.GLFW_RAW_MOUSE_MOTION, GLFW.GLFW_TRUE)
        pointerLocked = true
        tracking = false
        listeners.forEach { it.onPointerLockChange(true) }
    }

    override fun exitPointerLock() {
        if (!pointerLocked) return
        if (GLFW.glfwRawMouseMotionSupported()) GLFW.glfwSetInputMode(window, GLFW.GLFW_RAW_MOUSE_MOTION, GLFW.GLFW_FALSE)
        pointerLocked = false
        tracking = false
        applyCursor()
        listeners.forEach { it.onPointerLockChange(false) }
    }

    private val cursorPosCallback = GLFWCursorPosCallback.create { _, mouseX, mouseY ->
        val movementX = if (tracking) mouseX - position[0] else 0.0
        val movementY = if (tracking) mouseY - position[1] else 0.0
        position[0] = mouseX
        position[1] = mouseY
        tracking = true
        val input = pointer(button = -1, movementX = movementX, movementY = movementY)
        listeners.forEach { it.onPointerMove(input) }
    }
    private val cursorEnterCallback = GLFWCursorEnterCallback.create { _, entered ->
        if (!entered && buttons == 0 && !pointerLocked) {
            tracking = false
            val input = pointer(button = -1)
            listeners.forEach { it.onPointerLeave(input) }
        }
    }
    // As with Pointer Events, the first button pressed starts the pointer's gesture and the last one released ends
    // it; buttons pressed or released in between arrive as moves with the new bit mask.
    private val mouseButtonCallback = GLFWMouseButtonCallback.create { _, glfwButton, action, _ ->
        val button = GlfwKeys.button(glfwButton)
        val mask = PointerInput.buttonMask(button)
        if (mask == 0) return@create
        GLFW.glfwGetCursorPos(window, x, y)
        position[0] = x[0]
        position[1] = y[0]
        if (action == GLFW.GLFW_PRESS && buttons and mask == 0) {
            val first = buttons == 0
            buttons = buttons or mask
            val input = pointer(button)
            listeners.forEach { if (first) it.onPointerDown(input) else it.onPointerMove(input) }
        } else if (action == GLFW.GLFW_RELEASE && buttons and mask != 0) {
            buttons = buttons and mask.inv()
            val input = pointer(button)
            listeners.forEach { if (buttons == 0) it.onPointerUp(input) else it.onPointerMove(input) }
        }
    }
    // GLFW reports positive offsets for scrolling up and left; browsers report positive deltas down and right.
    private val scrollCallback = GLFWScrollCallback.create { _, horizontal, vertical ->
        GLFW.glfwGetCursorPos(window, x, y)
        val mods = modifiers()
        val input = WheelInput(
            x[0], y[0], deltaY = -vertical * 100, deltaX = -horizontal * 100,
            ctrlKey = mods and GLFW.GLFW_MOD_CONTROL != 0, metaKey = mods and GLFW.GLFW_MOD_SUPER != 0,
            shiftKey = mods and GLFW.GLFW_MOD_SHIFT != 0, altKey = mods and GLFW.GLFW_MOD_ALT != 0,
        )
        listeners.forEach { it.onWheel(input) }
    }
    private val keyCallback = GLFWKeyCallback.create { _, key, scancode, action, glfwMods ->
        // Browsers release a locked pointer on Escape without passing the key to the page.
        if (key == GLFW.GLFW_KEY_ESCAPE && pointerLocked) {
            if (action == GLFW.GLFW_PRESS) exitPointerLock()
            return@create
        }
        val code = GlfwKeys.code(key)
        val mods = modifiers()
        val shift = mods and GLFW.GLFW_MOD_SHIFT != 0
        val printable: String? = if (key == GLFW.GLFW_KEY_UNKNOWN && scancode == 0) null else GLFW.glfwGetKeyName(key, scancode)
        val input = KeyInput(
            code,
            ctrlKey = mods and GLFW.GLFW_MOD_CONTROL != 0,
            metaKey = mods and GLFW.GLFW_MOD_SUPER != 0,
            shiftKey = shift,
            altKey = mods and GLFW.GLFW_MOD_ALT != 0,
            key = GlfwKeys.key(code, printable, shift, glfwMods and GLFW.GLFW_MOD_CAPS_LOCK != 0),
            repeat = action == GLFW.GLFW_REPEAT,
        )
        when (action) {
            GLFW.GLFW_PRESS, GLFW.GLFW_REPEAT -> listeners.forEach { it.onKeyDown(input) }
            GLFW.GLFW_RELEASE -> listeners.forEach { it.onKeyUp(input) }
        }
    }
    private val focusCallback = GLFWWindowFocusCallback.create { _, focused ->
        if (!focused) {
            exitPointerLock()
            releaseButtons()
        }
        listeners.forEach { it.onFocusChange(focused) }
    }

    private val previousCursorPos: GLFWCursorPosCallback? = GLFW.glfwSetCursorPosCallback(window, cursorPosCallback)
    private val previousCursorEnter: GLFWCursorEnterCallback? = GLFW.glfwSetCursorEnterCallback(window, cursorEnterCallback)
    private val previousMouseButton: GLFWMouseButtonCallback? = GLFW.glfwSetMouseButtonCallback(window, mouseButtonCallback)
    private val previousScroll: GLFWScrollCallback? = GLFW.glfwSetScrollCallback(window, scrollCallback)
    private val previousKey: GLFWKeyCallback? = GLFW.glfwSetKeyCallback(window, keyCallback)
    private val previousFocus: GLFWWindowFocusCallback? = GLFW.glfwSetWindowFocusCallback(window, focusCallback)

    init {
        // Reports Caps Lock in the key callback's modifiers, to tell `a` from `A`.
        GLFW.glfwSetInputMode(window, GLFW.GLFW_LOCK_KEY_MODS, GLFW.GLFW_TRUE)
    }

    /** Sets the surface size, in the same logical units as the cursor position, usually the window size. */
    fun resize(width: Int, height: Int) {
        this.width = width.toDouble()
        this.height = height.toDouble()
    }

    override fun addInputListener(listener: InputListener) {
        listeners.add(listener)
    }

    override fun removeInputListener(listener: InputListener) {
        listeners.remove(listener)
    }

    private fun pressed(left: Int, right: Int) =
        GLFW.glfwGetKey(window, left) == GLFW.GLFW_PRESS || GLFW.glfwGetKey(window, right) == GLFW.GLFW_PRESS

    /** The modifier keys held now, as GLFW_MOD_* bits; GLFW passes them only to key and button callbacks. */
    private fun modifiers(): Int {
        var mods = 0
        if (pressed(GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT)) mods = mods or GLFW.GLFW_MOD_SHIFT
        if (pressed(GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL)) mods = mods or GLFW.GLFW_MOD_CONTROL
        if (pressed(GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT)) mods = mods or GLFW.GLFW_MOD_ALT
        if (pressed(GLFW.GLFW_KEY_LEFT_SUPER, GLFW.GLFW_KEY_RIGHT_SUPER)) mods = mods or GLFW.GLFW_MOD_SUPER
        return mods
    }

    private fun pointer(button: Int, movementX: Double = 0.0, movementY: Double = 0.0): PointerInput {
        val mods = modifiers()
        return PointerInput(
            0, PointerType.Mouse, position[0], position[1],
            // Moves report no changed button, which Pointer Events write as -1.
            button = button,
            ctrlKey = mods and GLFW.GLFW_MOD_CONTROL != 0,
            metaKey = mods and GLFW.GLFW_MOD_SUPER != 0,
            shiftKey = mods and GLFW.GLFW_MOD_SHIFT != 0,
            altKey = mods and GLFW.GLFW_MOD_ALT != 0,
            buttons = buttons,
            movementX = movementX,
            movementY = movementY,
        )
    }

    private fun releaseButtons() {
        if (buttons == 0) return
        buttons = 0
        val input = pointer(button = 0)
        listeners.forEach { it.onPointerUp(input) }
    }

    private fun applyCursor() {
        if (pointerLocked) return
        GLFW.glfwSetInputMode(
            window, GLFW.GLFW_CURSOR, if (cursor == Cursor.None) GLFW.GLFW_CURSOR_HIDDEN else GLFW.GLFW_CURSOR_NORMAL,
        )
        val shape = GlfwKeys.cursorShape(cursor)
        // A platform without the shape fails to create it, reports a GLFW error and gets the arrow.
        val handle = if (shape == 0) 0L else cursors.getOrPut(cursor) { GLFW.glfwCreateStandardCursor(shape) }
        GLFW.glfwSetCursor(window, handle)
    }

    /** Puts back the callbacks the surface replaced, releases a locked pointer and frees the surface's cursors. */
    override fun close() {
        GLFW.glfwSetCursorPosCallback(window, previousCursorPos)
        GLFW.glfwSetCursorEnterCallback(window, previousCursorEnter)
        GLFW.glfwSetMouseButtonCallback(window, previousMouseButton)
        GLFW.glfwSetScrollCallback(window, previousScroll)
        GLFW.glfwSetKeyCallback(window, previousKey)
        GLFW.glfwSetWindowFocusCallback(window, previousFocus)
        for (callback in listOf(cursorPosCallback, cursorEnterCallback, mouseButtonCallback, scrollCallback, keyCallback, focusCallback)) {
            callback.free()
        }
        if (pointerLocked && GLFW.glfwRawMouseMotionSupported()) {
            GLFW.glfwSetInputMode(window, GLFW.GLFW_RAW_MOUSE_MOTION, GLFW.GLFW_FALSE)
        }
        pointerLocked = false
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL)
        GLFW.glfwSetInputMode(window, GLFW.GLFW_LOCK_KEY_MODS, previousLockKeyMods)
        GLFW.glfwSetCursor(window, 0L)
        cursors.values.filter { it != 0L }.forEach(GLFW::glfwDestroyCursor)
        cursors.clear()
    }
}

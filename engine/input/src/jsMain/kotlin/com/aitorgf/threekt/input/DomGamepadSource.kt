package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * [GamepadSource] over the browser's Gamepad API, usually `new DomGamepadSource(navigator)`. Gamepads with the
 * `standard` mapping fill the [GamepadButton] and [GamepadAxis] layout; others only fill the raw values.
 *
 * Browsers expose the API only in secure contexts, such as `https://` pages and `localhost`, and show a gamepad only
 * after one of its buttons is pressed while the page is visible. [available] tells whether the API exists.
 * Vibration uses the gamepad's `vibrationActuator`, which Chromium browsers provide for most Xbox and PlayStation
 * controllers, with trigger motors on Xbox One and Series controllers.
 */
@JsExport
class DomGamepadSource(private val navigator: dynamic) : GamepadSource {
    private val tracker = GamepadTracker()

    /** Whether the browser has the Gamepad API here; it is missing in insecure contexts. */
    val available: Boolean get() = navigator.getGamepads != undefined

    override val gamepads: Array<Gamepad> get() = tracker.gamepads

    override var stickDeadzone: Double
        get() = tracker.stickDeadzone
        set(value) {
            tracker.stickDeadzone = value
        }

    override fun update() {
        tracker.update(pads().map(::reading))
    }

    override fun getGamepad(index: Int): Gamepad? = tracker.get(index)

    override fun addGamepadListener(listener: GamepadListener) = tracker.add(listener)

    override fun removeGamepadListener(listener: GamepadListener) = tracker.remove(listener)

    override fun vibrate(index: Int, rumble: GamepadRumble): Boolean {
        val actuator = actuator(index) ?: return false
        val triggers = rumble.usesTriggers && supports(actuator, "trigger-rumble")
        val effect = if (triggers) "trigger-rumble" else "dual-rumble"
        if (!triggers && !supports(actuator, "dual-rumble")) return false
        val parameters: dynamic = js("({})")
        parameters.startDelay = rumble.startDelayMs
        parameters.duration = rumble.durationMs
        parameters.strongMagnitude = rumble.strongMagnitude
        parameters.weakMagnitude = rumble.weakMagnitude
        if (triggers) {
            parameters.leftTrigger = rumble.leftTrigger
            parameters.rightTrigger = rumble.rightTrigger
        }
        // The promise rejects when another effect or reset() preempts this one.
        swallow(actuator.playEffect(effect, parameters))
        return true
    }

    override fun stopVibration(index: Int) {
        val actuator = actuator(index) ?: return
        if (actuator.reset != undefined) swallow(actuator.reset())
    }

    private fun pads(): List<dynamic> {
        if (!available) return emptyList()
        val list: dynamic = navigator.getGamepads()
        val pads = mutableListOf<dynamic>()
        val length = list.length.unsafeCast<Int>()
        for (i in 0 until length) {
            val pad = list[i]
            if (pad != null && pad.connected != false) pads.add(pad)
        }
        return pads
    }

    private fun actuator(index: Int): dynamic {
        val pad = pads().firstOrNull { it.index.unsafeCast<Int>() == index } ?: return null
        val actuator = pad.vibrationActuator
        return if (actuator == null || actuator == undefined) null else actuator
    }

    private fun reading(pad: dynamic): GamepadReading {
        val rawButtons = DoubleArray(pad.buttons.length.unsafeCast<Int>()) { buttonValue(pad.buttons[it]) }
        val rawAxes = DoubleArray(pad.axes.length.unsafeCast<Int>()) { pad.axes[it].unsafeCast<Double>() }
        val mapped = pad.mapping == "standard"
        val buttons = DoubleArray(GamepadTracker.BUTTONS)
        val pressed = BooleanArray(GamepadTracker.BUTTONS)
        val axes = DoubleArray(GamepadTracker.AXES)
        if (mapped) {
            for (i in 0 until minOf(GamepadTracker.BUTTONS, rawButtons.size)) {
                buttons[i] = rawButtons[i]
                pressed[i] = pad.buttons[i].pressed == true
            }
            for (i in 0 until minOf(GamepadTracker.AXES, rawAxes.size)) axes[i] = rawAxes[i]
        }
        val actuator = pad.vibrationActuator
        val hasActuator = actuator != null && actuator != undefined
        return GamepadReading(
            index = pad.index.unsafeCast<Int>(),
            id = pad.id.unsafeCast<String>(),
            name = readableName(pad.id.unsafeCast<String>()),
            mapped = mapped,
            buttons = buttons,
            pressed = pressed,
            axes = axes,
            rawAxes = rawAxes,
            rawButtons = rawButtons,
            canRumble = hasActuator && supports(actuator, "dual-rumble"),
            canRumbleTriggers = hasActuator && supports(actuator, "trigger-rumble"),
        )
    }

    private fun buttonValue(button: dynamic): Double =
        if (jsTypeOf(button) == "number") button.unsafeCast<Double>() else button.value.unsafeCast<Double>()

    // Current browsers list the effects; older Chromium versions only had `type`, always "dual-rumble".
    private fun supports(actuator: dynamic, effect: String): Boolean = when {
        actuator.effects != undefined -> actuator.effects.includes(effect) == true
        else -> actuator.type == effect
    }

    private fun swallow(promise: dynamic) {
        if (promise != null && promise != undefined && promise.catch != undefined) promise.catch { _: dynamic -> }
    }
}

/**
 * The readable part of a browser gamepad id. Chromium writes `Name (STANDARD GAMEPAD Vendor: 045e Product: 0b13)`
 * and Firefox `045e-0b13-Name`; both keep the name.
 */
internal fun readableName(id: String): String {
    val chromium = Regex("""^(.*?)\s*\((?:STANDARD GAMEPAD )?Vendor: [0-9a-fA-F]{4} Product: [0-9a-fA-F]{4}\)$""").find(id)
    if (chromium != null && chromium.groupValues[1].isNotBlank()) return chromium.groupValues[1]
    val firefox = Regex("""^[0-9a-fA-F]{1,4}-[0-9a-fA-F]{1,4}-(.+)$""").find(id)
    if (firefox != null) return firefox.groupValues[1]
    return id
}

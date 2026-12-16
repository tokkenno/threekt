package com.aitorgf.threekt.input

/**
 * What a platform read from one gamepad, in the standard layout when [mapped]: [buttons] and [pressed] hold one entry
 * per [GamepadButton] and [axes] one per [GamepadAxis], before the dead zone.
 */
internal class GamepadReading(
    val index: Int,
    val id: String,
    val name: String,
    val mapped: Boolean,
    val buttons: DoubleArray,
    val pressed: BooleanArray,
    val axes: DoubleArray,
    val rawAxes: DoubleArray,
    val rawButtons: DoubleArray,
    val canRumble: Boolean = false,
    val canRumbleTriggers: Boolean = false,
)

/** The part of every [GamepadSource] that turns readings into [Gamepad]s and events. */
internal class GamepadTracker {
    private val listeners = mutableListOf<GamepadListener>()
    private val pads = mutableMapOf<Int, Gamepad>()
    var stickDeadzone = 0.1
        set(value) {
            field = value.coerceIn(0.0, 0.99)
        }

    val gamepads: Array<Gamepad> get() = pads.keys.sorted().map { pads.getValue(it) }.toTypedArray()

    fun get(index: Int): Gamepad? = pads[index]

    fun add(listener: GamepadListener) {
        if (listeners.none { it === listener }) listeners.add(listener)
    }

    fun remove(listener: GamepadListener) {
        listeners.removeAll { it === listener }
    }

    /** Replaces the state with [readings], the gamepads connected now, and notifies the listeners. */
    fun update(readings: List<GamepadReading>) {
        val snapshot = listeners.toList()
        val present = readings.map { it.index }.toSet()
        for (index in pads.keys.filter { it !in present }.sorted()) {
            val gone = pads.remove(index)!!.disconnected()
            snapshot.forEach { it.onGamepadDisconnected(gone) }
        }
        for (reading in readings.sortedBy { it.index }) {
            var previous = pads[reading.index]
            // Another gamepad took the slot between two updates.
            if (previous != null && previous.id != reading.id) {
                val gone = previous.disconnected()
                pads.remove(reading.index)
                snapshot.forEach { it.onGamepadDisconnected(gone) }
                previous = null
            }
            val pad = gamepad(reading, previous?.pressedButtons() ?: BooleanArray(BUTTONS))
            pads[reading.index] = pad
            if (previous == null) snapshot.forEach { it.onGamepadConnected(pad) }
            if (!pad.mapped) continue
            for (button in GamepadButton.entries) {
                when {
                    pad.wasPressed(button) -> snapshot.forEach { it.onGamepadButtonDown(pad, button) }
                    pad.wasReleased(button) -> snapshot.forEach { it.onGamepadButtonUp(pad, button) }
                }
            }
        }
    }

    private fun gamepad(reading: GamepadReading, previous: BooleanArray): Gamepad {
        val sticks = DoubleArray(AXES)
        if (reading.mapped) {
            applyRadialDeadzone(reading.axes[0], reading.axes[1], stickDeadzone, sticks, 0)
            applyRadialDeadzone(reading.axes[2], reading.axes[3], stickDeadzone, sticks, 2)
        }
        return Gamepad(
            reading.index, reading.id, reading.name, reading.mapped, true, reading.canRumble, reading.canRumbleTriggers,
            reading.buttons.copyOf(BUTTONS), reading.pressed.copyOf(BUTTONS), previous, sticks,
            reading.rawAxes, reading.rawButtons,
        )
    }

    companion object {
        val BUTTONS = GamepadButton.entries.size
        val AXES = GamepadAxis.entries.size
    }
}

package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Button of a gamepad with the standard layout, in the order of the browser's standard gamepad mapping. Face buttons
 * are named by position, since their labels differ: [South] is A on Xbox and Cross on PlayStation, [East] is B or
 * Circle, [West] is X or Square and [North] is Y or Triangle. [Back] is View, Select or Share, [Start] is Menu or
 * Options, and [Guide] is the Xbox, PS or Home button. The triggers are buttons with values from 0 to 1.
 */
@JsExport
enum class GamepadButton {
    South, East, West, North,
    LeftBumper, RightBumper, LeftTrigger, RightTrigger,
    Back, Start, LeftStick, RightStick,
    DPadUp, DPadDown, DPadLeft, DPadRight,
    Guide,
}

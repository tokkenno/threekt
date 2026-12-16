package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Stick axis of a gamepad with the standard layout, from -1 to 1, in the order of the browser's standard gamepad
 * mapping. X grows to the right and Y grows down, so pushing a stick forward gives a negative Y.
 */
@JsExport
enum class GamepadAxis { LeftX, LeftY, RightX, RightY }

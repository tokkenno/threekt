package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Platform-independent wheel event. [deltaY] is in pixels, positive when scrolling down, and [deltaX] positive when
 * scrolling right. [pinch] is true when the platform reports a trackpad pinch through the wheel, which controls
 * treat as a stronger zoom.
 */
@JsExport
class WheelInput(
    val x: Double,
    val y: Double,
    val deltaY: Double,
    val pinch: Boolean = false,
    val deltaX: Double = 0.0,
    val ctrlKey: Boolean = false,
    val metaKey: Boolean = false,
    val shiftKey: Boolean = false,
    val altKey: Boolean = false,
)

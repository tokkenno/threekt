package com.aitorgf.threekt.input

import kotlin.js.JsExport

/**
 * Cursor shown over an [InputSurface], named after the CSS cursors. [Auto] lets the platform choose, usually the
 * arrow, and [None] hides the cursor. Platforms without a shape draw the closest one: GLFW shows a pointing hand
 * for [Grab] and [Grabbing].
 */
@JsExport
enum class Cursor { Auto, Default, None, Pointer, Text, Crosshair, Move, Grab, Grabbing, NotAllowed, ResizeEW, ResizeNS, ResizeNESW, ResizeNWSE }

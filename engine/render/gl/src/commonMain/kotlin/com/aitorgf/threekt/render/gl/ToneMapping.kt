package com.aitorgf.threekt.render.gl

import kotlin.js.JsExport

/** Tone mapping applied to linear scene colors before encoding them for the display. */
@JsExport
enum class ToneMapping {
    /** Preserves the linear color. This is the default. */
    None,

    /** Applies the Khronos PBR Neutral tone mapping curve, as Three.js's `NeutralToneMapping`. */
    Neutral,
}

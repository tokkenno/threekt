package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import kotlin.js.JsExport

/** Displays received shadows as a color overlay. Lit regions are fully transparent. */
@JsExport
class ShadowMaterial(color: Color = Color(0.0, 0.0, 0.0)) : Material() {
    /** Shadow tint, copied from the constructor argument. */
    val color = Color(color.r, color.g, color.b)

    /** Whether scene fog affects the overlay. */
    var fog = true

    init {
        transparent = true
    }
}

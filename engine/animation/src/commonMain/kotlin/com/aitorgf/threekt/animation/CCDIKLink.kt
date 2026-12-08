package com.aitorgf.threekt.animation

import com.aitorgf.threekt.math.Vector3
import kotlin.js.JsExport

/** A bone in a CCD chain and its optional Euler rotation bounds, in radians. */
@JsExport
class CCDIKLink(val index: Int, val rotationMin: Vector3? = null, val rotationMax: Vector3? = null) {
    /** Turning off a link skips it and all remaining ancestors in the chain. */
    var enabled = true
}

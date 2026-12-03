@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/*
 * Members of the math module's `Quaternion` that read core buffer attributes. Three.js defines them as methods;
 * Threekt adds them as extension functions because the math module has no dependencies, and exports them to
 * JavaScript as static methods of [CoreQuaternion].
 */

/**
 * Sets the components of this quaternion from the attribute item at [index] and returns this instance. Runs
 * the change callback once.
 */
fun Quaternion.fromBufferAttribute(attribute: BufferAttribute, index: Int): Quaternion =
    set(attribute.getX(index), attribute.getY(index), attribute.getZ(index), attribute.getW(index))

/**
 * The core's `Quaternion` extensions for JavaScript, which cannot call Kotlin extension functions as methods:
 * `CoreQuaternion.fromBufferAttribute(quaternion, attribute, index)`. Kotlin code calls the extensions instead.
 */
@JsExport
class CoreQuaternion private constructor() {
    companion object {
        /** Calls [fromBufferAttribute] on [quaternion]. */
        @JsStatic
        fun fromBufferAttribute(quaternion: Quaternion, attribute: BufferAttribute, index: Int): Quaternion =
            quaternion.fromBufferAttribute(attribute, index)
    }
}

@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/**
 * Members of the math module's `Quaternion` that read core buffer attributes. Three.js defines them as methods;
 * the math module has no dependencies, so the core provides them as static methods that take the quaternion
 * first: `CoreQuaternion.fromBufferAttribute(quaternion, attribute, index)`.
 */
@JsExport
class CoreQuaternion private constructor() {
    companion object {
        /**
         * Sets the components of [quaternion] from the attribute item at [index] and returns it. Runs the change
         * callback once.
         */
        @JsStatic
        fun fromBufferAttribute(quaternion: Quaternion, attribute: BufferAttribute, index: Int): Quaternion =
            quaternion.set(attribute.getX(index), attribute.getY(index), attribute.getZ(index), attribute.getW(index))
    }
}

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.JsExport
import kotlin.js.JsName

/*
 * Members of the math module's `Quaternion` that read core buffer attributes. Three.js defines them as methods;
 * Threekt adds them as extension functions because the math module has no dependencies.
 */

/**
 * Sets the components of this quaternion from the attribute item at [index] and returns this instance. Runs
 * the change callback once. JavaScript calls it as `quaternionFromBufferAttribute(quaternion, attribute,
 * index)`, because `fromBufferAttribute` is the vector variant.
 */
@JsExport
@JsName("quaternionFromBufferAttribute")
fun Quaternion.fromBufferAttribute(attribute: BufferAttribute, index: Int): Quaternion =
    set(attribute.getX(index), attribute.getY(index), attribute.getZ(index), attribute.getW(index))

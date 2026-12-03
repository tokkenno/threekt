package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.JsExport

/*
 * Members of the math module's vectors that read core buffer attributes. Three.js defines them as methods
 * of `Vector2`, `Vector3` and `Vector4`; Threekt adds them as extension functions because the math module has
 * no dependencies. JavaScript calls them as functions that take the vector first.
 */

/**
 * Reads the first [MutableVector.dimension] components of the attribute item at [index] into this vector and
 * returns it. Fails without changing the vector when [index] is out of range or the attribute has fewer
 * components per item than the vector.
 */
@JsExport
fun <V : MutableVector<V>> V.fromBufferAttribute(attribute: BufferAttribute, index: Int): V {
    require(index in 0 until attribute.count && dimension <= attribute.itemSize)
    for (component in 0 until dimension) this[component] = attribute.getComponent(index, component)
    return this
}

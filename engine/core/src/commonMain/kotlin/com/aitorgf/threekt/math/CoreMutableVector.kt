@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/*
 * Members of the math module's vectors that read core buffer attributes. Three.js defines them as methods
 * of `Vector2`, `Vector3` and `Vector4`; Threekt adds them as extension functions because the math module has
 * no dependencies, and exports them to JavaScript as static methods of [CoreMutableVector].
 */

/**
 * Reads the first [MutableVector.dimension] components of the attribute item at [index] into this vector and
 * returns it. Fails without changing the vector when [index] is out of range or the attribute has fewer
 * components per item than the vector.
 */
fun <V : MutableVector<V>> V.fromBufferAttribute(attribute: BufferAttribute, index: Int): V {
    require(index in 0 until attribute.count && dimension <= attribute.itemSize)
    for (component in 0 until dimension) this[component] = attribute.getComponent(index, component)
    return this
}

/**
 * The core's vector extensions for JavaScript, which cannot call Kotlin extension functions as methods:
 * `CoreMutableVector.fromBufferAttribute(vector, attribute, index)`. Kotlin code calls the extensions instead.
 */
@JsExport
class CoreMutableVector private constructor() {
    companion object {
        /** Calls [fromBufferAttribute] on [vector]. */
        @JsStatic
        fun <V : MutableVector<V>> fromBufferAttribute(vector: V, attribute: BufferAttribute, index: Int): V =
            vector.fromBufferAttribute(attribute, index)
    }
}

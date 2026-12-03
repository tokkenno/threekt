@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/**
 * Members of the math module's vectors that read core buffer attributes. Three.js defines them as methods of
 * `Vector2`, `Vector3` and `Vector4`; the math module has no dependencies, so the core provides them as static
 * methods that take the vector first: `CoreMutableVector.fromBufferAttribute(vector, attribute, index)`.
 */
@JsExport
class CoreMutableVector private constructor() {
    companion object {
        /**
         * Reads the first [MutableVector.dimension] components of the attribute item at [index] into [vector]
         * and returns it. Fails without changing the vector when [index] is out of range or the attribute has
         * fewer components per item than the vector.
         */
        @JsStatic
        fun <V : MutableVector<V>> fromBufferAttribute(vector: V, attribute: BufferAttribute, index: Int): V {
            require(index in 0 until attribute.count && vector.dimension <= attribute.itemSize)
            for (component in 0 until vector.dimension) vector[component] = attribute.getComponent(index, component)
            return vector
        }
    }
}

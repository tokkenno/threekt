@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/**
 * Members of the math module's `Triangle` that read core buffer attributes. Three.js defines them as methods
 * and static methods of `Triangle`; the math module has no dependencies, so the core provides them as static
 * methods: `CoreTriangle.setFromAttributeAndIndices(triangle, attribute, 0, 1, 2)`.
 */
@JsExport
class CoreTriangle private constructor() {
    companion object {
        /**
         * Sets the vertices of [triangle] by copying the attribute items at [i0], [i1] and [i2]. Returns the
         * triangle.
         */
        @JsStatic
        fun setFromAttributeAndIndices(triangle: Triangle, attribute: BufferAttribute, i0: Int, i1: Int, i2: Int): Triangle {
            CoreMutableVector.fromBufferAttribute(triangle.a, attribute, i0)
            CoreMutableVector.fromBufferAttribute(triangle.b, attribute, i1)
            CoreMutableVector.fromBufferAttribute(triangle.c, attribute, i2)
            return triangle
        }

        /**
         * Blends the three indexed attribute items with [weights] and writes the result into [target], which it
         * returns. Components absent from the source attribute are set to zero. Three.js defines it as the static
         * method `Triangle.getInterpolatedAttribute`.
         */
        @JsStatic
        fun <V : MutableVector<V>> getInterpolatedAttribute(
            attribute: BufferAttribute, i1: Int, i2: Int, i3: Int, weights: Vector3, target: V,
        ): V {
            require(i1 in 0 until attribute.count && i2 in 0 until attribute.count && i3 in 0 until attribute.count)
            for (component in 0 until target.dimension) {
                target[component] = if (component < attribute.itemSize) {
                    attribute.getComponent(i1, component) * weights.x +
                        attribute.getComponent(i2, component) * weights.y +
                        attribute.getComponent(i3, component) * weights.z
                } else 0.0
            }
            return target
        }
    }
}

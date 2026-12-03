@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/*
 * Members of the math module's `Triangle` that read core buffer attributes. Three.js defines them as methods
 * and static methods of `Triangle`; Threekt adds them as extension functions because the math module has no
 * dependencies, and exports them to JavaScript as static methods of [CoreTriangle].
 */

/**
 * Sets the triangle's vertices by copying the attribute items at [i0], [i1] and [i2]. Returns this instance.
 */
fun Triangle.setFromAttributeAndIndices(attribute: BufferAttribute, i0: Int, i1: Int, i2: Int): Triangle = apply {
    a.fromBufferAttribute(attribute, i0)
    b.fromBufferAttribute(attribute, i1)
    c.fromBufferAttribute(attribute, i2)
}

/**
 * Blends the three indexed attribute items with [weights] and writes the result into [target], which it
 * returns. Components absent from the source attribute are set to zero. Called as
 * `Triangle.getInterpolatedAttribute(…)`, like the Three.js static method.
 */
fun <V : MutableVector<V>> Triangle.Companion.getInterpolatedAttribute(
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

/**
 * The core's `Triangle` extensions for JavaScript, which cannot call Kotlin extension functions as methods:
 * `CoreTriangle.setFromAttributeAndIndices(triangle, attribute, 0, 1, 2)`. Kotlin code calls the extensions
 * instead.
 */
@JsExport
class CoreTriangle private constructor() {
    companion object {
        /** Calls [setFromAttributeAndIndices] on [triangle]. */
        @JsStatic
        fun setFromAttributeAndIndices(triangle: Triangle, attribute: BufferAttribute, i0: Int, i1: Int, i2: Int): Triangle =
            triangle.setFromAttributeAndIndices(attribute, i0, i1, i2)

        /** Calls `Triangle.getInterpolatedAttribute`, the static method of Three.js. */
        @JsStatic
        fun <V : MutableVector<V>> getInterpolatedAttribute(
            attribute: BufferAttribute, i1: Int, i2: Int, i3: Int, weights: Vector3, target: V,
        ): V = Triangle.getInterpolatedAttribute(attribute, i1, i2, i3, weights, target)
    }
}

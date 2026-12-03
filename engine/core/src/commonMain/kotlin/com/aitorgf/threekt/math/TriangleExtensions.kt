package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import kotlin.js.JsExport

/*
 * Members of the math module's `Triangle` that read core buffer attributes. Three.js defines them as methods
 * and static methods of `Triangle`; Threekt adds them as extension functions because the math module has no
 * dependencies.
 */

/**
 * Sets the triangle's vertices by copying the attribute items at [i0], [i1] and [i2]. Returns this instance.
 * JavaScript calls it as `setFromAttributeAndIndices(triangle, attribute, i0, i1, i2)`.
 */
@JsExport
fun Triangle.setFromAttributeAndIndices(attribute: BufferAttribute, i0: Int, i1: Int, i2: Int): Triangle = apply {
    a.fromBufferAttribute(attribute, i0)
    b.fromBufferAttribute(attribute, i1)
    c.fromBufferAttribute(attribute, i2)
}

/**
 * Blends the three indexed attribute items with [weights] and writes the result into [target], which it
 * returns. Components absent from the source attribute are set to zero. Called as
 * `Triangle.getInterpolatedAttribute(…)`, like the Three.js static method; it is not exported to JavaScript.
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

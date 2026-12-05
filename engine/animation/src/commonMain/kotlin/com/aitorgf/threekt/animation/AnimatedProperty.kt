@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.animation

import com.aitorgf.threekt.math.*
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/**
 * Reads and writes one animatable property of an object through a flat number buffer, as a
 * [PropertyBinding] does once bound.
 *
 * Three.js looks properties up by name at run time and picks a getter and setter from the kind of value it
 * finds: a primitive, an array, an element of an array, or an object with `toArray()` and `fromArray()`.
 * Threekt resolves names to these typed accessors instead, through the resolvers of [PropertyBinding]. Use
 * the factories of the companion to animate properties of your own classes.
 */
@JsExport
abstract class AnimatedProperty {
    /** Writes the current value of the property to [buffer], starting at [offset]. */
    abstract fun getValue(buffer: DoubleArray, offset: Int)

    /** Sets the property to the value in [buffer] starting at [offset]. */
    abstract fun setValue(buffer: DoubleArray, offset: Int)

    /**
     * Returns the element called [index] of this property, for track names such as `.position[x]` or
     * `.morphTargetInfluences[2]`, or null when the property has no such element.
     */
    open fun element(index: String): AnimatedProperty? = null

    companion object {
        /** Returns a property with one number, read by [get] and written by [set]. */
        @JsStatic
        fun number(get: () -> Double, set: (Double) -> Unit): AnimatedProperty = object : AnimatedProperty() {
            override fun getValue(buffer: DoubleArray, offset: Int) {
                buffer[offset] = get()
            }

            override fun setValue(buffer: DoubleArray, offset: Int) = set(buffer[offset])
        }

        /** Returns a boolean property, stored in buffers as `1` for `true` and `0` for `false`. */
        @JsStatic
        fun boolean(get: () -> Boolean, set: (Boolean) -> Unit): AnimatedProperty =
            number({ if (get()) 1.0 else 0.0 }, { set(it != 0.0) })

        /** Returns a string property, stored in buffers as the numbers of [tracks.StringKeyframeTrack] values. */
        @JsStatic
        fun string(get: () -> String, set: (String) -> Unit): AnimatedProperty =
            number({ StringValues.indexOf(get()) }, { set(StringValues[it]) })

        /**
         * Returns a property that holds the whole array returned by [get], whose elements are found by
         * [index], by default the number in the element name. [get] is called on every access, so it may
         * return a different array over time.
         */
        @JsStatic
        fun array(get: () -> DoubleArray, index: (String) -> Int? = { it.toIntOrNull() }): AnimatedProperty =
            object : AnimatedProperty() {
                override fun getValue(buffer: DoubleArray, offset: Int) {
                    val source = get()
                    source.copyInto(buffer, offset)
                }

                override fun setValue(buffer: DoubleArray, offset: Int) {
                    val dest = get()
                    buffer.copyInto(dest, 0, offset, offset + dest.size)
                }

                override fun element(index: String): AnimatedProperty? {
                    val i = index(index) ?: return null
                    if (i !in get().indices) return null
                    return number({ get()[i] }, { get()[i] = it })
                }
            }

        /** Returns a 2D vector property, whose elements are `x` and `y`, or `0` and `1`. */
        @JsStatic
        fun vector2(vector: Vector2): AnimatedProperty = vector(vector)

        /** Returns a 3D vector property, whose elements are `x`, `y` and `z`, or `0` to `2`. */
        @JsStatic
        fun vector3(vector: Vector3): AnimatedProperty = vector(vector)

        /** Returns a 4D vector property, whose elements are `x`, `y`, `z` and `w`, or `0` to `3`. */
        @JsStatic
        fun vector4(vector: Vector4): AnimatedProperty = vector(vector)

        private fun vector(vector: MutableVector<*>): AnimatedProperty = components(
            "xyzw".take(vector.dimension),
            { buffer, offset -> vector.toArray(buffer, offset) },
            { buffer, offset -> vector.fromArray(buffer, offset) },
            { vector[it] },
            { i, value -> vector[i] = value },
        )

        /** Returns a quaternion property, whose elements are `x`, `y`, `z` and `w`. */
        @JsStatic
        fun quaternion(quaternion: Quaternion): AnimatedProperty = components(
            "xyzw",
            { buffer, offset -> quaternion.toArray(buffer, offset) },
            { buffer, offset -> quaternion.fromArray(buffer, offset) },
            { listOf(quaternion.x, quaternion.y, quaternion.z, quaternion.w)[it] },
            { i, value ->
                when (i) {
                    0 -> quaternion.x = value
                    1 -> quaternion.y = value
                    2 -> quaternion.z = value
                    else -> quaternion.w = value
                }
            },
        )

        /** Returns an Euler angle property in its current order, whose elements are `x`, `y` and `z`. */
        @JsStatic
        fun euler(euler: Euler): AnimatedProperty = components(
            "xyz",
            { buffer, offset -> euler.toArray(buffer, offset) },
            { buffer, offset -> euler.fromArray(buffer, euler.order, offset) },
            { listOf(euler.x, euler.y, euler.z)[it] },
            { i, value ->
                when (i) {
                    0 -> euler.x = value
                    1 -> euler.y = value
                    else -> euler.z = value
                }
            },
        )

        /** Returns a color property with linear `[r, g, b]` components, whose elements are `r`, `g` and `b`. */
        @JsStatic
        fun color(color: Color): AnimatedProperty = components(
            "rgb",
            { buffer, offset -> color.toArray(buffer, offset) },
            { buffer, offset -> color.fromArray(buffer, offset) },
            { listOf(color.r, color.g, color.b)[it] },
            { i, value ->
                when (i) {
                    0 -> color.r = value
                    1 -> color.g = value
                    else -> color.b = value
                }
            },
        )

        private fun components(
            names: String,
            toArray: (DoubleArray, Int) -> Unit,
            fromArray: (DoubleArray, Int) -> Unit,
            getComponent: (Int) -> Double,
            setComponent: (Int, Double) -> Unit,
        ): AnimatedProperty = object : AnimatedProperty() {
            override fun getValue(buffer: DoubleArray, offset: Int) = toArray(buffer, offset)

            override fun setValue(buffer: DoubleArray, offset: Int) = fromArray(buffer, offset)

            override fun element(index: String): AnimatedProperty? {
                val i = names.indexOf(index).takeIf { index.length == 1 && it >= 0 }
                    ?: index.toIntOrNull()?.takeIf { it in names.indices }
                    ?: return null
                return number({ getComponent(i) }, { setComponent(i, it) })
            }
        }
    }
}

package com.aitorgf.threekt.animation

import kotlin.js.JsExport

/**
 * A property that keyframe values are read from and written to: a [PropertyBinding] or a
 * [PropertyBinding.Composite]. Three.js has no common type for them; Threekt needs one for
 * [PropertyMixer.binding].
 */
@JsExport
interface AnimationBinding {
    /** The track name that refers to the property. */
    val path: String

    /** Writes the current value of the property to [buffer], starting at [offset], binding it first if needed. */
    fun getValue(buffer: DoubleArray, offset: Int)

    /** Sets the property to the value in [buffer] starting at [offset], binding it first if needed. */
    fun setValue(buffer: DoubleArray, offset: Int)

    /** Resolves the property. */
    fun bind()

    /** Forgets the resolved property, so that it is resolved again on the next access. */
    fun unbind()
}

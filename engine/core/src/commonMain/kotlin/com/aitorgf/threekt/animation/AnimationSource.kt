package com.aitorgf.threekt.animation

import com.aitorgf.threekt.serializers.Serializable
import kotlin.js.JsExport

/**
 * An animation that an `Object3D` keeps in its `animations` array: an `AnimationClip` of the animation module,
 * or a [SerializedAnimation] restored before that module registered its classes.
 *
 * Three.js has no such type, because `Object3D.animations` holds `AnimationClip`s directly. Threekt's core
 * cannot refer to the animation module, which depends on it, so the module's `AnimationClip` implements this
 * interface instead. Use `AnimationClip.of(object)` to get the clips of an object with their type.
 */
@JsExport
interface AnimationSource : Serializable {
    /** The name of the animation, used to find it with `AnimationClip.findByName()`. */
    val name: String

    /** The UUID of the animation. */
    val uuid: String
}

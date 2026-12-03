@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.cameras.Camera
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/*
 * Members of the math module's `Vector3` that use core types. Three.js defines them as methods of `Vector3`;
 * Threekt adds them as extension functions because the math module has no dependencies, and exports them to
 * JavaScript as static methods of [CoreVector3].
 */

/** Sets the vector components from the RGB components of the given color. Returns this instance. */
fun Vector3.setFromColor(color: Color): Vector3 = set(color.r, color.g, color.b)

/**
 * Projects this vector from world space into the camera's normalized device coordinate (NDC) space, using
 * the camera's current matrices. Returns this instance.
 */
fun Vector3.project(camera: Camera): Vector3 =
    applyMatrix4(camera.matrixWorldInverse).applyMatrix4(camera.projectionMatrix)

/**
 * Unprojects this vector from the camera's normalized device coordinate (NDC) space into world space, using
 * the camera's current matrices. Returns this instance.
 */
fun Vector3.unproject(camera: Camera): Vector3 =
    applyMatrix4(camera.projectionMatrixInverse).applyMatrix4(camera.matrixWorld)

/**
 * The core's `Vector3` extensions for JavaScript, which cannot call Kotlin extension functions as methods:
 * `CoreVector3.project(vector, camera)`. Kotlin code calls the extensions instead.
 */
@JsExport
class CoreVector3 private constructor() {
    companion object {
        /** Calls [setFromColor] on [vector]. */
        @JsStatic
        fun setFromColor(vector: Vector3, color: Color): Vector3 = vector.setFromColor(color)

        /** Calls [project] on [vector]. */
        @JsStatic
        fun project(vector: Vector3, camera: Camera): Vector3 = vector.project(camera)

        /** Calls [unproject] on [vector]. */
        @JsStatic
        fun unproject(vector: Vector3, camera: Camera): Vector3 = vector.unproject(camera)
    }
}

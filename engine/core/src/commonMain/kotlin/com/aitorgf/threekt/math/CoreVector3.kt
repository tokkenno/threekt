@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.cameras.Camera
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/**
 * Members of the math module's `Vector3` that use core types. Three.js defines them as methods of `Vector3`;
 * the math module has no dependencies, so the core provides them as static methods that take the vector first:
 * `CoreVector3.project(vector, camera)`.
 */
@JsExport
class CoreVector3 private constructor() {
    companion object {
        /** Sets the components of [vector] from the RGB components of [color]. Returns the vector. */
        @JsStatic
        fun setFromColor(vector: Vector3, color: Color): Vector3 = vector.set(color.r, color.g, color.b)

        /**
         * Projects [vector] from world space into the camera's normalized device coordinate (NDC) space, using
         * the camera's current matrices. Returns the vector.
         */
        @JsStatic
        fun project(vector: Vector3, camera: Camera): Vector3 =
            vector.applyMatrix4(camera.matrixWorldInverse).applyMatrix4(camera.projectionMatrix)

        /**
         * Unprojects [vector] from the camera's normalized device coordinate (NDC) space into world space, using
         * the camera's current matrices. Returns the vector.
         */
        @JsStatic
        fun unproject(vector: Vector3, camera: Camera): Vector3 =
            vector.applyMatrix4(camera.projectionMatrixInverse).applyMatrix4(camera.matrixWorld)
    }
}

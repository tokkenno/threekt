package com.aitorgf.threekt.math

import com.aitorgf.threekt.cameras.Camera
import kotlin.js.JsExport

/*
 * Members of the math module's `Vector3` that use core types. Three.js defines them as methods of `Vector3`;
 * Threekt adds them as extension functions because the math module has no dependencies. JavaScript calls the
 * exported ones as functions that take the vector first, for example `project(vector, camera)`.
 */

/** Sets the vector components from the RGB components of the given color. Returns this instance. */
fun Vector3.setFromColor(color: Color): Vector3 = set(color.r, color.g, color.b)

/**
 * Projects this vector from world space into the camera's normalized device coordinate (NDC) space, using
 * the camera's current matrices. Returns this instance.
 */
@JsExport
fun Vector3.project(camera: Camera): Vector3 =
    applyMatrix4(camera.matrixWorldInverse).applyMatrix4(camera.projectionMatrix)

/**
 * Unprojects this vector from the camera's normalized device coordinate (NDC) space into world space, using
 * the camera's current matrices. Returns this instance.
 */
@JsExport
fun Vector3.unproject(camera: Camera): Vector3 =
    applyMatrix4(camera.projectionMatrixInverse).applyMatrix4(camera.matrixWorld)

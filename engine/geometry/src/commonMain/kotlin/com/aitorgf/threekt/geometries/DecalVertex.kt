package com.aitorgf.threekt.geometries

import com.aitorgf.threekt.math.Vector3
import kotlin.js.JsExport

/**
 * A vertex of a [DecalGeometry] in projector space while its faces are clipped. Three consecutive vertices form a
 * face. [normal] is `null` when the source mesh has no normals.
 */
@JsExport
class DecalVertex(var position: Vector3, var normal: Vector3? = null) {
    /** Returns a new vertex with copies of [position] and [normal]. */
    fun clone(): DecalVertex = DecalVertex(position.copy(), normal?.copy())
}

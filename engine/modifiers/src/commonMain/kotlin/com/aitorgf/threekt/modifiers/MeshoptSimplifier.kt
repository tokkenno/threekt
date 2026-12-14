package com.aitorgf.threekt.modifiers

import kotlin.js.JsExport

/** Simplifies indexed triangles with tightly packed positions and optional weighted attributes. */
@JsExport
fun interface MeshoptSimplifier {
    fun simplify(
        indices: IntArray,
        positions: FloatArray,
        attributes: FloatArray,
        attributeWeights: FloatArray,
        targetIndexCount: Int,
    ): IntArray
}

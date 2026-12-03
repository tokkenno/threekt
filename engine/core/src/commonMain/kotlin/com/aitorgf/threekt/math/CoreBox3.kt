@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.objects.Line
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.objects.Points
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/*
 * Members of the math module's `Box3` that use core types. Three.js defines them as methods of `Box3`;
 * Threekt adds them as extension functions because the math module has no dependencies. JavaScript calls them
 * through the static methods of [CoreBox3].
 */

/**
 * Sets the upper and lower bounds of this box so it encloses the position data in the given buffer
 * attribute. Returns this instance.
 */
fun Box3.setFromBufferAttribute(attribute: BufferAttribute): Box3 {
    makeEmpty()
    val point = Vector3()
    repeat(attribute.count) { expandByPoint(point.fromBufferAttribute(attribute, it)) }
    return this
}

/**
 * Replaces this box with the world-space bounds of mesh vertices under [object3D]. With [precise],
 * transforms each vertex before measuring the bounds. Updates the world matrices of the whole hierarchy
 * first. Returns this box.
 */
fun Box3.setFromObject(object3D: Object3D, precise: Boolean = false): Box3 =
    makeEmpty().expandByObject(object3D, precise)

/**
 * Expands this box to include the world-space bounds of the meshes, lines, and points under
 * [object3D]. With [precise], transforms each vertex before measuring the bounds. Updates the world matrices
 * of the whole hierarchy first. Returns this box.
 */
fun Box3.expandByObject(object3D: Object3D, precise: Boolean = false): Box3 {
    var root = object3D
    while (root.parent != null) root = checkNotNull(root.parent)
    root.updateMatrixWorld()
    object3D.traverse { expandByNode(it, precise) }
    return this
}

private fun Box3.expandByNode(node: Object3D, precise: Boolean) {
    val geometry = when (node) {
        is Mesh -> node.geometry
        is Line -> node.geometry
        is Points -> node.geometry
        else -> null
    }
    val positions = geometry?.getAttribute("position")
    if (positions != null) {
        if (precise) {
            val point = Vector3()
            repeat(positions.count) { expandByPoint(point.fromBufferAttribute(positions, it).applyMatrix4(node.matrixWorld)) }
        } else {
            union(Box3().setFromBufferAttribute(positions).applyMatrix4(node.matrixWorld))
        }
    }
}

/**
 * The core's `Box3` extensions for JavaScript, which cannot call Kotlin extension functions as methods:
 * `CoreBox3.setFromObject(box, object)`. Kotlin code calls the extensions instead.
 */
@JsExport
class CoreBox3 private constructor() {
    companion object {
        /** Calls [setFromBufferAttribute] on [box]. */
        @JsStatic
        fun setFromBufferAttribute(box: Box3, attribute: BufferAttribute): Box3 = box.setFromBufferAttribute(attribute)

        /** Calls [setFromObject] on [box]. */
        @JsStatic
        fun setFromObject(box: Box3, object3D: Object3D, precise: Boolean = false): Box3 =
            box.setFromObject(object3D, precise)

        /** Calls [expandByObject] on [box]. */
        @JsStatic
        fun expandByObject(box: Box3, object3D: Object3D, precise: Boolean = false): Box3 =
            box.expandByObject(object3D, precise)
    }
}

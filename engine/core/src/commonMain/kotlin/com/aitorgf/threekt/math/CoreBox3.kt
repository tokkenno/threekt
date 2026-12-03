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

/**
 * Members of the math module's `Box3` that use core types. Three.js defines them as methods of `Box3`; the math
 * module has no dependencies, so the core provides them as static methods that take the box first:
 * `CoreBox3.setFromObject(box, object)`.
 */
@JsExport
class CoreBox3 private constructor() {
    companion object {
        /**
         * Sets the bounds of [box] so it encloses the position data in the given buffer attribute. Returns the
         * box.
         */
        @JsStatic
        fun setFromBufferAttribute(box: Box3, attribute: BufferAttribute): Box3 {
            box.makeEmpty()
            val point = Vector3()
            repeat(attribute.count) { box.expandByPoint(CoreMutableVector.fromBufferAttribute(point, attribute, it)) }
            return box
        }

        /**
         * Replaces [box] with the world-space bounds of mesh vertices under [object3D]. With [precise],
         * transforms each vertex before measuring the bounds. Updates the world matrices of the whole hierarchy
         * first. Returns the box.
         */
        @JsStatic
        fun setFromObject(box: Box3, object3D: Object3D, precise: Boolean = false): Box3 =
            expandByObject(box.makeEmpty(), object3D, precise)

        /**
         * Expands [box] to include the world-space bounds of the meshes, lines, and points under [object3D].
         * With [precise], transforms each vertex before measuring the bounds. Updates the world matrices of the
         * whole hierarchy first. Returns the box.
         */
        @JsStatic
        fun expandByObject(box: Box3, object3D: Object3D, precise: Boolean = false): Box3 {
            var root = object3D
            while (root.parent != null) root = checkNotNull(root.parent)
            root.updateMatrixWorld()
            object3D.traverse { expandByNode(box, it, precise) }
            return box
        }

        private fun expandByNode(box: Box3, node: Object3D, precise: Boolean) {
            val geometry = when (node) {
                is Mesh -> node.geometry
                is Line -> node.geometry
                is Points -> node.geometry
                else -> null
            }
            val positions = geometry?.getAttribute("position") ?: return
            if (precise) {
                val point = Vector3()
                repeat(positions.count) {
                    box.expandByPoint(CoreMutableVector.fromBufferAttribute(point, positions, it).applyMatrix4(node.matrixWorld))
                }
            } else {
                box.union(setFromBufferAttribute(Box3(), positions).applyMatrix4(node.matrixWorld))
            }
        }
    }
}

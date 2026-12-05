package com.aitorgf.threekt.objects

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Plane
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * A special version of [Group] whose [clippingPlanes] clip its descendants, in addition to the clipping
 * planes of their materials and of the renderer.
 *
 * Three.js applies clipping groups only in the WebGPU renderer, and so does Threekt: the GL renderer draws
 * the descendants unclipped.
 *
 * Threekt deviations: `isClippingGroup` is replaced by Kotlin's `is ClippingGroup` check, and the planes and
 * flags are serialized, which `toJSON()` does not do.
 */
@JsExport
class ClippingGroup : Group() {
    /** User-defined clipping planes, in world space, applied to the descendants of this group. */
    var clippingPlanes: Array<Plane> = emptyArray()

    /** Whether clipping is enabled. */
    var enabled = true

    /**
     * Whether only the intersection of the clipping planes is clipped, instead of their union.
     */
    var clipIntersection = false

    /** Whether shadows are clipped too. */
    var clipShadows = false

    /** Copies [source] and, when it is a clipping group, clones its planes and copies its flags. */
    override fun copy(source: Object3D, recursive: Boolean): ClippingGroup {
        super.copy(source, recursive)
        if (source is ClippingGroup) {
            clippingPlanes = Array(source.clippingPlanes.size) { source.clippingPlanes[it].copy() }
            enabled = source.enabled
            clipIntersection = source.clipIntersection
            clipShadows = source.clipShadows
        }
        return this
    }

    override fun clone(recursive: Boolean): ClippingGroup = ClippingGroup().copy(this, recursive)

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("clippingPlanes", DoubleArray(clippingPlanes.size * 4).also { array ->
            clippingPlanes.forEachIndexed { i, plane ->
                array[i * 4] = plane.normal.x
                array[i * 4 + 1] = plane.normal.y
                array[i * 4 + 2] = plane.normal.z
                array[i * 4 + 3] = plane.constant
            }
        }),
        ValueNode("enabled", enabled),
        ValueNode("clipIntersection", clipIntersection),
        ValueNode("clipShadows", clipShadows),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.doubles("clippingPlanes")?.let { array ->
            clippingPlanes = Array(array.size / 4) {
                Plane(Vector3(array[it * 4], array[it * 4 + 1], array[it * 4 + 2]), array[it * 4 + 3])
            }
        }
        enabled = o.read("enabled", enabled)
        clipIntersection = o.read("clipIntersection", clipIntersection)
        clipShadows = o.read("clipShadows", clipShadows)
    }
}

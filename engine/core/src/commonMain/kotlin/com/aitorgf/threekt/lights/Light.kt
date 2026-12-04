package com.aitorgf.threekt.lights

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** Base class for lights. The light's contribution is [color] multiplied by [intensity]. */
@JsExport
abstract class Light(color: Color, var intensity: Double) : Object3D() {
    /** Light color in the working color space. A copy of the color passed to the constructor. */
    var color = Color(color.r, color.g, color.b)

    /** Lights, like cameras, aim their local negative Z axis at the target of [lookAt]. */
    override val looksAlongNegativeZ: Boolean get() = true

    /** Copies [color] and [intensity] of [source] when it is a light. Returns this light. */
    override fun copy(source: Object3D, recursive: Boolean): Light {
        super.copy(source, recursive)
        if (source is Light) {
            color = source.color.copy()
            intensity = source.intensity
        }
        return this
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("color", doubleArrayOf(color.r, color.g, color.b)),
        ValueNode("intensity", intensity),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.doubles("color")?.let { color.set(it[0], it[1], it[2]) }
        intensity = o.read("intensity", intensity)
    }
}

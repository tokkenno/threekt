package com.aitorgf.threekt.lights.webgpu

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.lights.SpotLight
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport
import kotlin.math.PI

/** A spotlight with a projection aspect ratio for WebGPU renderers. Threekt takes a [Color]. */
@JsExport
class ProjectorLight(
    color: Color = Color(1.0, 1.0, 1.0),
    intensity: Double = 1.0,
    distance: Double = 0.0,
    angle: Double = PI / 3,
    penumbra: Double = 0.0,
    decay: Double = 2.0,
) : SpotLight(color, intensity, distance, angle, penumbra, decay) {
    /** Projection aspect ratio, or null to use the aspect ratio of the projected texture. */
    var aspect: Double? = null

    override fun copy(source: Object3D, recursive: Boolean): ProjectorLight {
        super.copy(source, recursive)
        if (source is ProjectorLight) aspect = source.aspect
        return this
    }

    override fun clone(recursive: Boolean): ProjectorLight = ProjectorLight().copy(this, recursive)

    override fun serialize(): ObjectNode = super.serialize().append(aspect?.let { ValueNode("aspect", it) })

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        aspect = o.value("aspect")?.let { (it as Number).toDouble() }
    }
}

package com.aitorgf.threekt.lights.webgpu

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.lights.SpotLight
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport
import kotlin.math.PI

/** A spotlight with an IES attenuation profile. The profile is evaluated by WebGPU renderers. Threekt takes a [Color]. */
@JsExport
class IESSpotLight(
    color: Color = Color(1.0, 1.0, 1.0),
    intensity: Double = 1.0,
    distance: Double = 0.0,
    angle: Double = PI / 3,
    penumbra: Double = 0.0,
    decay: Double = 2.0,
) : SpotLight(color, intensity, distance, angle, penumbra, decay) {
    /** Texture with normalized attenuation factors at each angle. */
    var iesMap: Texture? = null

    override fun copy(source: Object3D, recursive: Boolean): IESSpotLight {
        super.copy(source, recursive)
        if (source is IESSpotLight) iesMap = source.iesMap
        return this
    }

    override fun clone(recursive: Boolean): IESSpotLight = IESSpotLight().copy(this, recursive)

    override fun serialize(): ObjectNode = super.serialize().append(ObjectNode.property("iesMap", iesMap?.serialize()))

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        iesMap = SerializableTypes.restore(o.objects("iesMap").firstOrNull(), iesMap)
    }
}

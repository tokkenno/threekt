package com.aitorgf.threekt.lights

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport
import kotlin.math.PI

/**
 * Light emitted from its world position in every direction, as Three.js `PointLight`. Its intensity is
 * in candela and falls off with the distance raised to [decay]; a positive [distance] also fades it to
 * zero at that range. The color is copied.
 */
@JsExport
class PointLight(
    color: Color = Color(1.0, 1.0, 1.0),
    intensity: Double = 1.0,
    /** Range at which the light reaches zero, or zero for no limit. */
    var distance: Double = 0.0,
    /** Exponent of the distance falloff. 2 is physically correct. */
    var decay: Double = 2.0,
) : Light(color, intensity) {
    /** Shadow camera and sampling settings. */
    val shadow = PointLightShadow()

    /** Luminous power in lumens, equal to `intensity * 4π`. */
    var power: Double
        get() = intensity * 4 * PI
        set(value) {
            intensity = value / (4 * PI)
        }

    /** Copies the light settings, [distance] and [decay] of [source] when it is a point light. */
    override fun copy(source: Object3D, recursive: Boolean): PointLight {
        super.copy(source, recursive)
        if (source is PointLight) {
            shadow.copy(source.shadow)
            distance = source.distance
            decay = source.decay
        }
        return this
    }

    override fun clone(recursive: Boolean): PointLight = PointLight().copy(this, recursive)

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("distance", distance),
        ValueNode("decay", decay),
        ObjectNode.property("shadow", shadow.serialize()),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        distance = o.read("distance", distance)
        decay = o.read("decay", decay)
        o.objects("shadow").firstOrNull()?.let { shadow.deserialize(it) }
    }
}

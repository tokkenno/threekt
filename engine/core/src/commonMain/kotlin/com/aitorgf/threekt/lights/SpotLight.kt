package com.aitorgf.threekt.lights

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport
import kotlin.math.PI

/**
 * Light emitted in a cone from its world position toward [target]. Intensity is measured in candela.
 * Threekt takes a [Color] and supports direct illumination and shadow maps from the cone.
 */
@JsExport
open class SpotLight(
    color: Color = Color(1.0, 1.0, 1.0),
    intensity: Double = 1.0,
    /** Maximum range, or zero for no limit. */
    var distance: Double = 0.0,
    /** Half-angle of the cone in radians, up to π/2. */
    var angle: Double = PI / 3,
    /** Fraction of the cone softened at its edge, from zero to one. */
    var penumbra: Double = 0.0,
    /** Exponent of the distance falloff. */
    var decay: Double = 2.0,
) : Light(color, intensity) {
    /** Shadow camera and sampling settings. */
    val shadow = SpotLightShadow()

    /** Object the light points at. Add it to the scene to update its world position with the scene. */
    var target = Object3D()

    /**
     * Optional texture projected through the shadow camera, even when [castShadow] is false.
     * Its RGB channels multiply the light color inside the projection.
     */
    var map: Texture? = null

    init {
        position.copy(DEFAULT_UP)
        updateMatrix()
    }

    /** Luminous power in lumens. Setting this property changes [intensity]. */
    var power: Double
        get() = intensity * PI
        set(value) {
            intensity = value / PI
        }

    /** Copies the light parameters and clones the target of a spot light. */
    override fun copy(source: Object3D, recursive: Boolean): SpotLight {
        super.copy(source, recursive)
        if (source is SpotLight) {
            shadow.copy(source.shadow)
            distance = source.distance
            angle = source.angle
            penumbra = source.penumbra
            decay = source.decay
            target = source.target.clone()
            map = source.map
        }
        return this
    }

    override fun clone(recursive: Boolean): SpotLight = SpotLight().copy(this, recursive)

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("distance", distance),
        ValueNode("angle", angle),
        ValueNode("penumbra", penumbra),
        ValueNode("decay", decay),
        ValueNode("target", target.uuid),
        ObjectNode.property("shadow", shadow.serialize()),
        ObjectNode.property("map", map?.serialize()),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        distance = o.read("distance", distance)
        angle = o.read("angle", angle)
        penumbra = o.read("penumbra", penumbra)
        decay = o.read("decay", decay)
        o.objects("shadow").firstOrNull()?.let { shadow.deserialize(it) }
        map = SerializableTypes.restore(o.objects("map").firstOrNull(), map)
        targetUuid = o.value("target") as? String
        targetUuid?.let { if (target.parent == null) target.uuid = it }
    }

    /** UUID of the [target] read by [deserialize], until [resolveReferences] finds it in the restored tree. */
    private var targetUuid: String? = null

    override fun resolveReferences(root: Object3D) {
        val uuid = targetUuid ?: return
        var found: Object3D? = null
        root.traverse { if (found == null && it.uuid == uuid) found = it }
        found?.let {
            target = it
            targetUuid = null
        }
    }
}

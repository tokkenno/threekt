package com.aitorgf.threekt.scenes

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Euler
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/** A root node for the objects rendered together by a camera. */
@JsExport
class Scene : Object3D() {
    /** Color that fills the view before objects are drawn, or null to use the renderer's clear color. */
    var background: Color? = null

    /**
     * Environment lighting for physical materials without a material-specific environment.
     * The GL renderer accepts a panorama, a cube texture, or an already prefiltered environment.
     */
    var environment: Texture? = null

    /** Multiplier for the scene environment lighting. */
    var environmentIntensity = 1.0

    /** Rotation in radians of the scene environment. */
    val environmentRotation = Euler()

    /** Fog applied to the materials that support it, or null for no fog. */
    var fog: SceneFog? = null

    /** Material used to draw the scene in place of its object materials, or null to use them. */
    var overrideMaterial: Material? = null

    /** Copies the background color and a clone of the fog of [source] when it is a scene. Returns this scene. */
    override fun copy(source: Object3D, recursive: Boolean): Scene {
        super.copy(source, recursive)
        if (source is Scene) {
            background = source.background?.let { Color(it.r, it.g, it.b) }
            fog = source.fog?.clone()
            overrideMaterial = source.overrideMaterial
            environment = source.environment
            environmentIntensity = source.environmentIntensity
            environmentRotation.copy(source.environmentRotation)
            matrixAutoUpdate = source.matrixAutoUpdate
        }
        return this
    }

    override fun clone(recursive: Boolean): Scene = Scene().copy(this, recursive)

    override fun serialize(): ObjectNode = super.serialize().append(
        background?.let { ValueNode("background", doubleArrayOf(it.r, it.g, it.b)) },
        ObjectNode.property("environment", environment?.serialize()),
        ValueNode("environmentIntensity", environmentIntensity),
        ValueNode("environmentRotation", doubleArrayOf(environmentRotation.x, environmentRotation.y, environmentRotation.z)),
        ValueNode("environmentRotationOrder", environmentRotation.order.name),
        ObjectNode.property("fog", fog?.serialize()),
        ObjectNode.property("overrideMaterial", overrideMaterial?.serialize()),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        background = o.doubles("background")?.let { Color(it[0], it[1], it[2]) }
        environment = SerializableTypes.restore(o.objects("environment").firstOrNull(), environment)
        environmentIntensity = o.read("environmentIntensity", environmentIntensity)
        o.doubles("environmentRotation")?.let {
            environmentRotation.set(it[0], it[1], it[2], o.enum("environmentRotationOrder", environmentRotation.order))
        }
        fog = SerializableTypes.restore(o.objects("fog").firstOrNull(), fog)
        overrideMaterial = SerializableTypes.restore(o.objects("overrideMaterial").firstOrNull(), overrideMaterial)
    }
}

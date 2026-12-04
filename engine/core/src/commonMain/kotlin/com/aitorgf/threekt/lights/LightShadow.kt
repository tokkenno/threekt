package com.aitorgf.threekt.lights

import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.Serializable
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** Renderer-neutral settings for a light's shadow. The renderer owns the shadow depth texture. */
@JsExport
abstract class LightShadow(val camera: Camera) : Serializable {
    /** Shadow strength. Zero leaves the receiver fully lit. */
    var intensity = 1.0

    /** Depth offset added to the comparison. A small negative value can reduce self-shadowing. */
    var bias = 0.0

    /** Offset along the receiver's world normal before projecting it into the shadow map. */
    var normalBias = 0.0

    /** Radius in texels of the PCF or VSM filter. */
    var radius = 1.0

    /** Number of samples in each VSM blur pass. */
    var blurSamples = 8
        set(value) {
            require(value > 0) { "VSM requires at least one blur sample." }
            field = value
        }

    /** Requested shadow-map width and height in pixels per view. */
    val mapSize = Vector2(512.0, 512.0)

    /** Copies the settings and camera state into this shadow. */
    open fun copy(source: LightShadow): LightShadow {
        camera.copy(source.camera)
        camera.updateProjectionMatrix()
        intensity = source.intensity
        bias = source.bias
        normalBias = source.normalBias
        radius = source.radius
        blurSamples = source.blurSamples
        mapSize.copy(source.mapSize)
        return this
    }

    override fun serialize(): ObjectNode = ObjectNode(
        this::class.simpleName ?: "LightShadow",
        listOfNotNull(
            ValueNode("intensity", intensity),
            ValueNode("bias", bias),
            ValueNode("normalBias", normalBias),
            ValueNode("radius", radius),
            ValueNode("blurSamples", blurSamples),
            ValueNode("mapSize", doubleArrayOf(mapSize.x, mapSize.y)),
            ObjectNode.property("camera", camera.serialize()),
        ),
    )

    override fun deserialize(node: SerializedNode) {
        val o = ObjectNode.of(node)
        intensity = o.read("intensity", intensity)
        bias = o.read("bias", bias)
        normalBias = o.read("normalBias", normalBias)
        radius = o.read("radius", radius)
        blurSamples = o.read("blurSamples", blurSamples)
        o.doubles("mapSize")?.let { mapSize.set(it[0], it[1]) }
        o.objects("camera").firstOrNull()?.let { camera.deserialize(it) }
    }
}

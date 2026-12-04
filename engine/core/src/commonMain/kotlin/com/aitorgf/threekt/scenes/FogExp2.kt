package com.aitorgf.threekt.scenes

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** Fog that blends toward its color with exponential squared falloff using [density]. */
@JsExport
class FogExp2(color: Color, var density: Double = 0.00025) : SceneFog(color) {
    override fun clone(): FogExp2 = FogExp2(color, density).also { it.name = name }

    override fun serialize(): ObjectNode = super.serialize().append(ValueNode("density", density))

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        density = o.read("density", density)
    }
}

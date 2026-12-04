package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** Displays received shadows as a color overlay. Lit regions are fully transparent. */
@JsExport
class ShadowMaterial(color: Color = Color(0.0, 0.0, 0.0)) : Material() {
    /** Shadow tint, copied from the constructor argument. */
    val color = Color(color.r, color.g, color.b)

    /** Whether scene fog affects the overlay. */
    var fog = true

    init {
        transparent = true
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("color", doubleArrayOf(color.r, color.g, color.b)),
        ValueNode("fog", fog),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.doubles("color")?.let { color.set(it[0], it[1], it[2]) }
        fog = o.read("fog", fog)
    }
}

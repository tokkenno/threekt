package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** Dashed lines based on the geometry's cumulative line distances. Call Line.computeLineDistances before rendering. */
@JsExport
class LineDashedMaterial(color: Color = Color(1.0, 1.0, 1.0)) : LineBasicMaterial(color) {
    var scale = 1.0
    var dashSize = 3.0
    var gapSize = 1.0

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("scale", scale),
        ValueNode("dashSize", dashSize),
        ValueNode("gapSize", gapSize),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        scale = o.read("scale", scale)
        dashSize = o.read("dashSize", dashSize)
        gapSize = o.read("gapSize", gapSize)
    }
}

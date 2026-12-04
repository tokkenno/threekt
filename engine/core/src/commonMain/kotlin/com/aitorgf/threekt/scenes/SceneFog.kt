package com.aitorgf.threekt.scenes

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.Serializable
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** Common type for the linear and exponential fog accepted by [Scene.fog]. */
@JsExport
sealed class SceneFog(color: Color) : Serializable {
    /** Fog color in the working color space. A copy of the supplied color. */
    val color = Color(color.r, color.g, color.b)

    /** Optional name for debugging. */
    var name = ""

    /** Returns independent fog with the same settings. */
    abstract fun clone(): SceneFog

    override fun serialize(): ObjectNode = ObjectNode(
        this::class.simpleName ?: "SceneFog",
        listOf(ValueNode("name", name), ValueNode("color", doubleArrayOf(color.r, color.g, color.b))),
    )

    override fun deserialize(node: SerializedNode) {
        val o = ObjectNode.of(node)
        name = o.read("name", name)
        o.doubles("color")?.let { color.set(it[0], it[1], it[2]) }
    }
}

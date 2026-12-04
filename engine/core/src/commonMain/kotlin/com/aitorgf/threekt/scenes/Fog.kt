package com.aitorgf.threekt.scenes

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * Linear fog that blends objects toward [color] between the distances [near] and [far] from the camera.
 * It affects the built-in materials whose `fog` property is set; raw shader materials apply it only if
 * their shaders do.
 */
@JsExport
class Fog(color: Color, var near: Double = 1.0, var far: Double = 1000.0) : SceneFog(color) {
    /** Returns a new fog with the same color and distances. */
    override fun clone(): Fog = Fog(color, near, far).also { it.name = name }

    override fun serialize(): ObjectNode = super.serialize().append(ValueNode("near", near), ValueNode("far", far))

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        near = o.read("near", near)
        far = o.read("far", far)
    }
}

package com.aitorgf.threekt.lights

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * Indirect light that blends its [groundColor] and sky [color] according to the surface normal.
 * Its world position defines the sky direction and defaults to +Y. Colors are copied.
 */
@JsExport
class HemisphereLight(
    skyColor: Color = Color(1.0, 1.0, 1.0),
    groundColor: Color = Color(1.0, 1.0, 1.0),
    intensity: Double = 1.0,
) : Light(skyColor, intensity) {
    /** Color on the hemisphere opposite the light's direction. */
    val groundColor = Color(groundColor.r, groundColor.g, groundColor.b)

    init {
        position.copy(DEFAULT_UP)
        updateMatrix()
    }

    /** Copies the light settings and [groundColor] of [source] when it is a hemisphere light. */
    override fun copy(source: Object3D, recursive: Boolean): HemisphereLight {
        super.copy(source, recursive)
        if (source is HemisphereLight) groundColor.copy(source.groundColor)
        return this
    }

    override fun clone(recursive: Boolean): HemisphereLight = HemisphereLight().copy(this, recursive)

    override fun serialize(): ObjectNode =
        super.serialize().append(ValueNode("groundColor", doubleArrayOf(groundColor.r, groundColor.g, groundColor.b)))

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.doubles("groundColor")?.let { groundColor.set(it[0], it[1], it[2]) }
    }
}

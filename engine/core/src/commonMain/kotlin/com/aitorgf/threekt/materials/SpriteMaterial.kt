package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Unlit material for [com.aitorgf.threekt.objects.Sprite]s, as Three.js `SpriteMaterial`. It is
 * transparent by default. Three.js takes a parameters object; Threekt takes the color and map as
 * constructor arguments.
 */
@JsExport
class SpriteMaterial(color: Color = Color(1.0, 1.0, 1.0), var map: Texture? = null) : Material() {
    /** Creates a material from a packed sRGB [hex] color. */
    @JsExport.Ignore
    constructor(hex: Int, map: Texture? = null) : this(Color(hex), map)

    /** Color multiplied with [map], in the working color space. A copy of the color passed in. */
    val color = Color(color.r, color.g, color.b)

    /** Grayscale texture whose green channel multiplies the opacity, with its own UV transform. */
    var alphaMap: Texture? = null

    /** Rotation of the sprite in radians around the view direction. */
    var rotation = 0.0

    /** Whether the sprite shrinks with distance under a perspective camera. */
    var sizeAttenuation = true

    /** Whether the scene's fog affects this material. */
    var fog = true

    init {
        transparent = true
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ObjectNode.property("map", map?.serialize()),
        ValueNode("color", doubleArrayOf(color.r, color.g, color.b)),
        ObjectNode.property("alphaMap", alphaMap?.serialize()),
        ValueNode("rotation", rotation),
        ValueNode("sizeAttenuation", sizeAttenuation),
        ValueNode("fog", fog),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        map = SerializableTypes.restore(o.objects("map").firstOrNull(), map)
        o.doubles("color")?.let { color.set(it[0], it[1], it[2]) }
        alphaMap = SerializableTypes.restore(o.objects("alphaMap").firstOrNull(), alphaMap)
        rotation = o.read("rotation", rotation)
        sizeAttenuation = o.read("sizeAttenuation", sizeAttenuation)
        fog = o.read("fog", fog)
    }
}

package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/** Uses a view-space normal to sample baked material lighting. Threekt takes a base color in the constructor. */
@JsExport
class MeshMatcapMaterial(color: Color = Color(1.0, 1.0, 1.0)) : Material() {
    /**
     * Color in the working color space, multiplied with [matcap] and [map]. A copy of the color passed to the
     * constructor.
     */
    val color = Color(color.r, color.g, color.b)

    /** Material capture texture sampled with the view-space normal. It encodes both color and shading. */
    var matcap: Texture? = null

    /** Whether each face uses its own geometric normal instead of interpolated vertex normals. */
    var flatShading = false

    /** Whether the scene's fog affects this material. */
    var fog = true

    /** Line width of [Material.wireframe] in CSS pixels. Most WebGL and OpenGL ES drivers clamp it to `1`. */
    var wireframeLinewidth = 1.0

    /** Color texture multiplied with [color], sampled with the `uv` attribute. */
    var map: Texture? = null

    /** Texture whose RGB channels encode a normal that perturbs the shading normal. Takes precedence over [bumpMap]. */
    var normalMap: Texture? = null

    /** Whether [normalMap] holds tangent-space or object-space normals. */
    var normalMapType = NormalMapType.TangentSpace

    /** Scales the X and Y components of the tangent-space [normalMap]. Mutate it in place. */
    val normalScale = Vector2(1.0, 1.0)

    /** Grayscale height texture that perturbs the shading normal. Ignored while [normalMap] is set. */
    var bumpMap: Texture? = null

    /** How much [bumpMap] perturbs the normal. */
    var bumpScale = 1.0

    /** Green-channel opacity map. */
    var alphaMap: Texture? = null

    /** Red-channel displacement along the vertex normal. */
    var displacementMap: Texture? = null

    /** Distance that a full-intensity displacement map moves a vertex. */
    var displacementScale = 1.0

    /** Offset added to the displacement of every vertex. */
    var displacementBias = 0.0

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("color", doubleArrayOf(color.r, color.g, color.b)),
        ObjectNode.property("matcap", matcap?.serialize()),
        ValueNode("flatShading", flatShading),
        ValueNode("fog", fog),
        ValueNode("wireframeLinewidth", wireframeLinewidth),
        ObjectNode.property("map", map?.serialize()),
        ObjectNode.property("normalMap", normalMap?.serialize()),
        ValueNode("normalMapType", normalMapType.name),
        ValueNode("normalScale", doubleArrayOf(normalScale.x, normalScale.y)),
        ObjectNode.property("bumpMap", bumpMap?.serialize()),
        ValueNode("bumpScale", bumpScale),
        ObjectNode.property("alphaMap", alphaMap?.serialize()),
        ObjectNode.property("displacementMap", displacementMap?.serialize()),
        ValueNode("displacementScale", displacementScale),
        ValueNode("displacementBias", displacementBias),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.doubles("color")?.let { color.set(it[0], it[1], it[2]) }
        matcap = SerializableTypes.restore(o.objects("matcap").firstOrNull(), matcap)
        flatShading = o.read("flatShading", flatShading)
        fog = o.read("fog", fog)
        wireframeLinewidth = o.read("wireframeLinewidth", wireframeLinewidth)
        map = SerializableTypes.restore(o.objects("map").firstOrNull(), map)
        normalMap = SerializableTypes.restore(o.objects("normalMap").firstOrNull(), normalMap)
        normalMapType = o.enum("normalMapType", normalMapType)
        o.doubles("normalScale")?.let { normalScale.set(it[0], it[1]) }
        bumpMap = SerializableTypes.restore(o.objects("bumpMap").firstOrNull(), bumpMap)
        bumpScale = o.read("bumpScale", bumpScale)
        alphaMap = SerializableTypes.restore(o.objects("alphaMap").firstOrNull(), alphaMap)
        displacementMap = SerializableTypes.restore(o.objects("displacementMap").firstOrNull(), displacementMap)
        displacementScale = o.read("displacementScale", displacementScale)
        displacementBias = o.read("displacementBias", displacementBias)
    }
}

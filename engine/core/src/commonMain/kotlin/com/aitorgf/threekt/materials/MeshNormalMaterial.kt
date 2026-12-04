package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Material that colors each fragment with its view-space normal mapped from `[-1, 1]` to RGB, as
 * Three.js `MeshNormalMaterial`. The output is not color-encoded, so it matches Three.js pixel for
 * pixel. It ignores lights and fog.
 */
@JsExport
class MeshNormalMaterial : Material() {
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

    /** Height texture whose red channel moves vertices along their normals, changing the silhouette. */
    var displacementMap: Texture? = null

    /** Distance that a full-intensity displacement map moves a vertex. */
    var displacementScale = 1.0

    /** Offset added to the displacement of every vertex. */
    var displacementBias = 0.0

    /** Line width of [Material.wireframe] in CSS pixels. Most WebGL and OpenGL ES drivers clamp it to `1`. */
    var wireframeLinewidth = 1.0

    /** Whether each face uses its own geometric normal instead of interpolated vertex normals. */
    var flatShading = false

    override fun serialize(): ObjectNode = super.serialize().append(
        ObjectNode.property("normalMap", normalMap?.serialize()),
        ValueNode("normalMapType", normalMapType.name),
        ValueNode("normalScale", doubleArrayOf(normalScale.x, normalScale.y)),
        ObjectNode.property("bumpMap", bumpMap?.serialize()),
        ValueNode("bumpScale", bumpScale),
        ObjectNode.property("displacementMap", displacementMap?.serialize()),
        ValueNode("displacementScale", displacementScale),
        ValueNode("displacementBias", displacementBias),
        ValueNode("wireframeLinewidth", wireframeLinewidth),
        ValueNode("flatShading", flatShading),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        normalMap = SerializableTypes.restore(o.objects("normalMap").firstOrNull(), normalMap)
        normalMapType = o.enum("normalMapType", normalMapType)
        o.doubles("normalScale")?.let { normalScale.set(it[0], it[1]) }
        bumpMap = SerializableTypes.restore(o.objects("bumpMap").firstOrNull(), bumpMap)
        bumpScale = o.read("bumpScale", bumpScale)
        displacementMap = SerializableTypes.restore(o.objects("displacementMap").firstOrNull(), displacementMap)
        displacementScale = o.read("displacementScale", displacementScale)
        displacementBias = o.read("displacementBias", displacementBias)
        wireframeLinewidth = o.read("wireframeLinewidth", wireframeLinewidth)
        flatShading = o.read("flatShading", flatShading)
    }
}

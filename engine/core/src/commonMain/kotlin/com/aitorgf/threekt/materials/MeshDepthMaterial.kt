package com.aitorgf.threekt.materials

import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/** Writes linear packed window depth. Basic packing displays closer fragments as lighter. */
@JsExport
class MeshDepthMaterial : Material() {
    /** How the normalized depth is written to the color channels. */
    var depthPacking = DepthPacking.Basic

    /** Line width of [Material.wireframe] in CSS pixels. Most WebGL and OpenGL ES drivers clamp it to `1`. */
    var wireframeLinewidth = 1.0

    /** Color map whose alpha contributes to the cutout. */
    var map: Texture? = null

    /** Green-channel opacity map. */
    var alphaMap: Texture? = null

    /** Red-channel displacement along the vertex normal. */
    var displacementMap: Texture? = null

    /** Distance that a full-intensity displacement map moves a vertex. */
    var displacementScale = 1.0

    /** Offset added to the displacement of every vertex. */
    var displacementBias = 0.0

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("depthPacking", depthPacking.name),
        ValueNode("wireframeLinewidth", wireframeLinewidth),
        ObjectNode.property("map", map?.serialize()),
        ObjectNode.property("alphaMap", alphaMap?.serialize()),
        ObjectNode.property("displacementMap", displacementMap?.serialize()),
        ValueNode("displacementScale", displacementScale),
        ValueNode("displacementBias", displacementBias),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        depthPacking = o.enum("depthPacking", depthPacking)
        wireframeLinewidth = o.read("wireframeLinewidth", wireframeLinewidth)
        map = SerializableTypes.restore(o.objects("map").firstOrNull(), map)
        alphaMap = SerializableTypes.restore(o.objects("alphaMap").firstOrNull(), alphaMap)
        displacementMap = SerializableTypes.restore(o.objects("displacementMap").firstOrNull(), displacementMap)
        displacementScale = o.read("displacementScale", displacementScale)
        displacementBias = o.read("displacementBias", displacementBias)
    }
}

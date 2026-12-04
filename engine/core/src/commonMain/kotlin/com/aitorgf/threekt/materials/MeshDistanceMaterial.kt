package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/** Writes normalized world distance in red. Threekt exposes the reference and distance range for direct rendering. */
@JsExport
class MeshDistanceMaterial : Material() {
    /** World-space point from which distances are measured, usually a point light position. Mutate it in place. */
    val referencePosition = Vector3()

    /** Distance from [referencePosition] that maps to `0`. */
    var nearDistance = 1.0

    /** Distance from [referencePosition] that maps to `1`. */
    var farDistance = 1000.0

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
        ValueNode("referencePosition", doubleArrayOf(referencePosition.x, referencePosition.y, referencePosition.z)),
        ValueNode("nearDistance", nearDistance),
        ValueNode("farDistance", farDistance),
        ObjectNode.property("map", map?.serialize()),
        ObjectNode.property("alphaMap", alphaMap?.serialize()),
        ObjectNode.property("displacementMap", displacementMap?.serialize()),
        ValueNode("displacementScale", displacementScale),
        ValueNode("displacementBias", displacementBias),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.doubles("referencePosition")?.let { referencePosition.set(it[0], it[1], it[2]) }
        nearDistance = o.read("nearDistance", nearDistance)
        farDistance = o.read("farDistance", farDistance)
        map = SerializableTypes.restore(o.objects("map").firstOrNull(), map)
        alphaMap = SerializableTypes.restore(o.objects("alphaMap").firstOrNull(), alphaMap)
        displacementMap = SerializableTypes.restore(o.objects("displacementMap").firstOrNull(), displacementMap)
        displacementScale = o.read("displacementScale", displacementScale)
        displacementBias = o.read("displacementBias", displacementBias)
    }
}

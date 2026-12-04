package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Euler
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Metallic-roughness material with GGX specular reflections. Threekt takes a base [Color] in place
 * of Three.js's parameters object. The renderer currently supports punctual, rectangular and diffuse ambient lighting.
 */
@JsExport
open class MeshStandardMaterial(color: Color = Color(1.0, 1.0, 1.0)) : Material() {
    /** Base color in the working color space, copied from the constructor argument. */
    val color = Color(color.r, color.g, color.b)

    /** Surface roughness. Zero is smooth and one is fully rough. */
    var roughness = 1.0

    /** Fraction of metallic response, from zero for a dielectric to one for a metal. */
    var metalness = 0.0

    /** Non-color texture whose green channel multiplies [roughness]. */
    var roughnessMap: Texture? = null

    /** Non-color texture whose blue channel multiplies [metalness]. */
    var metalnessMap: Texture? = null

    /** Base-color texture multiplied by [color]. */
    var map: Texture? = null

    /**
     * Environment texture, overriding the scene environment when present. The GL renderer accepts
     * an equirectangular panorama, a cube texture, or an already prefiltered environment.
     */
    var envMap: Texture? = null

    /** Multiplier for [envMap]. The scene's intensity applies when the material has no map. */
    var envMapIntensity = 1.0

    /** Rotation in radians of [envMap]. */
    val envMapRotation = Euler()

    /** Color emitted independently of lighting. */
    val emissive = Color(0.0, 0.0, 0.0)

    /** Multiplier for [emissive]. */
    var emissiveIntensity = 1.0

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

    /** Color texture that multiplies the emissive color. */
    var emissiveMap: Texture? = null

    /**
     * Grayscale texture whose green channel multiplies the opacity. Set [Material.transparent] or [Material.alphaTest]
     * for it to have a visible effect.
     */
    var alphaMap: Texture? = null

    /**
     * Baked light texture that adds indirect diffuse light. Like every map other than [map], it is sampled with the
     * `uv` attribute and its own transform.
     */
    var lightMap: Texture? = null

    /** Multiplier for the light baked in [lightMap]. */
    var lightMapIntensity = 1.0

    /** Ambient-occlusion texture whose red channel darkens indirect light. */
    var aoMap: Texture? = null

    /** Strength of [aoMap]: `0` disables it and `1` applies it fully. */
    var aoMapIntensity = 1.0

    /** Whether to use the geometric face normal for lighting. */
    var flatShading = false

    /** Whether scene fog affects the material. */
    var fog = true

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("color", doubleArrayOf(color.r, color.g, color.b)),
        ValueNode("roughness", roughness),
        ValueNode("metalness", metalness),
        ObjectNode.property("roughnessMap", roughnessMap?.serialize()),
        ObjectNode.property("metalnessMap", metalnessMap?.serialize()),
        ObjectNode.property("map", map?.serialize()),
        ObjectNode.property("envMap", envMap?.serialize()),
        ValueNode("envMapIntensity", envMapIntensity),
        ValueNode("envMapRotation", doubleArrayOf(envMapRotation.x, envMapRotation.y, envMapRotation.z)),
        ValueNode("envMapRotationOrder", envMapRotation.order.name),
        ValueNode("emissive", doubleArrayOf(emissive.r, emissive.g, emissive.b)),
        ValueNode("emissiveIntensity", emissiveIntensity),
        ObjectNode.property("normalMap", normalMap?.serialize()),
        ValueNode("normalMapType", normalMapType.name),
        ValueNode("normalScale", doubleArrayOf(normalScale.x, normalScale.y)),
        ObjectNode.property("bumpMap", bumpMap?.serialize()),
        ValueNode("bumpScale", bumpScale),
        ObjectNode.property("displacementMap", displacementMap?.serialize()),
        ValueNode("displacementScale", displacementScale),
        ValueNode("displacementBias", displacementBias),
        ValueNode("wireframeLinewidth", wireframeLinewidth),
        ObjectNode.property("emissiveMap", emissiveMap?.serialize()),
        ObjectNode.property("alphaMap", alphaMap?.serialize()),
        ObjectNode.property("lightMap", lightMap?.serialize()),
        ValueNode("lightMapIntensity", lightMapIntensity),
        ObjectNode.property("aoMap", aoMap?.serialize()),
        ValueNode("aoMapIntensity", aoMapIntensity),
        ValueNode("flatShading", flatShading),
        ValueNode("fog", fog),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.doubles("color")?.let { color.set(it[0], it[1], it[2]) }
        roughness = o.read("roughness", roughness)
        metalness = o.read("metalness", metalness)
        roughnessMap = SerializableTypes.restore(o.objects("roughnessMap").firstOrNull(), roughnessMap)
        metalnessMap = SerializableTypes.restore(o.objects("metalnessMap").firstOrNull(), metalnessMap)
        map = SerializableTypes.restore(o.objects("map").firstOrNull(), map)
        envMap = SerializableTypes.restore(o.objects("envMap").firstOrNull(), envMap)
        envMapIntensity = o.read("envMapIntensity", envMapIntensity)
        o.doubles("envMapRotation")?.let { envMapRotation.set(it[0], it[1], it[2], o.enum("envMapRotationOrder", envMapRotation.order)) }
        o.doubles("emissive")?.let { emissive.set(it[0], it[1], it[2]) }
        emissiveIntensity = o.read("emissiveIntensity", emissiveIntensity)
        normalMap = SerializableTypes.restore(o.objects("normalMap").firstOrNull(), normalMap)
        normalMapType = o.enum("normalMapType", normalMapType)
        o.doubles("normalScale")?.let { normalScale.set(it[0], it[1]) }
        bumpMap = SerializableTypes.restore(o.objects("bumpMap").firstOrNull(), bumpMap)
        bumpScale = o.read("bumpScale", bumpScale)
        displacementMap = SerializableTypes.restore(o.objects("displacementMap").firstOrNull(), displacementMap)
        displacementScale = o.read("displacementScale", displacementScale)
        displacementBias = o.read("displacementBias", displacementBias)
        wireframeLinewidth = o.read("wireframeLinewidth", wireframeLinewidth)
        emissiveMap = SerializableTypes.restore(o.objects("emissiveMap").firstOrNull(), emissiveMap)
        alphaMap = SerializableTypes.restore(o.objects("alphaMap").firstOrNull(), alphaMap)
        lightMap = SerializableTypes.restore(o.objects("lightMap").firstOrNull(), lightMap)
        lightMapIntensity = o.read("lightMapIntensity", lightMapIntensity)
        aoMap = SerializableTypes.restore(o.objects("aoMap").firstOrNull(), aoMap)
        aoMapIntensity = o.read("aoMapIntensity", aoMapIntensity)
        flatShading = o.read("flatShading", flatShading)
        fog = o.read("fog", fog)
    }
}

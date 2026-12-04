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
 * Material lit with the Blinn-Phong reflectance model, with a diffuse [color] and shiny [specular]
 * highlights. It responds to ambient, hemisphere, directional, point and spot lights. Three.js takes
 * a parameters object; Threekt takes the color as a constructor argument.
 */
@JsExport
class MeshPhongMaterial(color: Color = Color(1.0, 1.0, 1.0)) : Material() {
    /** Creates a material from a packed sRGB [hex] color, as `0xd5d5d5`. */
    @JsExport.Ignore
    constructor(hex: Int) : this(Color(hex))

    /** Diffuse color in the working color space. A copy of the color passed to the constructor. */
    val color = Color(color.r, color.g, color.b)

    /** Color of the specular highlights. */
    val specular = Color(0x111111)

    /** How sharp the specular highlights are. Higher values give smaller, brighter highlights. */
    var shininess = 30.0

    /** Color that the material emits regardless of lighting. */
    val emissive = Color(0.0, 0.0, 0.0)

    /** Multiplier for [emissive]. */
    var emissiveIntensity = 1.0

    /** Color texture multiplied with [color], sampled with the geometry's `uv` attribute. */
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

    /** Texture whose red channel scales the specular highlight and the contribution of [envMap]. */
    var specularMap: Texture? = null

    /** Environment sampled with the reflection or refraction direction. */
    var envMap: Texture? = null

    /** Rotation of [envMap] in radians. Mutate it in place; the renderer reads it on each draw. */
    val envMapRotation = Euler()

    /** Multiplier for the color sampled from [envMap]. */
    var envMapIntensity = 1.0

    /** How the color sampled from [envMap] is combined with the surface color. */
    var combine = CombineOperation.Multiply

    /** How much [envMap] affects the surface, from `0` to `1`. Mixed in according to [combine]. */
    var reflectivity = 1.0

    /**
     * Index of refraction of air divided by that of the material, used when [envMap] uses a refraction mapping. Keep it
     * at or below `1`.
     */
    var refractionRatio = 0.98

    /** Whether each face is lit with its own geometric normal instead of interpolated vertex normals. */
    var flatShading = false

    /** Whether the scene's fog affects this material. */
    var fog = true

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("color", doubleArrayOf(color.r, color.g, color.b)),
        ValueNode("specular", doubleArrayOf(specular.r, specular.g, specular.b)),
        ValueNode("shininess", shininess),
        ValueNode("emissive", doubleArrayOf(emissive.r, emissive.g, emissive.b)),
        ValueNode("emissiveIntensity", emissiveIntensity),
        ObjectNode.property("map", map?.serialize()),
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
        ObjectNode.property("specularMap", specularMap?.serialize()),
        ObjectNode.property("envMap", envMap?.serialize()),
        ValueNode("envMapRotation", doubleArrayOf(envMapRotation.x, envMapRotation.y, envMapRotation.z)),
        ValueNode("envMapRotationOrder", envMapRotation.order.name),
        ValueNode("envMapIntensity", envMapIntensity),
        ValueNode("combine", combine.name),
        ValueNode("reflectivity", reflectivity),
        ValueNode("refractionRatio", refractionRatio),
        ValueNode("flatShading", flatShading),
        ValueNode("fog", fog),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        o.doubles("color")?.let { color.set(it[0], it[1], it[2]) }
        o.doubles("specular")?.let { specular.set(it[0], it[1], it[2]) }
        shininess = o.read("shininess", shininess)
        o.doubles("emissive")?.let { emissive.set(it[0], it[1], it[2]) }
        emissiveIntensity = o.read("emissiveIntensity", emissiveIntensity)
        map = SerializableTypes.restore(o.objects("map").firstOrNull(), map)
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
        specularMap = SerializableTypes.restore(o.objects("specularMap").firstOrNull(), specularMap)
        envMap = SerializableTypes.restore(o.objects("envMap").firstOrNull(), envMap)
        o.doubles("envMapRotation")?.let { envMapRotation.set(it[0], it[1], it[2], o.enum("envMapRotationOrder", envMapRotation.order)) }
        envMapIntensity = o.read("envMapIntensity", envMapIntensity)
        combine = o.enum("combine", combine)
        reflectivity = o.read("reflectivity", reflectivity)
        refractionRatio = o.read("refractionRatio", refractionRatio)
        flatShading = o.read("flatShading", flatShading)
        fog = o.read("fog", fog)
    }
}

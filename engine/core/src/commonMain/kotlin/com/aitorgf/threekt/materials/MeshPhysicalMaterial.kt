package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Metallic-roughness material with configurable dielectric Fresnel reflectance. Threekt takes
 * a base [Color] as a constructor argument. Transmission samples the GL renderer’s opaque pass.
 */
@JsExport
class MeshPhysicalMaterial(color: Color = Color(1.0, 1.0, 1.0)) : MeshStandardMaterial(color) {
    /** Index of refraction of the dielectric layer. */
    var ior = 1.5

    /** Strength of the dielectric specular reflection. */
    var specularIntensity = 1.0

    /** Color tint of the dielectric specular reflection. */
    val specularColor = Color(1.0, 1.0, 1.0)

    /** Strength of the dielectric clearcoat layer, from zero to one. */
    var clearcoat = 0.0

    /** Surface roughness of the clearcoat layer, from zero to one. */
    var clearcoatRoughness = 0.0

    /** Fraction of light transmitted through the material. */
    var transmission = 0.0

    /** Red channel multiplies [transmission]. */
    var transmissionMap: Texture? = null

    /** Volume thickness in local units. Zero models a thin surface. */
    var thickness = 0.0

    /** Green channel multiplies [thickness]. */
    var thicknessMap: Texture? = null

    /** Distance at which transmitted white light reaches [attenuationColor]. */
    var attenuationDistance = Double.POSITIVE_INFINITY

    /** Transmitted color after traveling [attenuationDistance]. */
    val attenuationColor = Color(1.0, 1.0, 1.0)

    /** Strength of the thin-film interference effect. */
    var iridescence = 0.0

    /** Red channel multiplies [iridescence]. */
    var iridescenceMap: Texture? = null

    /** Index of refraction of the thin film. */
    var iridescenceIOR = 1.3

    /** Thin-film thickness in nanometers where the thickness map is green zero. */
    var iridescenceThicknessMinimum = 100.0

    /** Maximum thickness in nanometers, also used without a thickness map. */
    var iridescenceThicknessMaximum = 400.0

    /** Green channel interpolates the minimum and maximum film thickness. */
    var iridescenceThicknessMap: Texture? = null

    /** Strength of the directional roughness, from zero to one. */
    var anisotropy = 0.0

    /** Rotation of the anisotropy direction in the tangent plane, in radians. */
    var anisotropyRotation = 0.0

    /** Red and green encode the tangent direction, and blue multiplies its strength. */
    var anisotropyMap: Texture? = null

    /** Strength of the wavelength-dependent splitting of transmitted light. */
    var dispersion = 0.0

    /** Strength of the cloth-like grazing-angle reflection. */
    var sheen = 0.0

    /** Tint of the sheen layer, scaled by [sheen]. Mutate it in place. */
    val sheenColor = Color(0.0, 0.0, 0.0)

    /** Texture whose RGB channels multiply [sheenColor]. */
    var sheenColorMap: Texture? = null

    /** Roughness of the sheen layer, from `0` to `1`. */
    var sheenRoughness = 1.0

    /** Texture whose alpha channel multiplies [sheenRoughness]. */
    var sheenRoughnessMap: Texture? = null

    /** Roughness of the diffuse scattering lobe. */
    var diffuseRoughness = 0.0

    /** Texture whose green channel multiplies [diffuseRoughness]. */
    var diffuseRoughnessMap: Texture? = null

    /** Weight of reflection toward the source. */
    var retroreflectivity = 0.0

    /** Texture whose red channel multiplies [clearcoat]. */
    var clearcoatMap: Texture? = null

    /** Texture whose green channel multiplies [clearcoatRoughness]. */
    var clearcoatRoughnessMap: Texture? = null

    /** Tangent-space normal map for the clear coat layer, independent of [normalMap]. */
    var clearcoatNormalMap: Texture? = null

    /** Scales the X and Y components of [clearcoatNormalMap]. Mutate it in place. */
    val clearcoatNormalScale = Vector2(1.0, 1.0)

    /** Texture whose alpha channel multiplies [specularIntensity]. */
    var specularIntensityMap: Texture? = null

    /** Texture whose RGB channels multiply [specularColor]. */
    var specularColorMap: Texture? = null

    /** Reflectivity of the dielectric, expressed on Three.js's zero-to-one scale. */
    var reflectivity: Double
        get() = (2.5 * (ior - 1) / (ior + 1)).coerceIn(0.0, 1.0)
        set(value) {
            ior = (1 + 0.4 * value) / (1 - 0.4 * value)
        }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("ior", ior),
        ValueNode("specularIntensity", specularIntensity),
        ValueNode("specularColor", doubleArrayOf(specularColor.r, specularColor.g, specularColor.b)),
        ValueNode("clearcoat", clearcoat),
        ValueNode("clearcoatRoughness", clearcoatRoughness),
        ValueNode("transmission", transmission),
        ObjectNode.property("transmissionMap", transmissionMap?.serialize()),
        ValueNode("thickness", thickness),
        ObjectNode.property("thicknessMap", thicknessMap?.serialize()),
        ValueNode("attenuationDistance", attenuationDistance),
        ValueNode("attenuationColor", doubleArrayOf(attenuationColor.r, attenuationColor.g, attenuationColor.b)),
        ValueNode("iridescence", iridescence),
        ObjectNode.property("iridescenceMap", iridescenceMap?.serialize()),
        ValueNode("iridescenceIOR", iridescenceIOR),
        ValueNode("iridescenceThicknessMinimum", iridescenceThicknessMinimum),
        ValueNode("iridescenceThicknessMaximum", iridescenceThicknessMaximum),
        ObjectNode.property("iridescenceThicknessMap", iridescenceThicknessMap?.serialize()),
        ValueNode("anisotropy", anisotropy),
        ValueNode("anisotropyRotation", anisotropyRotation),
        ObjectNode.property("anisotropyMap", anisotropyMap?.serialize()),
        ValueNode("dispersion", dispersion),
        ValueNode("sheen", sheen),
        ValueNode("sheenColor", doubleArrayOf(sheenColor.r, sheenColor.g, sheenColor.b)),
        ObjectNode.property("sheenColorMap", sheenColorMap?.serialize()),
        ValueNode("sheenRoughness", sheenRoughness),
        ObjectNode.property("sheenRoughnessMap", sheenRoughnessMap?.serialize()),
        ValueNode("diffuseRoughness", diffuseRoughness),
        ObjectNode.property("diffuseRoughnessMap", diffuseRoughnessMap?.serialize()),
        ValueNode("retroreflectivity", retroreflectivity),
        ObjectNode.property("clearcoatMap", clearcoatMap?.serialize()),
        ObjectNode.property("clearcoatRoughnessMap", clearcoatRoughnessMap?.serialize()),
        ObjectNode.property("clearcoatNormalMap", clearcoatNormalMap?.serialize()),
        ValueNode("clearcoatNormalScale", doubleArrayOf(clearcoatNormalScale.x, clearcoatNormalScale.y)),
        ObjectNode.property("specularIntensityMap", specularIntensityMap?.serialize()),
        ObjectNode.property("specularColorMap", specularColorMap?.serialize()),
        ValueNode("reflectivity", reflectivity),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        ior = o.read("ior", ior)
        specularIntensity = o.read("specularIntensity", specularIntensity)
        o.doubles("specularColor")?.let { specularColor.set(it[0], it[1], it[2]) }
        clearcoat = o.read("clearcoat", clearcoat)
        clearcoatRoughness = o.read("clearcoatRoughness", clearcoatRoughness)
        transmission = o.read("transmission", transmission)
        transmissionMap = SerializableTypes.restore(o.objects("transmissionMap").firstOrNull(), transmissionMap)
        thickness = o.read("thickness", thickness)
        thicknessMap = SerializableTypes.restore(o.objects("thicknessMap").firstOrNull(), thicknessMap)
        attenuationDistance = o.read("attenuationDistance", attenuationDistance)
        o.doubles("attenuationColor")?.let { attenuationColor.set(it[0], it[1], it[2]) }
        iridescence = o.read("iridescence", iridescence)
        iridescenceMap = SerializableTypes.restore(o.objects("iridescenceMap").firstOrNull(), iridescenceMap)
        iridescenceIOR = o.read("iridescenceIOR", iridescenceIOR)
        iridescenceThicknessMinimum = o.read("iridescenceThicknessMinimum", iridescenceThicknessMinimum)
        iridescenceThicknessMaximum = o.read("iridescenceThicknessMaximum", iridescenceThicknessMaximum)
        iridescenceThicknessMap = SerializableTypes.restore(o.objects("iridescenceThicknessMap").firstOrNull(), iridescenceThicknessMap)
        anisotropy = o.read("anisotropy", anisotropy)
        anisotropyRotation = o.read("anisotropyRotation", anisotropyRotation)
        anisotropyMap = SerializableTypes.restore(o.objects("anisotropyMap").firstOrNull(), anisotropyMap)
        dispersion = o.read("dispersion", dispersion)
        sheen = o.read("sheen", sheen)
        o.doubles("sheenColor")?.let { sheenColor.set(it[0], it[1], it[2]) }
        sheenColorMap = SerializableTypes.restore(o.objects("sheenColorMap").firstOrNull(), sheenColorMap)
        sheenRoughness = o.read("sheenRoughness", sheenRoughness)
        sheenRoughnessMap = SerializableTypes.restore(o.objects("sheenRoughnessMap").firstOrNull(), sheenRoughnessMap)
        diffuseRoughness = o.read("diffuseRoughness", diffuseRoughness)
        diffuseRoughnessMap = SerializableTypes.restore(o.objects("diffuseRoughnessMap").firstOrNull(), diffuseRoughnessMap)
        retroreflectivity = o.read("retroreflectivity", retroreflectivity)
        clearcoatMap = SerializableTypes.restore(o.objects("clearcoatMap").firstOrNull(), clearcoatMap)
        clearcoatRoughnessMap = SerializableTypes.restore(o.objects("clearcoatRoughnessMap").firstOrNull(), clearcoatRoughnessMap)
        clearcoatNormalMap = SerializableTypes.restore(o.objects("clearcoatNormalMap").firstOrNull(), clearcoatNormalMap)
        o.doubles("clearcoatNormalScale")?.let { clearcoatNormalScale.set(it[0], it[1]) }
        specularIntensityMap = SerializableTypes.restore(o.objects("specularIntensityMap").firstOrNull(), specularIntensityMap)
        specularColorMap = SerializableTypes.restore(o.objects("specularColorMap").firstOrNull(), specularColorMap)
    }
}

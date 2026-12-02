package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import kotlin.js.JsExport

/**
 * Metallic-roughness material with configurable dielectric Fresnel reflectance. Threekt takes
 * a base [Color] and currently exposes the index of refraction and dielectric specular and clearcoat controls.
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

    /** Reflectivity of the dielectric, expressed on Three.js's zero-to-one scale. */
    var reflectivity: Double
        get() = (2.5 * (ior - 1) / (ior + 1)).coerceIn(0.0, 1.0)
        set(value) {
            ior = (1 + 0.4 * value) / (1 - 0.4 * value)
        }
}

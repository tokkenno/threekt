package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Euler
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

    /** Whether to use the geometric face normal for lighting. */
    var flatShading = false

    /** Whether scene fog affects the material. */
    var fog = true
}

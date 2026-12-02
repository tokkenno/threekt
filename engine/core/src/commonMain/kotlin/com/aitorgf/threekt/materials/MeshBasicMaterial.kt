package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Euler
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Unlit material that draws meshes in a solid [color], optionally multiplied by a color texture [map]
 * and by vertex colors. Three.js takes a parameters object; Threekt takes the color and map as
 * constructor arguments.
 */
@JsExport
class MeshBasicMaterial(color: Color = Color(1.0, 1.0, 1.0), var map: Texture? = null) : Material() {
    /** Creates a material from a packed sRGB [hex] color, as `0xff0000` for red. */
    @JsExport.Ignore
    constructor(hex: Int, map: Texture? = null) : this(Color(hex), map)

    /** Base color in the working color space. A copy of the color passed to the constructor. */
    val color = Color(color.r, color.g, color.b)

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

    /** Texture whose red channel scales the contribution of [envMap]. */
    var specularMap: Texture? = null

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

    /** Line width of [Material.wireframe] in CSS pixels. Most WebGL and OpenGL ES drivers clamp it to `1`. */
    var wireframeLinewidth = 1.0

    /** Whether the scene's fog affects this material. */
    var fog = true
}

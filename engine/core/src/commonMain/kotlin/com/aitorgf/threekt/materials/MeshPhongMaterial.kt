package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Euler
import com.aitorgf.threekt.math.Vector2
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
}

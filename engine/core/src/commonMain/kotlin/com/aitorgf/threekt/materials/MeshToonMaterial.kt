package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Vector2
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Material with cel-shaded lighting, as Three.js `MeshToonMaterial`. The diffuse light is quantized through
 * [gradientMap], or split into two tones without one. Three.js takes a parameters object; Threekt takes the
 * color as a constructor argument.
 */
@JsExport
class MeshToonMaterial(color: Color = Color(1.0, 1.0, 1.0)) : Material() {
    /** Creates a material from a packed sRGB [hex] color. */
    @JsExport.Ignore
    constructor(hex: Int) : this(Color(hex))

    /** Diffuse color in the working color space. A copy of the color passed to the constructor. */
    val color = Color(color.r, color.g, color.b)

    /** Color texture multiplied with [color], sampled with the geometry's `uv` attribute. */
    var map: Texture? = null

    /**
     * Lookup texture for the toon ramp. Its red channel is sampled with the light's cosine remapped to
     * `[0, 1]`; use nearest filtering to keep hard steps.
     */
    var gradientMap: Texture? = null

    /** Baked light texture that adds indirect diffuse light. */
    var lightMap: Texture? = null

    /** Multiplier for the light baked in [lightMap]. */
    var lightMapIntensity = 1.0

    /** Ambient-occlusion texture whose red channel darkens indirect light. */
    var aoMap: Texture? = null

    /** Strength of [aoMap]: `0` disables it and `1` applies it fully. */
    var aoMapIntensity = 1.0

    /** Light emitted by the surface regardless of lighting, in the working color space. Mutate it in place. */
    val emissive = Color(0.0, 0.0, 0.0)

    /** Multiplier for [emissive]. */
    var emissiveIntensity = 1.0

    /** Color texture that multiplies the emissive color. */
    var emissiveMap: Texture? = null

    /** Grayscale height texture that perturbs the shading normal. Ignored while [normalMap] is set. */
    var bumpMap: Texture? = null

    /** How much [bumpMap] perturbs the normal. */
    var bumpScale = 1.0

    /** Texture whose RGB channels encode a normal that perturbs the shading normal. Takes precedence over [bumpMap]. */
    var normalMap: Texture? = null

    /** Whether [normalMap] holds tangent-space or object-space normals. */
    var normalMapType = NormalMapType.TangentSpace

    /** Scales the X and Y components of the tangent-space [normalMap]. Mutate it in place. */
    val normalScale = Vector2(1.0, 1.0)

    /** Height texture whose red channel moves vertices along their normals, changing the silhouette. */
    var displacementMap: Texture? = null

    /** Distance that a full-intensity displacement map moves a vertex. */
    var displacementScale = 1.0

    /** Offset added to the displacement of every vertex. */
    var displacementBias = 0.0

    /**
     * Grayscale texture whose green channel multiplies the opacity. Set [Material.transparent] or
     * [Material.alphaTest] for it to have a visible effect.
     */
    var alphaMap: Texture? = null

    /** Line width of [Material.wireframe] in CSS pixels. Most WebGL and OpenGL ES drivers clamp it to `1`. */
    var wireframeLinewidth = 1.0

    /** Whether the scene's fog affects this material. */
    var fog = true
}

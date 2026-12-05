package com.aitorgf.threekt.textures

import kotlin.js.JsExport

/**
 * The channels of the texels of a [DataTexture], replacing the format constants of Three.js such as
 * `RGBAFormat` or `RedIntegerFormat`. Integer formats are read as integers by shaders, through integer
 * samplers, and must be sampled with [TextureFilter.Nearest].
 *
 * Threekt deviation: the depth and compressed formats are not ported yet.
 */
@JsExport
enum class TextureFormat(
    /** Number of components of each texel. */
    val components: Int,
) {
    /** Only the alpha component. */
    Alpha(1),

    /** Red, green and blue components. */
    RGB(3),

    /** Red, green, blue and alpha components. The default. */
    RGBA(4),

    /** Only the red component. */
    Red(1),

    /** Only the red component, read as an integer. */
    RedInteger(1),

    /** Red and green components. */
    RG(2),

    /** Red and green components, read as integers. */
    RGInteger(2),

    /** Red, green and blue components, read as integers. */
    RGBInteger(3),

    /** Red, green, blue and alpha components, read as integers. */
    RGBAInteger(4),
}

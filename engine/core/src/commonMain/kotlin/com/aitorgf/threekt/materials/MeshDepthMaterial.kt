package com.aitorgf.threekt.materials

import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/** Writes linear packed window depth. Basic packing displays closer fragments as lighter. */
@JsExport
class MeshDepthMaterial : Material() {
    /** How the normalized depth is written to the color channels. */
    var depthPacking = DepthPacking.Basic

    /** Line width of [Material.wireframe] in CSS pixels. Most WebGL and OpenGL ES drivers clamp it to `1`. */
    var wireframeLinewidth = 1.0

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
}

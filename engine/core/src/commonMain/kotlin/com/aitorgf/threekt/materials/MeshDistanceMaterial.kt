package com.aitorgf.threekt.materials

import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/** Writes normalized world distance in red. Threekt exposes the reference and distance range for direct rendering. */
@JsExport
class MeshDistanceMaterial : Material() {
    /** World-space point from which distances are measured, usually a point light position. Mutate it in place. */
    val referencePosition = Vector3()

    /** Distance from [referencePosition] that maps to `0`. */
    var nearDistance = 1.0

    /** Distance from [referencePosition] that maps to `1`. */
    var farDistance = 1000.0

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

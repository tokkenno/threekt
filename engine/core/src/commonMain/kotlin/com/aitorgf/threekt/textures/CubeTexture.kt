package com.aitorgf.threekt.textures

import kotlin.js.JsExport

/**
 * Six square cube-map faces in +X, −X, +Y, −Y, +Z, −Z order. Threekt takes individual textures
 * so each face has a platform source and color space. Call [markUpdated] after changing a face
 * so cached environment maps are regenerated.
 */
@JsExport
class CubeTexture(images: Array<Texture>) : Texture() {
    private val faces = images.copyOf()

    /** Returns the six face textures in cube-map order. */
    val images: Array<Texture> get() = faces.copyOf()

    init {
        require(faces.size == 6) { "A cube texture requires six faces." }
        mapping = TextureMapping.CubeReflection
        flipY = false
    }
}

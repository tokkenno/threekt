package com.aitorgf.threekt.render.gl.textures

import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureFilter

/** A 64 × 64 RGBA16F lookup texture for the rectangular light BRDF. */
internal class RectAreaLightTexture(val data: ShortArray) : Texture() {
    init {
        minFilter = TextureFilter.Linear
        magFilter = TextureFilter.Linear
        generateMipmaps = false
        flipY = false
    }
}

package com.aitorgf.threekt.render.gl.textures

import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureFilter

/** Linear, filterable RGBA16F data used by renderer lookup tables. */
internal class HalfFloatDataTexture(val width: Int, val height: Int, val data: ShortArray) : Texture() {
    init {
        minFilter = TextureFilter.Linear
        magFilter = TextureFilter.Linear
        generateMipmaps = false
        flipY = false
    }
}

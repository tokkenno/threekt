package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureFilter

internal class RenderTargetTexture(val target: WebGLRenderTarget, val depth: Boolean, val colorIndex: Int = 0) : Texture() {
    init {
        colorSpace = ColorSpace.None
        flipY = false
        generateMipmaps = false
        minFilter = if (depth || target.type == RenderTargetType.Float) TextureFilter.Nearest else TextureFilter.Linear
        magFilter = minFilter
    }
}

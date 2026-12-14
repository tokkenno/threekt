package com.aitorgf.threekt.render.gl.textures

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.render.gl.WebGLCubeRenderTarget
import com.aitorgf.threekt.textures.Texture

/** Linear cube-map texture backed by a GL render target. */
internal class CubeRenderTargetTexture(val target: WebGLCubeRenderTarget) : Texture() {
    val maxLod get() = target.levels - 1

    init {
        colorSpace = ColorSpace.None
        generateMipmaps = false
        flipY = false
        addEventListener("dispose") { target.dispose() }
    }
}

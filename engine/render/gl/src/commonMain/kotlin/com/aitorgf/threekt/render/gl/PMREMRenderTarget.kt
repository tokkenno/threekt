package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.render.gl.textures.PMREMTexture
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/** A prefiltered cube map that can be assigned to a scene environment or a PBR material. */
@JsExport
class PMREMRenderTarget internal constructor(target: WebGLCubeRenderTarget) {
    val size = target.size
    val texture: Texture = PMREMTexture(target)

    /** Releases the cube map and its framebuffer. */
    fun dispose() = texture.dispose()
}

package com.aitorgf.threekt.render.gl.misc

import com.aitorgf.threekt.render.gl.WebGLRenderTarget
import com.aitorgf.threekt.render.gl.materials.ShaderMaterial
import com.aitorgf.threekt.textures.Float32DataTexture
import kotlin.js.JsExport

/** Named RGBA simulation state and the fragment shader that computes its next value. */
@JsExport
class GPUComputationVariable internal constructor(
    val name: String,
    val material: ShaderMaterial,
    internal val initialValueTexture: Float32DataTexture,
) {
    internal var dependencies = emptyArray<GPUComputationVariable>()
    internal var renderTargets = emptyArray<WebGLRenderTarget>()
}

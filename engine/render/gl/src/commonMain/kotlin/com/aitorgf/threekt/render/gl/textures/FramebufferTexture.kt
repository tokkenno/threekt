package com.aitorgf.threekt.render.gl.textures

import com.aitorgf.threekt.textures.Uint8DataTexture
import kotlin.js.JsExport

/** RGBA8 destination for a rectangular framebuffer copy. Threekt uses zeroed data for its initial allocation. */
@JsExport
class FramebufferTexture(width: Int, height: Int) : Uint8DataTexture(ByteArray(width * height * 4), width, height)

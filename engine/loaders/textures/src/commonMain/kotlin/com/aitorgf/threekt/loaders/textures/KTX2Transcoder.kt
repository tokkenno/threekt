package com.aitorgf.threekt.loaders.textures

import com.aitorgf.threekt.textures.CompressedMipmap
import kotlin.js.JsExport

/** Basis Universal transcoder for two-dimensional KTX2 images, returning RGBA8 mip levels. */
@JsExport
fun interface KTX2Transcoder {
    fun transcode(data: ByteArray): Array<CompressedMipmap>
}

internal expect fun defaultKTX2Transcoder(): KTX2Transcoder?

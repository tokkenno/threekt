package com.aitorgf.threekt.textures

import kotlin.js.JsExport

/** Retains the bytes and dimensions of one mip level. */
@JsExport
class CompressedMipmap(val data: ByteArray, val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0)
    }
}

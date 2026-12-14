package com.aitorgf.threekt.loaders.gltf

import kotlin.js.JsExport

/** Decoder for an EXT_meshopt_compression buffer view. */
@JsExport
fun interface MeshoptDecoder {
    fun decode(encoded: ByteArray, count: Int, stride: Int, mode: String, filter: String): ByteArray
}

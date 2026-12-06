package com.aitorgf.threekt.loaders.gltf

import com.aitorgf.threekt.core.BufferGeometry
import kotlin.js.JsExport

/** Decodes Draco data with the requested attribute IDs and engine attribute names. */
@JsExport
fun interface DracoDecoder {
    fun decode(data: ByteArray, attributeIds: IntArray, attributeNames: Array<String>): BufferGeometry
}

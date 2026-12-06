package com.aitorgf.threekt.loaders.gltf

import kotlin.js.JsExport

/** Bytes for a glTF resource URI, supplied by the application's file or network loader. */
@JsExport
class GLTFResource(val uri: String, val data: ByteArray)

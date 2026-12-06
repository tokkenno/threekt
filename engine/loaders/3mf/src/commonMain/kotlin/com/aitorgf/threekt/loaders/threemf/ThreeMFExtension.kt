package com.aitorgf.threekt.loaders.threemf

import kotlin.js.JsExport

/**
 * A handler for an XML namespace declared by a model part. [apply] receives that part's XML,
 * the declared namespace prefix, and the typed mesh data before the geometry is built.
 */
@JsExport
class ThreeMFExtension(
    val ns: String,
    val apply: (modelXml: String, prefix: String, meshData: ThreeMFMeshData) -> Unit,
)

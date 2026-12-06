package com.aitorgf.threekt.loaders.threemf

import kotlin.js.JsExport

/** The editable vertex positions and triangle properties of a 3MF mesh. Positions are packed XYZ triples. */
@JsExport
class ThreeMFMeshData(var vertices: FloatArray, var triangles: Array<ThreeMFTriangle>)

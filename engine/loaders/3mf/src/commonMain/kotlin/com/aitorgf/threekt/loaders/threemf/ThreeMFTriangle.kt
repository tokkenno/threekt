package com.aitorgf.threekt.loaders.threemf

import kotlin.js.JsExport

/** The three vertex and property indices of a 3MF triangle, and its optional property resource ID. */
@JsExport
class ThreeMFTriangle(val vertex: IntArray, val property: IntArray, var pid: String?)

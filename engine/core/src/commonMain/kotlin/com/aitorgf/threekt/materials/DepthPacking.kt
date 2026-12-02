package com.aitorgf.threekt.materials

import kotlin.js.JsExport

/** Channel layout for normalized depth written by [MeshDepthMaterial]. */
@JsExport
enum class DepthPacking { Basic, RGBA, RGB, RG }

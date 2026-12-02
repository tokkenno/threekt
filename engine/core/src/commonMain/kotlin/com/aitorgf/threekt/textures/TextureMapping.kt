package com.aitorgf.threekt.textures

import kotlin.js.JsExport

/** Coordinate mapping for UV textures and environment maps. */
@JsExport
enum class TextureMapping {
    UV, CubeReflection, CubeRefraction, EquirectangularReflection, EquirectangularRefraction,
}

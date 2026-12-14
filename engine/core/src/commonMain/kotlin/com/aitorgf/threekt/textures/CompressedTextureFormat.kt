package com.aitorgf.threekt.textures

import kotlin.js.JsExport

/** Formats of block-compressed color and normal-map textures. */
@JsExport
enum class CompressedTextureFormat {
    Dxt1,
    Dxt3,
    Dxt5,
    Bc4,
    Bc5,
    Bc6hSigned,
    Bc6hUnsigned,
    Bc7,
    Etc1,
    Etc2Rgba,
    EacRg,
    Astc4x4,
    Astc8x8,
    Pvrtc2Rgb,
    Pvrtc2Rgba,
    Pvrtc4Rgb,
    Pvrtc4Rgba,
    /** Uncompressed fallback used by containers that can store RGBA texels as well as blocks. */
    Rgba,
}

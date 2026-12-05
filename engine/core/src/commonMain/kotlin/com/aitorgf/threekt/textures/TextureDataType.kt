package com.aitorgf.threekt.textures

import kotlin.js.JsExport

/**
 * The type of each component of the texels of a [DataTexture], replacing the type constants of Three.js
 * such as `UnsignedByteType` or `FloatType`. Each [DataTexture] subclass has one type, given by its array.
 *
 * Threekt deviation: the packed types, such as `UnsignedInt248Type`, are not ported yet.
 */
@JsExport
enum class TextureDataType {
    /** Unsigned 8-bit integers, of [Uint8DataTexture]. */
    UnsignedByte,

    /** 16-bit floats, of [Float16DataTexture]. */
    HalfFloat,

    /** 32-bit floats, of [Float32DataTexture]. */
    Float,

    /** Signed 32-bit integers, of [Int32DataTexture]. */
    Int,

    /** Unsigned 32-bit integers, of [Uint32DataTexture]. */
    UnsignedInt,
}

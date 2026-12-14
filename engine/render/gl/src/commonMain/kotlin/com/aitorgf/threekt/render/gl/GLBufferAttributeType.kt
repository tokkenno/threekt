package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.render.gl.webgl.GL
import kotlin.js.JsExport

/** Component format and byte width of a native vertex buffer. */
@JsExport
enum class GLBufferAttributeType(internal val glType: Int, val elementSize: Int) {
    Byte(GL.BYTE, 1),
    UnsignedByte(GL.UNSIGNED_BYTE, 1),
    Short(GL.SHORT, 2),
    UnsignedShort(GL.UNSIGNED_SHORT, 2),
    Int(GL.INT, 4),
    UnsignedInt(GL.UNSIGNED_INT, 4),
    HalfFloat(GL.HALF_FLOAT, 2),
    Float(GL.FLOAT, 4),
}

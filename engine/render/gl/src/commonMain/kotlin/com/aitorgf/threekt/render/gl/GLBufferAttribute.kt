package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.core.GPUBufferAttribute
import kotlin.js.JsExport

/**
 * Draws from an existing native [buffer] in the renderer's context. Call [markUpdated] after replacing
 * the buffer or changing its component type. The caller manages the lifetime of the native buffer.
 *
 * Threekt keeps the group size fixed, inherits `markUpdated` from the attribute API and derives the
 * element size from the typed [GLBufferAttributeType].
 */
@JsExport
class GLBufferAttribute(
    var buffer: Any,
    var type: GLBufferAttributeType,
    itemSize: Int,
    count: Int,
    normalized: Boolean = false,
) : GPUBufferAttribute(itemSize, normalized) {
    /** Number of vertices available to the renderer. */
    var vertexCount: Int = count
        set(value) {
            require(value >= 0 && value <= Int.MAX_VALUE / itemSize)
            field = value
        }

    init {
        vertexCount = count
    }

    override val size: Int get() = vertexCount * itemSize
    override val bytesPerElement: Int get() = type.elementSize
}

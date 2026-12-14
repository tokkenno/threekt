package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.Float32BufferAttribute

/**
 * GPU buffers for [BufferAttribute]s, as Three.js `WebGLAttributes`. [vertexBuffer] uploads an attribute as
 * tightly packed 32-bit floats on first use, and again when its [BufferAttribute.version] changes;
 * [indexBuffer] does the same with 32-bit indices. Threekt deviation: Vulkan buffers are immutable here, so a
 * changed attribute gets a new buffer instead of a partial update of its `updateRanges`, and interleaved or
 * integer attributes are converted to separate float buffers, with normalized values scaled to `[0, 1]` or
 * `[-1, 1]`. Buffers live until [remove] or [dispose].
 */
internal class VulkanAttributes(private val context: VulkanContext) {
    private class Entry(val buffer: Any, var version: Int)

    private val buffers = mutableMapOf<BufferAttribute, Entry>()

    /** Returns the vertex buffer of [attribute], creating or replacing it when needed. */
    fun vertexBuffer(attribute: BufferAttribute): Any = buffer(attribute) {
        context.createVertexBuffer(floats(attribute))
    }

    /** Returns the index buffer of [attribute], creating or replacing it when needed. */
    fun indexBuffer(attribute: BufferAttribute): Any = buffer(attribute) {
        context.createIndexBuffer(IntArray(attribute.count) { attribute.getX(it).toInt() })
    }

    private inline fun buffer(attribute: BufferAttribute, create: () -> Any): Any {
        val version = attribute.version
        val entry = buffers[attribute]
        if (entry != null && entry.version == version) return entry.buffer
        entry?.let { context.destroyBuffer(it.buffer) }
        val buffer = create()
        attribute.onUploadCallback()
        buffers[attribute] = Entry(buffer, version)
        return buffer
    }

    private fun floats(attribute: BufferAttribute): FloatArray {
        if (attribute is Float32BufferAttribute) return attribute.array
        val itemSize = attribute.itemSize
        val result = FloatArray(attribute.count * itemSize)
        for (index in 0 until attribute.count) {
            for (component in 0 until itemSize) {
                result[index * itemSize + component] = attribute.getComponent(index, component).toFloat()
            }
        }
        return result
    }

    /** Releases the buffer of [attribute], if any. */
    fun remove(attribute: BufferAttribute) {
        buffers.remove(attribute)?.let { context.destroyBuffer(it.buffer) }
    }

    /** Releases every buffer. */
    fun dispose() {
        for (entry in buffers.values) context.destroyBuffer(entry.buffer)
        buffers.clear()
    }
}

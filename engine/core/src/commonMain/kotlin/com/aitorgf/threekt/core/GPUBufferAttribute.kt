package com.aitorgf.threekt.core

import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.js.JsExport

/**
 * Base class for an attribute stored on the GPU. Supply geometry bounds explicitly, since the renderer
 * cannot compute them from CPU data. CPU reads, copies and serialization require a CPU-backed attribute.
 */
@JsExport
abstract class GPUBufferAttribute(itemSize: Int, normalized: Boolean) : BufferAttribute(itemSize, normalized) {
    internal final override val normalizationScale: Double? get() = null

    internal final override fun createEmpty(size: Int, itemSize: Int, normalized: Boolean): Nothing = unavailable()

    internal final override fun readRaw(offset: Int): Nothing = unavailable()

    internal final override fun writeRaw(offset: Int, value: Double): Nothing = unavailable()

    final override fun clone(): Nothing = unavailable()

    final override fun serialize(): ObjectNode = unavailable()

    final override fun deserialize(node: SerializedNode): Nothing = unavailable()

    private fun unavailable(): Nothing = error("This buffer attribute has no CPU storage.")
}

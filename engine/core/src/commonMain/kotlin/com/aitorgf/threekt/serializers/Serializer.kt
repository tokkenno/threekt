package com.aitorgf.threekt.serializers

import kotlin.js.JsExport

/**
 * A file format for trees of serialized nodes. Each format lives in its own module, such as
 * `JsonSerializer` in `:engine:serializers:json`, so applications include only the formats they use.
 */
@JsExport
interface Serializer {
    /** Returns [node] and its descendants as bytes of this format. */
    fun write(node: SerializedNode): ByteArray

    /**
     * Returns the tree that [write] wrote to [raw].
     *
     * @throws IllegalArgumentException if [raw] is not a tree in this format.
     */
    fun read(raw: ByteArray): SerializedNode

    /** Returns [node] and its descendants as text of this format. */
    fun stringify(node: SerializedNode): String

    /**
     * Returns the tree that [stringify] wrote to [raw].
     *
     * @throws IllegalArgumentException if [raw] is not a tree in this format.
     */
    fun parse(raw: String): SerializedNode
}

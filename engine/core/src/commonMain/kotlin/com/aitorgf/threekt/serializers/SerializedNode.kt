@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.serializers

import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/**
 * Node of the tree that engine objects return from `serialize()`, independent of any file format. An
 * [ObjectNode] describes an object, and a [ValueNode] one of its properties. Format modules, such as the
 * JSON serializer, translate the tree without knowing the engine classes.
 *
 * The tree also has a compact binary form of its own, written by [binary] and read by [fromBinary].
 */
@JsExport
sealed class SerializedNode(
    /** Class name for an object, or property name for a property. */
    val name: String,
) {
    /**
     * Returns this node and its descendants in the binary format that [fromBinary] reads. Each call
     * returns a new array. The format is the same on every platform, so a tree written on the JVM can be
     * read in the browser and the other way round.
     *
     * Scalar numbers ([Int], [Float], [Double] and smaller integers) are written as 64-bit doubles, because
     * JavaScript cannot tell them apart; [Long] values and typed arrays keep their type.
     *
     * @throws IllegalArgumentException if a [ValueNode] holds a value of an unsupported type.
     */
    fun binary(): ByteArray = BinaryNodeWriter().apply { writeHeader(); writeNode(this@SerializedNode) }.toByteArray()

    companion object {
        /**
         * Returns the tree that [binary] wrote to [bytes]. Kotlin cannot declare this as a constructor of
         * the sealed class, because the result is an [ObjectNode] or a [ValueNode]. Scalar numbers come back
         * as [Double], string arrays as `Array<String>` and other object arrays as `Array<Any?>`.
         *
         * @throws IllegalArgumentException if [bytes] is not a complete tree in a known format version.
         */
        @JsStatic
        fun fromBinary(bytes: ByteArray): SerializedNode = BinaryNodeReader(bytes).run {
            readHeader()
            val node = readNode()
            require(isAtEnd()) { "Unexpected bytes after the serialized node." }
            node
        }
    }
}

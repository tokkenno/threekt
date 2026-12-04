@file:OptIn(ExperimentalSerializationApi::class)

package com.aitorgf.threekt.serializers.cbor

import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.Serializer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.decodeFromHexString
import kotlinx.serialization.encodeToHexString
import kotlin.js.JsExport

/**
 * Translates trees of serialized nodes, as returned by `serialize()`, to CBOR (RFC 8949) with
 * `kotlinx-serialization-cbor`, and back. [write] and [read] use the CBOR bytes, and [stringify] and [parse]
 * the same bytes as a hexadecimal string.
 *
 * Each node becomes a CBOR map, as described by [CborNodeSerializer]. Unlike JSON, CBOR keeps NaN and the
 * infinities, byte arrays become byte strings, and every typed array is read back with its type. Scalar
 * numbers other than `Long` come back as `Double`, as in the binary form of the core.
 */
@JsExport
class CborSerializer : Serializer {
    private val cbor = Cbor { alwaysUseByteString = true }

    override fun write(node: SerializedNode): ByteArray = cbor.encodeToByteArray(CborNodeSerializer, node)

    override fun read(raw: ByteArray): SerializedNode = decode { cbor.decodeFromByteArray(CborNodeSerializer, raw) }

    override fun stringify(node: SerializedNode): String = cbor.encodeToHexString(CborNodeSerializer, node)

    override fun parse(raw: String): SerializedNode = decode { cbor.decodeFromHexString(CborNodeSerializer, raw) }

    private inline fun decode(block: () -> SerializedNode): SerializedNode = try {
        block()
    } catch (error: SerializationException) {
        throw IllegalArgumentException("The data is not a serialized node tree in CBOR: ${error.message}", error)
    } catch (error: IndexOutOfBoundsException) {
        throw IllegalArgumentException("The CBOR data ends unexpectedly.", error)
    }
}

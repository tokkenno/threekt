@file:OptIn(ExperimentalSerializationApi::class)

package com.aitorgf.threekt.serializers.cbor

import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.*
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.*

/**
 * Writes a [SerializedNode] as a CBOR map, without code for each engine class.
 *
 * Every node has its `name`, omitted when empty. An [ObjectNode] adds `children`, the list of its nodes. A
 * [ValueNode] adds one key named after the type of its value: `null`, `boolean`, `number`, `long`,
 * `string`, `booleans`, `bytes`, `shorts`, `ints`, `longs`, `floats`, `doubles`, `strings`, or `values` for
 * arrays of mixed values, written as nodes without a name. Scalar numbers other than [Long] are written as
 * `number`, a 64-bit float, because JavaScript cannot tell them apart; arrays keep their element type.
 */
internal object CborNodeSerializer : KSerializer<SerializedNode> {
    private val nodes by lazy { ListSerializer(this) }
    private val strings = ListSerializer(String.serializer())

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("com.aitorgf.threekt.serializers.SerializedNode") {
        element("name", String.serializer().descriptor, isOptional = true)
        element("children", DeferredDescriptor { nodes.descriptor }, isOptional = true)
        element("null", Boolean.serializer().descriptor, isOptional = true)
        element("boolean", Boolean.serializer().descriptor, isOptional = true)
        element("number", Double.serializer().descriptor, isOptional = true)
        element("long", Long.serializer().descriptor, isOptional = true)
        element("string", String.serializer().descriptor, isOptional = true)
        element("booleans", BooleanArraySerializer().descriptor, isOptional = true)
        element("bytes", ByteArraySerializer().descriptor, isOptional = true)
        element("shorts", ShortArraySerializer().descriptor, isOptional = true)
        element("ints", IntArraySerializer().descriptor, isOptional = true)
        element("longs", LongArraySerializer().descriptor, isOptional = true)
        element("floats", FloatArraySerializer().descriptor, isOptional = true)
        element("doubles", DoubleArraySerializer().descriptor, isOptional = true)
        element("strings", strings.descriptor, isOptional = true)
        element("values", DeferredDescriptor { nodes.descriptor }, isOptional = true)
    }

    override fun serialize(encoder: Encoder, value: SerializedNode) = encoder.encodeStructure(descriptor) {
        if (value.name.isNotEmpty()) encodeStringElement(descriptor, NAME, value.name)
        when (value) {
            is ObjectNode -> encodeSerializableElement(descriptor, CHILDREN, nodes, value.children)
            is ValueNode<*> -> when (val v = value.value) {
                null -> encodeBooleanElement(descriptor, NULL, true)
                is Boolean -> encodeBooleanElement(descriptor, BOOLEAN, v)
                is String -> encodeStringElement(descriptor, STRING, v)
                is Long -> encodeLongElement(descriptor, LONG, v)
                is Number -> encodeDoubleElement(descriptor, NUMBER, v.toDouble())
                is BooleanArray -> encodeSerializableElement(descriptor, BOOLEANS, BooleanArraySerializer(), v)
                is ByteArray -> encodeSerializableElement(descriptor, BYTES, ByteArraySerializer(), v)
                is ShortArray -> encodeSerializableElement(descriptor, SHORTS, ShortArraySerializer(), v)
                is IntArray -> encodeSerializableElement(descriptor, INTS, IntArraySerializer(), v)
                is LongArray -> encodeSerializableElement(descriptor, LONGS, LongArraySerializer(), v)
                is FloatArray -> encodeSerializableElement(descriptor, FLOATS, FloatArraySerializer(), v)
                is DoubleArray -> encodeSerializableElement(descriptor, DOUBLES, DoubleArraySerializer(), v)
                is Array<*> -> if (v.all { it is String }) {
                    encodeSerializableElement(descriptor, STRINGS, strings, v.map { it as String })
                } else {
                    encodeSerializableElement(descriptor, VALUES, nodes, v.map { ValueNode("", it) })
                }
                else -> throw IllegalArgumentException("Cannot write a ${v::class.simpleName} value to CBOR.")
            }
        }
    }

    override fun deserialize(decoder: Decoder): SerializedNode = decoder.decodeStructure(descriptor) {
        var name = ""
        var children: List<SerializedNode>? = null
        var value: Any? = null
        while (true) {
            when (val index = decodeElementIndex(descriptor)) {
                CompositeDecoder.DECODE_DONE -> break
                NAME -> name = decodeStringElement(descriptor, index)
                CHILDREN -> children = decodeSerializableElement(descriptor, index, nodes)
                NULL -> decodeBooleanElement(descriptor, index).also { value = null }
                BOOLEAN -> value = decodeBooleanElement(descriptor, index)
                NUMBER -> value = decodeDoubleElement(descriptor, index)
                LONG -> value = decodeLongElement(descriptor, index)
                STRING -> value = decodeStringElement(descriptor, index)
                BOOLEANS -> value = decodeSerializableElement(descriptor, index, BooleanArraySerializer())
                BYTES -> value = decodeSerializableElement(descriptor, index, ByteArraySerializer())
                SHORTS -> value = decodeSerializableElement(descriptor, index, ShortArraySerializer())
                INTS -> value = decodeSerializableElement(descriptor, index, IntArraySerializer())
                LONGS -> value = decodeSerializableElement(descriptor, index, LongArraySerializer())
                FLOATS -> value = decodeSerializableElement(descriptor, index, FloatArraySerializer())
                DOUBLES -> value = decodeSerializableElement(descriptor, index, DoubleArraySerializer())
                STRINGS -> value = decodeSerializableElement(descriptor, index, strings).toTypedArray()
                VALUES -> value = decodeSerializableElement(descriptor, index, nodes)
                    .map { (it as? ValueNode<*> ?: throw SerializationException("An array element must be a value.")).value }
                    .toTypedArray<Any?>()
                else -> throw SerializationException("Unexpected element $index.")
            }
        }
        children?.let { ObjectNode(name, it) } ?: ValueNode(name, value)
    }

    private const val NAME = 0
    private const val CHILDREN = 1
    private const val NULL = 2
    private const val BOOLEAN = 3
    private const val NUMBER = 4
    private const val LONG = 5
    private const val STRING = 6
    private const val BOOLEANS = 7
    private const val BYTES = 8
    private const val SHORTS = 9
    private const val INTS = 10
    private const val LONGS = 11
    private const val FLOATS = 12
    private const val DOUBLES = 13
    private const val STRINGS = 14
    private const val VALUES = 15
}

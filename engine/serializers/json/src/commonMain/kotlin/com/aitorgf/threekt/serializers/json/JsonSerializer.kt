package com.aitorgf.threekt.serializers.json

import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.Serializer
import com.aitorgf.threekt.serializers.ValueNode
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import kotlin.js.JsExport
import kotlin.math.abs
import kotlin.math.floor

/**
 * Translates trees of serialized nodes, as returned by `serialize()`, to JSON and back, indenting the text
 * when [prettyPrint] is set. [write] and [read] use the same text encoded as UTF-8.
 *
 * An [ObjectNode] becomes a JSON object whose `type` is the node name. Its [ValueNode] children become
 * members with their values, and its [ObjectNode] children, which are properties that refer to objects,
 * become arrays of those objects. Whole doubles are written without a fraction, so both platforms write
 * the same text, and NaN and the infinities, which JSON cannot represent, become `null`.
 *
 * JSON has no number types, so [parse] returns every number as a [Double], number arrays as [DoubleArray]
 * (with NaN for `null` elements), string arrays as `Array<String>`, boolean arrays as [BooleanArray] and
 * other arrays as `Array<Any?>`. An array of objects is read back as an object property, and an empty array
 * as an empty [DoubleArray]. `deserialize()` converts these values to the types of the engine properties.
 *
 * [parse] also reads JSON documents that were not written from a tree, such as the typefaces of
 * `FontLoader`: an object without a `type` string becomes an [ObjectNode] with an empty name, and a member
 * that holds an object becomes an object property that refers to that single object.
 */
@JsExport
class JsonSerializer(val prettyPrint: Boolean = false) : Serializer {
    private val format = if (prettyPrint) Json { prettyPrint = true } else Json

    override fun write(node: SerializedNode): ByteArray = stringify(node).encodeToByteArray()

    override fun read(raw: ByteArray): SerializedNode = parse(raw.decodeToString())

    override fun stringify(node: SerializedNode): String {
        val element = toJsonElement(node)
        return format.encodeToString(JsonElement.serializer(), element)
    }

    override fun parse(raw: String): SerializedNode {
        val element = try {
            format.parseToJsonElement(raw)
        } catch (error: SerializationException) {
            throw IllegalArgumentException("The text is not valid JSON: ${error.message}", error)
        }
        return fromJsonElement(element)
    }

    /** Returns [node] as a JSON element: an object for an [ObjectNode], or the value of a [ValueNode]. */
    @JsExport.Ignore
    fun toJsonElement(node: SerializedNode): JsonElement = when (node) {
        is ObjectNode -> objectOf(node)
        is ValueNode<*> -> valueOf(node.value)
    }

    /**
     * Returns the tree that [element] describes: an [ObjectNode] named after the `type` of an object, or
     * with an empty name when it has none, or a [ValueNode] without a name for any other value.
     *
     * @throws IllegalArgumentException if [element] has an object inside an array of values.
     */
    @JsExport.Ignore
    fun fromJsonElement(element: JsonElement): SerializedNode =
        if (element is JsonObject) nodeOf(element) else ValueNode("", valueFrom(element))

    private fun objectOf(node: ObjectNode): JsonObject {
        val members = linkedMapOf<String, JsonElement>("type" to JsonPrimitive(node.name))
        for (child in node.children) {
            members[child.name] = when (child) {
                is ValueNode<*> -> valueOf(child.value)
                is ObjectNode -> JsonArray(child.children.map { toJsonElement(it) })
            }
        }
        return JsonObject(members)
    }

    private fun valueOf(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is String -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        // Doubles first: in JavaScript every number, NaN and the infinities included, also passes `is Int`.
        is Double -> numberOf(value)
        is Float -> numberOf(value.toDouble())
        is Int -> JsonPrimitive(value)
        is Long -> JsonPrimitive(value)
        is BooleanArray -> JsonArray(value.map { JsonPrimitive(it) })
        is ByteArray -> JsonArray(value.map { JsonPrimitive(it) })
        is ShortArray -> JsonArray(value.map { JsonPrimitive(it) })
        is IntArray -> JsonArray(value.map { JsonPrimitive(it) })
        is LongArray -> JsonArray(value.map { JsonPrimitive(it) })
        is FloatArray -> JsonArray(value.map { numberOf(it.toDouble()) })
        is DoubleArray -> JsonArray(value.map { numberOf(it) })
        is Array<*> -> JsonArray(value.map { valueOf(it) })
        else -> throw IllegalArgumentException("Cannot write a ${value::class.simpleName} value to JSON.")
    }

    private fun numberOf(value: Double): JsonElement = when {
        value.isNaN() || value.isInfinite() -> JsonNull
        value == floor(value) && abs(value) < MAX_SAFE_INTEGER -> JsonPrimitive(value.toLong())
        else -> JsonPrimitive(value)
    }

    private fun nodeOf(json: JsonObject): ObjectNode {
        val type = (json["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val members = if (type == null) json else json.filterKeys { it != "type" }
        val children = members.map { (name, member) ->
            when {
                member is JsonObject -> ObjectNode(name, listOf(nodeOf(member)))
                member is JsonArray && member.isNotEmpty() && member.all { it is JsonObject } ->
                    ObjectNode(name, member.map { nodeOf(it as JsonObject) })
                else -> ValueNode(name, valueFrom(member))
            }
        }
        return ObjectNode(type.orEmpty(), children)
    }

    private fun valueFrom(element: JsonElement): Any? = when (element) {
        is JsonNull -> null
        is JsonPrimitive -> when {
            element.isString -> element.content
            else -> element.booleanOrNull ?: element.doubleOrNull
                ?: throw IllegalArgumentException("Cannot read the JSON value ${element.content}.")
        }
        is JsonArray -> when {
            element.all { it is JsonPrimitive && !it.isString && it.booleanOrNull == null } ->
                DoubleArray(element.size) { (element[it] as JsonPrimitive).doubleOrNull ?: Double.NaN }
            element.all { it is JsonPrimitive && it.isString } -> Array(element.size) { (element[it] as JsonPrimitive).content }
            element.all { it is JsonPrimitive && !it.isString && it.booleanOrNull != null } ->
                BooleanArray(element.size) { (element[it] as JsonPrimitive).booleanOrNull!! }
            else -> Array(element.size) { valueFrom(element[it]) }
        }
        is JsonObject -> throw IllegalArgumentException("A JSON object inside an array of values cannot become a node.")
    }

    private companion object {
        /** Largest integer that a double, and a JavaScript number, holds exactly: 2⁵³. */
        const val MAX_SAFE_INTEGER = 9007199254740992.0
    }
}

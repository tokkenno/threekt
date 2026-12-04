package com.aitorgf.threekt.serializers

import kotlin.js.JsExport
import kotlin.reflect.KClass

/**
 * An object, named after its class, whose [children] are its properties. A [ValueNode] child holds a value;
 * an [ObjectNode] child is a property that refers to objects, named after the property, whose own children
 * are the referred objects. Objects that several properties refer to, such as a shared geometry, appear
 * once under each.
 *
 * The readers below accept the values of any format: a number may come back from a format as an [Int], a
 * [Long] or a [Double], and a number array as any primitive array or as an `Array` of numbers, so they
 * convert to the type that the caller asks for.
 */
@JsExport
class ObjectNode(name: String, val children: List<SerializedNode>) : SerializedNode(name) {
    /** Returns a copy of this object with [nodes] added to its properties; null entries are skipped. */
    fun append(vararg nodes: SerializedNode?): ObjectNode = ObjectNode(name, children + nodes.filterNotNull())

    /** Returns whether this object has a value or object property called [name]. */
    fun has(name: String): Boolean = children.any { it.name == name }

    /** Returns the value of the value property [name], or null when it is missing or null. */
    fun value(name: String): Any? = (children.lastOrNull { it.name == name } as? ValueNode<*>)?.value

    /** Returns the value property [name] as numbers, or null when it is missing or not a number array. */
    fun doubles(name: String): DoubleArray? = when (val value = value(name)) {
        is DoubleArray -> value
        is FloatArray -> DoubleArray(value.size) { value[it].toDouble() }
        is IntArray -> DoubleArray(value.size) { value[it].toDouble() }
        is LongArray -> DoubleArray(value.size) { value[it].toDouble() }
        is ShortArray -> DoubleArray(value.size) { value[it].toDouble() }
        is ByteArray -> DoubleArray(value.size) { value[it].toDouble() }
        is Array<*> -> if (value.all { it is Number }) DoubleArray(value.size) { (value[it] as Number).toDouble() } else null
        else -> null
    }

    /** Returns the value property [name] as integers, truncating fractions, or null like [doubles]. */
    fun ints(name: String): IntArray? = when (val value = value(name)) {
        is IntArray -> value
        else -> doubles(name)?.let { numbers -> IntArray(numbers.size) { numbers[it].toInt() } }
    }

    /** Returns the value property [name] as strings, or null when it is missing or holds other values. */
    fun strings(name: String): Array<String>? = when (val value = value(name)) {
        is Array<*> -> if (value.all { it is String }) Array(value.size) { value[it] as String } else null
        // A format without typed arrays cannot tell an empty string array from an empty number array.
        else -> if (doubles(name)?.isEmpty() == true) emptyArray() else null
    }

    /** Returns the objects that the object property [name] refers to, or an empty list when it is missing. */
    fun objects(name: String): List<ObjectNode> =
        (children.lastOrNull { it.name == name } as? ObjectNode)?.children?.filterIsInstance<ObjectNode>().orEmpty()

    /**
     * Returns the value property [name] converted to the type of [current], or [current] when the property is
     * missing or holds a value of another kind. [T] is one of [Double], [Int], [Long], [Float], [Boolean] or
     * [String]. Not exported to JavaScript, because it needs the type at compile time: in JavaScript an
     * [Int] and a [Double] are the same kind of value.
     */
    @JsExport.Ignore
    inline fun <reified T : Any> read(name: String, current: T): T = convert(value(name), T::class) as T? ?: current

    /** Returns the enum constant named by the value property [name], or [current] when there is none. */
    @JsExport.Ignore
    inline fun <reified E : Enum<E>> enum(name: String, current: E): E {
        val constant = value(name) as? String ?: return current
        return enumValues<E>().firstOrNull { it.name == constant } ?: current
    }

    @PublishedApi
    internal fun convert(value: Any?, type: KClass<*>): Any? = when (type) {
        Double::class -> (value as? Number)?.toDouble()
        Int::class -> (value as? Number)?.toInt()
        Long::class -> (value as? Number)?.toLong()
        Float::class -> (value as? Number)?.toFloat()
        Boolean::class -> value as? Boolean
        String::class -> value as? String
        else -> null
    }

    companion object {
        /** Returns the property [name] referring to [objects], or null when there are none. */
        fun property(name: String, vararg objects: ObjectNode?): ObjectNode? {
            val values = objects.filterNotNull()
            return if (values.isEmpty()) null else ObjectNode(name, values)
        }

        /**
         * Returns [node] as an object, for the `deserialize()` methods.
         *
         * @throws IllegalArgumentException if [node] is a [ValueNode].
         */
        fun of(node: SerializedNode): ObjectNode =
            node as? ObjectNode ?: throw IllegalArgumentException("Expected an object node, not the value ${node.name}.")
    }
}

package com.aitorgf.threekt.serializers

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.materials.MeshStandardMaterial
import com.aitorgf.threekt.objects.Group
import com.aitorgf.threekt.objects.Mesh
import kotlin.test.*

class BinaryNodeTest {
    @Test
    fun writesTheSameBytesOnEveryPlatform() {
        val node = ObjectNode("A", listOf(ValueNode("x", 1)))

        val expected = byteArrayOf(
            0x54, 0x4b, 0x53, 0x4e, 1, // "TKSN", version 1
            0, 1, 0x41, 1, // object "A" with one child
            1, 1, 0x78, 3, 0, 0, 0, 0, 0, 0, 0xf0.toByte(), 0x3f, // value "x", number 1.0
        )
        assertContentEquals(expected, node.binary())
    }

    @Test
    fun readsBackAnEngineTree() {
        val group = Group()
        group.name = "root"
        val geometry = BufferGeometry()
        geometry.setAttribute("position", Float32BufferAttribute(floatArrayOf(0f, 1f, 2f, 3.5f, -4f, 5f), 3))
        group.add(Mesh(geometry, MeshStandardMaterial()))
        val tree = group.serialize()

        assertNodeEquals(tree, SerializedNode.fromBinary(tree.binary()))
    }

    @Test
    fun readsBackEveryValueType() {
        val values = listOf<Any?>(
            null, true, false, 42, -1.5, Double.NaN, Double.NEGATIVE_INFINITY, Long.MIN_VALUE, "ñandú 🐧", "",
            booleanArrayOf(true, false), byteArrayOf(-128, 0, 127), shortArrayOf(-32768, 1, 32767),
            intArrayOf(Int.MIN_VALUE, 0, Int.MAX_VALUE), longArrayOf(Long.MAX_VALUE, -2), floatArrayOf(0.1f, -0f),
            doubleArrayOf(0.1, 1e300), arrayOf("a", "b"), arrayOf<Any?>("a", 1, null, intArrayOf(7)),
        )
        val node = ObjectNode("Values", values.mapIndexed { i, value -> ValueNode("v$i", value) })

        val read = assertIs<ObjectNode>(SerializedNode.fromBinary(node.binary()))

        assertNodeEquals(node, read)
        assertIs<Double>((read.children[3] as ValueNode<*>).value)
        assertIs<Array<String>>((read.children[17] as ValueNode<*>).value)
    }

    @Test
    fun readsBackALargeObject() {
        val node = ObjectNode("Big", List(300) { ValueNode("n".repeat(200), DoubleArray(it)) })

        assertNodeEquals(node, SerializedNode.fromBinary(node.binary()))
    }

    @Test
    fun rejectsInvalidData() {
        val bytes = ObjectNode("A", listOf(ValueNode("x", "text"))).binary()

        assertFailsWith<IllegalArgumentException> { SerializedNode.fromBinary(byteArrayOf()) }
        assertFailsWith<IllegalArgumentException> { SerializedNode.fromBinary("JSON".encodeToByteArray() + 1) }
        assertFailsWith<IllegalArgumentException> { SerializedNode.fromBinary(bytes.copyOf(bytes.size - 1)) }
        assertFailsWith<IllegalArgumentException> { SerializedNode.fromBinary(bytes + 0) }
        assertFailsWith<IllegalArgumentException> { SerializedNode.fromBinary(bytes.copyOf().also { it[4] = 9 }) }
        assertFailsWith<IllegalArgumentException> { ValueNode("x", Any()).binary() }
    }

    private fun assertNodeEquals(expected: SerializedNode, actual: SerializedNode) {
        assertEquals(expected.name, actual.name)
        when (expected) {
            is ObjectNode -> {
                val children = assertIs<ObjectNode>(actual).children
                assertEquals(expected.children.size, children.size, "children of ${expected.name}")
                expected.children.zip(children).forEach { (e, a) -> assertNodeEquals(e, a) }
            }
            is ValueNode<*> -> assertValueEquals(expected.value, assertIs<ValueNode<*>>(actual).value, expected.name)
        }
    }

    private fun assertValueEquals(expected: Any?, actual: Any?, name: String) {
        when (expected) {
            null -> assertNull(actual, name)
            is Long -> assertEquals(expected, actual, name)
            is Number -> assertEquals(expected.toDouble(), assertIs<Double>(actual), name)
            is BooleanArray -> assertContentEquals(expected, actual as BooleanArray, name)
            is ByteArray -> assertContentEquals(expected, actual as ByteArray, name)
            is ShortArray -> assertContentEquals(expected, actual as ShortArray, name)
            is IntArray -> assertContentEquals(expected, actual as IntArray, name)
            is LongArray -> assertContentEquals(expected, actual as LongArray, name)
            is FloatArray -> assertTrue(expected.toList() == (actual as FloatArray).toList(), name)
            is DoubleArray -> assertTrue(expected.toList() == (actual as DoubleArray).toList(), name)
            is Array<*> -> {
                val array = actual as Array<*>
                assertEquals(expected.size, array.size, name)
                expected.indices.forEach { assertValueEquals(expected[it], array[it], name) }
            }
            else -> assertEquals(expected, actual, name)
        }
    }
}

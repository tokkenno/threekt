package com.aitorgf.threekt.serializers.cbor

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Uint8BufferAttribute
import com.aitorgf.threekt.lights.SpotLight
import com.aitorgf.threekt.materials.MeshPhysicalMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.scenes.FogExp2
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.Serializer
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Uint8DataTexture
import kotlin.test.*

class CborSerializerTest {
    private val cbor: Serializer = CborSerializer()

    private fun assertSameTree(expected: SerializedNode, actual: SerializedNode, path: String = expected.name) {
        assertEquals(expected.name, actual.name, path)
        when (expected) {
            is ObjectNode -> {
                val children = assertIs<ObjectNode>(actual, path).children
                assertEquals(expected.children.map { it.name }, children.map { it.name }, path)
                expected.children.zip(children).forEachIndexed { index, (e, a) -> assertSameTree(e, a, "$path/${e.name}[$index]") }
            }
            is ValueNode<*> -> assertContentEquals(expected.binary(), actual.binary(), path)
        }
    }

    private fun scene(): Scene {
        val scene = Scene()
        scene.fog = FogExp2(Color(0.2, 0.3, 0.4), 0.05)
        val geometry = BufferGeometry()
        geometry.setAttribute("position", Float32BufferAttribute(floatArrayOf(0.1f, 0f, 0f, 1f, 1f / 3f, 0f, 0f, 1f, 0f), 3))
        geometry.setAttribute("color", Uint8BufferAttribute(byteArrayOf(-1, 0, 127, 1, 2, 3, 4, 5, 6), 3, normalized = true))
        val material = MeshPhysicalMaterial(Color(1.0, 0.25, 0.0))
        material.map = Uint8DataTexture(ByteArray(4) { (it * 60).toByte() }, 1, 1)
        val mesh = Mesh(geometry, material)
        mesh.position.set(1.0, -2.0, 0.125)
        mesh.rotation.set(0.1, 0.2, 0.3)
        mesh.updateMatrix()
        scene.add(mesh)
        scene.add(SpotLight(Color(1.0, 1.0, 1.0), 3.0, 10.0))
        scene.add(PerspectiveCamera(45.0, 2.0))
        return scene
    }

    @Test
    fun writesTheSameBytesOnEveryPlatform() {
        val node = ObjectNode("A", listOf(ValueNode("x", 1), ValueNode("b", byteArrayOf(1, 2))))

        assertEquals("bf646e616d656141686368696c6472656e9fbf646e616d656178666e756d626572fb3ff0000000000000ffbf646e616d6561626562797465734201" +
            "02ffffff", cbor.stringify(node))
    }

    @Test
    fun readsBackEveryValueType() {
        val values = listOf<Any?>(
            null, true, 42, -1.5, Double.NaN, Double.NEGATIVE_INFINITY, Long.MIN_VALUE, "ñandú 🐧", "",
            booleanArrayOf(true, false), byteArrayOf(-128, 0, 127), shortArrayOf(-32768, 1, 32767),
            intArrayOf(Int.MIN_VALUE, 0, Int.MAX_VALUE), longArrayOf(Long.MAX_VALUE, -2), floatArrayOf(0.1f, -0f),
            doubleArrayOf(0.1, 1e300), arrayOf("a", "b"), arrayOf<Any?>("a", 1, null, intArrayOf(7)),
        )
        val node = ObjectNode("Values", values.mapIndexed { i, value -> ValueNode("v$i", value) } + ObjectNode("empty", emptyList()))

        val read = assertIs<ObjectNode>(cbor.read(cbor.write(node)))

        assertSameTree(node, read)
        assertIs<Double>((read.children[2] as ValueNode<*>).value)
        assertIs<ByteArray>((read.children[10] as ValueNode<*>).value)
        assertIs<Array<String>>((read.children[16] as ValueNode<*>).value)
        assertNull((read.children[0] as ValueNode<*>).value)
    }

    @Test
    fun restoresASceneFromBytes() {
        val original = scene().serialize()

        val restored = Scene()
        restored.deserialize(cbor.read(cbor.write(original)))

        assertSameTree(original, restored.serialize())
        val material = (restored.children[0] as Mesh).material as MeshPhysicalMaterial
        assertEquals(Double.POSITIVE_INFINITY, material.attenuationDistance)
    }

    @Test
    fun restoresASceneFromHexText() {
        val original = scene().serialize()

        val restored = Scene()
        restored.deserialize(cbor.parse(cbor.stringify(original)))

        assertSameTree(original, restored.serialize())
    }

    @Test
    fun rejectsDataThatIsNotATree() {
        val bytes = cbor.write(ObjectNode("A", listOf(ValueNode("x", "text"))))

        assertFailsWith<IllegalArgumentException> { cbor.read(byteArrayOf()) }
        assertFailsWith<IllegalArgumentException> { cbor.read(bytes.copyOf(bytes.size - 3)) }
        assertFailsWith<IllegalArgumentException> { cbor.parse("zz") }
        assertFailsWith<IllegalArgumentException> { cbor.write(ValueNode("x", Any())) }
    }
}

package com.aitorgf.threekt.serializers.json

import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.lights.PointLight
import com.aitorgf.threekt.materials.MeshStandardMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.scenes.Fog
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.Serializer
import com.aitorgf.threekt.serializers.ValueNode
import com.aitorgf.threekt.textures.Uint8DataTexture
import kotlin.test.*

class JsonParseTest {
    private val json: Serializer = JsonSerializer()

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
        scene.fog = Fog(Color(0.2, 0.3, 0.4), 2.0, 20.0)
        val geometry = BufferGeometry()
        geometry.setAttribute("position", Float32BufferAttribute(floatArrayOf(0.1f, 0f, 0f, 1f, 1f / 3f, 0f, 0f, 1f, 0f), 3))
        geometry.addGroup(0, 3, 0)
        val material = MeshStandardMaterial(Color(1.0, 0.25, 0.0))
        material.map = Uint8DataTexture(ByteArray(4) { (it * 60).toByte() }, 1, 1)
        val mesh = Mesh(geometry, material)
        mesh.position.set(1.0, -2.0, 0.125)
        mesh.rotation.set(0.1, 0.2, 0.3)
        mesh.updateMatrix()
        scene.add(mesh)
        scene.add(PointLight(Color(1.0, 1.0, 1.0), 3.0, 10.0))
        scene.add(OrthographicCamera(-2.0, 2.0, 1.0, -1.0))
        return scene
    }

    @Test
    fun parsesTheValuesThatStringifyWrites() {
        val node = json.parse(
            """{"type":"Thing","n":3,"f":0.5,"b":true,"s":"x","nil":null,"numbers":[1,null,2.5],"names":["a"],""" +
                """"flags":[true,false],"empty":[],"mixed":[1,"a"],"parts":[{"type":"Part","id":7}]}""",
        )

        val thing = assertIs<ObjectNode>(node)
        assertEquals("Thing", thing.name)
        assertEquals(3.0, thing.value("n"))
        assertEquals(3, thing.read("n", 0))
        assertEquals(0.5, thing.value("f"))
        assertEquals(true, thing.value("b"))
        assertEquals("x", thing.value("s"))
        assertNull(thing.value("nil"))
        assertTrue(thing.has("nil"))
        assertEquals(listOf(1.0, Double.NaN, 2.5), thing.doubles("numbers")!!.toList())
        assertContentEquals(arrayOf("a"), thing.strings("names")!!)
        assertContentEquals(booleanArrayOf(true, false), thing.value("flags") as BooleanArray)
        assertContentEquals(doubleArrayOf(), thing.value("empty") as DoubleArray)
        assertEquals(listOf<Any?>(1.0, "a"), (thing.value("mixed") as Array<*>).toList())
        assertEquals(7, thing.objects("parts").single().read("id", 0))
    }

    @Test
    fun restoresASceneFromText() {
        val original = scene().serialize()

        val restored = Scene()
        restored.deserialize(json.parse(json.stringify(original)))

        assertSameTree(original, restored.serialize())
    }

    @Test
    fun restoresASceneFromBytes() {
        val original = scene().serialize()

        val restored = Scene()
        restored.deserialize(JsonSerializer(prettyPrint = true).read(JsonSerializer(prettyPrint = true).write(original)))

        assertSameTree(original, restored.serialize())
    }

    @Test
    fun restoresGeometriesOfUnregisteredClassesAsBufferGeometry() {
        val box = Mesh(BoxGeometry(1.0, 2.0, 3.0))

        val restored = Mesh()
        restored.deserialize(json.parse(json.stringify(box.serialize())))

        assertEquals("BufferGeometry", restored.geometry::class.simpleName)
        assertEquals(box.geometry.getAttribute("position")!!.count, restored.geometry.getAttribute("position")!!.count)
        assertEquals(box.geometry.groups.size, restored.geometry.groups.size)
    }

    @Test
    fun readsDocumentsThatWereNotWrittenFromATree() {
        val node = assertIs<ObjectNode>(json.parse("""{"size":{"w":2,"h":3},"glyphs":{"a":{"ha":5},"b":{"ha":6,"o":"m"}},"type":7}"""))

        assertEquals("", node.name)
        assertEquals(7.0, node.value("type"))
        assertEquals(2, node.objects("size").single().read("w", 0))
        val glyphs = node.objects("glyphs").single()
        assertEquals(listOf("a", "b"), glyphs.children.map { it.name })
        assertEquals(6.0, glyphs.objects("b").single().value("ha"))
        assertEquals("m", glyphs.objects("b").single().value("o"))
    }

    @Test
    fun rejectsTextThatIsNotATree() {
        assertFailsWith<IllegalArgumentException> { json.parse("{") }
        assertFailsWith<IllegalArgumentException> { json.parse("""{"type":"A","values":[1,{"x":1}]}""") }
        assertFailsWith<IllegalArgumentException> { Object3D().deserialize(json.parse("3")) }
    }
}

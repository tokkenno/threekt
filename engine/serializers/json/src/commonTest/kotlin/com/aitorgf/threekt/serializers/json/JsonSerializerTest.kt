package com.aitorgf.threekt.serializers.json

import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.lights.DirectionalLight
import com.aitorgf.threekt.materials.MeshStandardMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.scenes.Fog
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlinx.serialization.json.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class JsonSerializerTest {
    @Test
    fun writesObjectsWithTheirTypeAndProperties() {
        val node = ObjectNode(
            "Thing",
            listOf(
                ValueNode("name", "a\"b"),
                ValueNode("visible", true),
                ValueNode("count", 3),
                ValueNode("scale", 1.5),
                ValueNode("whole", 2.0),
                ValueNode("far", Double.POSITIVE_INFINITY),
                ValueNode("values", doubleArrayOf(1.0, 0.25)),
                ValueNode("names", arrayOf("x", "y")),
                ObjectNode("parts", listOf(ObjectNode("Part", listOf(ValueNode("id", 7))))),
            ),
        )

        assertEquals(
            """{"type":"Thing","name":"a\"b","visible":true,"count":3,"scale":1.5,"whole":2,"far":null,""" +
                """"values":[1,0.25],"names":["x","y"],"parts":[{"type":"Part","id":7}]}""",
            JsonSerializer().stringify(node),
        )
    }

    @Test
    fun indentsWhenPrettyPrinting() {
        val text = JsonSerializer(prettyPrint = true).stringify(ObjectNode("Thing", listOf(ValueNode("count", 1))))

        assertEquals("{\n    \"type\": \"Thing\",\n    \"count\": 1\n}", text)
    }

    @Test
    fun rejectsValuesThatAreNotPrimitive() {
        assertFailsWith<IllegalArgumentException> { JsonSerializer().stringify(ValueNode("value", Any())) }
    }

    @Test
    fun writesASceneGraph() {
        val scene = Scene()
        scene.fog = Fog(Color(0x000000), 2.0, 20.0)
        val mesh = Mesh(BoxGeometry(), MeshStandardMaterial(Color(0xff0000)))
        mesh.name = "box"
        mesh.position.set(1.0, 2.0, 3.0)
        mesh.updateMatrix()
        scene.add(mesh)
        scene.add(DirectionalLight())

        val json = Json.parseToJsonElement(JsonSerializer().stringify(scene.serialize())).jsonObject

        assertEquals("Scene", json["type"]!!.jsonPrimitive.content)
        assertEquals("Fog", json["fog"]!!.jsonArray.single().jsonObject["type"]!!.jsonPrimitive.content)
        val children = json["children"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("Mesh", "DirectionalLight"), children.map { it["type"]!!.jsonPrimitive.content })
        val box = children[0]
        assertEquals("box", box["name"]!!.jsonPrimitive.content)
        assertEquals(listOf("1", "2", "3"), box["matrix"]!!.jsonArray.drop(12).take(3).map { it.jsonPrimitive.content })
        val geometry = box["geometry"]!!.jsonArray.single().jsonObject
        assertEquals("BoxGeometry", geometry["type"]!!.jsonPrimitive.content)
        val attributes = geometry["attributes"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("position", "normal", "uv"), attributes.map { it["key"]!!.jsonPrimitive.content })
        assertEquals(24 * 3, attributes[0]["array"]!!.jsonArray.size)
        val material = box["material"]!!.jsonArray.single().jsonObject
        assertEquals("MeshStandardMaterial", material["type"]!!.jsonPrimitive.content)
        assertEquals(JsonArray(listOf(1, 0, 0).map { JsonPrimitive(it) }), material["color"])
        assertEquals(null, material["map"])
        val light = children[1]
        assertEquals("DirectionalLightShadow", light["shadow"]!!.jsonArray.single().jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, JsonSerializer().toJsonElement(ValueNode("nan", Double.NaN)))
    }
}

package com.aitorgf.threekt.serializers

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.core.Uint8BufferAttribute
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.objects.Group
import com.aitorgf.threekt.objects.Mesh
import kotlin.test.*

class SerializeTest {
    @Test
    fun namesObjectsAfterTheirClassAndNestsChildren() {
        val group = Group()
        group.name = "root"
        val mesh = Mesh(BufferGeometry(), MeshBasicMaterial(0x00ff00))
        group.add(mesh)

        val node = group.serialize()

        assertEquals("Group", node.name)
        assertEquals("root", node.value("name"))
        assertEquals(group.uuid, node.value("uuid"))
        val child = node.objects("children").single()
        assertEquals("Mesh", child.name)
        assertEquals("BufferGeometry", child.objects("geometry").single().name)
        val material = child.objects("material").single()
        assertEquals("MeshBasicMaterial", material.name)
        assertEquals("Front", material.value("side"))
        assertContentEquals(doubleArrayOf(0.0, 1.0, 0.0), material.value("color") as DoubleArray)
        assertTrue(material.children.none { it.name == "map" })
    }

    @Test
    fun omitsChildrenOfLeafObjects() {
        assertNull(Object3D().serialize().children.firstOrNull { it.name == "children" })
    }

    @Test
    fun writesAttributeElementsAsStoredAndKeysThem() {
        val geometry = BufferGeometry()
        geometry.setAttribute("color", Uint8BufferAttribute(byteArrayOf(-1, 0, 128.toByte()), 3, normalized = true))

        val attribute = geometry.serialize().objects("attributes").single()

        assertEquals("Uint8BufferAttribute", attribute.name)
        assertEquals("color", attribute.value("key"))
        assertEquals(true, attribute.value("normalized"))
        assertContentEquals(doubleArrayOf(255.0, 0.0, 128.0), attribute.value("array") as DoubleArray)
    }
}

package com.aitorgf.threekt.animation

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.objects.Group
import kotlin.test.*

class PropertyBindingTest {
    @Test
    fun parsesTrackNames() {
        assertEquals(PropertyBinding.ParsedPath(null, null, null, "position", null), PropertyBinding.parseTrackName(".position"))
        assertEquals(PropertyBinding.ParsedPath("nodeName", null, null, "property", "accessor"), PropertyBinding.parseTrackName("nodeName.property[accessor]"))
        assertEquals(PropertyBinding.ParsedPath("nodeName", "material", null, "opacity", null), PropertyBinding.parseTrackName("nodeName.material.opacity"))
        assertEquals(PropertyBinding.ParsedPath("node.name", "material", null, "color", "r"), PropertyBinding.parseTrackName("node.name.material.color[r]"))
        assertEquals(PropertyBinding.ParsedPath("uuid", "objectName", "2", "propertyName", "x"), PropertyBinding.parseTrackName("uuid.objectName[2].propertyName[x]"))
        assertEquals(PropertyBinding.ParsedPath("nodeName", null, null, "property", "1"), PropertyBinding.parseTrackName("parentName/parentName/nodeName.property[1]"))
        assertEquals(PropertyBinding.ParsedPath(null, "bone", "Armature.DEF_cog", "position", null), PropertyBinding.parseTrackName(".bone[Armature.DEF_cog].position"))
        assertEquals(PropertyBinding.ParsedPath("helium_balloon_model", null, null, "position", null), PropertyBinding.parseTrackName("scene:helium_balloon_model:helium_balloon_model.position"))
        assertEquals(PropertyBinding.ParsedPath("Кубик", null, null, "scale", null), PropertyBinding.parseTrackName("Кубик.scale"))
        assertFailsWith<IllegalArgumentException> { PropertyBinding.parseTrackName("nodeName") }
    }

    @Test
    fun sanitizesNodeNames() {
        assertEquals("my_node_name", PropertyBinding.sanitizeNodeName("my node name"))
        assertEquals("abcdef", PropertyBinding.sanitizeNodeName("a[b]c.d:e/f"))
    }

    @Test
    fun findsNodesByNameOrUuid() {
        val root = Group().also { it.name = "root" }
        val child = Object3D().also { it.name = "child" }
        val grandchild = Object3D().also { it.name = "grandchild" }
        root.add(child)
        child.add(grandchild)
        assertSame(root, PropertyBinding.findNode(root, null))
        assertSame(root, PropertyBinding.findNode(root, "root"))
        assertSame(grandchild, PropertyBinding.findNode(root, "grandchild"))
        assertSame(child, PropertyBinding.findNode(root, child.uuid))
        assertNull(PropertyBinding.findNode(root, "missing"))
    }

    @Test
    fun readsAndWritesThroughTheBuffer() {
        val root = Object3D()
        val binding = PropertyBinding(root, ".position")
        root.position.set(1.0, 2.0, 3.0)
        val buffer = DoubleArray(4)
        binding.getValue(buffer, 1)
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), buffer.toList())
        binding.setValue(doubleArrayOf(4.0, 5.0, 6.0), 0)
        assertEquals(4.0, root.position.x)
        assertEquals(6.0, root.position.z)
        val missing = PropertyBinding(root, ".nothing")
        missing.setValue(buffer, 0)
        assertNull(missing.resolvedProperty)
    }
}

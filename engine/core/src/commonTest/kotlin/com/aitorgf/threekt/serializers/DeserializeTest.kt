package com.aitorgf.threekt.serializers

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.core.Uint16BufferAttribute
import com.aitorgf.threekt.lights.DirectionalLight
import com.aitorgf.threekt.lights.SpotLight
import com.aitorgf.threekt.materials.*
import com.aitorgf.threekt.math.*
import com.aitorgf.threekt.objects.*
import com.aitorgf.threekt.scenes.FogExp2
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.CubeTexture
import com.aitorgf.threekt.textures.Uint8DataTexture
import com.aitorgf.threekt.textures.Wrapping
import kotlin.math.abs
import kotlin.test.*

class DeserializeTest {
    /** Compares two trees through their binary form, reporting the path of the first difference. */
    private fun assertSameTree(expected: SerializedNode, actual: SerializedNode, path: String = expected.name) {
        assertEquals(expected.name, actual.name, path)
        when (expected) {
            is ObjectNode -> {
                val children = assertIs<ObjectNode>(actual, path).children
                assertEquals(expected.children.map { it.name }, children.map { it.name }, path)
                expected.children.zip(children).forEachIndexed { index, (e, a) ->
                    assertSameTree(e, a, "$path/${e.name}[$index]")
                }
            }
            is ValueNode<*> -> assertContentEquals(expected.binary(), actual.binary(), path)
        }
    }

    private fun texture(seed: Int) = Uint8DataTexture(ByteArray(2 * 2 * 4) { (it * seed).toByte() }, 2, 2)

    private fun geometry(): BufferGeometry {
        val geometry = BufferGeometry()
        geometry.setAttribute("position", Float32BufferAttribute(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1.5f, 0f), 3))
        geometry.setIndex(Uint16BufferAttribute(shortArrayOf(0, 1, 2), 1))
        geometry.morphAttributes["position"] = listOf(Float32BufferAttribute(FloatArray(9) { it * 0.25f }, 3))
        geometry.addGroup(0, 3, 1)
        geometry.setDrawRange(0, 3)
        return geometry
    }

    /** Builds a scene that uses every kind of property that serialize() writes. */
    private fun scene(): Scene {
        val scene = Scene()
        scene.name = "world"
        scene.background = Color(0.1, 0.2, 0.3)
        scene.fog = FogExp2(Color(0.5, 0.5, 0.5), 0.01)
        scene.environment = CubeTexture(Array(6) { texture(it + 1) })
        scene.environmentRotation.set(0.1, 0.2, 0.3, Euler.Order.ZXY)

        val physical = MeshPhysicalMaterial(Color(1.0, 0.5, 0.0))
        physical.map = texture(3).also { it.wrapS = Wrapping.Repeat; it.offset.set(0.25, 0.5) }
        physical.side = Side.Double
        physical.shadowSide = Side.Back
        physical.clippingPlanes = arrayOf(Plane(Vector3(0.0, 1.0, 0.0), 2.0))
        val mesh = Mesh(geometry(), arrayOf<Material>(MeshBasicMaterial(0x00ff00), physical))
        mesh.name = "mesh"
        mesh.position.set(1.0, 2.0, 3.0)
        mesh.rotation.set(0.3, 0.2, 0.1)
        mesh.scale.set(2.0, 2.0, 2.0)
        mesh.pivot = Vector3(0.5, -1.0, 0.25)
        mesh.updateMatrix()
        mesh.morphTargetInfluences!![0] = 0.75
        mesh.layers.mask = 5
        mesh.castShadow = true
        scene.add(mesh)

        val group = Group()
        group.add(LineSegments(geometry(), LineDashedMaterial(Color(0.0, 0.0, 1.0)).also { it.dashSize = 4.0 }))
        group.add(Points(geometry(), PointsMaterial().also { it.size = 3.0 }))
        group.add(Sprite(SpriteMaterial().also { it.rotation = 0.5 }).also { it.center.set(0.25, 0.75) })
        val instanced = InstancedMesh(geometry(), MeshBasicMaterial(), 2)
        instanced.setMatrixAt(1, Matrix4().makeTranslation(1.0, 2.0, 3.0))
        instanced.setColorAt(0, Color(1.0, 0.0, 0.0))
        instanced.count = 1
        group.add(instanced)
        scene.add(group)

        val camera = PerspectiveCamera(60.0, 1.5, 0.5, 100.0)
        camera.setViewOffset(200, 100, 10, 20, 50, 40)
        camera.zoom = 2.0
        camera.updateMatrix()
        scene.add(camera)

        val target = Object3D()
        target.name = "target"
        scene.add(target)
        val light = DirectionalLight(Color(1.0, 0.9, 0.8), 2.0)
        light.target = target
        light.shadow.bias = -0.001
        light.shadow.mapSize.set(1024.0, 2048.0)
        scene.add(light)
        scene.add(SpotLight().also { it.angle = 0.4 })
        scene.updateMatrixWorld()
        return scene
    }

    @Test
    fun restoresANewSceneToTheSameTree() {
        val original = scene().serialize()

        val restored = Scene()
        restored.deserialize(original)

        assertSameTree(original, restored.serialize())
    }

    @Test
    fun restoresFromTheBinaryForm() {
        val original = scene().serialize()

        val restored = Scene()
        restored.deserialize(SerializedNode.fromBinary(original.binary()))

        assertSameTree(original, restored.serialize())
    }

    @Test
    fun restoresInPlaceAndKeepsReferredObjects() {
        val scene = scene()
        val mesh = scene.children[0] as Mesh
        val geometry = mesh.geometry
        val material = mesh.materials!![1] as MeshPhysicalMaterial
        val map = material.map
        val node = scene.serialize()

        mesh.position.set(9.0, 9.0, 9.0)
        mesh.geometry.setDrawRange(1, 1)
        material.color.set(0.0, 0.0, 0.0)
        material.clippingPlanes = null
        map!!.offset.set(0.0, 0.0)
        scene.fog = null
        scene.remove(scene.children.last())
        scene.deserialize(node)

        assertSame(mesh, scene.children[0])
        assertSame(geometry, mesh.geometry)
        assertSame(material, mesh.materials!![1])
        assertSame(map, material.map)
        assertEquals(1.0, mesh.position.x, 1e-9)
        assertEquals(0.5, material.color.g)
        assertEquals(2.0, material.clippingPlanes!!.single().constant)
        assertEquals(0.25, map.offset.x)
        assertIs<FogExp2>(scene.fog)
        assertIs<SpotLight>(scene.children.last())
        assertSameTree(node, scene.serialize())
    }

    @Test
    fun undoesThePivotOffsetOfTheMatrix() {
        val mesh = scene().children[0] as Mesh

        val restored = Mesh()
        restored.deserialize(mesh.serialize())

        for ((expected, actual) in listOf(mesh.position to restored.position, mesh.scale to restored.scale)) {
            assertTrue(abs(expected.x - actual.x) + abs(expected.y - actual.y) + abs(expected.z - actual.z) < 1e-9)
        }
        assertEquals(mesh.rotation.x, restored.rotation.x, 1e-9)
    }

    @Test
    fun resolvesLightTargetsInTheRestoredTree() {
        val restored = Scene()
        restored.deserialize(scene().serialize())

        val light = restored.children.filterIsInstance<DirectionalLight>().single()
        assertSame(restored.getObjectByName("target"), light.target)
    }

    @Test
    fun clearsMissingObjectPropertiesAndKeepsMissingValues() {
        val material = MeshBasicMaterial(0xff0000, texture(1))
        material.opacity = 0.5

        material.deserialize(ObjectNode("MeshBasicMaterial", listOf(ValueNode("transparent", true))))

        assertNull(material.map)
        assertEquals(0.5, material.opacity)
        assertEquals(true, material.transparent)
    }

    @Test
    fun replacesObjectsOfUnregisteredClassesWithObject3D() {
        val node = Group().serialize().append(
            ObjectNode.property("children", ObjectNode("CustomThing", listOf(ValueNode("name", "custom")))),
        )

        val group = Group()
        group.deserialize(node)

        assertEquals("Object3D", group.children.single()::class.simpleName)
        assertEquals("custom", group.children.single().name)
    }

    @Test
    fun usesRegisteredFactories() {
        SerializableTypes.register("Tagged") { Mesh(BufferGeometry(), PointsMaterial()) }
        val node = Group().serialize().append(ObjectNode.property("children", ObjectNode("Tagged", emptyList())))

        val group = Group()
        group.deserialize(node)

        assertIs<PointsMaterial>((group.children.single() as Mesh).material)
    }

    @Test
    fun rejectsTreesThatCannotBeRestored() {
        val mesh = Mesh()
        val unknownMaterial = mesh.serialize().children.filterNot { it.name == "material" } +
            ObjectNode("material", listOf(ObjectNode("CustomMaterial", emptyList())))

        assertFailsWith<IllegalArgumentException> { mesh.deserialize(ObjectNode("Mesh", unknownMaterial)) }
        assertFailsWith<IllegalArgumentException> { mesh.deserialize(ValueNode("Mesh", 1)) }
        val attribute = Float32BufferAttribute(FloatArray(3), 3)
        assertFailsWith<IllegalArgumentException> {
            attribute.deserialize(Float32BufferAttribute(FloatArray(6), 3).serialize())
        }
        assertFailsWith<IllegalArgumentException> { texture(1).deserialize(Uint8DataTexture(ByteArray(4), 1, 1).serialize()) }
    }
}

package com.aitorgf.threekt.loaders.gltf

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.materials.MeshPhysicalMaterial
import com.aitorgf.threekt.objects.Mesh
import kotlin.test.*

class GLTFLoaderTest {
    @Test
    fun loadsExternalInterleavedAndSparseAttributesIntoScene() {
        val json = """
            {
              "asset":{"version":"2.0"},
              "buffers":[{"uri":"data.bin","byteLength":64}],
              "bufferViews":[
                {"buffer":0,"byteLength":48,"byteStride":16},
                {"buffer":0,"byteOffset":48,"byteLength":1},
                {"buffer":0,"byteOffset":52,"byteLength":12}
              ],
              "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3",
                "sparse":{"count":1,"indices":{"bufferView":1,"componentType":5121},"values":{"bufferView":2}}}],
              "materials":[{"pbrMetallicRoughness":{"metallicFactor":0.1},
                "extensions":{"KHR_materials_transmission":{"transmissionFactor":0.6}}}],
              "meshes":[{"primitives":[{"attributes":{"POSITION":0},"material":0}]}],
              "nodes":[{"mesh":0,"translation":[3,2,1],"name":"triangle"}],
              "scenes":[{"nodes":[0]}]
            }
        """.trimIndent().encodeToByteArray()
        val bytes = ByteArray(64)
        bytes.putFloat(16, 1f)
        bytes[48] = 2
        bytes.putFloat(56, 2f)
        val loader = GLTFLoader()
        assertContentEquals(arrayOf("data.bin"), loader.getResourceUris(json))
        val gltf = loader.parse(json, arrayOf(GLTFResource("data.bin", bytes)))
        val mesh = gltf.scene.children.single() as Mesh
        assertEquals("triangle", mesh.name)
        assertEquals(3.0, mesh.position.x)
        val positions = mesh.geometry.getAttribute("position")!!
        assertEquals(1.0, positions.getX(1))
        assertEquals(2.0, positions.getY(2))
        assertEquals(0.6, (mesh.material as MeshPhysicalMaterial).transmission)
        assertSame(mesh.geometry, gltf.loadGeometry(0))
    }

    @Test
    fun convertsCubicSplineDerivativesToAnimationControlPoints() {
        val bytes = ByteArray(80)
        bytes.putFloat(4, 2f)
        bytes.putFloat(8 + 6 * 4, 3f) // outgoing derivative of x at the first key
        bytes.putFloat(8 + 12 * 4, 2f) // x at the second key
        val json = """
            {
              "asset":{"version":"2.0"},
              "buffers":[{"uri":"motion.bin","byteLength":80}],
              "bufferViews":[{"buffer":0,"byteLength":8},{"buffer":0,"byteOffset":8,"byteLength":72}],
              "accessors":[
                {"bufferView":0,"componentType":5126,"count":2,"type":"SCALAR"},
                {"bufferView":1,"componentType":5126,"count":6,"type":"VEC3"}
              ],
              "nodes":[{"name":"animated"}],
              "scenes":[{"nodes":[0]}],
              "animations":[{"samplers":[{"input":0,"output":1,"interpolation":"CUBICSPLINE"}],
                "channels":[{"sampler":0,"target":{"node":0,"path":"translation"}}]}]
            }
        """.trimIndent().encodeToByteArray()
        val gltf = GLTFLoader().parse(json, arrayOf(GLTFResource("motion.bin", bytes)))
        val track = gltf.animations.single().tracks.single()
        assertEquals("${gltf.scene.children.single().uuid}.position", track.name)
        assertEquals(1.75, track.createInterpolant().evaluate(1.0)[0], 1e-10)
    }

    @Test
    fun passesCompressedPrimitiveBytesAndAttributeIdsToDraco() {
        val json = """
            {
              "asset":{"version":"2.0"},
              "extensionsUsed":["KHR_draco_mesh_compression"],
              "buffers":[{"uri":"data:application/octet-stream,%01%02%03","byteLength":3}],
              "bufferViews":[{"buffer":0,"byteLength":3}],
              "accessors":[{"componentType":5126,"count":3,"type":"VEC3"},
                {"componentType":5121,"normalized":true,"count":3,"type":"VEC3"}],
              "meshes":[{"primitives":[{"attributes":{"POSITION":0,"COLOR_0":1},"extensions":{
                "KHR_draco_mesh_compression":{"bufferView":0,"attributes":{"POSITION":17,"COLOR_0":21}}
              }}]}]
            }
        """.trimIndent().encodeToByteArray()
        assertFailsWith<IllegalArgumentException> { GLTFLoader().parse(json).loadGeometry(0) }
        val draco = DRACOLoader(DracoDecoder { bytes, ids, names ->
            assertContentEquals(byteArrayOf(1, 2, 3), bytes)
            assertContentEquals(intArrayOf(17, 21), ids)
            assertContentEquals(arrayOf("position", "color"), names)
            BufferGeometry()
                .setAttribute("position", Float32BufferAttribute(
                    floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f), 3,
                ))
                .setAttribute("color", Float32BufferAttribute(
                    floatArrayOf(255f, 0f, 0f, 0f, 127f, 0f, 0f, 0f, 255f), 3,
                ))
        })
        val gltf = GLTFLoader().setDRACOLoader(draco).parse(json)
        assertTrue(gltf.usesDraco)
        assertEquals(3, gltf.loadGeometry(0).getAttribute("position")!!.count)
        assertEquals(127.0 / 255, gltf.loadGeometry(0).getAttribute("color")!!.getY(1))
    }

    private fun ByteArray.putFloat(offset: Int, value: Float) {
        val bits = value.toBits()
        for (i in 0..3) this[offset + i] = (bits ushr (i * 8)).toByte()
    }
}

package com.aitorgf.threekt.loaders.threeds

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.materials.Blending
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.materials.MeshPhongMaterial
import com.aitorgf.threekt.materials.Side
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.objects.Group
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/**
 * Reads the static triangle meshes and Phong materials in a 3DS file.
 * Threekt takes bytes directly and resolves named external maps through [parse]'s callback.
 * Keyframer chunks, lights and cameras are not parsed.
 */
@JsExport
class TDSLoader {
    /** Builds a new group. The optional [loadTexture] callback resolves each external texture name. */
    fun parse(data: ByteArray, loadTexture: ((String) -> Texture?)? = null): Group {
        val root = Chunk.root(data)
        require(root.id in listOf(0x4d4d, 0x3daa, 0xc23d)) { "Invalid 3DS signature." }
        val group = Group()
        val materials = mutableMapOf<String, MeshPhongMaterial>()
        val objects = mutableListOf<Chunk>()
        for (main in root.children()) {
            if (main.id != 0x3d3d) continue
            for (chunk in main.children()) when (chunk.id) {
                0x0100 -> group.scale.setScalar(chunk.float())
                0xafff -> {
                    val (name, material) = readMaterial(chunk, loadTexture)
                    materials[name] = material
                }
                0x4000 -> objects.add(chunk)
            }
        }
        for (item in objects) {
            val name = item.string()
            for (chunk in item.children()) {
                if (chunk.id == 0x4100) group.add(readMesh(chunk, materials).apply { this.name = name })
            }
        }
        return group
    }

    private fun readMaterial(chunk: Chunk, loadTexture: ((String) -> Texture?)?): Pair<String, MeshPhongMaterial> {
        val material = MeshPhongMaterial()
        var name = ""
        for (entry in chunk.children()) when (entry.id) {
            0xa000 -> name = entry.string()
            0xa085 -> material.wireframe = true
            0xa081 -> material.side = Side.Double
            0xa083 -> material.blending = Blending.Additive
            0xa020 -> readColor(entry, material.color)
            0xa030 -> readColor(entry, material.specular)
            0xa040 -> material.shininess = readPercentage(entry) * 100
            0xa050 -> {
                material.opacity = 1 - readPercentage(entry)
                material.transparent = material.opacity < 1
            }
            0xa200 -> material.map = readMap(entry, loadTexture)
            0xa230 -> material.bumpMap = readMap(entry, loadTexture)
            0xa210 -> material.alphaMap = readMap(entry, loadTexture)
            0xa204 -> material.specularMap = readMap(entry, loadTexture)
        }
        return name to material
    }

    private fun readColor(chunk: Chunk, target: Color) {
        val color = chunk.child()
        when (color.id) {
            0x0011, 0x0012 -> target.setRGB(color.byte() / 255.0, color.byte() / 255.0, color.byte() / 255.0)
            0x0010, 0x0013 -> target.setRGB(color.float(), color.float(), color.float())
        }
    }

    private fun readPercentage(chunk: Chunk): Double {
        val value = chunk.child()
        return when (value.id) {
            0x0030 -> value.word().toShort() / 100.0
            0x0031 -> value.float()
            else -> 0.0
        }
    }

    private fun readMap(chunk: Chunk, resolve: ((String) -> Texture?)?): Texture? {
        var texture: Texture? = null
        var offsetX = 0.0
        var offsetY = 0.0
        var repeatX = 1.0
        var repeatY = 1.0
        for (entry in chunk.children()) when (entry.id) {
            0xa300 -> texture = resolve?.invoke(entry.string())
            0xa358 -> offsetX = entry.float()
            0xa35a -> offsetY = entry.float()
            0xa354 -> repeatX = entry.float()
            0xa356 -> repeatY = entry.float()
        }
        texture?.offset?.set(offsetX, offsetY)
        texture?.repeat?.set(repeatX, repeatY)
        return texture
    }

    private fun readMesh(chunk: Chunk, materials: Map<String, MeshPhongMaterial>): Mesh {
        val geometry = BufferGeometry()
        val mesh = Mesh(geometry, MeshPhongMaterial())
        var transform: Matrix4? = null
        for (entry in chunk.children()) when (entry.id) {
            0x4110 -> geometry.setAttribute("position", Float32BufferAttribute(FloatArray(entry.word() * 3) { entry.float().toFloat() }, 3))
            0x4140 -> geometry.setAttribute("uv", Float32BufferAttribute(FloatArray(entry.word() * 2) { entry.float().toFloat() }, 2))
            0x4120 -> readFaceArray(entry, mesh, materials)
            0x4160 -> {
                val m = DoubleArray(12) { entry.float() }
                transform = Matrix4().set(
                    m[0], m[6], m[3], m[9],
                    m[2], m[8], m[5], m[11],
                    m[1], m[7], m[4], m[10],
                    0.0, 0.0, 0.0, 1.0,
                )
            }
        }
        val positions = requireNotNull(geometry.getAttribute("position"))
        val indices = geometry.index
        if (indices != null) for (i in 0 until indices.count) {
            require(indices.getX(i) in 0.0..<positions.count.toDouble()) { "Invalid 3DS vertex index." }
        }
        if (transform != null) {
            geometry.applyMatrix4(Matrix4().copy(transform).invert())
            transform.decompose(mesh.position, mesh.quaternion, mesh.scale)
        }
        geometry.computeVertexNormals()
        return mesh
    }

    private fun readFaceArray(chunk: Chunk, mesh: Mesh, materials: Map<String, MeshPhongMaterial>) {
        val count = chunk.word()
        val index = IntArray(count * 3)
        for (i in 0 until count) {
            for (j in 0..2) index[i * 3 + j] = chunk.word()
            chunk.word() // Visibility flags.
        }
        val reordered = ArrayList<Int>(index.size)
        val used = BooleanArray(count)
        val meshMaterials = mutableListOf<Material>()
        fun group(material: Material, faces: IntArray) {
            val start = reordered.size
            for (face in faces) {
                require(face in 0 until count && !used[face]) { "Invalid 3DS material face index." }
                used[face] = true
                for (j in 0..2) reordered.add(index[face * 3 + j])
            }
            mesh.geometry.addGroup(start, reordered.size - start, meshMaterials.size)
            meshMaterials.add(material)
        }
        for (entry in chunk.children()) if (entry.id == 0x4130) {
            val material = materials[entry.string()] ?: mesh.material
            group(material, IntArray(entry.word()) { entry.word() })
        }
        if (meshMaterials.isEmpty()) mesh.geometry.setIndex(index)
        else {
            val remaining = used.indices.filter { !used[it] }.toIntArray()
            if (remaining.isNotEmpty()) group(mesh.material, remaining)
            mesh.geometry.setIndex(reordered.toIntArray())
            if (meshMaterials.size == 1) mesh.material = meshMaterials[0]
            else mesh.materials = meshMaterials.toTypedArray()
        }
    }
}

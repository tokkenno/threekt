package com.aitorgf.threekt.loaders.animation

import com.aitorgf.threekt.animation.AnimationClip
import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import kotlin.js.JsExport

/**
 * Parses Quake II MD2 models, converting coordinates to Y up and expanding the triangle's
 * separate vertex and UV indices into buffer attributes.
 *
 * Threekt takes bytes directly and returns [MD2Model] because engine geometry does not depend on animation.
 * Invalid data throws [IllegalArgumentException].
 */
@JsExport
class MD2Loader {
    /** Reads the geometry and ten-frame-per-second clips from [data]. */
    fun parse(data: ByteArray): MD2Model {
        val reader = BinaryReader(data, littleEndian = true)
        val header = IntArray(17) { reader.int() }
        require(header[0] == 844121161 && header[1] == 8) { "MD2Loader: Invalid MD2 header." }
        val skinWidth = header[2]
        val skinHeight = header[3]
        val frameSize = header[4]
        val vertexCount = header[6]
        val uvCount = header[7]
        val triangleCount = header[8]
        val frameCount = header[10]
        val uvOffset = header[12]
        val triangleOffset = header[13]
        val frameOffset = header[14]
        val end = header[16]
        require(skinWidth > 0 && skinHeight > 0 && vertexCount > 0 && uvCount > 0 &&
            triangleCount > 0 && frameCount > 0 && end in 68..data.size
        ) { "MD2Loader: Invalid dimensions or counts." }
        require(frameSize >= 40L + vertexCount * 4L &&
            frameOffset >= 68 && frameOffset + frameCount * frameSize.toLong() <= end &&
            uvOffset >= 68 && uvOffset + uvCount * 4L <= end &&
            triangleOffset >= 68 && triangleOffset + triangleCount * 12L <= end
        ) { "MD2Loader: Truncated data." }

        reader.offset = uvOffset
        val coordinates = FloatArray(uvCount * 2)
        for (i in 0 until uvCount) {
            coordinates[i * 2] = reader.int(2).toShort().toFloat() / skinWidth
            coordinates[i * 2 + 1] = 1f - reader.int(2).toShort().toFloat() / skinHeight
        }
        reader.offset = triangleOffset
        val indices = IntArray(triangleCount * 3)
        val uvs = FloatArray(indices.size * 2)
        for (triangle in 0 until triangleCount) {
            for (corner in 0..2) {
                val index = reader.int(2)
                require(index < vertexCount) { "MD2Loader: Invalid vertex index." }
                indices[triangle * 3 + corner] = index
            }
            for (corner in 0..2) {
                val index = reader.int(2)
                require(index < uvCount) { "MD2Loader: Invalid UV index." }
                coordinates.copyInto(uvs, (triangle * 3 + corner) * 2, index * 2, index * 2 + 2)
            }
        }

        val morphPositions = ArrayList<BufferAttribute>(frameCount)
        val morphNormals = ArrayList<BufferAttribute>(frameCount)
        val sourcePositions = FloatArray(vertexCount * 3)
        val sourceNormals = FloatArray(vertexCount * 3)
        fun expand(values: FloatArray, name: String): BufferAttribute {
            val expanded = FloatArray(indices.size * 3)
            for ((i, index) in indices.withIndex()) {
                values.copyInto(expanded, i * 3, index * 3, index * 3 + 3)
            }
            return Float32BufferAttribute(expanded, 3).also { it.name = name }
        }
        for (frame in 0 until frameCount) {
            reader.offset = frameOffset + frame * frameSize
            val scale = FloatArray(3) { reader.float() }
            val translation = FloatArray(3) { reader.float() }
            val nameBytes = ByteArray(16) { reader.unsignedByte().toByte() }
            val zero = nameBytes.indexOf(0)
            val name = nameBytes.decodeToString(endIndex = if (zero == -1) 16 else zero)
            for (vertex in 0 until vertexCount) {
                val i = vertex * 3
                sourcePositions[i] = reader.unsignedByte() * scale[0] + translation[0]
                sourcePositions[i + 2] = reader.unsignedByte() * scale[1] + translation[1]
                sourcePositions[i + 1] = reader.unsignedByte() * scale[2] + translation[2]
                val normal = reader.unsignedByte() * 3
                require(normal < normalData.size) { "MD2Loader: Invalid normal index." }
                sourceNormals[i] = normalData[normal]
                sourceNormals[i + 1] = normalData[normal + 2]
                sourceNormals[i + 2] = normalData[normal + 1]
            }
            morphPositions.add(expand(sourcePositions, name))
            morphNormals.add(expand(sourceNormals, name))
        }
        val positions = morphPositions.toTypedArray()
        val normals = morphNormals.toTypedArray()
        val geometry = BufferGeometry()
        geometry.setAttribute("position", positions[0].clone())
        geometry.setAttribute("normal", normals[0].clone())
        geometry.setAttribute("uv", Float32BufferAttribute(uvs, 2))
        geometry.setMorphAttribute("position", positions)
        geometry.setMorphAttribute("normal", normals)
        return MD2Model(geometry, AnimationClip.createClipsFromMorphTargetSequences(positions, 10.0, false))
    }
}

// Quake II normal lookup, in the order stored in MD2 vertices.
private val normalData = floatArrayOf(
    -0.525731f, 0.000000f, 0.850651f, -0.442863f, 0.238856f, 0.864188f, -0.295242f, 0.000000f, 0.955423f,
    -0.309017f, 0.500000f, 0.809017f, -0.162460f, 0.262866f, 0.951056f, 0.000000f, 0.000000f, 1.000000f,
    0.000000f, 0.850651f, 0.525731f, -0.147621f, 0.716567f, 0.681718f, 0.147621f, 0.716567f, 0.681718f,
    0.000000f, 0.525731f, 0.850651f, 0.309017f, 0.500000f, 0.809017f, 0.525731f, 0.000000f, 0.850651f,
    0.295242f, 0.000000f, 0.955423f, 0.442863f, 0.238856f, 0.864188f, 0.162460f, 0.262866f, 0.951056f,
    -0.681718f, 0.147621f, 0.716567f, -0.809017f, 0.309017f, 0.500000f, -0.587785f, 0.425325f, 0.688191f,
    -0.850651f, 0.525731f, 0.000000f, -0.864188f, 0.442863f, 0.238856f, -0.716567f, 0.681718f, 0.147621f,
    -0.688191f, 0.587785f, 0.425325f, -0.500000f, 0.809017f, 0.309017f, -0.238856f, 0.864188f, 0.442863f,
    -0.425325f, 0.688191f, 0.587785f, -0.716567f, 0.681718f, -0.147621f, -0.500000f, 0.809017f, -0.309017f,
    -0.525731f, 0.850651f, 0.000000f, 0.000000f, 0.850651f, -0.525731f, -0.238856f, 0.864188f, -0.442863f,
    0.000000f, 0.955423f, -0.295242f, -0.262866f, 0.951056f, -0.162460f, 0.000000f, 1.000000f, 0.000000f,
    0.000000f, 0.955423f, 0.295242f, -0.262866f, 0.951056f, 0.162460f, 0.238856f, 0.864188f, 0.442863f,
    0.262866f, 0.951056f, 0.162460f, 0.500000f, 0.809017f, 0.309017f, 0.238856f, 0.864188f, -0.442863f,
    0.262866f, 0.951056f, -0.162460f, 0.500000f, 0.809017f, -0.309017f, 0.850651f, 0.525731f, 0.000000f,
    0.716567f, 0.681718f, 0.147621f, 0.716567f, 0.681718f, -0.147621f, 0.525731f, 0.850651f, 0.000000f,
    0.425325f, 0.688191f, 0.587785f, 0.864188f, 0.442863f, 0.238856f, 0.688191f, 0.587785f, 0.425325f,
    0.809017f, 0.309017f, 0.500000f, 0.681718f, 0.147621f, 0.716567f, 0.587785f, 0.425325f, 0.688191f,
    0.955423f, 0.295242f, 0.000000f, 1.000000f, 0.000000f, 0.000000f, 0.951056f, 0.162460f, 0.262866f,
    0.850651f, -0.525731f, 0.000000f, 0.955423f, -0.295242f, 0.000000f, 0.864188f, -0.442863f, 0.238856f,
    0.951056f, -0.162460f, 0.262866f, 0.809017f, -0.309017f, 0.500000f, 0.681718f, -0.147621f, 0.716567f,
    0.850651f, 0.000000f, 0.525731f, 0.864188f, 0.442863f, -0.238856f, 0.809017f, 0.309017f, -0.500000f,
    0.951056f, 0.162460f, -0.262866f, 0.525731f, 0.000000f, -0.850651f, 0.681718f, 0.147621f, -0.716567f,
    0.681718f, -0.147621f, -0.716567f, 0.850651f, 0.000000f, -0.525731f, 0.809017f, -0.309017f, -0.500000f,
    0.864188f, -0.442863f, -0.238856f, 0.951056f, -0.162460f, -0.262866f, 0.147621f, 0.716567f, -0.681718f,
    0.309017f, 0.500000f, -0.809017f, 0.425325f, 0.688191f, -0.587785f, 0.442863f, 0.238856f, -0.864188f,
    0.587785f, 0.425325f, -0.688191f, 0.688191f, 0.587785f, -0.425325f, -0.147621f, 0.716567f, -0.681718f,
    -0.309017f, 0.500000f, -0.809017f, 0.000000f, 0.525731f, -0.850651f, -0.525731f, 0.000000f, -0.850651f,
    -0.442863f, 0.238856f, -0.864188f, -0.295242f, 0.000000f, -0.955423f, -0.162460f, 0.262866f, -0.951056f,
    0.000000f, 0.000000f, -1.000000f, 0.295242f, 0.000000f, -0.955423f, 0.162460f, 0.262866f, -0.951056f,
    -0.442863f, -0.238856f, -0.864188f, -0.309017f, -0.500000f, -0.809017f, -0.162460f, -0.262866f, -0.951056f,
    0.000000f, -0.850651f, -0.525731f, -0.147621f, -0.716567f, -0.681718f, 0.147621f, -0.716567f, -0.681718f,
    0.000000f, -0.525731f, -0.850651f, 0.309017f, -0.500000f, -0.809017f, 0.442863f, -0.238856f, -0.864188f,
    0.162460f, -0.262866f, -0.951056f, 0.238856f, -0.864188f, -0.442863f, 0.500000f, -0.809017f, -0.309017f,
    0.425325f, -0.688191f, -0.587785f, 0.716567f, -0.681718f, -0.147621f, 0.688191f, -0.587785f, -0.425325f,
    0.587785f, -0.425325f, -0.688191f, 0.000000f, -0.955423f, -0.295242f, 0.000000f, -1.000000f, 0.000000f,
    0.262866f, -0.951056f, -0.162460f, 0.000000f, -0.850651f, 0.525731f, 0.000000f, -0.955423f, 0.295242f,
    0.238856f, -0.864188f, 0.442863f, 0.262866f, -0.951056f, 0.162460f, 0.500000f, -0.809017f, 0.309017f,
    0.716567f, -0.681718f, 0.147621f, 0.525731f, -0.850651f, 0.000000f, -0.238856f, -0.864188f, -0.442863f,
    -0.500000f, -0.809017f, -0.309017f, -0.262866f, -0.951056f, -0.162460f, -0.850651f, -0.525731f, 0.000000f,
    -0.716567f, -0.681718f, -0.147621f, -0.716567f, -0.681718f, 0.147621f, -0.525731f, -0.850651f, 0.000000f,
    -0.500000f, -0.809017f, 0.309017f, -0.238856f, -0.864188f, 0.442863f, -0.262866f, -0.951056f, 0.162460f,
    -0.864188f, -0.442863f, 0.238856f, -0.809017f, -0.309017f, 0.500000f, -0.688191f, -0.587785f, 0.425325f,
    -0.681718f, -0.147621f, 0.716567f, -0.442863f, -0.238856f, 0.864188f, -0.587785f, -0.425325f, 0.688191f,
    -0.309017f, -0.500000f, 0.809017f, -0.147621f, -0.716567f, 0.681718f, -0.425325f, -0.688191f, 0.587785f,
    -0.162460f, -0.262866f, 0.951056f, 0.442863f, -0.238856f, 0.864188f, 0.162460f, -0.262866f, 0.951056f,
    0.309017f, -0.500000f, 0.809017f, 0.147621f, -0.716567f, 0.681718f, 0.000000f, -0.525731f, 0.850651f,
    0.425325f, -0.688191f, 0.587785f, 0.587785f, -0.425325f, 0.688191f, 0.688191f, -0.587785f, 0.425325f,
    -0.955423f, 0.295242f, 0.000000f, -0.951056f, 0.162460f, 0.262866f, -1.000000f, 0.000000f, 0.000000f,
    -0.850651f, 0.000000f, 0.525731f, -0.955423f, -0.295242f, 0.000000f, -0.951056f, -0.162460f, 0.262866f,
    -0.864188f, 0.442863f, -0.238856f, -0.951056f, 0.162460f, -0.262866f, -0.809017f, 0.309017f, -0.500000f,
    -0.864188f, -0.442863f, -0.238856f, -0.951056f, -0.162460f, -0.262866f, -0.809017f, -0.309017f, -0.500000f,
    -0.681718f, 0.147621f, -0.716567f, -0.681718f, -0.147621f, -0.716567f, -0.850651f, 0.000000f, -0.525731f,
    -0.688191f, 0.587785f, -0.425325f, -0.587785f, 0.425325f, -0.688191f, -0.425325f, 0.688191f, -0.587785f,
    -0.425325f, -0.688191f, -0.587785f, -0.587785f, -0.425325f, -0.688191f, -0.688191f, -0.587785f, -0.425325f,
)

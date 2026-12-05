package com.aitorgf.threekt.textures

import com.aitorgf.threekt.objects.Bone
import com.aitorgf.threekt.objects.Skeleton
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.test.*

class DataTextureTest {
    private fun roundTrip(texture: DataTexture): DataTexture {
        val node = ObjectNode.of(SerializedNode.fromBinary(texture.serialize().binary()))
        return (SerializableTypes.create(node) as DataTexture).also { it.deserialize(node) }
    }

    @Test
    fun checksTheSizeOfTheData() {
        assertFailsWith<IllegalArgumentException> { Uint8DataTexture(ByteArray(4), 2, 1) }
        assertFailsWith<IllegalArgumentException> { Float32DataTexture(FloatArray(3), 2, 2, TextureFormat.Red) }
        val texture = Float32DataTexture(FloatArray(4), 2, 2, TextureFormat.Red)
        assertEquals(TextureDataType.Float, texture.type)
        assertEquals(TextureFilter.Nearest, texture.minFilter)
        assertTrue(!texture.generateMipmaps && !texture.flipY)
    }

    @Test
    fun restoresEveryType() {
        val bytes = assertIs<Uint8DataTexture>(roundTrip(Uint8DataTexture(byteArrayOf(-1, 2), 2, 1, TextureFormat.Red)))
        assertContentEquals(byteArrayOf(-1, 2), bytes.data)
        assertEquals(TextureFormat.Red, bytes.format)
        val halves = assertIs<Float16DataTexture>(roundTrip(Float16DataTexture(shortArrayOf(0x3c00, -1), 1, 1, TextureFormat.RG)))
        assertContentEquals(shortArrayOf(0x3c00, -1), halves.data)
        val floats = assertIs<Float32DataTexture>(roundTrip(Float32DataTexture(floatArrayOf(1.5f, -2f, 0f, 1e6f), 1, 1)))
        assertContentEquals(floatArrayOf(1.5f, -2f, 0f, 1e6f), floats.data)
        val ints = assertIs<Int32DataTexture>(roundTrip(Int32DataTexture(intArrayOf(-7), 1, 1, TextureFormat.RedInteger)))
        assertContentEquals(intArrayOf(-7), ints.data)
        val unsigned = assertIs<Uint32DataTexture>(roundTrip(Uint32DataTexture(intArrayOf(-1, 3), 1, 1, TextureFormat.RGInteger)))
        assertContentEquals(intArrayOf(-1, 3), unsigned.data, "Unsigned values keep their bits.")
        assertEquals(TextureDataType.UnsignedInt, unsigned.type)
    }

    @Test
    fun skeletonsKeepTheirMatricesInTheBoneTexture() {
        val bones = Array(5) { Bone() }
        bones[1].position.x = 2.0
        bones.forEach { it.updateMatrixWorld() }
        val skeleton = Skeleton(bones)
        bones[1].position.x = 3.0
        bones[1].updateMatrixWorld()
        skeleton.update()
        val matrices = skeleton.boneMatrices
        skeleton.computeBoneTexture()
        val texture = skeleton.boneTexture!!
        assertEquals(8, texture.width, "Five bones need 20 texels, so the texture is 8 × 8.")
        assertSame(texture.data, skeleton.boneMatrices)
        assertContentEquals(matrices, skeleton.boneMatrices.copyOf(matrices.size))
        assertEquals(1f, skeleton.boneMatrices[16 + 12], "The second bone moved by one.")
        val version = texture.version
        skeleton.update()
        assertTrue(texture.version > version)
        skeleton.dispose()
        assertNull(skeleton.boneTexture)
    }
}

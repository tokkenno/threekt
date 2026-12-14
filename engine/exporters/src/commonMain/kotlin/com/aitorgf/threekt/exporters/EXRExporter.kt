package com.aitorgf.threekt.exporters

import com.aitorgf.threekt.core.Float16BufferAttribute
import com.aitorgf.threekt.textures.Float32DataTexture
import com.aitorgf.threekt.textures.TextureFormat
import kotlin.js.JsExport

/**
 * Writes an uncompressed OpenEXR scanline image from linear RGBA data.
 * Threekt accepts a [Float32DataTexture]. Read back renderer targets into a texture before exporting.
 */
@JsExport
class EXRExporter {
    /** Exports half floats by default, or full floats with [halfFloat] set to false. */
    fun parse(texture: Float32DataTexture, halfFloat: Boolean = true): ByteArray {
        require(texture.format == TextureFormat.RGBA)
        val width = texture.width
        val height = texture.height
        val sampleBytes = if (halfFloat) 2 else 4
        val header = ArrayList<Byte>()
        fun values(vararg ints: Int): ByteArray = ByteArray(ints.size * 4) { i -> (ints[i / 4] ushr (8 * (i % 4))).toByte() }
        fun string(value: String) = value.encodeToByteArray() + byteArrayOf(0)
        fun attribute(name: String, type: String, data: ByteArray) {
            header.addAll((string(name) + string(type) + values(data.size) + data).asList())
        }

        header.addAll(values(20000630, 2).asList())
        val channels = listOf("A", "B", "G", "R")
        val channelList = ArrayList<Byte>()
        for (name in channels) {
            channelList.addAll((string(name) + values(if (halfFloat) 1 else 2, 0, 1, 1)).asList())
        }
        channelList.add(0)
        attribute("channels", "chlist", channelList.toByteArray())
        attribute("compression", "compression", byteArrayOf(0))
        val window = values(0, 0, width - 1, height - 1)
        attribute("dataWindow", "box2i", window)
        attribute("displayWindow", "box2i", window)
        attribute("lineOrder", "lineOrder", byteArrayOf(0))
        attribute("pixelAspectRatio", "float", values(1f.toRawBits()))
        attribute("screenWindowCenter", "v2f", values(0, 0))
        attribute("screenWindowWidth", "float", values(1f.toRawBits()))
        header.add(0)

        val rowLength = width * sampleBytes * 4
        val size = header.size + height.toLong() * (16L + rowLength)
        require(size <= Int.MAX_VALUE)
        val output = ByteArray(size.toInt())
        header.toByteArray().copyInto(output)
        var rowOffset = header.size + height * 8
        fun writeInt(offset: Int, value: Int, bytes: Int = 4) {
            for (i in 0 until bytes) output[offset + i] = (value ushr (i * 8)).toByte()
        }
        val halfBuffer = if (halfFloat) Float16BufferAttribute(ShortArray(1), 1) else null
        for (y in 0 until height) {
            writeInt(header.size + y * 8, rowOffset)
            writeInt(rowOffset, y)
            writeInt(rowOffset + 4, rowLength)
            var cursor = rowOffset + 8
            for (component in 3 downTo 0) for (x in 0 until width) {
                val value = texture.data[((height - y - 1) * width + x) * 4 + component]
                val bits = if (halfBuffer == null) value.toRawBits() else {
                    halfBuffer.setX(0, value.toDouble())
                    halfBuffer.array[0].toInt()
                }
                writeInt(cursor, bits, sampleBytes)
                cursor += sampleBytes
            }
            rowOffset = cursor
        }
        return output
    }
}

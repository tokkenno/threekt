package com.aitorgf.threekt.loaders.textures

import com.aitorgf.threekt.textures.CompressedMipmap

/** Validated byte ranges in a texture container. */
internal class TextureContainerReader(private val data: ByteArray, private val littleEndian: Boolean = true) {
    var offset = 0

    fun int(at: Int): Int {
        require(at in 0..data.size - 4) { "Truncated texture header." }
        var result = 0
        for (i in 0..3) result = result or ((data[at + i].toInt() and 255) shl (8 * if (littleEndian) i else 3 - i))
        return result
    }

    fun uint16(at: Int): Int {
        require(at in 0..data.size - 2) { "Truncated texture header." }
        return (data[at].toInt() and 255) or ((data[at + 1].toInt() and 255) shl 8)
    }

    fun bytes(length: Int): ByteArray {
        require(length >= 0 && offset in 0..data.size - length) { "Truncated texture payload." }
        return data.copyOfRange(offset, offset + length).also { offset += length }
    }

    fun level(length: Int, width: Int, height: Int): CompressedMipmap = CompressedMipmap(bytes(length), width, height)
}

internal fun fourCC(value: String): Int = value.foldIndexed(0) { i, number, char -> number or (char.code shl (i * 8)) }

internal fun payloadLength(width: Int, height: Int, bytesPerElement: Int): Int {
    val size = width.toLong() * height * bytesPerElement
    require(width > 0 && height > 0 && size in 1..Int.MAX_VALUE)
    return size.toInt()
}

internal fun mipDimension(base: Int, level: Int): Int = maxOf(1, base shr level)

internal fun validateTextureDimensions(width: Int, height: Int, levels: Int) {
    require(width > 0 && height > 0 && levels in 1..(32 - maxOf(width, height).countLeadingZeroBits()))
}


package com.aitorgf.threekt.loaders.threeds

/** A bounded little-endian 3DS chunk, with a cursor into its payload. */
internal class Chunk private constructor(private val data: ByteArray, val id: Int, val end: Int, var cursor: Int) {
    fun children(): Sequence<Chunk> = sequence {
        while (cursor < end) yield(child())
    }

    fun child(): Chunk {
        val start = cursor
        val id = word()
        val size = dword()
        require(size in 6..end - start) { "Invalid 3DS chunk size." }
        val next = Chunk(data, id, start + size, cursor)
        cursor = next.end
        return next
    }

    fun byte(): Int {
        require(cursor < end) { "Truncated 3DS chunk." }
        return data[cursor++].toInt() and 255
    }

    fun word(): Int = byte() or (byte() shl 8)
    fun dword(): Int = word() or (word() shl 16)
    fun float(): Double = Float.fromBits(dword()).toDouble()
    fun string(): String {
        val start = cursor
        while (byte() != 0) Unit
        return data.decodeToString(start, cursor - 1)
    }

    companion object {
        fun root(data: ByteArray): Chunk = Chunk(data, 0, data.size, 0).child()
    }
}

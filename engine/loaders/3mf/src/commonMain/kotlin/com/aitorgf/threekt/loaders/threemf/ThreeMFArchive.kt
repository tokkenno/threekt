package com.aitorgf.threekt.loaders.threemf

/** Reads model parts on demand from the single-disk ZIP package used by 3MF. */
internal class ThreeMFArchive(private val data: ByteArray) {
    private data class Entry(val offset: Int, val size: Int, val length: Int, val method: Int)

    private val entries = mutableMapOf<String, Entry>()
    private val reader = BinaryReader(data, littleEndian = true)
    private fun read(offset: Int, bytes: Int = 4): Int {
        reader.offset = offset
        return reader.int(bytes)
    }

    private fun readSize(offset: Int): Int {
        require(read(offset + 4) == 0) { "3MF ZIP64 value exceeds the supported range." }
        return read(offset).also { require(it >= 0) }
    }

    init {
        var footer = data.size - 22
        val minimum = maxOf(0, footer - 65535)
        while (footer >= minimum &&
            (read(footer) != 0x06054b50 || footer + 22 + read(footer + 20, 2) != data.size)
        ) footer--
        require(footer >= minimum) { "ThreeMFLoader: ZIP directory missing." }
        var count = read(footer + 10, 2)
        var offset = read(footer + 16)
        if (count == 0xffff || offset == -1) {
            require(footer >= 20 && read(footer - 20) == 0x07064b50)
            val record = readSize(footer - 12)
            require(read(record) == 0x06064b50)
            count = readSize(record + 32)
            offset = readSize(record + 48)
        }
        repeat(count) {
            require(read(offset) == 0x02014b50)
            require(read(offset + 8, 2) and 1 == 0) { "Encrypted 3MF ZIP entries are unsupported." }
            val method = read(offset + 10, 2)
            var size = read(offset + 20)
            var length = read(offset + 24)
            val nameLength = read(offset + 28, 2)
            val extraLength = read(offset + 30, 2)
            val commentLength = read(offset + 32, 2)
            var local = read(offset + 42)
            val nameStart = offset + 46
            val name = data.decodeToString(nameStart, nameStart + nameLength)
            if (size == -1 || length == -1 || local == -1) {
                var extra = nameStart + nameLength
                val end = extra + extraLength
                while (extra + 4 <= end && read(extra, 2) != 1) extra += 4 + read(extra + 2, 2)
                require(extra + 4 <= end) { "ThreeMFLoader: Missing ZIP64 entry sizes." }
                val recordEnd = extra + 4 + read(extra + 2, 2)
                require(recordEnd <= end)
                extra += 4
                fun nextSize(): Int {
                    require(extra + 8 <= recordEnd)
                    return readSize(extra).also { extra += 8 }
                }
                if (length == -1) length = nextSize()
                if (size == -1) size = nextSize()
                if (local == -1) local = nextSize()
            }
            require(local in 0..data.size - 30 && read(local) == 0x04034b50)
            val start = local + 30 + read(local + 26, 2) + read(local + 28, 2)
            require(start in 0..data.size && size in 0..data.size - start && length >= 0)
            entries[name] = Entry(start, size, length, method)
            offset = nameStart + nameLength + extraLength + commentLength
        }
    }

    val names: Set<String> get() = entries.keys

    fun read(name: String): ByteArray {
        val entry = requireNotNull(entries[name]) { "ThreeMFLoader: Missing package part '$name'." }
        return when (entry.method) {
            0 -> {
                require(entry.size == entry.length)
                data.copyOfRange(entry.offset, entry.offset + entry.size)
            }
            8 -> ThreeMFDeflate(data, entry.offset, entry.size).inflate(entry.length)
            else -> error("ThreeMFLoader: Unsupported ZIP compression method ${entry.method}.")
        }
    }
}

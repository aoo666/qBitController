package dev.bartuzen.qbitcontroller.utils

/**
 * Returns the total content size in bytes of a .torrent file, or null if the
 * file can't be parsed. Single-file torrents use info.length, multi-file
 * torrents sum info.files[].length.
 */
fun parseTorrentTotalSize(bytes: ByteArray): Long? {
    return try {
        val root = BencodeParser(bytes).parse() as? Map<*, *> ?: return null
        val info = root["info"] as? Map<*, *> ?: return null

        (info["length"] as? Long)?.let { return it.takeIf { length -> length >= 0 } }

        val files = info["files"] as? List<*> ?: return null
        var total = 0L
        for (file in files) {
            val length = (file as? Map<*, *>)?.get("length") as? Long ?: return null
            if (length < 0) {
                return null
            }
            total += length
        }
        total
    } catch (_: Exception) {
        null
    }
}

private class BencodeParser(private val bytes: ByteArray) {
    private var index = 0

    fun parse(): Any? {
        val value = parseValue(depth = 0)
        if (index != bytes.size) {
            throw IllegalArgumentException("Trailing data")
        }
        return value
    }

    private fun parseValue(depth: Int): Any? {
        if (depth > MAX_DEPTH || index >= bytes.size) {
            throw IllegalArgumentException("Invalid bencode")
        }
        return when (bytes[index].toInt().toChar()) {
            'd' -> parseDictionary(depth)
            'l' -> parseList(depth)
            'i' -> parseInteger()
            in '0'..'9' -> parseByteString()
            else -> throw IllegalArgumentException("Invalid bencode")
        }
    }

    private fun parseDictionary(depth: Int): Map<String, Any?> {
        index++ // 'd'
        val result = mutableMapOf<String, Any?>()
        while (true) {
            if (index >= bytes.size) {
                throw IllegalArgumentException("Unterminated dictionary")
            }
            if (bytes[index].toInt().toChar() == 'e') {
                index++
                return result
            }
            val key = parseByteString().decodeToString()
            result[key] = parseValue(depth + 1)
        }
    }

    private fun parseList(depth: Int): List<Any?> {
        index++ // 'l'
        val result = mutableListOf<Any?>()
        while (true) {
            if (index >= bytes.size) {
                throw IllegalArgumentException("Unterminated list")
            }
            if (bytes[index].toInt().toChar() == 'e') {
                index++
                return result
            }
            result.add(parseValue(depth + 1))
        }
    }

    private fun parseInteger(): Long {
        index++ // 'i'
        val end = indexOfByte('e'.code.toByte(), index)
        if (end == -1) {
            throw IllegalArgumentException("Unterminated integer")
        }
        val value = bytes.decodeToString(index, end).toLong()
        index = end + 1
        return value
    }

    private fun parseByteString(): ByteArray {
        val colon = indexOfByte(':'.code.toByte(), index)
        if (colon == -1) {
            throw IllegalArgumentException("Invalid byte string")
        }
        val length = bytes.decodeToString(index, colon).toInt()
        val start = colon + 1
        if (length < 0 || start + length > bytes.size) {
            throw IllegalArgumentException("Invalid byte string length")
        }
        index = start + length
        return bytes.copyOfRange(start, start + length)
    }

    private fun indexOfByte(byte: Byte, fromIndex: Int): Int {
        for (i in fromIndex until bytes.size) {
            if (bytes[i] == byte) {
                return i
            }
        }
        return -1
    }

    private companion object {
        const val MAX_DEPTH = 100
    }
}

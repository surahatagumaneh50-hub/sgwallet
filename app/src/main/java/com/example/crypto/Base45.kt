package com.example.crypto

/**
 * RFC 9285 Base45 encoder and decoder designed for QR Alphanumeric mode density.
 */
object Base45 {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
    private val DECODE_MAP = IntArray(128) { -1 }.apply {
        ALPHABET.forEachIndexed { index, ch ->
            this[ch.code] = index
        }
    }

    fun encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder(((data.size + 1) / 2) * 3)
        var i = 0
        while (i < data.size) {
            if (i + 1 < data.size) {
                val b0 = data[i].toInt() and 0xFF
                val b1 = data[i + 1].toInt() and 0xFF
                val value = (b0 shl 8) or b1
                val c = value % 45
                val d = (value / 45) % 45
                val e = value / (45 * 45)
                out.append(ALPHABET[c])
                out.append(ALPHABET[d])
                out.append(ALPHABET[e])
                i += 2
            } else {
                val b0 = data[i].toInt() and 0xFF
                val c = b0 % 45
                val d = b0 / 45
                out.append(ALPHABET[c])
                out.append(ALPHABET[d])
                i += 1
            }
        }
        return out.toString()
    }

    fun decode(encoded: String): ByteArray {
        val len = encoded.length
        require(len % 3 != 1) { "Invalid Base45 length: $len" }
        if (len == 0) return ByteArray(0)

        val outSize = (len / 3) * 2 + if (len % 3 == 2) 1 else 0
        val out = ByteArray(outSize)
        var inIdx = 0
        var outIdx = 0

        while (inIdx < len) {
            if (inIdx + 2 < len) {
                val c0 = decodeChar(encoded[inIdx])
                val c1 = decodeChar(encoded[inIdx + 1])
                val c2 = decodeChar(encoded[inIdx + 2])
                val value = c0 + c1 * 45 + c2 * 2025
                require(value <= 0xFFFF) { "Base45 triplet overflow: $value" }
                out[outIdx++] = (value ushr 8).toByte()
                out[outIdx++] = (value and 0xFF).toByte()
                inIdx += 3
            } else {
                val c0 = decodeChar(encoded[inIdx])
                val c1 = decodeChar(encoded[inIdx + 1])
                val value = c0 + c1 * 45
                require(value <= 0xFF) { "Base45 pair overflow: $value" }
                out[outIdx++] = value.toByte()
                inIdx += 2
            }
        }
        return out
    }

    private fun decodeChar(ch: Char): Int {
        val code = ch.code
        require(code in 0..127 && DECODE_MAP[code] >= 0) {
            "Invalid Base45 character: '$ch'"
        }
        return DECODE_MAP[code]
    }
}

package app.niva.crypto

/**
 * A 160-bit recovery key shown once at setup, written as 32 Crockford base32 characters in groups of four,
 * plus a 2-character checksum group so typing mistakes are caught before any decryption is attempted.
 *
 * Example: `7K2M-QX9D-A4TR-...-Z1` . The key has full entropy, so it is stretched with HKDF only (no slow KDF needed).
 */
object RecoveryKey {
    const val BYTES = 20 // 160 bits
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // Crockford base32

    fun generate(): ByteArray = Secure.bytes(BYTES)

    fun format(key: ByteArray): String {
        require(key.size == BYTES)
        val body = encode(key) // 32 chars
        val check = checksum(key)
        return (body.chunked(4) + check).joinToString("-")
    }

    /** Parses user input; tolerant of case, spaces, dashes and the usual look-alike characters. */
    fun parse(input: String): ByteArray? {
        val cleaned = input.uppercase()
            .replace('O', '0').replace('I', '1').replace('L', '1').replace('U', 'V')
            .filter { it in ALPHABET }
        if (cleaned.length != 34) return null
        val body = cleaned.substring(0, 32)
        val check = cleaned.substring(32)
        val key = decode(body) ?: return null
        if (checksum(key) != check) return null
        return key
    }

    private fun checksum(key: ByteArray): String {
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(key)
        val v = ((d[0].toInt() and 0xFF) shl 2) or ((d[1].toInt() and 0xFF) ushr 6) // 10 bits
        return "${ALPHABET[(v ushr 5) and 31]}${ALPHABET[v and 31]}"
    }

    private fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer ushr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    private fun decode(s: String): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in s) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                out.write((buffer ushr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        val bytes = out.toByteArray()
        return if (bytes.size == BYTES) bytes else null
    }
}

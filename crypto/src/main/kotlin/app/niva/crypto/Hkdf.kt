package app.niva.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** HKDF-SHA256 (RFC 5869) built on the platform HMAC. Used only for key separation. */
object Hkdf {
    private const val HASH_LEN = 32

    fun derive(ikm: ByteArray, info: String, length: Int = 32, salt: ByteArray? = null): ByteArray {
        require(length in 1..255 * HASH_LEN)
        val prk = hmac(salt ?: ByteArray(HASH_LEN), ikm)
        val infoBytes = info.toByteArray(Charsets.UTF_8)
        val out = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            t = hmac(prk, t + infoBytes + byteArrayOf(counter.toByte()))
            val n = minOf(t.size, length - pos)
            System.arraycopy(t, 0, out, pos, n)
            pos += n
            counter++
        }
        Secure.wipe(prk, t)
        return out
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }
}

/** Every derived key in Niva has a distinct, versioned purpose label. */
object KeyPurpose {
    const val DATABASE = "niva/v1/database"
    const val ITEM_WRAP = "niva/v1/item-wrap"
    const val CONTENT = "niva/v1/content"
    const val THUMBNAIL = "niva/v1/thumbnail"
    const val RECOVERY = "niva/v1/recovery"
    const val SETTINGS = "niva/v1/settings"
    const val BACKUP = "niva/v1/backup"
}

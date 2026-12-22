package app.niva.crypto

import java.security.SecureRandom

/** Single shared CSPRNG. On Android this is backed by the platform's /dev/urandom-seeded provider. */
object Secure {
    val random: SecureRandom by lazy { SecureRandom() }

    fun bytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    /** Best-effort wipe. The JVM may have copied the array; this only reduces exposure time. */
    fun wipe(vararg arrays: ByteArray?) {
        for (a in arrays) a?.fill(0)
    }

    /** Constant-time comparison. */
    fun equalsConstantTime(a: ByteArray, b: ByteArray): Boolean =
        java.security.MessageDigest.isEqual(a, b)
}

/** Thrown when authenticated decryption fails: wrong key, tampering, truncation or corruption. */
class CryptoIntegrityException(message: String, cause: Throwable? = null) : java.io.IOException(message, cause)

/** Thrown when data is in a format or version this build does not understand. */
class UnsupportedFormatException(message: String) : java.io.IOException(message)

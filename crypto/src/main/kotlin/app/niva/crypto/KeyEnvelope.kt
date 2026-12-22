package app.niva.crypto

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * On-disk record of every way the master key can be unlocked. Contains no secret in the clear.
 *
 * - `pin`: master key sealed under PBKDF2(PIN), and that blob sealed again under a non-exportable
 *   Android Keystore key (device binding). Both layers must be removed to get the master key.
 * - `recovery`: master key sealed under HKDF(recovery key). Not device-bound, so it still works if the
 *   Keystore key is lost; the 160-bit recovery key is not brute-forceable.
 * - `biometric`: master key sealed by a Keystore key that requires a strong biometric for every use
 *   (optional; invalidated by Android when fingerprints/faces change, and PIN still works).
 */
data class KeyEnvelope(
    val version: Int = 1,
    val secretKind: SecretKind,
    val secretLength: Int,
    val pinSalt: ByteArray,
    val pinIterations: Int,
    /** Keystore-sealed( Aead.seal(PBKDF2(pin), masterKey) ) */
    val pinBlob: ByteArray,
    val recoverySalt: ByteArray,
    val recoveryBlob: ByteArray,
    val biometricIv: ByteArray?,
    val biometricBlob: ByteArray?,
    val createdAt: Long,
) {
    enum class SecretKind { PIN, PASSPHRASE }

    val biometricEnabled: Boolean get() = biometricBlob != null && biometricIv != null

    fun encode(): ByteArray {
        val bos = ByteArrayOutputStream()
        DataOutputStream(bos).use { o ->
            o.write(MAGIC)
            o.writeInt(version)
            o.writeByte(secretKind.ordinal)
            o.writeInt(secretLength)
            o.writeBlob(pinSalt)
            o.writeInt(pinIterations)
            o.writeBlob(pinBlob)
            o.writeBlob(recoverySalt)
            o.writeBlob(recoveryBlob)
            o.writeBlob(biometricIv ?: ByteArray(0))
            o.writeBlob(biometricBlob ?: ByteArray(0))
            o.writeLong(createdAt)
        }
        return bos.toByteArray()
    }

    companion object {
        private val MAGIC = "NIVAKEY1".toByteArray(Charsets.US_ASCII)

        fun decode(bytes: ByteArray): KeyEnvelope {
            DataInputStream(bytes.inputStream()).use { i ->
                val m = ByteArray(MAGIC.size); i.readFully(m)
                if (!m.contentEquals(MAGIC)) throw UnsupportedFormatException("Not a Niva key file")
                val version = i.readInt()
                if (version != 1) throw UnsupportedFormatException("Unsupported key file version $version")
                val kind = SecretKind.entries[i.readUnsignedByte()]
                val len = i.readInt()
                val salt = i.readBlob()
                val iters = i.readInt()
                val pinBlob = i.readBlob()
                val rSalt = i.readBlob()
                val rBlob = i.readBlob()
                val bIv = i.readBlob().takeIf { it.isNotEmpty() }
                val bBlob = i.readBlob().takeIf { it.isNotEmpty() }
                val created = i.readLong()
                return KeyEnvelope(version, kind, len, salt, iters, pinBlob, rSalt, rBlob, bIv, bBlob, created)
            }
        }

        /** Seals the master key for the recovery path. */
        fun sealForRecovery(masterKey: ByteArray, recoveryKey: ByteArray): Pair<ByteArray, ByteArray> {
            val salt = Secure.bytes(16)
            val kek = Hkdf.derive(recoveryKey, KeyPurpose.RECOVERY, salt = salt)
            try { return salt to KeyWrap.wrap(kek, masterKey, "master:recovery") } finally { Secure.wipe(kek) }
        }

        fun openWithRecovery(salt: ByteArray, blob: ByteArray, recoveryKey: ByteArray): ByteArray {
            val kek = Hkdf.derive(recoveryKey, KeyPurpose.RECOVERY, salt = salt)
            try { return KeyWrap.unwrap(kek, blob, "master:recovery") } finally { Secure.wipe(kek) }
        }

        /** Inner layer of the PIN path (before device binding). */
        fun sealForPin(masterKey: ByteArray, pin: CharArray, salt: ByteArray, iterations: Int): ByteArray {
            val kek = PinKdf.derive(pin, salt, iterations)
            try { return KeyWrap.wrap(kek, masterKey, "master:pin") } finally { Secure.wipe(kek) }
        }

        fun openWithPin(inner: ByteArray, pin: CharArray, salt: ByteArray, iterations: Int): ByteArray {
            val kek = PinKdf.derive(pin, salt, iterations)
            try { return KeyWrap.unwrap(kek, inner, "master:pin") } finally { Secure.wipe(kek) }
        }
    }
}

internal fun DataOutputStream.writeBlob(b: ByteArray) { writeInt(b.size); write(b) }
internal fun DataInputStream.readBlob(): ByteArray {
    val n = readInt()
    if (n < 0 || n > 1 shl 20) throw UnsupportedFormatException("Bad blob length")
    return ByteArray(n).also { readFully(it) }
}

/** Hashes a byte stream while it is copied, so duplicates can be found without storing plaintext. */
fun sha256Hex(bytes: ByteArray): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

package app.niva.crypto

import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM, 96-bit nonce, 128-bit tag, via the platform JCA provider.
 * Nothing here is home-made cryptography: it only frames standard primitives.
 */
object Aead {
    const val KEY_BYTES = 32
    const val NONCE_BYTES = 12
    const val TAG_BYTES = 16
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun newCipher(): Cipher = Cipher.getInstance(TRANSFORMATION)

    fun encrypt(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray? = null): ByteArray {
        require(key.size == KEY_BYTES) { "AES-256 key required" }
        require(nonce.size == NONCE_BYTES) { "96-bit nonce required" }
        val c = newCipher()
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(plaintext)
    }

    fun decrypt(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray? = null): ByteArray {
        require(key.size == KEY_BYTES) { "AES-256 key required" }
        require(nonce.size == NONCE_BYTES) { "96-bit nonce required" }
        if (ciphertext.size < TAG_BYTES) throw CryptoIntegrityException("Ciphertext too short")
        val c = newCipher()
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
        if (aad != null) c.updateAAD(aad)
        return try {
            c.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw CryptoIntegrityException("Authentication failed", e)
        }
    }

    /** Random-nonce sealing for small blobs (keys, manifests): output = nonce || ciphertext||tag. */
    fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray? = null): ByteArray {
        val nonce = Secure.bytes(NONCE_BYTES)
        return nonce + encrypt(key, nonce, plaintext, aad)
    }

    fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray? = null): ByteArray {
        if (sealed.size < NONCE_BYTES + TAG_BYTES) throw CryptoIntegrityException("Sealed blob too short")
        val nonce = sealed.copyOfRange(0, NONCE_BYTES)
        val ct = sealed.copyOfRange(NONCE_BYTES, sealed.size)
        return decrypt(key, nonce, ct, aad)
    }
}

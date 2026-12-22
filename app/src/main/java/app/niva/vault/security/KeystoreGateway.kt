package app.niva.vault.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Thin wrapper over the Android Keystore. Keys created here never leave secure hardware (TEE or StrongBox
 * where the device has one) and are deleted by Android if the app is uninstalled.
 */
/** Hardware-backed key operations, behind an interface so the key logic can be tested on the JVM. */
interface DeviceKeyStore {
    fun hasDeviceKey(): Boolean
    fun sealWithDeviceKey(plain: ByteArray): ByteArray
    fun openWithDeviceKey(blob: ByteArray): ByteArray
    fun newBiometricEncryptCipher(): Cipher
    fun biometricDecryptCipher(iv: ByteArray): Cipher
    fun deleteBiometricKey()
    fun deleteAll()
}

class KeystoreGateway : DeviceKeyStore {
    private val keyStore: KeyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    /** Device-binding key for the PIN path. No user authentication: the PIN itself is the authentication. */
    private fun deviceKey(createIfMissing: Boolean): SecretKey? {
        (keyStore.getKey(DEVICE_ALIAS, null) as? SecretKey)?.let { return it }
        if (!createIfMissing) return null
        val spec = KeyGenParameterSpec.Builder(DEVICE_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run { init(spec); generateKey() }
    }

    override fun hasDeviceKey(): Boolean = runCatching { keyStore.containsAlias(DEVICE_ALIAS) }.getOrDefault(false)

    /** Returns iv(12) || ciphertext. */
    override fun sealWithDeviceKey(plain: ByteArray): ByteArray {
        val key = deviceKey(createIfMissing = true)!!
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key)
        val iv = c.iv
        require(iv.size == 12)
        return iv + c.doFinal(plain)
    }

    /** @throws DeviceKeyUnavailableException if the device key is gone (e.g. Keystore reset). */
    override fun openWithDeviceKey(blob: ByteArray): ByteArray {
        val key = deviceKey(createIfMissing = false) ?: throw DeviceKeyUnavailableException()
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 0, 12))
        return try {
            c.doFinal(blob, 12, blob.size - 12)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw DeviceKeyUnavailableException(e)
        }
    }

    // ---- Biometric key -------------------------------------------------------------------------

    private fun createBiometricKey(): SecretKey {
        runCatching { keyStore.deleteEntry(BIOMETRIC_ALIAS) }
        val b = KeyGenParameterSpec.Builder(BIOMETRIC_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            b.setUserAuthenticationValidityDurationSeconds(-1)
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run { init(b.build()); generateKey() }
    }

    /** A fresh key and an encrypt cipher that must be authorised by BiometricPrompt before use. */
    override fun newBiometricEncryptCipher(): Cipher {
        val key = createBiometricKey()
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    /**
     * Decrypt cipher for the stored biometric blob.
     * @throws BiometricKeyInvalidatedException when fingerprints/faces changed since enrolment.
     */
    override fun biometricDecryptCipher(iv: ByteArray): Cipher {
        val key = keyStore.getKey(BIOMETRIC_ALIAS, null) as? SecretKey ?: throw BiometricKeyInvalidatedException()
        return try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        } catch (e: KeyPermanentlyInvalidatedException) {
            deleteBiometricKey()
            throw BiometricKeyInvalidatedException(e)
        }
    }

    override fun deleteBiometricKey() {
        runCatching { keyStore.deleteEntry(BIOMETRIC_ALIAS) }
    }

    override fun deleteAll() {
        runCatching { keyStore.deleteEntry(BIOMETRIC_ALIAS) }
        runCatching { keyStore.deleteEntry(DEVICE_ALIAS) }
    }

    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val DEVICE_ALIAS = "niva.device.v1"
        private const val BIOMETRIC_ALIAS = "niva.biometric.v1"
    }
}

class DeviceKeyUnavailableException(cause: Throwable? = null) : Exception("Device key unavailable", cause)
class BiometricKeyInvalidatedException(cause: Throwable? = null) : Exception("Biometric key invalidated", cause)

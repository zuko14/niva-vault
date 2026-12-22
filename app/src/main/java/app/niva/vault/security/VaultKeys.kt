package app.niva.vault.security

import android.content.Context
import androidx.core.util.AtomicFile
import app.niva.crypto.CryptoIntegrityException
import app.niva.crypto.KeyEnvelope
import app.niva.crypto.MasterKey
import app.niva.crypto.PinKdf
import app.niva.crypto.RecoveryKey
import app.niva.crypto.Secure
import java.io.File
import javax.crypto.Cipher

/**
 * Owns the key envelope file and every way of turning a secret into the master key.
 * See SECURITY_THREAT_MODEL.md for the full key hierarchy.
 */
class VaultKeys(private val dir: File, private val keystore: DeviceKeyStore) {
    constructor(context: Context, keystore: DeviceKeyStore) : this(File(context.noBackupFilesDir, "vault"), keystore)

    init { dir.mkdirs() }

    /** PBKDF2 iteration choice; replaced in tests to keep them fast. */
    internal var iterationProvider: () -> Int = { PinKdf.calibrate() }
    private val file = AtomicFile(File(dir, "keys.bin"))

    fun isSetUp(): Boolean = file.baseFile.exists()

    fun envelope(): KeyEnvelope? = if (isSetUp()) KeyEnvelope.decode(file.readFully()) else null

    private fun save(e: KeyEnvelope) {
        val out = file.startWrite()
        try {
            out.write(e.encode())
            file.finishWrite(out)
        } catch (t: Throwable) {
            file.failWrite(out)
            throw t
        }
    }

    data class Created(val masterKey: MasterKey, val recoveryKey: String)

    /** Creates a brand-new vault identity. */
    fun create(secret: CharArray, kind: KeyEnvelope.SecretKind): Created {
        check(!isSetUp()) { "Vault already exists" }
        val mk = MasterKey.generate()
        val recovery = RecoveryKey.generate()
        val (rSalt, rBlob) = KeyEnvelope.sealForRecovery(mk.raw(), recovery)
        val pin = pinFields(mk, secret)
        save(
            KeyEnvelope(
                secretKind = kind, secretLength = secret.size,
                pinSalt = pin.salt, pinIterations = pin.iterations, pinBlob = pin.blob,
                recoverySalt = rSalt, recoveryBlob = rBlob,
                biometricIv = null, biometricBlob = null,
                createdAt = System.currentTimeMillis(),
            )
        )
        val formatted = RecoveryKey.format(recovery)
        Secure.wipe(recovery)
        return Created(mk, formatted)
    }

    private class PinFields(val salt: ByteArray, val iterations: Int, val blob: ByteArray)

    private fun pinFields(mk: MasterKey, secret: CharArray): PinFields {
        val salt = Secure.bytes(PinKdf.SALT_BYTES)
        val iterations = iterationProvider()
        val inner = KeyEnvelope.sealForPin(mk.raw(), secret, salt, iterations)
        return PinFields(salt, iterations, keystore.sealWithDeviceKey(inner))
    }

    sealed interface UnlockResult {
        data class Success(val masterKey: MasterKey) : UnlockResult
        data object WrongSecret : UnlockResult
        /** The Keystore key is gone: only the recovery key can open the vault now. */
        data object NeedsRecovery : UnlockResult
    }

    fun unlockWithSecret(secret: CharArray): UnlockResult {
        val e = envelope() ?: return UnlockResult.NeedsRecovery
        val inner = try {
            keystore.openWithDeviceKey(e.pinBlob)
        } catch (_: DeviceKeyUnavailableException) {
            return UnlockResult.NeedsRecovery
        }
        return try {
            UnlockResult.Success(MasterKey(KeyEnvelope.openWithPin(inner, secret, e.pinSalt, e.pinIterations)))
        } catch (_: CryptoIntegrityException) {
            UnlockResult.WrongSecret
        } finally {
            Secure.wipe(inner)
        }
    }

    fun unlockWithRecovery(recoveryText: String): MasterKey? {
        val bytes = RecoveryKey.parse(recoveryText) ?: return null
        val e = envelope() ?: return null
        return try {
            MasterKey(KeyEnvelope.openWithRecovery(e.recoverySalt, e.recoveryBlob, bytes))
        } catch (_: CryptoIntegrityException) {
            null
        } finally {
            Secure.wipe(bytes)
        }
    }

    /** Sets a new PIN or passphrase. Also repairs the device binding if the Keystore key was lost. */
    fun changeSecret(mk: MasterKey, secret: CharArray, kind: KeyEnvelope.SecretKind) {
        val e = requireNotNull(envelope())
        val pin = pinFields(mk, secret)
        save(e.copy(secretKind = kind, secretLength = secret.size, pinSalt = pin.salt, pinIterations = pin.iterations, pinBlob = pin.blob))
    }

    /** Replaces the recovery key. Returns the new formatted key; the old one stops working on this device. */
    fun regenerateRecovery(mk: MasterKey): String {
        val e = requireNotNull(envelope())
        val recovery = RecoveryKey.generate()
        val (rSalt, rBlob) = KeyEnvelope.sealForRecovery(mk.raw(), recovery)
        save(e.copy(recoverySalt = rSalt, recoveryBlob = rBlob))
        return RecoveryKey.format(recovery).also { Secure.wipe(recovery) }
    }

    fun recoverySealed(): Pair<ByteArray, ByteArray> {
        val e = requireNotNull(envelope())
        return e.recoverySalt to e.recoveryBlob
    }

    // ---- Biometric ------------------------------------------------------------------------------

    val biometricEnabled: Boolean get() = runCatching { envelope()?.biometricEnabled == true }.getOrDefault(false)

    fun newBiometricEnrolCipher(): Cipher = keystore.newBiometricEncryptCipher()

    /** [authorisedCipher] must have been authorised by a successful BiometricPrompt. */
    fun completeBiometricEnrolment(mk: MasterKey, authorisedCipher: Cipher) {
        val blob = authorisedCipher.doFinal(mk.raw())
        val e = requireNotNull(envelope())
        save(e.copy(biometricIv = authorisedCipher.iv, biometricBlob = blob))
    }

    /** @throws BiometricKeyInvalidatedException if biometrics changed; biometric unlock is then turned off. */
    fun biometricUnlockCipher(): Cipher {
        val e = requireNotNull(envelope())
        val iv = e.biometricIv ?: throw BiometricKeyInvalidatedException()
        return try {
            keystore.biometricDecryptCipher(iv)
        } catch (ex: BiometricKeyInvalidatedException) {
            disableBiometric()
            throw ex
        }
    }

    fun unlockWithBiometric(authorisedCipher: Cipher): MasterKey? {
        val e = envelope() ?: return null
        val blob = e.biometricBlob ?: return null
        return runCatching { MasterKey(authorisedCipher.doFinal(blob)) }.getOrNull()
    }

    fun disableBiometric() {
        keystore.deleteBiometricKey()
        envelope()?.let { save(it.copy(biometricIv = null, biometricBlob = null)) }
    }

    val secretKind: KeyEnvelope.SecretKind get() = envelope()?.secretKind ?: KeyEnvelope.SecretKind.PIN
    val secretLength: Int get() = envelope()?.secretLength ?: 6
    val createdAt: Long get() = envelope()?.createdAt ?: 0L

    /** Destroys the vault identity. Used only by "Erase vault". */
    fun destroy() {
        file.delete()
        keystore.deleteAll()
    }
}

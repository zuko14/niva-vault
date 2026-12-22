package app.niva.vault

import app.niva.crypto.KeyEnvelope
import app.niva.crypto.RecoveryKey
import app.niva.vault.security.VaultKeys
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultKeysTest {
    @Test fun createThenUnlockWithPin() {
        val keys = TestVault.keys()
        assertFalse(keys.isSetUp())
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        assertTrue(keys.isSetUp())
        val r = keys.unlockWithSecret("482913".toCharArray())
        assertTrue(r is VaultKeys.UnlockResult.Success)
        assertArrayEquals(created.masterKey.raw(), (r as VaultKeys.UnlockResult.Success).masterKey.raw())
    }

    @Test fun wrongPinIsRejected() {
        val keys = TestVault.keys()
        keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        assertEquals(VaultKeys.UnlockResult.WrongSecret, keys.unlockWithSecret("000000".toCharArray()))
    }

    @Test fun passphraseWorks() {
        val keys = TestVault.keys()
        keys.create("correct horse battery".toCharArray(), KeyEnvelope.SecretKind.PASSPHRASE)
        assertEquals(KeyEnvelope.SecretKind.PASSPHRASE, keys.secretKind)
        assertTrue(keys.unlockWithSecret("correct horse battery".toCharArray()) is VaultKeys.UnlockResult.Success)
    }

    @Test fun recoveryKeyOpensVaultAndResetsPin() {
        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val mk = keys.unlockWithRecovery(created.recoveryKey.lowercase().replace("-", " "))
        assertNotNull(mk)
        assertArrayEquals(created.masterKey.raw(), mk!!.raw())
        keys.changeSecret(mk, "731946".toCharArray(), KeyEnvelope.SecretKind.PIN)
        assertEquals(VaultKeys.UnlockResult.WrongSecret, keys.unlockWithSecret("482913".toCharArray()))
        assertTrue(keys.unlockWithSecret("731946".toCharArray()) is VaultKeys.UnlockResult.Success)
    }

    @Test fun wrongRecoveryKeyIsRejected() {
        val keys = TestVault.keys()
        keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        assertNull(keys.unlockWithRecovery(RecoveryKey.format(RecoveryKey.generate())))
        assertNull(keys.unlockWithRecovery("not a key"))
    }

    @Test fun lostKeystoreKeyFallsBackToRecoveryWithoutDataLoss() {
        val ks = FakeDeviceKeyStore()
        val keys = TestVault.keys(ks = ks)
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        ks.loseDeviceKey()
        assertEquals(VaultKeys.UnlockResult.NeedsRecovery, keys.unlockWithSecret("482913".toCharArray()))
        val mk = keys.unlockWithRecovery(created.recoveryKey)!!
        assertArrayEquals(created.masterKey.raw(), mk.raw())
        // Setting a PIN again re-creates the device binding.
        keys.changeSecret(mk, "482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        assertTrue(keys.unlockWithSecret("482913".toCharArray()) is VaultKeys.UnlockResult.Success)
    }

    @Test fun regeneratedRecoveryKeyReplacesOldOne() {
        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val fresh = keys.regenerateRecovery(created.masterKey)
        assertNull(keys.unlockWithRecovery(created.recoveryKey))
        assertNotNull(keys.unlockWithRecovery(fresh))
    }

    @Test fun biometricEnrolAndUnlockAndDisable() {
        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        keys.completeBiometricEnrolment(created.masterKey, keys.newBiometricEnrolCipher())
        assertTrue(keys.biometricEnabled)
        val mk = keys.unlockWithBiometric(keys.biometricUnlockCipher())
        assertArrayEquals(created.masterKey.raw(), mk!!.raw())
        keys.disableBiometric()
        assertFalse(keys.biometricEnabled)
        // PIN still works after biometrics are removed.
        assertTrue(keys.unlockWithSecret("482913".toCharArray()) is VaultKeys.UnlockResult.Success)
    }

    @Test fun keyFileHoldsNoPlaintextMasterKey() {
        val dir = java.io.File(TestVault.app.noBackupFilesDir, "vault-plain")
        val keys = TestVault.keys(dir = dir)
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val bytes = java.io.File(dir, "keys.bin").readBytes()
        val mk = created.masterKey.raw()
        val hex = String(bytes, Charsets.ISO_8859_1)
        assertFalse(hex.contains(String(mk, Charsets.ISO_8859_1)))
    }
}

package app.niva.vault

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.niva.crypto.MasterKey
import app.niva.vault.data.VaultDatabase
import app.niva.vault.security.DeviceKeyStore
import app.niva.vault.security.DeviceKeyUnavailableException
import app.niva.vault.security.VaultKeys
import app.niva.vault.session.SessionManager
import app.niva.vault.session.VaultSession
import app.niva.vault.storage.ObjectStore
import app.niva.vault.storage.Settings
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Software stand-in for the Android Keystore (Robolectric has no secure hardware). */
class FakeDeviceKeyStore : DeviceKeyStore {
    private var deviceKey: SecretKey? = null
    private var bioKey: SecretKey? = null
    private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    override fun hasDeviceKey() = deviceKey != null
    override fun sealWithDeviceKey(plain: ByteArray): ByteArray {
        val k = deviceKey ?: newKey().also { deviceKey = it }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k)
        return c.iv + c.doFinal(plain)
    }
    override fun openWithDeviceKey(blob: ByteArray): ByteArray {
        val k = deviceKey ?: throw DeviceKeyUnavailableException()
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, blob, 0, 12))
        return try { c.doFinal(blob, 12, blob.size - 12) } catch (e: Exception) { throw DeviceKeyUnavailableException(e) }
    }
    override fun newBiometricEncryptCipher(): Cipher {
        val k = newKey().also { bioKey = it }
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k) }
    }
    override fun biometricDecryptCipher(iv: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, bioKey ?: throw app.niva.vault.security.BiometricKeyInvalidatedException(), GCMParameterSpec(128, iv)) }
    override fun deleteBiometricKey() { bioKey = null }
    override fun deleteAll() { bioKey = null; deviceKey = null }

    /** Simulates a Keystore reset (e.g. after some OS updates). */
    fun loseDeviceKey() { deviceKey = null }
}

object TestVault {
    val app: Application get() = ApplicationProvider.getApplicationContext()

    fun keys(dir: File = File(app.noBackupFilesDir, "vault-${System.nanoTime()}"), ks: FakeDeviceKeyStore = FakeDeviceKeyStore()) =
        VaultKeys(dir, ks).apply { iterationProvider = { 20_000 } }

    /** An unlocked session backed by an in-memory Room database (SQLCipher's native library can't load on the JVM). */
    fun session(keys: VaultKeys, mk: MasterKey, objects: ObjectStore = ObjectStore(app)): VaultSession {
        // Robolectric reports 0 free bytes by default; pretend there are 8 GB so the storage check passes.
        org.robolectric.shadows.ShadowStatFs.registerStats(objects.root, 2_000_000, 2_000_000, 2_000_000)
        val db = Room.inMemoryDatabaseBuilder(app, VaultDatabase::class.java).allowMainThreadQueries().build()
        val manager = SessionManager(app, keys, objects, Settings(app))
        return VaultSession(app, mk, db, objects, manager)
    }

    /** Writes a real JPEG with a gradient so thumbnails and hashes are meaningful. */
    fun jpeg(file: File, w: Int = 1200, h: Int = 900, seed: Int = 0): File {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val palettes = listOf(
            intArrayOf(0xFF2B3A55.toInt(), 0xFFCE7777.toInt(), 0xFFE8C4C4.toInt()),
            intArrayOf(0xFF1F4037.toInt(), 0xFF99F2C8.toInt(), 0xFF2C5364.toInt()),
            intArrayOf(0xFF614385.toInt(), 0xFF516395.toInt(), 0xFFF3904F.toInt()),
            intArrayOf(0xFF0F2027.toInt(), 0xFF2C5364.toInt(), 0xFFD6A85A.toInt()),
            intArrayOf(0xFF3A1C71.toInt(), 0xFFD76D77.toInt(), 0xFFFFAF7B.toInt()),
            intArrayOf(0xFF134E5E.toInt(), 0xFF71B280.toInt(), 0xFFF4F0E8.toInt()),
        )
        val p = palettes[seed % palettes.size]
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), p, null, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 255, 236, 200) }
        c.drawCircle(w * (0.25f + 0.1f * (seed % 5)), h * 0.35f, h * 0.12f, sun)
        val hill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(160, 10, 10, 10) }
        c.drawOval(-w * 0.2f, h * 0.65f, w * 0.8f, h * 1.4f, hill)
        c.drawOval(w * 0.3f, h * 0.72f, w * 1.3f, h * 1.5f, hill)
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, bos)
        file.writeBytes(bos.toByteArray())
        return file
    }
}

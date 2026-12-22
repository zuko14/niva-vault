package app.niva.vault

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.navigation.compose.rememberNavController
import app.niva.crypto.KeyEnvelope
import app.niva.crypto.RecoveryKey
import app.niva.vault.session.LocalSession
import app.niva.vault.session.VaultSession
import app.niva.vault.storage.ObjectStore
import app.niva.vault.storage.ThemeMode
import app.niva.vault.ui.LocalViewerQueue
import app.niva.vault.ui.VaultApp
import app.niva.vault.ui.ViewerQueue
import app.niva.vault.ui.albums.AlbumsScreen
import app.niva.vault.ui.lock.LockScreen
import app.niva.vault.ui.privacy.PrivacyScreen
import app.niva.vault.ui.privacy.SecurityModelScreen
import app.niva.vault.ui.setup.RecoveryKeyStep
import app.niva.vault.ui.setup.SecretStep
import app.niva.vault.ui.setup.SetupFlow
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.NivaTheme
import app.niva.vault.ui.viewer.ViewerScreen
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders real screens (real crypto, real database, real decrypted thumbnails) to PNG files so the design
 * can be reviewed without a device. Output: app/build/screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val container get() = (TestVault.app as NivaApp).container

    private fun shot(name: String, theme: ThemeMode = ThemeMode.DARK, settleMs: Int = 1500, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NivaTheme(theme) {
                CompositionLocalProvider(LocalContainer provides container) {
                    Box(Modifier.fillMaxSize().background(Niva.colors.background)) { content() }
                }
            }
        }
        repeat(settleMs / 50) {
            Thread.sleep(30)
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
        }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    private fun populatedSession(): VaultSession = runBlocking {
        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val session = TestVault.session(keys, created.masterKey, ObjectStore(TestVault.app).also { it.wipeAll() })
        val dir = File(TestVault.app.cacheDir, "shots").apply { mkdirs() }
        val files = (0 until 14).map { i ->
            TestVault.jpeg(File(dir, "IMG_${2400 + i}.jpg"), w = if (i % 3 == 0) 900 else 1200, h = if (i % 3 == 0) 1200 else 900, seed = i)
        }
        session.importer.start(files.map { Uri.fromFile(it) })
        val deadline = System.currentTimeMillis() + 60_000
        while (session.importer.progress.value?.finished != true && System.currentTimeMillis() < deadline) Thread.sleep(50)
        session.importer.dismiss()
        val items = session.repo.library().first()
        session.repo.setFavorite(items.take(3).map { it.id }, true)
        session.repo.createAlbum("Goa, 2025", items.take(6).map { it.id })
        session.repo.createAlbum("Family", items.drop(6).take(4).map { it.id })
        session.repo.createAlbum("Documents", emptyList())
        session
    }

    @Test fun welcome_dark() = shot("01_welcome_dark", settleMs = 800) { SetupFlow() }

    @Test fun welcome_light() = shot("02_welcome_light", ThemeMode.LIGHT, settleMs = 800) { SetupFlow() }

    @Test fun choosePin_dark() = shot("03_choose_pin_dark") {
        SecretStep(
            "Choose a PIN", "This unlocks Niva. It never leaves this phone, and nobody can reset it for you, so pick one you'll remember.",
            KeyEnvelope.SecretKind.PIN, 0, null, onBack = {}, onSubmit = {}, switchLabel = "Use a passphrase instead",
        )
    }

    @Test fun recoveryKey_dark() = shot("04_recovery_key_dark") { RecoveryKeyStep(RecoveryKey.format(ByteArray(20) { (it * 37 + 11).toByte() }), {}) }

    @Test fun lock_dark() = shot("05_lock_dark") { LockScreen() }

    @Test fun lock_light() = shot("06_lock_light", ThemeMode.LIGHT) { LockScreen() }

    @Test fun library_dark() {
        val s = populatedSession()
        shot("07_library_dark", settleMs = 3000) { CompositionLocalProvider(LocalSession provides s) { VaultApp(s) } }
    }

    @Test fun library_light() {
        val s = populatedSession()
        shot("08_library_light", ThemeMode.LIGHT, settleMs = 3000) { CompositionLocalProvider(LocalSession provides s) { VaultApp(s) } }
    }

    @Test fun library_empty_dark() {
        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val s = TestVault.session(keys, created.masterKey, ObjectStore(TestVault.app).also { it.wipeAll() })
        shot("09_library_empty_dark", settleMs = 2000) { CompositionLocalProvider(LocalSession provides s) { VaultApp(s) } }
    }

    @Test fun albums_dark() {
        val s = populatedSession()
        shot("10_albums_dark", settleMs = 3000) { CompositionLocalProvider(LocalSession provides s) { AlbumsScreen(rememberNavController()) } }
    }

    @Test fun viewer_photo() {
        val s = populatedSession()
        val ids = runBlocking { s.repo.library().first().map { it.id } }
        val q = ViewerQueue().apply { set(ids, 1) }
        shot("11_viewer_photo", settleMs = 3000) {
            CompositionLocalProvider(LocalSession provides s, LocalViewerQueue provides q) { ViewerScreen(rememberNavController()) }
        }
    }

    @Test fun privacy_dark() {
        val s = populatedSession()
        shot("12_privacy_dark", settleMs = 3000) { CompositionLocalProvider(LocalSession provides s) { PrivacyScreen(rememberNavController()) } }
    }

    @Test fun privacy_light() {
        val s = populatedSession()
        shot("13_privacy_light", ThemeMode.LIGHT, settleMs = 3000) { CompositionLocalProvider(LocalSession provides s) { PrivacyScreen(rememberNavController()) } }
    }

    @Test fun securityModel_dark() = shot("14_security_model_dark") { SecurityModelScreen(rememberNavController()) }
}

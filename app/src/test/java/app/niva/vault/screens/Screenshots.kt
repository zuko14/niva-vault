package app.niva.vault.screens

import app.niva.vault.LocalContainer
import app.niva.vault.NivaApp
import app.niva.vault.TestVault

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
import app.niva.vault.ui.ImportActions
import app.niva.vault.ui.LocalImportActions
import app.niva.vault.ui.files.AudioPlayerScreen
import app.niva.vault.ui.files.DocumentScreen
import app.niva.vault.ui.files.FilesScreen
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
abstract class ScreenshotBase {
    @get:Rule val compose = createComposeRule()

    protected val container get() = (TestVault.app as NivaApp).container

    protected fun shot(name: String, theme: ThemeMode = ThemeMode.DARK, settleMs: Int = 1500, content: @Composable () -> Unit) {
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

    /** Renders with a populated vault and closes it afterwards. */
    protected fun shotWithVault(name: String, theme: ThemeMode = ThemeMode.DARK, empty: Boolean = false, content: @Composable (VaultSession) -> Unit) {
        val s = if (empty) emptySession() else populatedSession()
        try {
            shot(name, theme, settleMs = 3000) { CompositionLocalProvider(LocalSession provides s) { content(s) } }
        } finally {
            s.close()
        }
    }

    protected fun emptySession(): VaultSession {
        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        return TestVault.session(keys, created.masterKey, ObjectStore(TestVault.app).also { it.wipeAll() })
    }

    protected fun populatedSession(): VaultSession = runBlocking {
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

    /** A vault with audio, documents and other files (plus one photo). */
    protected fun filesSession(): VaultSession = runBlocking {
        val s = emptySession()
        val dir = File(TestVault.app.cacheDir, "shot-files").apply { mkdirs() }
        val rng = java.util.Random(3)
        val files = listOf(
            File(dir, "Interview with Asha.m4a").apply { writeBytes(ByteArray(2_400_000).also(rng::nextBytes)) },
            File(dir, "Voice note, 12 Dec.mp3").apply { writeBytes(ByteArray(640_000).also(rng::nextBytes)) },
            File(dir, "Lease agreement.pdf").apply { writeBytes("%PDF-1.4".toByteArray() + ByteArray(180_000).also(rng::nextBytes)) },
            File(dir, "Budget 2026.csv").apply { writeText("month,rent,food,travel\njan,18000,9200,3100\nfeb,18000,8700,1200\nmar,18000,9900,6400\napr,18000,9100,0\n") },
            File(dir, "Things to remember.txt").apply { writeText("Locker number is with Amma.\n\nRenew bike insurance before 14 March.\nCall the bank about the old account.\n\nPassport: kept in the blue folder, top shelf.\nDoctor follow-up on the 3rd, bring the old reports.\n") },
            File(dir, "Tax return 2025.xlsx").apply { writeBytes(ByteArray(48_000).also(rng::nextBytes)) },
            File(dir, "Old phone backup.zip").apply { writeBytes(ByteArray(3_900_000).also(rng::nextBytes)) },
        )
        s.importer.start(files.map { Uri.fromFile(it) })
        val deadline = System.currentTimeMillis() + 60_000
        while (s.importer.progress.value?.finished != true && System.currentTimeMillis() < deadline) Thread.sleep(50)
        s.importer.dismiss()
        val items = s.repo.library().first()
        s.repo.setFavorite(items.filter { it.displayName.startsWith("Lease") || it.displayName.startsWith("Interview") }.map { it.id }, true)
        s
    }

    protected fun shotWithFiles(name: String, theme: ThemeMode = ThemeMode.DARK, content: @Composable (VaultSession) -> Unit) {
        val s = filesSession()
        try {
            shot(name, theme, settleMs = 3000) {
                CompositionLocalProvider(LocalSession provides s, LocalImportActions provides NoImports) { content(s) }
            }
        } finally {
            s.close()
        }
    }
}

private object NoImports : ImportActions {
    override fun fromGallery(albumId: String?) {}
    override fun fromFiles(albumId: String?) {}
    override fun fromDocuments(mimeTypes: Array<String>, albumId: String?) {}
}

class WelcomeDarkScreenshot : ScreenshotBase() {
    @Test fun render() = shot("01_welcome_dark", settleMs = 800) { SetupFlow() }
}

class WelcomeLightScreenshot : ScreenshotBase() {
    @Test fun render() = shot("02_welcome_light", ThemeMode.LIGHT, settleMs = 800) { SetupFlow() }
}

class ChoosePinScreenshot : ScreenshotBase() {
    @Test fun render() = shot("03_choose_pin_dark") {
        SecretStep(
            "Choose a PIN", "This unlocks Niva. It never leaves this phone, and nobody can reset it for you, so pick one you'll remember.",
            KeyEnvelope.SecretKind.PIN, 0, null, onBack = {}, onSubmit = {}, switchLabel = "Use a passphrase instead",
        )
    }
}

class RecoveryKeyShotScreenshot : ScreenshotBase() {
    @Test fun render() = shot("04_recovery_key_dark") { RecoveryKeyStep(RecoveryKey.format(ByteArray(20) { (it * 37 + 11).toByte() }), {}) }
}

class LockDarkScreenshot : ScreenshotBase() {
    @Test fun render() = shot("05_lock_dark") { LockScreen() }
}

class LockLightScreenshot : ScreenshotBase() {
    @Test fun render() = shot("06_lock_light", ThemeMode.LIGHT) { LockScreen() }
}

class LibraryDarkScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithVault("07_library_dark") { VaultApp(it) }
}

class LibraryLightScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithVault("08_library_light", ThemeMode.LIGHT) { VaultApp(it) }
}

class LibraryEmptyScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithVault("09_library_empty_dark", empty = true) { VaultApp(it) }
}

class AlbumsDarkScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithVault("10_albums_dark") { AlbumsScreen(rememberNavController()) }
}

class ViewerPhotoScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithVault("11_viewer_photo") { s ->
        val q = androidx.compose.runtime.remember { ViewerQueue().apply { set(runBlocking { s.repo.library().first().map { it.id } }, 1) } }
        CompositionLocalProvider(LocalViewerQueue provides q) { ViewerScreen(rememberNavController()) }
    }
}

class PrivacyDarkScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithVault("12_privacy_dark") { PrivacyScreen(rememberNavController()) }
}

class PrivacyLightScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithVault("13_privacy_light", ThemeMode.LIGHT) { PrivacyScreen(rememberNavController()) }
}

class SecurityModelScreenshot : ScreenshotBase() {
    @Test fun render() = shot("14_security_model_dark") { SecurityModelScreen(rememberNavController()) }
}

class FilesDarkScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithFiles("15_files_dark") { FilesScreen(rememberNavController()) }
}

class FilesLightScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithFiles("16_files_light", ThemeMode.LIGHT) { FilesScreen(rememberNavController()) }
}

class AudioPlayerScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithFiles("17_audio_player_dark") { s ->
        val q = androidx.compose.runtime.remember {
            ViewerQueue().apply { set(runBlocking { s.repo.library().first().filter { it.isAudio }.sortedBy { it.displayName }.map { it.id } }, 0) }
        }
        CompositionLocalProvider(LocalViewerQueue provides q) { AudioPlayerScreen(rememberNavController()) }
    }
}

class DocumentTextScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithFiles("18_document_text_dark") { s ->
        val id = androidx.compose.runtime.remember { runBlocking { s.repo.library().first().first { it.displayName.endsWith(".txt") }.id } }
        DocumentScreen(rememberNavController(), id)
    }
}

class DocumentDetailsScreenshot : ScreenshotBase() {
    @Test fun render() = shotWithFiles("19_document_details_light", ThemeMode.LIGHT) { s ->
        val id = androidx.compose.runtime.remember { runBlocking { s.repo.library().first().first { it.displayName.endsWith(".zip") }.id } }
        DocumentScreen(rememberNavController(), id)
    }
}

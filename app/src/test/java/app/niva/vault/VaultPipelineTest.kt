package app.niva.vault

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import app.niva.crypto.FileKeys
import app.niva.crypto.KeyEnvelope
import app.niva.vault.media.EncryptedFileDataSource
import app.niva.vault.storage.BackupEngine
import app.niva.vault.storage.ObjectStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * End-to-end on the JVM: import → encrypted at rest → thumbnails → duplicates → trash → backup → restore
 * into a different vault with the recovery key.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VaultPipelineTest {
    private val app get() = TestVault.app

    private fun awaitImport(session: app.niva.vault.session.VaultSession) = runBlocking {
        val deadline = System.currentTimeMillis() + 60_000
        while (session.importer.progress.value?.finished != true) {
            check(System.currentTimeMillis() < deadline) { "import timed out" }
            Thread.sleep(50)
        }
        session.importer.progress.value!!
    }

    @Test fun fullPipeline() = runBlocking {
        val srcDir = File(app.cacheDir, "src").apply { mkdirs() }
        val photos = (0 until 3).map { TestVault.jpeg(File(srcDir, "IMG_00$it.jpg"), seed = it) }

        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val session = TestVault.session(keys, created.masterKey)

        // Import, including one repeat.
        session.importer.start(photos.map { Uri.fromFile(it) } + Uri.fromFile(photos[0]))
        val p = awaitImport(session)
        assertEquals("progress=$p", 3, p.imported)
        assertEquals(1, p.duplicates)
        assertEquals(0, p.failed)

        val items = session.repo.library().first()
        assertEquals(3, items.size)

        // Encrypted at rest: no JPEG signature, no original bytes, and nothing in tmp.
        for ((i, item) in items.withIndex()) {
            val stored = session.objects.content(item.id).readBytes()
            assertEquals('N'.code.toByte(), stored[0])
            val original = photos.first { it.name == item.displayName }.readBytes()
            assertFalse("stored file must not start like a JPEG", stored.copyOfRange(16, 19).contentEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
            assertFalse(String(stored, Charsets.ISO_8859_1).contains(String(original.copyOfRange(200, 264), Charsets.ISO_8859_1)))
            assertTrue(item.hasThumbnail)
            assertTrue(item.width == 1200 && item.height == 900)
            // Decrypts back to the exact original.
            val out = ByteArrayOutputStream()
            session.exporter.decryptTo(item, out)
            assertArrayEquals("item $i round-trips", original, out.toByteArray())
        }
        assertEquals(0, File(app.noBackupFilesDir, "vault/tmp").listFiles()?.size ?: 0)

        // Thumbnails decrypt in memory.
        assertNotNull(session.thumbnails.load(items[0]))

        // Video data source: random-access reads through the Media3 interface.
        val item = items[1]
        val ck = FileKeys.contentKey(session.fileKey(item))
        val original = photos.first { it.name == item.displayName }.readBytes()
        val ds = EncryptedFileDataSource(session.objects.content(item.id), ck)
        val len = ds.open(DataSpec.Builder().setUri("niva://x").setPosition(70_000L.coerceAtMost(original.size - 10L)).build())
        assertEquals(original.size - 70_000L.coerceAtMost(original.size - 10L), len)
        val buf = ByteArray(5)
        ds.read(buf, 0, 5)
        val pos = 70_000.coerceAtMost(original.size - 10)
        assertArrayEquals(original.copyOfRange(pos, pos + 5), buf)
        ds.close()
        assertEquals(C.RESULT_END_OF_INPUT, ds.apply { open(DataSpec(Uri.parse("niva://x"), original.size.toLong(), C.LENGTH_UNSET.toLong())) }.read(buf, 0, 5))
        ds.close()

        // Albums and favourites.
        val albumId = session.repo.createAlbum("Trips", listOf(items[0].id, items[1].id))
        session.repo.setFavorite(listOf(items[2].id), true)
        assertEquals(2, session.repo.albumMedia(albumId).first().size)

        // Trash and restore.
        session.repo.moveToTrash(listOf(items[0].id))
        assertEquals(2, session.repo.library().first().size)
        assertEquals(1, session.repo.albumMedia(albumId).first().size)
        session.repo.restore(listOf(items[0].id))
        assertEquals(3, session.repo.library().first().size)

        // Reconcile removes orphaned files left by a crash.
        File(session.objects.root, "orphan-id.c").writeBytes(ByteArray(10))
        val rec = session.repo.reconcile()
        assertEquals(1, rec.orphanFilesRemoved)
        assertTrue(rec.missingContent.isEmpty())

        // Backup to a file.
        val backupFile = File(app.cacheDir, "test.nivabak")
        val result = session.backups.createBackup(Uri.fromFile(backupFile)) { _, _ -> }
        assertEquals(3, result.items)
        val backupBytes = backupFile.readBytes()
        photos.forEach { ph ->
            assertFalse("backup must not contain plaintext", String(backupBytes, Charsets.ISO_8859_1).contains(String(ph.readBytes().copyOfRange(300, 364), Charsets.ISO_8859_1)))
        }
        assertTrue(session.backups.inspect(Uri.fromFile(backupFile)) is BackupEngine.Inspection.SameVault)

        // Restore into a brand-new vault (as after a reinstall) using the recovery key.
        val keys2 = TestVault.keys()
        val created2 = keys2.create("731946".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val objects2 = ObjectStore(app).also { it.wipeAll() }
        val session2 = TestVault.session(keys2, created2.masterKey, objects2)
        assertEquals(BackupEngine.Inspection.NeedsRecoveryKey, session2.backups.inspect(Uri.fromFile(backupFile)))
        var threw = false
        try { session2.backups.restore(Uri.fromFile(backupFile), "0000-0000-0000-0000-0000-0000-0000-0000-00") { _, _ -> } } catch (_: BackupEngine.WrongRecoveryKeyException) { threw = true }
        assertTrue(threw)
        val restored = session2.backups.restore(Uri.fromFile(backupFile), created.recoveryKey) { _, _ -> }
        assertEquals(3, restored.restored)
        assertEquals(0, restored.failed)
        assertEquals(1, restored.albums)
        val items2 = session2.repo.library().first()
        assertEquals(3, items2.size)
        assertEquals(1, items2.count { it.favorite })
        val album2 = session2.repo.albumSummaries().first().single()
        assertEquals("Trips", album2.name)
        assertEquals(2, album2.itemCount)
        for (it2 in items2) {
            val out = ByteArrayOutputStream()
            session2.exporter.decryptTo(it2, out)
            assertArrayEquals(photos.first { p -> p.name == it2.displayName }.readBytes(), out.toByteArray())
        }
        // Restoring the same backup again adds nothing.
        val again = session2.backups.restore(Uri.fromFile(backupFile), created.recoveryKey) { _, _ -> }
        assertEquals(0, again.restored)
        assertEquals(3, again.skippedExisting)

        // Permanent delete removes the encrypted files.
        session2.repo.deleteForever(listOf(items2[0].id))
        assertFalse(objects2.content(items2[0].id).exists())

        session.close(); session2.close()
    }

    @Test fun corruptedFileIsDetectedNotShown() = runBlocking {
        val src = TestVault.jpeg(File(app.cacheDir, "c.jpg"))
        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val session = TestVault.session(keys, created.masterKey, ObjectStore(app).also { it.wipeAll() })
        session.importer.start(listOf(Uri.fromFile(src)))
        awaitImport(session)
        val item = session.repo.library().first().single()
        val f = session.objects.content(item.id)
        val bytes = f.readBytes(); bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 0x40).toByte(); f.writeBytes(bytes)
        var failed = false
        try { session.exporter.decryptTo(item, ByteArrayOutputStream()) } catch (_: java.io.IOException) { failed = true }
        assertTrue(failed)
        session.close()
    }

    @Test fun emptyFileIsSkipped() {
        val empty = File(app.cacheDir, "empty.txt").apply { writeText("") }
        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val session = TestVault.session(keys, created.masterKey, ObjectStore(app).also { it.wipeAll() })
        session.importer.start(listOf(Uri.fromFile(empty)))
        val p = awaitImport(session)
        assertEquals(1, p.failed)
        assertEquals(0, p.imported)
        session.close()
    }

    /** Audio, documents and other files: imported, kept apart from photos, encrypted, previewable, backed up. */
    @Test fun filesPipeline() = runBlocking {
        val srcDir = File(app.cacheDir, "files-src").apply { mkdirs() }
        val note = File(srcDir, "Passwords hint.txt").apply { writeText("Line one of a private note\nLine two\n" + "x".repeat(5000)) }
        val sheet = File(srcDir, "budget.csv").apply { writeText("month,amount\njan,1200\nfeb,1350\n") }
        val rng = java.util.Random(7)
        val audio = File(srcDir, "voice memo.mp3").apply { writeBytes(ByteArray(300_000).also(rng::nextBytes)) }
        val pdf = File(srcDir, "lease.pdf").apply { writeBytes("%PDF-1.4 not a real pdf".toByteArray() + ByteArray(2000).also(rng::nextBytes)) }
        val blob = File(srcDir, "keys.bin").apply { writeBytes(ByteArray(150_000).also(rng::nextBytes)) }
        val photo = TestVault.jpeg(File(srcDir, "IMG_1.jpg"))
        val all = listOf(note, sheet, audio, pdf, blob, photo)

        val keys = TestVault.keys()
        val created = keys.create("482913".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val session = TestVault.session(keys, created.masterKey, ObjectStore(app).also { it.wipeAll() })
        session.importer.start(all.map { Uri.fromFile(it) })
        val p = awaitImport(session)
        assertEquals("progress=$p", 6, p.imported)
        assertEquals(0, p.failed)

        val items = session.repo.library().first()
        val byName = items.associateBy { it.displayName }
        assertEquals(app.niva.vault.data.MediaKind.DOCUMENT, byName.getValue(note.name).kind)
        assertEquals(app.niva.vault.data.MediaKind.DOCUMENT, byName.getValue(sheet.name).kind)
        assertEquals(app.niva.vault.data.MediaKind.AUDIO, byName.getValue(audio.name).kind)
        assertEquals(app.niva.vault.data.MediaKind.DOCUMENT, byName.getValue(pdf.name).kind)
        assertEquals(app.niva.vault.data.MediaKind.FILE, byName.getValue(blob.name).kind)
        assertEquals(app.niva.vault.data.MediaKind.PHOTO, byName.getValue(photo.name).kind)
        assertEquals("audio/mpeg", byName.getValue(audio.name).mimeType)

        // Every file is encrypted at rest and decrypts to the exact original.
        for (src in all) {
            val item = byName.getValue(src.name)
            val stored = session.objects.content(item.id).readBytes()
            val original = src.readBytes()
            assertFalse("${src.name} stored in plaintext", String(stored, Charsets.ISO_8859_1).contains(String(original.copyOfRange(0, minOf(48, original.size)), Charsets.ISO_8859_1)))
            val out = ByteArrayOutputStream()
            session.exporter.decryptTo(item, out)
            assertArrayEquals(src.name, original, out.toByteArray())
        }

        // Text preview reads only the start, in memory.
        val prefix = app.niva.vault.media.DecryptedFiles.readPrefix(session, byName.getValue(note.name), 64)
        assertTrue(prefix.truncated)
        assertEquals(note.readBytes().copyOfRange(0, 64).toList(), prefix.bytes.toList())

        // Files stay out of the photo Library and are grouped by section in Files.
        val libraryUi = app.niva.vault.ui.library.buildLibrary(items.filter { it.isVisual }, app.niva.vault.ui.library.LibraryFilter.ALL, app.niva.vault.ui.library.LibrarySort.NEWEST, "")
        assertEquals(1, libraryUi.items.size)
        val files = app.niva.vault.ui.files.buildFiles(items, app.niva.vault.ui.files.FileSection.ALL, app.niva.vault.ui.files.FileSort.ADDED, "")
        assertEquals(5, files.totalCount)
        assertEquals(1, files.audioCount)
        assertEquals(3, files.documentCount)
        assertEquals(1, files.otherCount)
        assertEquals(listOf("Audio", "Documents", "Other"), files.rows.filterIsInstance<app.niva.vault.ui.files.FileListRow.Header>().map { it.label })

        // Stats count files separately.
        val stats = session.repo.stats()
        assertEquals(1, stats.photos)
        assertEquals(5, stats.files)

        // Hand-off grants are per item and dropped on lock.
        val uri = app.niva.vault.storage.VaultFileProvider.grant(app, byName.getValue(blob.name))
        assertEquals("content", uri.scheme)
        assertEquals("application/octet-stream", app.niva.vault.storage.VaultFileProvider().getType(uri))
        app.niva.vault.storage.VaultFileProvider.revokeAll()
        assertEquals(0, app.niva.vault.storage.VaultFileProvider.activeGrants())
        assertEquals(null, app.niva.vault.storage.VaultFileProvider().getType(uri))

        // Backup and restore keep every kind.
        val backupFile = File(app.cacheDir, "files.nivabak")
        assertEquals(6, session.backups.createBackup(Uri.fromFile(backupFile)) { _, _ -> }.items)
        assertFalse(String(backupFile.readBytes(), Charsets.ISO_8859_1).contains("Line one of a private note"))
        val keys2 = TestVault.keys()
        val created2 = keys2.create("731946".toCharArray(), KeyEnvelope.SecretKind.PIN)
        val session2 = TestVault.session(keys2, created2.masterKey, ObjectStore(app).also { it.wipeAll() })
        assertEquals(6, session2.backups.restore(Uri.fromFile(backupFile), created.recoveryKey) { _, _ -> }.restored)
        val restored = session2.repo.library().first().associateBy { it.displayName }
        assertEquals(app.niva.vault.data.MediaKind.AUDIO, restored.getValue(audio.name).kind)
        val out = ByteArrayOutputStream()
        session2.exporter.decryptTo(restored.getValue(note.name), out)
        assertArrayEquals(note.readBytes(), out.toByteArray())

        session.close(); session2.close()
    }
}

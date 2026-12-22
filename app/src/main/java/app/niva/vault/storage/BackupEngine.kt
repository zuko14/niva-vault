package app.niva.vault.storage

import android.content.Context
import android.net.Uri
import android.util.Base64
import app.niva.crypto.BackupContainer
import app.niva.crypto.CryptoIntegrityException
import app.niva.crypto.DecryptingReader
import app.niva.crypto.FileKeys
import app.niva.crypto.FileSource
import app.niva.crypto.MasterKey
import app.niva.crypto.RecoveryKey
import app.niva.crypto.Secure
import app.niva.crypto.UnsupportedFormatException
import app.niva.vault.data.AlbumEntity
import app.niva.vault.data.AlbumMediaRef
import app.niva.vault.data.MediaEntity
import app.niva.vault.data.MediaKind
import app.niva.vault.session.VaultSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Encrypted backup and restore through the system file picker (any folder, USB drive, SD card, or a
 * cloud folder the user chooses: the file stays encrypted end to end).
 */
class BackupEngine(private val context: Context, private val session: VaultSession) {

    data class BackupResult(val items: Int, val bytes: Long)

    suspend fun createBackup(target: Uri, onProgress: (done: Int, total: Int) -> Unit): BackupResult = withContext(Dispatchers.IO) {
        val repo = session.repo
        val items = repo.allMedia().filter { it.trashedAt == null && session.objects.content(it.id).exists() }
        val albums = repo.allAlbums()
        val refs = repo.allAlbumRefs().filter { r -> items.any { it.id == r.mediaId } }
        val (rSalt, rBlob) = session.manager.keys.recoverySealed()

        val manifestJson = JSONObject()
        manifestJson.put("format", 1)
        manifestJson.put("createdAt", System.currentTimeMillis())
        val arr = JSONArray()
        val objects = mutableListOf<java.io.File>()
        val fileKeys = mutableListOf<ByteArray>()
        try {
            for (m in items) {
                val fk = session.fileKey(m)
                fileKeys += fk
                val content = session.objects.content(m.id)
                val thumb = session.objects.thumbnail(m.id)
                val hasThumb = m.hasThumbnail && thumb.exists()
                arr.put(JSONObject().apply {
                    put("id", m.id); put("kind", m.kind.name); put("mime", m.mimeType); put("name", m.displayName)
                    put("size", m.sizeBytes); put("w", m.width); put("h", m.height); put("rot", m.rotation)
                    put("dur", m.durationMs); m.takenAt?.let { put("taken", it) }; put("imported", m.importedAt)
                    put("fav", m.favorite); put("hash", m.contentHash); put("pos", m.playbackPositionMs)
                    put("key", Base64.encodeToString(fk, Base64.NO_WRAP))
                    put("contentLen", content.length()); put("thumbLen", if (hasThumb) thumb.length() else 0L)
                })
                objects += content
                if (hasThumb) objects += thumb
            }
            manifestJson.put("items", arr)
            manifestJson.put("albums", JSONArray().apply {
                albums.forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id); put("name", a.name); put("createdAt", a.createdAt); a.coverMediaId?.let { put("cover", it) }
                        put("members", JSONArray(refs.filter { it.albumId == a.id }.map { it.mediaId }))
                    })
                }
            })
            val manifest = manifestJson.toString().toByteArray(Charsets.UTF_8)
            manifestJson.remove("items") // drop references to key strings early

            var bytes = 0L
            context.contentResolver.openOutputStream(target, "w")!!.use { raw ->
                BackupContainer.Writer(BufferedOutputStream(raw, 256 * 1024)).use { w ->
                    w.begin(session.masterKey, rSalt, rBlob, manifest, objects.size)
                    Secure.wipe(manifest)
                    objects.forEachIndexed { i, f ->
                        coroutineContext.ensureActive()
                        f.inputStream().buffered(256 * 1024).use { w.writeObject(f.length(), it) }
                        bytes += f.length()
                        onProgress(i + 1, objects.size)
                    }
                }
            }
            session.manager.settings.update { it.copy(lastBackupAt = System.currentTimeMillis(), lastBackupItems = items.size) }
            BackupResult(items.size, bytes)
        } finally {
            fileKeys.forEach { Secure.wipe(it) }
        }
    }

    sealed interface Inspection {
        /** Backup made by this vault: restorable without the recovery key. */
        data class SameVault(val items: Int) : Inspection
        /** Backup from another vault or a previous install: needs its recovery key. */
        data object NeedsRecoveryKey : Inspection
        data class Invalid(val reason: String) : Inspection
    }

    suspend fun inspect(source: Uri): Inspection = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(source)!!.use { ins ->
                BackupContainer.Reader(BufferedInputStream(ins)).use { r ->
                    try {
                        val manifest = r.openManifest(session.masterKey)
                        val count = JSONObject(String(manifest, Charsets.UTF_8)).getJSONArray("items").length()
                        Secure.wipe(manifest)
                        Inspection.SameVault(count)
                    } catch (_: CryptoIntegrityException) {
                        Inspection.NeedsRecoveryKey
                    }
                }
            }
        } catch (e: UnsupportedFormatException) {
            Inspection.Invalid(e.message ?: "Not a Niva backup")
        } catch (e: Exception) {
            Inspection.Invalid("This file could not be read")
        }
    }

    data class RestoreResult(val restored: Int, val skippedExisting: Int, val failed: Int, val albums: Int)

    class WrongRecoveryKeyException : Exception()

    /**
     * Restores every item that is not already in the vault. Item keys from the backup are re-wrapped under
     * this vault's master key, so a backup from another install merges cleanly.
     */
    suspend fun restore(source: Uri, recoveryKeyText: String?, onProgress: (done: Int, total: Int) -> Unit): RestoreResult =
        withContext(Dispatchers.IO) {
            val repo = session.repo
            context.contentResolver.openInputStream(source)!!.use { ins ->
                BackupContainer.Reader(BufferedInputStream(ins, 256 * 1024)).use { r ->
                    val manifestBytes: ByteArray = try {
                        r.openManifest(session.masterKey)
                    } catch (_: CryptoIntegrityException) {
                        val rk = recoveryKeyText?.let { RecoveryKey.parse(it) } ?: throw WrongRecoveryKeyException()
                        val backupMk: MasterKey = try { r.masterKeyFromRecovery(rk) } catch (_: CryptoIntegrityException) {
                            throw WrongRecoveryKeyException()
                        } finally { Secure.wipe(rk) }
                        backupMk.use { r.openManifest(it) }
                    }
                    val manifest = JSONObject(String(manifestBytes, Charsets.UTF_8))
                    Secure.wipe(manifestBytes)
                    val items = manifest.getJSONArray("items")
                    val idMap = HashMap<String, String>()
                    var restored = 0; var skipped = 0; var failed = 0
                    for (i in 0 until items.length()) {
                        coroutineContext.ensureActive()
                        val o = items.getJSONObject(i)
                        val contentLen = o.getLong("contentLen")
                        val thumbLen = o.getLong("thumbLen")
                        val fk = Base64.decode(o.getString("key"), Base64.NO_WRAP)
                        try {
                            val existing = repo.findByHash(o.getString("hash"))
                            if (existing != null) {
                                idMap[o.getString("id")] = existing.id
                                r.nextObject() // drained on next call
                                if (thumbLen > 0) r.nextObject()
                                skipped++
                                continue
                            }
                            val newId = if (repo.get(o.getString("id")) == null) o.getString("id") else UUID.randomUUID().toString()
                            val ok = receive(r, contentLen, thumbLen, fk, newId)
                            if (!ok) { failed++; session.objects.delete(newId); continue }
                            val content = session.objects.content(newId)
                            val thumb = session.objects.thumbnail(newId)
                            val imported = o.getLong("imported")
                            val taken = if (o.has("taken")) o.getLong("taken") else null
                            repo.insert(
                                MediaEntity(
                                    id = newId, kind = MediaKind.valueOf(o.getString("kind")), mimeType = o.getString("mime"),
                                    displayName = o.getString("name"), sizeBytes = o.getLong("size"),
                                    storedBytes = content.length() + (if (thumb.exists()) thumb.length() else 0),
                                    width = o.getInt("w"), height = o.getInt("h"), rotation = o.getInt("rot"), durationMs = o.getLong("dur"),
                                    takenAt = taken, importedAt = imported, sortTime = taken ?: imported, favorite = o.getBoolean("fav"),
                                    wrappedKey = session.masterKey.wrapItemKey(newId, fk), contentHash = o.getString("hash"),
                                    hasThumbnail = thumb.exists(), playbackPositionMs = o.optLong("pos", 0),
                                )
                            )
                            idMap[o.getString("id")] = newId
                            restored++
                        } finally {
                            Secure.wipe(fk)
                            onProgress(i + 1, items.length())
                        }
                    }
                    // Albums: merge by id.
                    val albums = manifest.optJSONArray("albums") ?: JSONArray()
                    var albumCount = 0
                    for (i in 0 until albums.length()) {
                        val a = albums.getJSONObject(i)
                        val id = a.getString("id")
                        if (!repo.albumExists(id)) {
                            repo.insertAlbum(AlbumEntity(id, a.getString("name"), a.getLong("createdAt"), a.optString("cover").takeIf { it.isNotEmpty() }?.let { idMap[it] }))
                            albumCount++
                        }
                        val members = a.getJSONArray("members")
                        val now = System.currentTimeMillis()
                        repo.insertRefs((0 until members.length()).mapNotNull { idMap[members.getString(it)] }.mapIndexed { k, m -> AlbumMediaRef(id, m, now + k) })
                    }
                    RestoreResult(restored, skipped, failed, albumCount)
                }
            }
        }

    /**
     * Reads the next one or two objects (always both, so the stream stays aligned), verifies them with the
     * item key, then moves them into place. Returns false if the content does not verify.
     */
    private fun receive(r: BackupContainer.Reader, contentLen: Long, thumbLen: Long, fk: ByteArray, id: String): Boolean {
        if (session.objects.freeBytes() < contentLen + 32L * 1024 * 1024) throw StorageFullException()
        val contentTmp = session.objects.newTemp()
        val thumbTmp = session.objects.newTemp()
        val ck = FileKeys.contentKey(fk)
        val tk = FileKeys.thumbnailKey(fk)
        try {
            val (len, stream) = r.nextObject()
            FileOutputStream(contentTmp).use { stream.copyTo(it, 256 * 1024) }
            var thumbWritten = false
            if (thumbLen > 0) {
                val (tl, ts) = r.nextObject()
                FileOutputStream(thumbTmp).use { ts.copyTo(it) }
                thumbWritten = tl == thumbLen
            }
            if (len != contentLen) return false
            val contentOk = runCatching { DecryptingReader(FileSource(contentTmp), ck).use { it.verifyAll() } }.isSuccess
            if (!contentOk) return false
            val thumbOk = thumbWritten && runCatching { DecryptingReader(FileSource(thumbTmp), tk).use { it.verifyAll() } }.isSuccess
            session.objects.moveIntoPlace(contentTmp, session.objects.content(id))
            if (thumbOk) session.objects.moveIntoPlace(thumbTmp, session.objects.thumbnail(id))
            return true
        } finally {
            contentTmp.delete(); thumbTmp.delete()
            Secure.wipe(ck, tk)
        }
    }
}

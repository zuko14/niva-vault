package app.niva.vault.session

import android.content.Context
import app.niva.crypto.MasterKey
import app.niva.vault.data.MediaEntity
import app.niva.vault.data.VaultDatabase
import app.niva.vault.data.VaultRepository
import app.niva.vault.media.ThumbnailCache
import app.niva.vault.storage.BackupEngine
import app.niva.vault.storage.ExportEngine
import app.niva.vault.storage.ImportEngine
import app.niva.vault.storage.ObjectStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Everything that exists only while the vault is unlocked. Closing it wipes the master key,
 * closes the encrypted database, cancels background work and empties decrypted caches.
 */
class VaultSession(
    val context: Context,
    val masterKey: MasterKey,
    val db: VaultDatabase,
    val objects: ObjectStore,
    val manager: SessionManager,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repo = VaultRepository(db, objects)
    val thumbnails = ThumbnailCache(this)
    val importer = ImportEngine(context, this)
    val exporter = ExportEngine(context, this)
    val backups = BackupEngine(context, this)

    @Volatile var isClosed = false
        private set

    /** Unwraps the per-item file key. Callers must wipe the result when done. */
    fun fileKey(item: MediaEntity): ByteArray = masterKey.unwrapItemKey(item.id, item.wrappedKey)

    fun close() {
        if (isClosed) return
        isClosed = true
        scope.cancel()
        thumbnails.clear()
        runCatching { db.close() }
        masterKey.close()
    }
}

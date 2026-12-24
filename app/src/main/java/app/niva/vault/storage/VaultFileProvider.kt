package app.niva.vault.storage

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import app.niva.vault.NivaApp
import app.niva.vault.data.MediaEntity
import app.niva.vault.media.DecryptedFiles
import kotlinx.coroutines.runBlocking
import java.io.FileNotFoundException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Hands one decrypted file to another app the user picked ("Open with another app"), without writing
 * a plaintext copy to storage.
 *
 * - Not exported. Another app can read a URI only through the one-time read grant on the intent Niva sends.
 * - Each URI carries a random 128-bit token for one item and expires after [GRANT_TTL_MS]. All tokens are
 *   dropped when the vault locks.
 * - The bytes come from an anonymous memory file (Android 11+) or a pipe, decrypted on request while the vault
 *   is unlocked. What the receiving app does with them afterwards is outside Niva's control, and the UI says so.
 */
class VaultFileProvider : ContentProvider() {
    private data class Grant(val mediaId: String, val name: String, val mime: String, val size: Long, val expiresAt: Long)

    companion object {
        private const val GRANT_TTL_MS = 10 * 60 * 1000L
        private val grants = ConcurrentHashMap<String, Grant>()
        private val random = SecureRandom()

        fun authority(context: Context) = context.packageName + ".vaultfiles"

        /** Creates a short-lived content URI for [item]. */
        fun grant(context: Context, item: MediaEntity): Uri {
            val bytes = ByteArray(16).also(random::nextBytes)
            val token = bytes.joinToString("") { "%02x".format(it) }
            grants[token] = Grant(item.id, item.displayName, item.mimeType, item.sizeBytes, SystemClock.elapsedRealtime() + GRANT_TTL_MS)
            return Uri.Builder().scheme("content").authority(authority(context)).appendPath(token).appendPath(item.displayName).build()
        }

        /** Called when the vault locks. */
        fun revokeAll() = grants.clear()

        internal fun activeGrants(): Int = grants.size
    }

    override fun onCreate(): Boolean = true

    private fun grantFor(uri: Uri): Grant {
        val token = uri.pathSegments.firstOrNull() ?: throw FileNotFoundException()
        val g = grants[token] ?: throw FileNotFoundException("No longer available")
        if (SystemClock.elapsedRealtime() > g.expiresAt) {
            grants.remove(token)
            throw FileNotFoundException("Expired")
        }
        return g
    }

    override fun getType(uri: Uri): String? = runCatching { grantFor(uri).mime }.getOrNull()

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val g = runCatching { grantFor(uri) }.getOrNull() ?: return null
        val cols = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }.toTypedArray()
        return MatrixCursor(cols, 1).apply {
            addRow(cols.map { if (it == OpenableColumns.DISPLAY_NAME) g.name else g.size })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read only")
        val g = grantFor(uri)
        val app = context?.applicationContext as? NivaApp ?: throw FileNotFoundException()
        val session = app.container.sessions.session ?: throw FileNotFoundException("Niva is locked")
        val item = runBlocking { session.repo.get(g.mediaId) } ?: throw FileNotFoundException()
        if (DecryptedFiles.canUseMemoryFiles && item.sizeBytes <= DecryptedFiles.MEMORY_LIMIT_BYTES) {
            return DecryptedFiles.toMemoryFile(session, item)
        }
        // Older Android or very large files: stream through a pipe (not seekable, but never on disk).
        val (read, write) = ParcelFileDescriptor.createReliablePipe()
        thread(name = "niva-handoff", isDaemon = true) {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { out -> session.exporter.decryptTo(item, out) }
            } catch (e: Exception) {
                runCatching { write.closeWithError("Could not read file") }
            }
        }
        return read
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

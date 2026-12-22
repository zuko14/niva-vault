package app.niva.vault.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.niva.crypto.DecryptingReader
import app.niva.crypto.FileKeys
import app.niva.crypto.FileSource
import app.niva.crypto.Secure
import app.niva.vault.data.MediaEntity
import app.niva.vault.session.VaultSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Writes decrypted copies to a folder the user picks. This is the only path that creates plaintext
 * outside the vault, and the UI says so before it runs.
 */
class ExportEngine(private val context: Context, private val session: VaultSession) {
    data class Result(val exported: Int, val failed: Int)

    suspend fun exportToTree(items: List<MediaEntity>, treeUri: Uri, onProgress: (Int) -> Unit = {}): Result =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
            var ok = 0
            var failed = 0
            items.forEachIndexed { i, item ->
                coroutineContext.ensureActive()
                val created = runCatching {
                    DocumentsContract.createDocument(resolver, parent, item.mimeType, item.displayName)
                }.getOrNull()
                if (created == null) { failed++; return@forEachIndexed }
                val success = runCatching { writePlain(item, created) }.isSuccess
                if (success) ok++ else {
                    failed++
                    runCatching { DocumentsContract.deleteDocument(resolver, created) }
                }
                onProgress(i + 1)
            }
            Result(ok, failed)
        }

    private fun writePlain(item: MediaEntity, target: Uri) {
        context.contentResolver.openOutputStream(target, "w")!!.use { out -> decryptTo(item, out) }
    }

    /** Streams the decrypted original into [out]. Verifies every chunk on the way. */
    internal fun decryptTo(item: MediaEntity, out: java.io.OutputStream) {
        val fileKey = session.fileKey(item)
        val key = FileKeys.contentKey(fileKey)
        try {
            DecryptingReader(FileSource(session.objects.content(item.id)), key).use { r ->
                r.inputStream().copyTo(out, 256 * 1024)
            }
        } finally {
            Secure.wipe(fileKey, key)
        }
    }
}

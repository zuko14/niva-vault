package app.niva.vault.media

import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.annotation.RequiresApi
import app.niva.crypto.DecryptingReader
import app.niva.crypto.FileKeys
import app.niva.crypto.FileSource
import app.niva.crypto.Secure
import app.niva.vault.data.MediaEntity
import app.niva.vault.session.VaultSession
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream

/**
 * Ways to read a decrypted item without writing it to storage.
 *
 * - [readPrefix]: the first bytes, into memory (text preview).
 * - [toMemoryFile]: the whole item in an anonymous in-memory file (memfd, Android 11+). It has no path, is never
 *   written to flash, and disappears when the last descriptor closes. Used for the PDF renderer, which needs a
 *   seekable file, and for "Open with another app".
 */
object DecryptedFiles {
    /** Largest item Niva will place in memory for preview or hand-off. */
    const val MEMORY_LIMIT_BYTES = 200L * 1024 * 1024

    val canUseMemoryFiles: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    data class Prefix(val bytes: ByteArray, val truncated: Boolean)

    fun readPrefix(session: VaultSession, item: MediaEntity, maxBytes: Int): Prefix {
        val fileKey = session.fileKey(item)
        val key = FileKeys.contentKey(fileKey)
        try {
            DecryptingReader(FileSource(session.objects.content(item.id)), key).use { r ->
                val want = minOf(r.plaintextSize, maxBytes.toLong()).toInt()
                val out = ByteArrayOutputStream(want)
                val buf = ByteArray(64 * 1024)
                var pos = 0L
                while (pos < want) {
                    val n = r.read(pos, buf, 0, minOf(buf.size.toLong(), want - pos).toInt())
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    pos += n
                }
                buf.fill(0)
                return Prefix(out.toByteArray(), r.plaintextSize > want)
            }
        } finally {
            Secure.wipe(fileKey, key)
        }
    }

    /**
     * Decrypts [item] into an anonymous memory file and returns a read-only-positioned descriptor at offset 0.
     * The caller owns the descriptor and must close it.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun toMemoryFile(session: VaultSession, item: MediaEntity): ParcelFileDescriptor {
        require(item.sizeBytes <= MEMORY_LIMIT_BYTES) { "Too large to open in memory" }
        val fd = Os.memfd_create("niva", 0)
        val pfd = ParcelFileDescriptor.dup(fd)
        try {
            // Closing this stream closes the original descriptor; the duplicate stays open.
            FileOutputStream(fd).use { out -> decryptInto(session, item, out) }
            Os.lseek(pfd.fileDescriptor, 0, OsConstants.SEEK_SET)
            return pfd
        } catch (e: Exception) {
            runCatching { pfd.close() }
            throw e
        }
    }

    private fun decryptInto(session: VaultSession, item: MediaEntity, out: java.io.OutputStream) {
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

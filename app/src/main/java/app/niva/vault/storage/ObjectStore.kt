package app.niva.vault.storage

import android.content.Context
import android.os.StatFs
import java.io.File
import java.util.UUID

/**
 * Encrypted object files in the app's private, no-backup storage.
 * File names are random ids and reveal nothing about content.
 */
class ObjectStore(context: Context) {
    val root: File = File(context.noBackupFilesDir, "vault/objects").apply { mkdirs() }
    private val tmp: File = File(context.noBackupFilesDir, "vault/tmp").apply { mkdirs() }

    fun content(id: String) = File(root, "$id.c")
    fun thumbnail(id: String) = File(root, "$id.t")
    fun newTemp(): File = File(tmp, UUID.randomUUID().toString() + ".part")

    fun delete(id: String) {
        content(id).delete()
        thumbnail(id).delete()
    }

    /** Removes partial files left by an interrupted import or restore. */
    fun clearTemp() {
        tmp.listFiles()?.forEach { it.delete() }
    }

    fun storedIds(): Set<String> =
        root.listFiles()?.mapNotNull { f -> f.name.substringBeforeLast('.').takeIf { f.name.endsWith(".c") } }?.toSet() ?: emptySet()

    fun totalBytes(): Long = root.listFiles()?.sumOf { it.length() } ?: 0L

    fun freeBytes(): Long = runCatching { StatFs(root.path).availableBytes }.getOrDefault(Long.MAX_VALUE)

    fun moveIntoPlace(temp: File, dest: File) {
        if (!temp.renameTo(dest)) {
            temp.copyTo(dest, overwrite = true)
            temp.delete()
        }
    }

    fun wipeAll() {
        root.deleteRecursively()
        tmp.deleteRecursively()
        root.mkdirs(); tmp.mkdirs()
    }
}

class StorageFullException : Exception("Not enough free storage")

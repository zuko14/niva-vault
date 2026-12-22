package app.niva.vault.media

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.niva.crypto.ByteArraySource
import app.niva.crypto.DecryptingReader
import app.niva.crypto.FileKeys
import app.niva.crypto.Secure
import app.niva.vault.data.MediaEntity
import app.niva.vault.session.VaultSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/**
 * Decrypted thumbnails live only in this in-memory LRU cache. Nothing decrypted is written to disk,
 * and the cache is emptied when the vault locks.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThumbnailCache(private val session: VaultSession) {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 6).coerceAtMost(96 * 1024L).toInt()
    private val cache = object : LruCache<String, ImageBitmap>(maxKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4) / 1024
    }
    private val io = Dispatchers.IO.limitedParallelism(4)

    fun peek(id: String): ImageBitmap? = cache.get(id)

    suspend fun load(item: MediaEntity): ImageBitmap? {
        cache.get(item.id)?.let { return it }
        if (!item.hasThumbnail) return null
        return withContext(io) {
            if (session.isClosed) return@withContext null
            val file = session.objects.thumbnail(item.id)
            if (!file.exists()) return@withContext null
            val fileKey = session.fileKey(item)
            val key = FileKeys.thumbnailKey(fileKey)
            try {
                val bytes = DecryptingReader(ByteArraySource(file.readBytes()), key).use { r ->
                    ByteArray(r.plaintextSize.toInt()).also { r.readFully(0, it, 0, it.size) }
                }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                Secure.wipe(bytes)
                bmp?.asImageBitmap()?.also { if (!session.isClosed) cache.put(item.id, it) }
            } catch (_: Exception) {
                null
            } finally {
                Secure.wipe(fileKey, key)
            }
        }
    }

    fun clear() = cache.evictAll()
}

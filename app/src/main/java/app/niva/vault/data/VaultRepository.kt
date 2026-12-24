package app.niva.vault.data

import androidx.room.withTransaction
import app.niva.vault.storage.ObjectStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

data class VaultStats(
    val photos: Int,
    val videos: Int,
    val favorites: Int,
    val trashed: Int,
    val plaintextBytes: Long,
    val storedBytes: Long,
    val photoBytes: Long,
    val videoBytes: Long,
    /** Audio, documents and other files. */
    val files: Int = 0,
    val fileBytes: Long = 0,
    val largest: List<MediaEntity>,
    val freeBytes: Long,
)

class VaultRepository(private val db: VaultDatabase, private val objects: ObjectStore) {
    private val media get() = db.media()
    private val albums get() = db.albums()

    fun library(): Flow<List<MediaEntity>> = media.observeLibrary()
    fun trash(): Flow<List<MediaEntity>> = media.observeTrash()
    fun item(id: String): Flow<MediaEntity?> = media.observe(id)
    fun albumSummaries(): Flow<List<AlbumSummary>> = albums.observeSummaries()
    fun album(id: String): Flow<AlbumEntity?> = albums.observe(id)
    fun albumMedia(id: String): Flow<List<MediaEntity>> = albums.observeMedia(id)
    fun albumIdsFor(mediaId: String): Flow<List<String>> = albums.observeAlbumIdsFor(mediaId)

    suspend fun get(id: String) = media.get(id)
    suspend fun getAll(ids: List<String>) = media.getAll(ids)
    suspend fun findByHash(hash: String) = media.findByHash(hash)
    suspend fun insert(item: MediaEntity) = media.insert(item)

    suspend fun setFavorite(ids: List<String>, favorite: Boolean) = media.setFavorite(ids, favorite)
    suspend fun moveToTrash(ids: List<String>) = media.setTrashed(ids, System.currentTimeMillis())
    suspend fun restore(ids: List<String>) = media.setTrashed(ids, null)
    suspend fun savePlayback(id: String, positionMs: Long) = media.setPlaybackPosition(id, positionMs)
    suspend fun rename(id: String, name: String) = media.rename(id, name.trim().take(200))

    /** Permanently removes rows and their encrypted files. This cannot be undone. */
    suspend fun deleteForever(ids: List<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.chunked(500).forEach { media.delete(it) }
        ids.forEach(objects::delete)
    }

    suspend fun emptyTrash() {
        val ids = media.trashedBefore(Long.MAX_VALUE)
        deleteForever(ids)
    }

    suspend fun purgeTrashOlderThan(days: Int) {
        val cutoff = System.currentTimeMillis() - days * 24L * 3600_000L
        deleteForever(media.trashedBefore(cutoff))
    }

    suspend fun createAlbum(name: String, mediaIds: List<String> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        db.withTransaction {
            albums.insert(AlbumEntity(id, name.trim().ifEmpty { "Untitled" }.take(80), now))
            if (mediaIds.isNotEmpty()) albums.insertRefs(mediaIds.mapIndexed { i, m -> AlbumMediaRef(id, m, now + i) })
        }
        return id
    }

    suspend fun addToAlbum(albumId: String, mediaIds: List<String>) {
        val now = System.currentTimeMillis()
        albums.insertRefs(mediaIds.mapIndexed { i, m -> AlbumMediaRef(albumId, m, now + i) })
    }

    suspend fun removeFromAlbum(albumId: String, mediaIds: List<String>) = albums.removeRefs(albumId, mediaIds)
    suspend fun renameAlbum(id: String, name: String) = albums.rename(id, name.trim().ifEmpty { "Untitled" }.take(80))
    suspend fun setAlbumCover(id: String, mediaId: String?) = albums.setCover(id, mediaId)
    suspend fun deleteAlbum(id: String) = albums.delete(id)

    suspend fun allMedia() = media.everything()
    suspend fun allAlbums() = albums.all()
    suspend fun allAlbumRefs() = albums.allRefs()
    suspend fun albumExists(id: String) = albums.exists(id) > 0
    suspend fun insertAlbum(a: AlbumEntity) = albums.insert(a)
    suspend fun insertRefs(refs: List<AlbumMediaRef>) = albums.insertRefs(refs)

    suspend fun stats(): VaultStats = withContext(Dispatchers.IO) {
        val all = media.everything()
        val live = all.filter { it.trashedAt == null }
        VaultStats(
            photos = live.count { it.isPhoto },
            videos = live.count { it.isVideo },
            favorites = live.count { it.favorite },
            trashed = all.size - live.size,
            plaintextBytes = all.sumOf { it.sizeBytes },
            storedBytes = objects.totalBytes(),
            photoBytes = live.filter { it.isPhoto }.sumOf { it.storedBytes },
            videoBytes = live.filter { it.isVideo }.sumOf { it.storedBytes },
            files = live.count { it.isFile },
            fileBytes = live.filter { it.isFile }.sumOf { it.storedBytes },
            largest = live.sortedByDescending { it.storedBytes }.take(5),
            freeBytes = objects.freeBytes(),
        )
    }

    data class Reconciliation(val orphanFilesRemoved: Int, val missingContent: List<String>)

    /**
     * Keeps database and disk consistent after crashes: deletes encrypted files that no row points to,
     * and reports rows whose content file is missing.
     */
    suspend fun reconcile(): Reconciliation = withContext(Dispatchers.IO) {
        objects.clearTemp()
        val ids = media.allIds().toSet()
        val onDisk = objects.storedIds()
        val orphans = onDisk - ids
        orphans.forEach(objects::delete)
        // Thumbnails without content
        objects.root.listFiles()?.filter { it.name.endsWith(".t") && it.name.removeSuffix(".t") !in ids }?.forEach { it.delete() }
        Reconciliation(orphans.size, (ids - onDisk).toList())
    }
}

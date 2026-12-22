package app.niva.vault.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM media WHERE trashedAt IS NULL ORDER BY sortTime DESC")
    fun observeLibrary(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC")
    fun observeTrash(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun get(id: String): MediaEntity?

    @Query("SELECT * FROM media WHERE id = :id")
    fun observe(id: String): Flow<MediaEntity?>

    @Query("SELECT * FROM media WHERE id IN (:ids)")
    suspend fun getAll(ids: List<String>): List<MediaEntity>

    @Query("SELECT * FROM media")
    suspend fun everything(): List<MediaEntity>

    @Query("SELECT * FROM media WHERE contentHash = :hash LIMIT 1")
    suspend fun findByHash(hash: String): MediaEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: MediaEntity)

    @Query("UPDATE media SET favorite = :favorite WHERE id IN (:ids)")
    suspend fun setFavorite(ids: List<String>, favorite: Boolean)

    @Query("UPDATE media SET trashedAt = :at WHERE id IN (:ids)")
    suspend fun setTrashed(ids: List<String>, at: Long?)

    @Query("UPDATE media SET playbackPositionMs = :pos WHERE id = :id")
    suspend fun setPlaybackPosition(id: String, pos: Long)

    @Query("UPDATE media SET displayName = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("DELETE FROM media WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("SELECT id FROM media WHERE trashedAt IS NOT NULL AND trashedAt < :before")
    suspend fun trashedBefore(before: Long): List<String>

    @Query("SELECT id FROM media")
    suspend fun allIds(): List<String>
}

@Dao
interface AlbumDao {
    @Query(
        """
        SELECT a.id AS id, a.name AS name, a.createdAt AS createdAt,
          (SELECT COUNT(*) FROM album_media am JOIN media m ON m.id = am.mediaId
             WHERE am.albumId = a.id AND m.trashedAt IS NULL) AS itemCount,
          COALESCE(
            (SELECT m.id FROM media m WHERE m.id = a.coverMediaId AND m.trashedAt IS NULL),
            (SELECT am.mediaId FROM album_media am JOIN media m ON m.id = am.mediaId
               WHERE am.albumId = a.id AND m.trashedAt IS NULL ORDER BY am.addedAt DESC LIMIT 1)
          ) AS coverId
        FROM albums a ORDER BY a.createdAt DESC
        """
    )
    fun observeSummaries(): Flow<List<AlbumSummary>>

    @Query("SELECT * FROM albums WHERE id = :id")
    fun observe(id: String): Flow<AlbumEntity?>

    @Query("SELECT * FROM albums")
    suspend fun all(): List<AlbumEntity>

    @Query("SELECT * FROM album_media")
    suspend fun allRefs(): List<AlbumMediaRef>

    @Query(
        """
        SELECT m.* FROM media m JOIN album_media am ON am.mediaId = m.id
        WHERE am.albumId = :albumId AND m.trashedAt IS NULL ORDER BY m.sortTime DESC
        """
    )
    fun observeMedia(albumId: String): Flow<List<MediaEntity>>

    @Query("SELECT albumId FROM album_media WHERE mediaId = :mediaId")
    fun observeAlbumIdsFor(mediaId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(album: AlbumEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRefs(refs: List<AlbumMediaRef>)

    @Query("DELETE FROM album_media WHERE albumId = :albumId AND mediaId IN (:mediaIds)")
    suspend fun removeRefs(albumId: String, mediaIds: List<String>)

    @Query("UPDATE albums SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("UPDATE albums SET coverMediaId = :mediaId WHERE id = :id")
    suspend fun setCover(id: String, mediaId: String?)

    @Query("DELETE FROM albums WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM albums WHERE id = :id")
    suspend fun exists(id: String): Int

    @Transaction
    suspend fun createWith(album: AlbumEntity, mediaIds: List<String>) {
        insert(album)
        if (mediaIds.isNotEmpty()) insertRefs(mediaIds.map { AlbumMediaRef(album.id, it, System.currentTimeMillis()) })
    }
}

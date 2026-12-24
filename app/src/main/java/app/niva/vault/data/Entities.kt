package app.niva.vault.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * What an item is. Stored by ordinal, so new kinds are only ever appended (never reordered),
 * which keeps existing vaults readable without a database migration.
 */
enum class MediaKind { PHOTO, VIDEO, AUDIO, DOCUMENT, FILE }

@Entity(
    tableName = "media",
    indices = [Index("contentHash"), Index("sortTime"), Index("trashedAt")],
)
data class MediaEntity(
    @PrimaryKey val id: String,
    val kind: MediaKind,
    val mimeType: String,
    val displayName: String,
    /** Plaintext size in bytes. */
    val sizeBytes: Long,
    /** Size on disk of the encrypted content + thumbnail. */
    val storedBytes: Long,
    val width: Int,
    val height: Int,
    /** Clockwise rotation in degrees from EXIF or video metadata. */
    val rotation: Int,
    val durationMs: Long,
    /** Capture time when known, else null. */
    val takenAt: Long?,
    val importedAt: Long,
    /** takenAt ?: importedAt, stored for indexed sorting. */
    val sortTime: Long,
    val favorite: Boolean = false,
    /** Per-item file key wrapped under the master key (AES-GCM, bound to [id]). */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val wrappedKey: ByteArray,
    /** SHA-256 of the original bytes, for duplicate detection. Lives only inside the encrypted database. */
    val contentHash: String,
    val hasThumbnail: Boolean,
    val playbackPositionMs: Long = 0,
    val trashedAt: Long? = null,
) {
    val isVideo: Boolean get() = kind == MediaKind.VIDEO
    val isPhoto: Boolean get() = kind == MediaKind.PHOTO
    val isAudio: Boolean get() = kind == MediaKind.AUDIO
    /** Photos and videos: shown in the Library grid and the swipeable viewer. */
    val isVisual: Boolean get() = kind == MediaKind.PHOTO || kind == MediaKind.VIDEO
    /** Audio, documents and other files: shown in the Files tab. */
    val isFile: Boolean get() = !isVisual
    /** Lower-case file extension without the dot, or "" when the name has none. */
    val extension: String get() = displayName.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..6 } ?: ""
    val aspectRatio: Float
        get() {
            if (width <= 0 || height <= 0) return 1f
            val swap = rotation % 180 != 0
            return if (swap) height.toFloat() / width else width.toFloat() / height
        }

    override fun equals(other: Any?): Boolean = other is MediaEntity && other.id == id && other.favorite == favorite &&
        other.trashedAt == trashedAt && other.playbackPositionMs == playbackPositionMs && other.displayName == displayName
    override fun hashCode(): Int = id.hashCode()
}

@Entity(tableName = "albums")
data class AlbumEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val coverMediaId: String? = null,
)

@Entity(
    tableName = "album_media",
    primaryKeys = ["albumId", "mediaId"],
    foreignKeys = [
        ForeignKey(entity = AlbumEntity::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = MediaEntity::class, parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("mediaId")],
)
data class AlbumMediaRef(
    val albumId: String,
    val mediaId: String,
    val addedAt: Long,
)

/** Album row for lists: count and cover resolved in SQL. */
data class AlbumSummary(
    val id: String,
    val name: String,
    val createdAt: Long,
    val itemCount: Int,
    val coverId: String?,
)

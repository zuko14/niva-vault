package app.niva.vault.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import app.niva.crypto.ChunkedStream
import app.niva.crypto.FileKeys
import app.niva.crypto.Secure
import app.niva.vault.data.MediaEntity
import app.niva.vault.data.MediaKind
import app.niva.vault.media.MediaDecoding
import app.niva.vault.session.VaultSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class ImportProgress(
    val total: Int,
    val processed: Int = 0,
    val imported: Int = 0,
    val duplicates: Int = 0,
    val failed: Int = 0,
    val currentName: String? = null,
    val finished: Boolean = false,
    val stoppedForSpace: Boolean = false,
) {
    val fraction: Float get() = if (total == 0) 1f else processed.toFloat() / total
}

/**
 * Copies picked photos, videos, audio, documents and any other file into the vault. Every item is
 * encrypted while it is read, so no plaintext copy is written. The originals are never touched.
 */
class ImportEngine(private val context: Context, private val session: VaultSession) {
    private val _progress = MutableStateFlow<ImportProgress?>(null)
    val progress: StateFlow<ImportProgress?> = _progress.asStateFlow()
    private var job: Job? = null

    val isRunning: Boolean get() = job?.isActive == true

    fun start(uris: List<Uri>, albumId: String? = null) {
        if (uris.isEmpty()) return
        if (isRunning) return
        _progress.value = ImportProgress(total = uris.size)
        job = session.scope.launch {
            val importedIds = mutableListOf<String>()
            try {
                for (uri in uris) {
                    if (!isActive) break
                    val p = _progress.value ?: break
                    _progress.value = p.copy(currentName = displayName(uri))
                    val outcome = try {
                        importOne(uri)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: StorageFullException) {
                        _progress.value = _progress.value?.copy(stoppedForSpace = true)
                        break
                    } catch (_: Exception) {
                        Outcome.Failed
                    }
                    val cur = _progress.value ?: break
                    _progress.value = when (outcome) {
                        is Outcome.Imported -> { importedIds += outcome.id; cur.copy(processed = cur.processed + 1, imported = cur.imported + 1) }
                        is Outcome.Duplicate -> { importedIds += outcome.existingId; cur.copy(processed = cur.processed + 1, duplicates = cur.duplicates + 1) }
                        Outcome.Failed -> cur.copy(processed = cur.processed + 1, failed = cur.failed + 1)
                    }
                }
                if (albumId != null && importedIds.isNotEmpty()) runCatching { session.repo.addToAlbum(albumId, importedIds) }
            } finally {
                _progress.value = _progress.value?.copy(finished = true, currentName = null)
            }
        }
    }

    fun cancel() { job?.cancel() }
    fun dismiss() { if (!isRunning) _progress.value = null }

    private sealed interface Outcome {
        data class Imported(val id: String) : Outcome
        data class Duplicate(val existingId: String) : Outcome
        data object Failed : Outcome
    }

    private data class SourceInfo(val name: String, val size: Long, val mime: String)

    private fun displayName(uri: Uri): String = runCatching { query(uri).name }.getOrDefault("item")

    private fun query(uri: Uri): SourceInfo {
        if (uri.scheme == "file") {
            val f = java.io.File(requireNotNull(uri.path))
            return SourceInfo(f.name, f.length(), FileTypes.guessMime(f.name))
        }
        var name = "item"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
        val mime = FileTypes.resolveMime(context.contentResolver.getType(uri), name)
        return SourceInfo(name, size, mime)
    }

    private suspend fun importOne(uri: Uri): Outcome {
        val info = query(uri)
        val kind = FileTypes.kindOf(info.mime, info.name)
        val needed = (if (info.size > 0) info.size else 0L) + 64L * 1024 * 1024
        if (session.objects.freeBytes() < needed) throw StorageFullException()

        val id = UUID.randomUUID().toString()
        val fileKey = FileKeys.newFileKey()
        val contentKey = FileKeys.contentKey(fileKey)
        val thumbKey = FileKeys.thumbnailKey(fileKey)
        val contentTmp = session.objects.newTemp()
        val thumbTmp = session.objects.newTemp()
        try {
            // 1. Stream-encrypt the original while hashing it.
            val digest = MessageDigest.getInstance("SHA-256")
            var plainBytes = 0L
            val input = context.contentResolver.openInputStream(uri) ?: return Outcome.Failed
            DigestInputStream(input, digest).use { src ->
                FileOutputStream(contentTmp).use { fos ->
                    val enc = ChunkedStream.encryptingStream(fos.buffered(256 * 1024), contentKey, ChunkedStream.KIND_CONTENT)
                    enc.use { out ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val n = src.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            plainBytes += n
                        }
                        buf.fill(0)
                    }
                }
            }
            if (plainBytes == 0L) return Outcome.Failed
            val hash = digest.digest().joinToString("") { "%02x".format(it) }

            session.repo.findByHash(hash)?.let { existing ->
                if (existing.trashedAt != null) session.repo.restore(listOf(existing.id))
                return Outcome.Duplicate(existing.id)
            }

            // 2. Metadata and an encrypted thumbnail, read from the original (never from a plaintext copy).
            val meta = when (kind) {
                MediaKind.PHOTO -> photoMeta(uri)
                MediaKind.VIDEO -> videoMeta(uri)
                MediaKind.AUDIO -> audioMeta(uri)
                MediaKind.DOCUMENT -> if (FileTypes.isPdf(info.mime, info.name)) pdfMeta(uri) else Meta.NONE
                MediaKind.FILE -> Meta.NONE
            }
            var hasThumb = false
            meta.thumbnail?.let { bmp ->
                val bos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 84, bos)
                bmp.recycle()
                val jpeg = bos.toByteArray()
                thumbTmp.writeBytes(ChunkedStream.encrypt(jpeg, thumbKey, ChunkedStream.KIND_THUMBNAIL))
                Secure.wipe(jpeg)
                hasThumb = true
            }

            // 3. Move into place, then record. A crash between these leaves an orphan that reconcile() removes.
            val contentFile = session.objects.content(id)
            val thumbFile = session.objects.thumbnail(id)
            session.objects.moveIntoPlace(contentTmp, contentFile)
            if (hasThumb) session.objects.moveIntoPlace(thumbTmp, thumbFile)
            val now = System.currentTimeMillis()
            session.repo.insert(
                MediaEntity(
                    id = id, kind = kind, mimeType = info.mime, displayName = info.name,
                    sizeBytes = plainBytes, storedBytes = contentFile.length() + (if (hasThumb) thumbFile.length() else 0),
                    width = meta.width, height = meta.height, rotation = meta.rotation, durationMs = meta.durationMs,
                    takenAt = meta.takenAt, importedAt = now, sortTime = meta.takenAt ?: now,
                    wrappedKey = session.masterKey.wrapItemKey(id, fileKey), contentHash = hash, hasThumbnail = hasThumb,
                )
            )
            return Outcome.Imported(id)
        } catch (e: Exception) {
            session.objects.delete(id)
            throw e
        } finally {
            contentTmp.delete()
            thumbTmp.delete()
            Secure.wipe(fileKey, contentKey, thumbKey)
        }
    }

    private class Meta(
        val width: Int, val height: Int, val rotation: Int, val durationMs: Long, val takenAt: Long?, val thumbnail: Bitmap?,
    ) {
        companion object { val NONE get() = Meta(0, 0, 0, 0, null, null) }
    }

    /** Length and embedded cover art (if any), read from the original. */
    private fun audioMeta(uri: Uri): Meta {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val art = runCatching {
                r.embeddedPicture?.let { bytes ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = MediaDecoding.sampleSize(bounds.outWidth, bounds.outHeight, THUMB_SIDE, THUMB_SIDE)
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { scaleDown(it) }
                }
            }.getOrNull()
            Meta(art?.width ?: 0, art?.height ?: 0, 0, duration, null, art)
        } catch (_: Throwable) {
            Meta.NONE
        } finally {
            runCatching { r.release() }
        }
    }

    /** Page size and a rendering of the first page, read from the original through the system renderer. */
    private fun pdfMeta(uri: Uri): Meta = try {
        pdfMetaOrNull(uri) ?: Meta.NONE
    } catch (_: Throwable) {
        // A damaged or password-protected PDF still imports; it just has no preview picture.
        Meta.NONE
    }

    private fun pdfMetaOrNull(uri: Uri): Meta? {
        val pfd = if (uri.scheme == "file") {
            android.os.ParcelFileDescriptor.open(java.io.File(requireNotNull(uri.path)), android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        } else {
            context.contentResolver.openFileDescriptor(uri, "r")
        } ?: return null
        return pfd.use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount == 0) return null
                renderer.openPage(0).use { page ->
                    val scale = THUMB_SIDE.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return Meta(page.width, page.height, 0, 0, null, bmp)
                }
            }
        }
    }

    private fun photoMeta(uri: Uri): Meta {
        var rotation = 0
        var takenAt: Long? = null
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { s ->
                val exif = ExifInterface(s)
                rotation = exif.rotationDegrees
                val dt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                takenAt = dt?.let { parseExifDate(it) }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val thumb = runCatching { photoThumbnail(uri, bounds.outWidth, bounds.outHeight, rotation) }.getOrNull()
        return Meta(bounds.outWidth.coerceAtLeast(0), bounds.outHeight.coerceAtLeast(0), rotation, 0, takenAt, thumb)
    }

    private fun photoThumbnail(uri: Uri, w: Int, h: Int, rotation: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val src = ImageDecoder.createSource(context.contentResolver, uri)
                return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    val s = info.size
                    val scale = THUMB_SIDE.toFloat() / maxOf(s.width, s.height)
                    if (scale < 1f) decoder.setTargetSize((s.width * scale).toInt().coerceAtLeast(1), (s.height * scale).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }
        }
        if (w <= 0 || h <= 0) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = MediaDecoding.sampleSize(w, h, THUMB_SIDE, THUMB_SIDE) }
        val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        return MediaDecoding.rotate(scaleDown(bmp), rotation)
    }

    private fun scaleDown(bmp: Bitmap): Bitmap {
        val scale = THUMB_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        if (scale >= 1f) return bmp
        val out = Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
        if (out !== bmp) bmp.recycle()
        return out
    }

    private fun videoMeta(uri: Uri): Meta {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val date = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.let { parseVideoDate(it) }
            val at = (minOf(1000L, duration / 3)).coerceAtLeast(0) * 1000
            val frame = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && w > 0 && h > 0) {
                    val swap = rot % 180 != 0
                    val (vw, vh) = if (swap) h to w else w to h
                    val scale = THUMB_SIDE.toFloat() / maxOf(vw, vh)
                    r.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, (vw * scale).toInt().coerceAtLeast(1), (vh * scale).toInt().coerceAtLeast(1))
                } else {
                    r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { scaleDown(it) }
                }
            }.getOrNull()
            return Meta(w, h, rot, duration, date, frame)
        } catch (_: Exception) {
            return Meta(0, 0, 0, 0, null, null)
        } finally {
            runCatching { r.release() }
        }
    }

    companion object {
        const val THUMB_SIDE = 512

        fun parseExifDate(s: String): Long? = runCatching {
            SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(s.trim())?.time
        }.getOrNull()

        fun parseVideoDate(s: String): Long? = runCatching {
            val f = SimpleDateFormat("yyyyMMdd'T'HHmmss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            f.parse(s.trim())?.time?.takeIf { it > 31_536_000_000L } // ignore 1970/1904 placeholder dates
        }.getOrNull()

    }
}

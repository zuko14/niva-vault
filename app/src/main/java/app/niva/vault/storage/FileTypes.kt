package app.niva.vault.storage

import app.niva.vault.data.MediaEntity
import app.niva.vault.data.MediaKind
import java.util.Locale

/**
 * Decides what kind of item a file is and how Niva can show it. Pure functions, unit-tested.
 * The system's MIME type is trusted first; the file name is only used when the system gives none
 * (or the generic "application/octet-stream").
 */
object FileTypes {
    private const val GENERIC = "application/octet-stream"

    private val byExtension: Map<String, String> = mapOf(
        // images and video
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "webp" to "image/webp", "gif" to "image/gif",
        "heic" to "image/heif", "heif" to "image/heif", "avif" to "image/avif", "bmp" to "image/bmp",
        "mp4" to "video/mp4", "m4v" to "video/mp4", "mov" to "video/quicktime", "webm" to "video/webm",
        "mkv" to "video/x-matroska", "3gp" to "video/3gpp",
        // audio
        "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "wav" to "audio/wav", "ogg" to "audio/ogg",
        "oga" to "audio/ogg", "opus" to "audio/opus", "flac" to "audio/flac", "amr" to "audio/amr", "mid" to "audio/midi",
        "midi" to "audio/midi", "wma" to "audio/x-ms-wma", "aiff" to "audio/aiff",
        // documents
        "pdf" to "application/pdf",
        "txt" to "text/plain", "md" to "text/markdown", "csv" to "text/csv", "tsv" to "text/tab-separated-values",
        "log" to "text/plain", "json" to "application/json", "xml" to "application/xml", "yaml" to "text/yaml",
        "yml" to "text/yaml", "ini" to "text/plain", "html" to "text/html", "htm" to "text/html", "rtf" to "application/rtf",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "odt" to "application/vnd.oasis.opendocument.text",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        "epub" to "application/epub+zip",
        // other
        "zip" to "application/zip", "apk" to "application/vnd.android.package-archive", "vcf" to "text/x-vcard",
    )

    private val documentMimes = setOf(
        "application/pdf", "application/json", "application/xml", "application/rtf", "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.spreadsheet",
        "application/vnd.oasis.opendocument.presentation", "application/epub+zip",
    )

    /** What the "Documents" picker offers. The system file picker does not take wildcards inside a subtype. */
    val pickerDocuments: Array<String> = (documentMimes + "text/*").toTypedArray()
    val pickerAudio: Array<String> = arrayOf("audio/*")
    val pickerAny: Array<String> = arrayOf("*/*")
    val pickerVisual: Array<String> = arrayOf("image/*", "video/*")

    fun guessMime(name: String): String = byExtension[extensionOf(name)] ?: GENERIC

    /** The resolver's type when it is specific, else a guess from the name. */
    fun resolveMime(reported: String?, name: String): String {
        val r = reported?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()
        return if (r.isNullOrEmpty() || r == GENERIC || r == "*/*") guessMime(name) else r
    }

    fun kindOf(mime: String, name: String): MediaKind {
        val m = mime.lowercase(Locale.ROOT)
        return when {
            m.startsWith("image/") -> MediaKind.PHOTO
            m.startsWith("video/") -> MediaKind.VIDEO
            m.startsWith("audio/") || m == "application/ogg" -> MediaKind.AUDIO
            m.startsWith("text/") || m in documentMimes -> MediaKind.DOCUMENT
            m == GENERIC -> kindOfName(name)
            else -> MediaKind.FILE
        }
    }

    private fun kindOfName(name: String): MediaKind {
        val guessed = guessMime(name)
        return if (guessed == GENERIC) MediaKind.FILE else kindOf(guessed, name)
    }

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun isPdf(mime: String, name: String) = mime == "application/pdf" || extensionOf(name) == "pdf"

    /** Plain text Niva can show inline (not HTML or RTF, which would show as markup). */
    fun isText(mime: String, name: String): Boolean {
        val m = mime.lowercase(Locale.ROOT)
        if (m == "text/html" || m == "application/rtf" || m == "text/rtf") return false
        return m.startsWith("text/") || m == "application/json" || m == "application/xml" ||
            extensionOf(name) in setOf("txt", "md", "csv", "tsv", "log", "json", "xml", "yaml", "yml", "ini")
    }

    /** Text that reads better in a fixed-width font. */
    fun isCodeLike(name: String) = extensionOf(name) in setOf("csv", "tsv", "log", "json", "xml", "yaml", "yml", "ini")

    fun isPdf(item: MediaEntity) = isPdf(item.mimeType, item.displayName)
    fun isText(item: MediaEntity) = isText(item.mimeType, item.displayName)

    /** Short type label for lists: "PDF", "MP3", "Word", "Spreadsheet". */
    fun label(item: MediaEntity): String = label(item.mimeType, item.displayName)

    fun label(mime: String, name: String): String {
        val ext = extensionOf(name)
        return when {
            isPdf(mime, name) -> "PDF"
            ext in setOf("doc", "docx", "odt", "rtf") -> "Document"
            ext in setOf("xls", "xlsx", "ods", "csv", "tsv") -> "Spreadsheet"
            ext in setOf("ppt", "pptx", "odp") -> "Slides"
            ext == "epub" -> "E-book"
            ext.isNotEmpty() && ext.length <= 5 -> ext.uppercase(Locale.ROOT)
            mime.startsWith("audio/") -> "Audio"
            mime.startsWith("text/") -> "Text"
            else -> "File"
        }
    }

    /** Name without its extension, for titles. */
    fun baseName(name: String): String {
        val i = name.lastIndexOf('.')
        return if (i > 0) name.substring(0, i) else name
    }
}

package app.niva.vault.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.niva.vault.data.MediaEntity
import app.niva.vault.data.MediaKind
import app.niva.vault.session.VaultSession
import app.niva.vault.storage.FileTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class FileSection(val label: String) { ALL("All"), AUDIO("Audio"), DOCUMENTS("Documents"), OTHER("Other"), FAVORITES("Favourites") }
enum class FileSort(val label: String) { ADDED("Recently added"), NAME("Name A to Z"), LARGEST("Largest first"), LONGEST("Longest audio first") }

/** One line of the Files list: a group header or a file. */
sealed interface FileListRow {
    val key: String
    data class Header(val label: String, val count: Int, override val key: String) : FileListRow
    data class Item(val item: MediaEntity) : FileListRow { override val key get() = item.id }
}

data class FilesUi(
    val loading: Boolean = true,
    val totalCount: Int = 0,
    val audioCount: Int = 0,
    val documentCount: Int = 0,
    val otherCount: Int = 0,
    val totalBytes: Long = 0,
    val items: List<MediaEntity> = emptyList(),
    val rows: List<FileListRow> = emptyList(),
) {
    fun count(section: FileSection): Int? = when (section) {
        FileSection.AUDIO -> audioCount
        FileSection.DOCUMENTS -> documentCount
        FileSection.OTHER -> otherCount
        else -> null
    }
}

private fun MediaEntity.section(): FileSection = when (kind) {
    MediaKind.AUDIO -> FileSection.AUDIO
    MediaKind.DOCUMENT -> FileSection.DOCUMENTS
    else -> FileSection.OTHER
}

/**
 * Filters, searches, sorts and groups the non-visual items. Pure, so it is unit-tested.
 * In "All", files are grouped by section so audio, documents and everything else stay apart.
 */
fun buildFiles(all: List<MediaEntity>, section: FileSection, sort: FileSort, query: String): FilesUi {
    val files = all.filter { it.isFile }
    val q = query.trim().lowercase()
    val filtered = files.filter { m ->
        val inSection = when (section) {
            FileSection.ALL -> true
            FileSection.FAVORITES -> m.favorite
            else -> m.section() == section
        }
        inSection && (q.isEmpty() || m.displayName.lowercase().contains(q) || FileTypes.label(m).lowercase().contains(q))
    }
    val sorted = when (sort) {
        FileSort.ADDED -> filtered.sortedByDescending { it.importedAt }
        FileSort.NAME -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
        FileSort.LARGEST -> filtered.sortedByDescending { it.sizeBytes }
        FileSort.LONGEST -> filtered.sortedWith(compareByDescending<MediaEntity> { it.durationMs }.thenByDescending { it.importedAt })
    }
    val rows = if (section == FileSection.ALL) {
        listOf(FileSection.AUDIO, FileSection.DOCUMENTS, FileSection.OTHER).flatMap { s ->
            val group = sorted.filter { it.section() == s }
            if (group.isEmpty()) emptyList() else listOf(FileListRow.Header(s.label, group.size, "h-${s.name}")) + group.map { FileListRow.Item(it) }
        }
    } else {
        sorted.map { FileListRow.Item(it) }
    }
    // In "All", open order follows what you see: grouped.
    val ordered = rows.filterIsInstance<FileListRow.Item>().map { it.item }
    return FilesUi(
        loading = false,
        totalCount = files.size,
        audioCount = files.count { it.section() == FileSection.AUDIO },
        documentCount = files.count { it.section() == FileSection.DOCUMENTS },
        otherCount = files.count { it.section() == FileSection.OTHER },
        totalBytes = files.sumOf { it.sizeBytes },
        items = ordered,
        rows = rows,
    )
}

class FilesViewModel(private val session: VaultSession) : ViewModel() {
    val section = MutableStateFlow(FileSection.ALL)
    val sort = MutableStateFlow(FileSort.ADDED)
    val query = MutableStateFlow("")
    val selection = MutableStateFlow<Set<String>>(emptySet())

    val ui: StateFlow<FilesUi> = combine(session.repo.library(), section, sort, query) { all, s, o, q -> buildFiles(all, s, o, q) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FilesUi())

    fun toggle(id: String) { selection.value = selection.value.let { if (id in it) it - id else it + id } }
    fun select(ids: Collection<String>) { selection.value = selection.value + ids }
    fun clearSelection() { selection.value = emptySet() }

    fun setFavorite(ids: List<String>, fav: Boolean) = viewModelScope.launch { session.repo.setFavorite(ids, fav) }
    fun trash(ids: List<String>) = viewModelScope.launch { session.repo.moveToTrash(ids); clearSelection() }
    fun addToAlbum(albumId: String, ids: List<String>) = viewModelScope.launch { session.repo.addToAlbum(albumId, ids); clearSelection() }
    fun createAlbum(name: String, ids: List<String>) = viewModelScope.launch { session.repo.createAlbum(name, ids); clearSelection() }
}

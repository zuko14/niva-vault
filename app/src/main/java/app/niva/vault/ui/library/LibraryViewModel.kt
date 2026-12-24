package app.niva.vault.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.niva.vault.data.MediaEntity
import app.niva.vault.session.VaultSession
import app.niva.vault.ui.sectionKey
import app.niva.vault.ui.sectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) { ALL("All"), PHOTOS("Photos"), VIDEOS("Videos"), FAVORITES("Favourites") }
enum class LibrarySort(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), ADDED("Recently added"), LARGEST("Largest first") }

/** One row of the grid: a date header or a media cell. */
sealed interface GridRow {
    val key: String
    data class Header(val label: String, val count: Int, override val key: String) : GridRow
    data class Cell(val item: MediaEntity, val index: Int) : GridRow { override val key get() = item.id }
}

data class LibraryUi(
    val loading: Boolean = true,
    val totalCount: Int = 0,
    val photoCount: Int = 0,
    val videoCount: Int = 0,
    val totalBytes: Long = 0,
    val items: List<MediaEntity> = emptyList(),
    val rows: List<GridRow> = emptyList(),
)

/** Filters, sorts and groups a media list. Pure function so it can be unit-tested. */
fun buildLibrary(all: List<MediaEntity>, filter: LibraryFilter, sort: LibrarySort, query: String, now: Long = System.currentTimeMillis()): LibraryUi {
    val q = query.trim().lowercase()
    val filtered = all.asSequence()
        .filter {
            when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.PHOTOS -> it.isPhoto
                LibraryFilter.VIDEOS -> it.isVideo
                LibraryFilter.FAVORITES -> it.favorite
            }
        }
        .filter { q.isEmpty() || it.displayName.lowercase().contains(q) || sectionLabel(it.sortTime, now).lowercase().contains(q) }
        .toList()
    val sorted = when (sort) {
        LibrarySort.NEWEST -> filtered.sortedByDescending { it.sortTime }
        LibrarySort.OLDEST -> filtered.sortedBy { it.sortTime }
        LibrarySort.ADDED -> filtered.sortedByDescending { it.importedAt }
        LibrarySort.LARGEST -> filtered.sortedByDescending { it.sizeBytes }
    }
    val rows = ArrayList<GridRow>(sorted.size + 16)
    if (sort == LibrarySort.LARGEST) {
        sorted.forEachIndexed { i, m -> rows += GridRow.Cell(m, i) }
    } else {
        val timeOf: (MediaEntity) -> Long = if (sort == LibrarySort.ADDED) ({ it.importedAt }) else ({ it.sortTime })
        var currentKey: String? = null
        var headerIndex = -1
        var count = 0
        sorted.forEachIndexed { i, m ->
            val k = sectionKey(timeOf(m), now)
            if (k != currentKey) {
                if (headerIndex >= 0) rows[headerIndex] = (rows[headerIndex] as GridRow.Header).copy(count = count)
                currentKey = k
                headerIndex = rows.size
                count = 0
                rows += GridRow.Header(sectionLabel(timeOf(m), now), 0, "h-$k")
            }
            count++
            rows += GridRow.Cell(m, i)
        }
        if (headerIndex >= 0) rows[headerIndex] = (rows[headerIndex] as GridRow.Header).copy(count = count)
    }
    return LibraryUi(
        loading = false,
        totalCount = all.size,
        photoCount = all.count { it.isPhoto },
        videoCount = all.count { it.isVideo },
        totalBytes = all.sumOf { it.sizeBytes },
        items = sorted,
        rows = rows,
    )
}

class LibraryViewModel(private val session: VaultSession) : ViewModel() {
    val filter = MutableStateFlow(LibraryFilter.ALL)
    val sort = MutableStateFlow(LibrarySort.NEWEST)
    val query = MutableStateFlow("")
    val selection = MutableStateFlow<Set<String>>(emptySet())

    val ui: StateFlow<LibraryUi> = combine(session.repo.library(), filter, sort, query) { all, f, s, q -> buildLibrary(all.filter { it.isVisual }, f, s, q) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUi())

    fun toggle(id: String) { selection.value = selection.value.let { if (id in it) it - id else it + id } }
    fun select(ids: Collection<String>) { selection.value = selection.value + ids }
    fun clearSelection() { selection.value = emptySet() }

    fun setFavorite(ids: List<String>, fav: Boolean) = viewModelScope.launch { session.repo.setFavorite(ids, fav) }
    fun trash(ids: List<String>) = viewModelScope.launch { session.repo.moveToTrash(ids); clearSelection() }
    fun addToAlbum(albumId: String, ids: List<String>) = viewModelScope.launch { session.repo.addToAlbum(albumId, ids); clearSelection() }
    fun createAlbum(name: String, ids: List<String>) = viewModelScope.launch { session.repo.createAlbum(name, ids); clearSelection() }
}

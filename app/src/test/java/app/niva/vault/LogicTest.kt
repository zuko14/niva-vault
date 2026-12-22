package app.niva.vault

import app.niva.vault.data.MediaEntity
import app.niva.vault.data.MediaKind
import app.niva.vault.security.Lockout
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.formatDuration
import app.niva.vault.ui.library.GridRow
import app.niva.vault.ui.library.LibraryFilter
import app.niva.vault.ui.library.LibrarySort
import app.niva.vault.ui.library.buildLibrary
import app.niva.vault.ui.setup.isWeakPin
import app.niva.vault.storage.ImportEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LogicTest {
    private val day = 86_400_000L
    private val now = 1_766_400_000_000L // 22 Dec 2025, fixed

    private fun item(id: String, t: Long, video: Boolean = false, fav: Boolean = false, size: Long = 100, name: String = "$id.jpg") = MediaEntity(
        id = id, kind = if (video) MediaKind.VIDEO else MediaKind.PHOTO, mimeType = if (video) "video/mp4" else "image/jpeg",
        displayName = name, sizeBytes = size, storedBytes = size, width = 10, height = 10, rotation = 0, durationMs = 0,
        takenAt = t, importedAt = t, sortTime = t, favorite = fav, wrappedKey = ByteArray(0), contentHash = id, hasThumbnail = false,
    )

    @Test fun groupsByDayAndCountsSections() {
        val all = listOf(item("a", now - 1000), item("b", now - 2000), item("c", now - day - 5), item("d", now - 400 * day))
        val ui = buildLibrary(all, LibraryFilter.ALL, LibrarySort.NEWEST, "", now)
        val headers = ui.rows.filterIsInstance<GridRow.Header>()
        assertEquals(listOf("Today", "Yesterday"), headers.take(2).map { it.label })
        assertEquals(2, headers[0].count)
        assertEquals(3, headers.size)
        assertEquals(listOf("a", "b", "c", "d"), ui.items.map { it.id })
        // Cell indexes point into items, so the viewer opens the tapped photo.
        ui.rows.filterIsInstance<GridRow.Cell>().forEach { assertEquals(it.item.id, ui.items[it.index].id) }
    }

    @Test fun filtersAndSearch() {
        val all = listOf(item("a", now, fav = true), item("b", now, video = true), item("c", now, name = "beach-day.jpg"))
        assertEquals(1, buildLibrary(all, LibraryFilter.VIDEOS, LibrarySort.NEWEST, "", now).items.size)
        assertEquals(listOf("a"), buildLibrary(all, LibraryFilter.FAVORITES, LibrarySort.NEWEST, "", now).items.map { it.id })
        assertEquals(listOf("c"), buildLibrary(all, LibraryFilter.ALL, LibrarySort.NEWEST, "BEACH", now).items.map { it.id })
        assertEquals(3, buildLibrary(all, LibraryFilter.ALL, LibrarySort.NEWEST, "today", now).items.size)
    }

    @Test fun largestSortHasNoHeaders() {
        val all = listOf(item("a", now, size = 5), item("b", now, size = 50), item("c", now, size = 20))
        val ui = buildLibrary(all, LibraryFilter.ALL, LibrarySort.LARGEST, "", now)
        assertTrue(ui.rows.none { it is GridRow.Header })
        assertEquals(listOf("b", "c", "a"), ui.items.map { it.id })
    }

    @Test fun weakPinsAreRejected() {
        listOf("000000", "123456", "654321", "121212", "890123", "111111").forEach { assertTrue(it, isWeakPin(it.toCharArray())) }
        listOf("482913", "731946", "205817").forEach { assertFalse(it, isWeakPin(it.toCharArray())) }
    }

    @Test fun lockoutEscalates() {
        var t = 1_000_000L
        val lockout = Lockout(TestVault.app) { t }
        lockout.reset()
        repeat(4) { lockout.recordFailure() }
        assertEquals(0L, lockout.remainingMillis())
        lockout.recordFailure()
        assertEquals(30_000L, lockout.remainingMillis())
        t += 31_000
        assertEquals(0L, lockout.remainingMillis())
        lockout.recordFailure()
        assertEquals(60_000L, lockout.remainingMillis())
        // Moving the clock backwards doesn't skip the wait.
        t -= 100_000
        assertTrue(lockout.remainingMillis() > 0)
        lockout.reset()
        assertEquals(0, lockout.failedAttempts)
    }

    @Test fun formatting() {
        assertEquals("0:07", formatDuration(7_400))
        assertEquals("1:02:03", formatDuration(3_723_000))
        assertEquals("1.5 MB", formatBytes(1_572_864))
        assertEquals("512 B", formatBytes(512))
    }

    @Test fun metadataDates() {
        assertNotNull(ImportEngine.parseExifDate("2024:07:14 18:22:05"))
        assertNull(ImportEngine.parseExifDate("garbage"))
        assertNotNull(ImportEngine.parseVideoDate("20240714T182205.000Z"))
        assertNull(ImportEngine.parseVideoDate("19040101T000000.000Z"))
    }
}

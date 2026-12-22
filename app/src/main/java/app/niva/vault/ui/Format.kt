package app.niva.vault.ui

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(1, units.size)
    val v = bytes / 1024.0.pow(exp)
    return if (v >= 100) "%.0f %s".format(v, units[exp - 1]) else "%.1f %s".format(v, units[exp - 1])
}

fun formatCount(n: Int, singular: String, plural: String = singular + "s") = "$n ${if (n == 1) singular else plural}"

/** "Today", "Yesterday", weekday within a week, "12 March" this year, else "March 2024". */
fun sectionLabel(time: Long, now: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance().apply { timeInMillis = time }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val days = daysBetween(cal, today)
    return when {
        days == 0 -> "Today"
        days == 1 -> "Yesterday"
        days in 2..6 -> SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(time))
        cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) -> SimpleDateFormat("d MMMM", Locale.getDefault()).format(Date(time))
        else -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(time))
    }
}

/** Grouping key that matches [sectionLabel]'s granularity. */
fun sectionKey(time: Long, now: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance().apply { timeInMillis = time }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val days = daysBetween(cal, today)
    return if (days in 0..6 || cal.get(Calendar.YEAR) == today.get(Calendar.YEAR)) {
        "d-${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
    } else {
        "m-${cal.get(Calendar.YEAR)}-${cal.get(Calendar.MONTH)}"
    }
}

private fun daysBetween(a: Calendar, b: Calendar): Int {
    val x = (a.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    val y = (b.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    return ((y.timeInMillis - x.timeInMillis) / 86_400_000L).toInt()
}

fun formatDateTime(time: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(time))
fun formatDate(time: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(time))

fun relativeAgo(time: Long, now: Long = System.currentTimeMillis()): String {
    val d = (now - time) / 1000
    return when {
        d < 60 -> "just now"
        d < 3600 -> "${d / 60} min ago"
        d < 86400 -> "${d / 3600} h ago"
        d < 86400 * 30 -> formatCount((d / 86400).toInt(), "day") + " ago"
        else -> formatDate(time)
    }
}

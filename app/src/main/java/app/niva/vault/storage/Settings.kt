package app.niva.vault.storage

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** Non-sensitive preferences needed before the vault is unlocked (lock timing, theme). */
data class Preferences(
    val autoLockSeconds: Int = 0,
    val lockOnScreenOff: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val gridColumns: Int = 3,
    val haptics: Boolean = true,
    val lastBackupAt: Long = 0,
    val lastBackupItems: Int = 0,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("niva_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Preferences> = _state.asStateFlow()
    val current: Preferences get() = _state.value

    private fun read() = Preferences(
        autoLockSeconds = prefs.getInt("autoLock", 0),
        lockOnScreenOff = prefs.getBoolean("screenOff", true),
        theme = ThemeMode.entries[prefs.getInt("theme", 0).coerceIn(0, 2)],
        gridColumns = prefs.getInt("columns", 3).coerceIn(2, 6),
        haptics = prefs.getBoolean("haptics", true),
        lastBackupAt = prefs.getLong("lastBackup", 0),
        lastBackupItems = prefs.getInt("lastBackupItems", 0),
    )

    fun update(block: (Preferences) -> Preferences) {
        val p = block(_state.value)
        prefs.edit()
            .putInt("autoLock", p.autoLockSeconds)
            .putBoolean("screenOff", p.lockOnScreenOff)
            .putInt("theme", p.theme.ordinal)
            .putInt("columns", p.gridColumns)
            .putBoolean("haptics", p.haptics)
            .putLong("lastBackup", p.lastBackupAt)
            .putInt("lastBackupItems", p.lastBackupItems)
            .apply()
        _state.value = p
    }

    fun clear() {
        prefs.edit().clear().apply()
        _state.value = Preferences()
    }
}

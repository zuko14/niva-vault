package app.niva.vault.session

import androidx.compose.runtime.staticCompositionLocalOf

/** The unlocked session for composables below the vault root. Null while locked. */
val LocalSession = staticCompositionLocalOf<VaultSession?> { null }

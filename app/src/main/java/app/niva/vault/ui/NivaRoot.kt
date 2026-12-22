package app.niva.vault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.niva.vault.LocalContainer
import app.niva.vault.session.LocalSession
import app.niva.vault.session.VaultState
import app.niva.vault.ui.lock.LockScreen
import app.niva.vault.ui.setup.SetupFlow
import app.niva.vault.ui.theme.Niva

/**
 * Top-level switch between setup, lock and the unlocked vault. Locking swaps content instantly
 * (no cross-fade), so vault content is never visible during a lock transition.
 */
@Composable
fun NivaRoot() {
    val container = LocalContainer.current
    val state by container.sessions.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Niva.colors.background)) {
        when (val s = state) {
            VaultState.NeedsSetup -> SetupFlow()
            VaultState.Locked -> LockScreen()
            is VaultState.Open -> key(s.session) {
                CompositionLocalProvider(LocalSession provides s.session) {
                    VaultApp(s.session)
                }
            }
        }
    }
}

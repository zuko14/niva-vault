package app.niva.vault.session

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import app.niva.vault.storage.VaultFileProvider
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.niva.crypto.KeyPurpose
import app.niva.crypto.MasterKey
import app.niva.crypto.Secure
import app.niva.vault.data.VaultDatabase
import app.niva.vault.security.VaultKeys
import app.niva.vault.storage.ObjectStore
import app.niva.vault.storage.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface VaultState {
    data object NeedsSetup : VaultState
    data object Locked : VaultState
    data class Open(val session: VaultSession) : VaultState
}

/**
 * Owns the lock state. Locks automatically when the app leaves the foreground (after the chosen delay)
 * and immediately when the screen turns off, unless the user is in a system picker we launched.
 */
class SessionManager(
    private val app: Application,
    val keys: VaultKeys,
    val objects: ObjectStore,
    val settings: Settings,
) : DefaultLifecycleObserver {
    private val _state = MutableStateFlow<VaultState>(if (keys.isSetUp()) VaultState.Locked else VaultState.NeedsSetup)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    val session: VaultSession? get() = (_state.value as? VaultState.Open)?.session

    private var backgroundedAt: Long? = null
    @Volatile private var externalDepth = 0

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF && settings.current.lockOnScreenOff) lock()
        }
    }

    fun start() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        androidx.core.content.ContextCompat.registerReceiver(
            app, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Opens the vault with an already-unwrapped master key. Takes ownership of [masterKey]. */
    fun open(masterKey: MasterKey) {
        session?.let { lockInternal(it) }
        val dbKey = masterKey.derive(KeyPurpose.DATABASE)
        val db = try { VaultDatabase.open(app, dbKey) } finally { Secure.wipe(dbKey) }
        val s = VaultSession(app, masterKey, db, objects, this)
        backgroundedAt = null
        _state.value = VaultState.Open(s)
        s.scope.launch {
            runCatching {
                s.repo.reconcile()
                s.repo.purgeTrashOlderThan(30)
            }
        }
    }

    fun lock() {
        val s = session ?: return
        lockInternal(s)
    }

    private fun lockInternal(s: VaultSession) {
        externalDepth = 0
        VaultFileProvider.revokeAll()
        _state.value = if (keys.isSetUp()) VaultState.Locked else VaultState.NeedsSetup
        s.close()
    }

    /** After erasing the vault. */
    fun resetToSetup() {
        session?.close()
        _state.value = VaultState.NeedsSetup
    }

    /** Call before launching a system picker, so leaving the app briefly does not lock the vault. */
    fun beginExternal() { externalDepth++ }
    fun endExternal() { externalDepth = (externalDepth - 1).coerceAtLeast(0) }

    override fun onStop(owner: LifecycleOwner) {
        if (session == null || externalDepth > 0) return
        if (settings.current.autoLockSeconds <= 0) lock() else backgroundedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart(owner: LifecycleOwner) {
        val at = backgroundedAt ?: return
        backgroundedAt = null
        if (SystemClock.elapsedRealtime() - at >= settings.current.autoLockSeconds * 1000L) lock()
    }
}

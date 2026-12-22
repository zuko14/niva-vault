package app.niva.vault

import android.app.Application
import app.niva.vault.data.VaultDatabase
import app.niva.vault.security.KeystoreGateway
import app.niva.vault.security.Lockout
import app.niva.vault.security.VaultKeys
import app.niva.vault.session.SessionManager
import app.niva.vault.storage.ObjectStore
import app.niva.vault.storage.Settings

class NivaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Manual dependency wiring: small app, no DI framework needed. */
class AppContainer(private val app: Application) {
    val keystore = KeystoreGateway()
    val keys = VaultKeys(app, keystore)
    val objects = ObjectStore(app)
    val settings = Settings(app)
    val lockout = Lockout(app)
    val sessions = SessionManager(app, keys, objects, settings).also { it.start() }

    /** Irreversibly destroys the vault: keys, database, encrypted files and settings. */
    fun eraseEverything() {
        sessions.lock()
        keys.destroy()
        objects.wipeAll()
        VaultDatabase.delete(app)
        settings.clear()
        lockout.reset()
        sessions.resetToSetup()
    }

    /** True if the installed package requests no network permission (checked at runtime, not assumed). */
    fun hasNoNetworkPermission(): Boolean = runCatching {
        val info = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions?.toList().orEmpty()
        "android.permission.INTERNET" !in requested
    }.getOrDefault(false)
}

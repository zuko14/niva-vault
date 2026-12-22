package app.niva.vault

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.niva.vault.security.BiometricAuth
import app.niva.vault.security.LocalBiometric
import app.niva.vault.ui.NivaRoot
import app.niva.vault.ui.theme.NivaTheme

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No container") }

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Block screenshots, screen recording and the app-switcher preview on every screen.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val container = (application as NivaApp).container
        val biometric = BiometricAuth(this)
        setContent {
            val prefs by container.settings.state.collectAsStateWithLifecycle()
            NivaTheme(prefs.theme) {
                CompositionLocalProvider(LocalContainer provides container, LocalBiometric provides biometric) {
                    NivaRoot()
                }
            }
        }
    }
}

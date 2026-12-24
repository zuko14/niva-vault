package app.niva.vault.ui.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.ScreenLockPortrait
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.niva.crypto.KeyEnvelope
import app.niva.vault.BuildConfig
import app.niva.vault.LocalContainer
import app.niva.vault.data.VaultStats
import app.niva.vault.security.LocalBiometric
import app.niva.vault.session.LocalSession
import app.niva.vault.storage.ThemeMode
import app.niva.vault.ui.LocalViewerQueue
import app.niva.vault.ui.Routes
import app.niva.vault.ui.components.Aperture
import app.niva.vault.ui.components.Card
import app.niva.vault.ui.components.Hairline
import app.niva.vault.ui.components.MediaThumbnail
import app.niva.vault.ui.components.NivaDialog
import app.niva.vault.ui.components.NivaSwitch
import app.niva.vault.ui.components.NivaTextField
import app.niva.vault.ui.components.PageHeader
import app.niva.vault.ui.components.Pill
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SectionLabel
import app.niva.vault.ui.components.SettingRow
import app.niva.vault.ui.components.ToastHost
import app.niva.vault.ui.components.rememberToast
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.openItem
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.relativeAgo
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space

private val AUTO_LOCK = listOf(0 to "Instantly", 30 to "30 s", 60 to "1 min", 300 to "5 min")

@Composable
fun PrivacyScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val container = LocalContainer.current
    val biometric = LocalBiometric.current
    val prefs by container.settings.state.collectAsStateWithLifecycle()
    val trash by session.repo.trash().collectAsStateWithLifecycle(initialValue = emptyList())
    val library by session.repo.library().collectAsStateWithLifecycle(initialValue = emptyList())
    val stats by produceState<VaultStats?>(null, library.size, trash.size) { value = session.repo.stats() }
    val noNetwork = remember { container.hasNoNetworkPermission() }
    var bioEnabled by remember { mutableStateOf(container.keys.biometricEnabled) }
    val bioAvailable = remember { biometric?.isAvailable() == true }
    var erase by remember { mutableStateOf(false) }
    val toast = rememberToast()
    val queue = LocalViewerQueue.current
    val kindLabel = if (container.keys.secretKind == KeyEnvelope.SecretKind.PIN) "PIN" else "passphrase"

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(bottom = 110.dp),
        ) {
            Spacer(Modifier.height(Space.m))
            PageHeader("Privacy", subtitle = "Everything stays on this phone")

            // Status hero
            Card(Modifier.padding(horizontal = Space.page).fillMaxWidth()) {
                Column(Modifier.padding(Space.l)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Aperture(size = 40.dp, openness = 0.35f)
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f)) {
                            Text("Your vault is sealed", style = Niva.type.headline, color = Niva.colors.text)
                            Text(
                                stats?.let { "${formatCount(it.photos, "photo")} · ${formatCount(it.videos, "video")} · ${formatCount(it.files, "file")} · ${formatBytes(it.storedBytes)} encrypted" } ?: " ",
                                style = Niva.type.caption, color = Niva.colors.textSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(Space.m))
                    Hairline()
                    Spacer(Modifier.height(Space.s))
                    StatusLine(true, "Encrypted with AES-256-GCM, a separate key for every file")
                    StatusLine(noNetwork, if (noNetwork) "No internet permission: verified on this install" else "Network permission found. This build is not offline.")
                    StatusLine(true, "Screenshots, recordings and app previews blocked")
                    StatusLine(true, "Locks ${AUTO_LOCK.firstOrNull { it.first == prefs.autoLockSeconds }?.second?.lowercase()?.let { if (it == "instantly") "the moment you leave" else "after $it away" } ?: "automatically"}")
                    val backupOk = prefs.lastBackupAt > 0
                    StatusLine(
                        backupOk,
                        if (backupOk) "Last encrypted backup ${relativeAgo(prefs.lastBackupAt)}" else "No backup yet. Losing this phone means losing the vault.",
                        warn = !backupOk,
                    )
                }
            }

            Section("Unlock") {
                SettingRow(Icons.Outlined.Password, "Change $kindLabel", subtitle = "Or switch between PIN and passphrase", onClick = { nav.navigate(Routes.CHANGE_SECRET) }) { Chevron() }
                Hairline(Modifier.padding(start = 64.dp))
                SettingRow(
                    Icons.Outlined.Fingerprint, "Fingerprint unlock",
                    subtitle = if (bioAvailable) "Strong biometrics only, your $kindLabel still works" else "No strong fingerprint or face set up on this phone",
                ) {
                    NivaSwitch(bioEnabled, enabled = bioAvailable, onCheckedChange = { on ->
                        if (!on) {
                            container.keys.disableBiometric(); bioEnabled = false
                        } else if (biometric != null) {
                            val cipher = runCatching { container.keys.newBiometricEnrolCipher() }.getOrNull() ?: return@NivaSwitch
                            biometric.authenticate(cipher, "Turn on fingerprint unlock", "Confirm to link your fingerprint to Niva", "Cancel",
                                onSuccess = { c ->
                                    runCatching { container.keys.completeBiometricEnrolment(session.masterKey, c) }
                                        .onSuccess { bioEnabled = true; toast.show("Fingerprint unlock is on") }
                                },
                                onFailure = { _, _ -> },
                            )
                        }
                    })
                }
                Hairline(Modifier.padding(start = 64.dp))
                Column(Modifier.padding(horizontal = Space.m, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Outlined.LockClock)
                        Spacer(Modifier.width(Space.s))
                        Column {
                            Text("Auto-lock", style = Niva.type.bodyStrong, color = Niva.colors.text)
                            Text("When you leave Niva", style = Niva.type.caption, color = Niva.colors.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(Space.s))
                    Row(Modifier.padding(start = 48.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AUTO_LOCK.forEach { (sec, label) -> Pill(label, prefs.autoLockSeconds == sec, { container.settings.update { it.copy(autoLockSeconds = sec) } }) }
                    }
                }
                Hairline(Modifier.padding(start = 64.dp))
                SettingRow(Icons.Outlined.ScreenLockPortrait, "Lock when screen turns off") {
                    NivaSwitch(prefs.lockOnScreenOff, { v -> container.settings.update { it.copy(lockOnScreenOff = v) } })
                }
                Hairline(Modifier.padding(start = 64.dp))
                SettingRow(Icons.Outlined.Lock, "Lock now", tint = Niva.colors.brass, onClick = { container.sessions.lock() })
            }

            Section("Safety net") {
                SettingRow(Icons.Outlined.Backup, "Encrypted backup", subtitle = if (prefs.lastBackupAt > 0) "Last: ${relativeAgo(prefs.lastBackupAt)}, ${formatCount(prefs.lastBackupItems, "item")}" else "Save or restore a .nivabak file", onClick = { nav.navigate(Routes.BACKUP) }) { Chevron() }
                Hairline(Modifier.padding(start = 64.dp))
                SettingRow(Icons.Outlined.Key, "Recovery key", subtitle = "Create a new one if the old one may be exposed", onClick = { nav.navigate(Routes.NEW_RECOVERY) }) { Chevron() }
                Hairline(Modifier.padding(start = 64.dp))
                SettingRow(Icons.Outlined.DeleteOutline, "Recently deleted", subtitle = if (trash.isEmpty()) "Empty" else "${formatCount(trash.size, "item")}, kept 30 days", onClick = { nav.navigate(Routes.TRASH) }) { Chevron() }
            }

            stats?.let { s ->
                Section("Storage") {
                    Column(Modifier.padding(Space.m)) {
                        StorageBar(s)
                        Spacer(Modifier.height(Space.s))
                        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            Legend(Niva.colors.brass, "Photos", formatBytes(s.photoBytes))
                            Spacer(Modifier.width(Space.m))
                            Legend(Niva.colors.textSecondary, "Videos", formatBytes(s.videoBytes))
                            Spacer(Modifier.width(Space.m))
                            Legend(Niva.colors.success, "Files", formatBytes(s.fileBytes))
                        }
                        Spacer(Modifier.height(Space.xxs))
                        Text("${formatBytes(s.freeBytes)} free on this phone", style = Niva.type.caption, color = Niva.colors.textTertiary)
                        if (s.largest.isNotEmpty()) {
                            Spacer(Modifier.height(Space.l))
                            Text("Largest items", style = Niva.type.bodyStrong, color = Niva.colors.text)
                            Spacer(Modifier.height(Space.xs))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                s.largest.forEach { m ->
                                    Column(Modifier.weight(1f)) {
                                        MediaThumbnail(m, Modifier.clip(Shapes.small), onClick = { openItem(nav, queue, s.largest, m) })
                                        Text(formatBytes(m.sizeBytes), style = Niva.type.overline, color = Niva.colors.textTertiary, modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                                repeat(5 - s.largest.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Spacer(Modifier.height(Space.s))
                        Text("Duplicate imports are detected automatically and never stored twice.", style = Niva.type.caption, color = Niva.colors.textTertiary)
                    }
                }
            }

            Section("Appearance") {
                Column(Modifier.padding(horizontal = Space.m, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Outlined.DarkMode); Spacer(Modifier.width(Space.s))
                        Text("Theme", style = Niva.type.bodyStrong, color = Niva.colors.text)
                    }
                    Spacer(Modifier.height(Space.s))
                    Row(Modifier.padding(start = 48.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(ThemeMode.SYSTEM to "System", ThemeMode.DARK to "Dark", ThemeMode.LIGHT to "Light").forEach { (m, l) ->
                            Pill(l, prefs.theme == m, { container.settings.update { it.copy(theme = m) } })
                        }
                    }
                }
                Hairline(Modifier.padding(start = 64.dp))
                Column(Modifier.padding(horizontal = Space.m, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Outlined.GridView); Spacer(Modifier.width(Space.s))
                        Column {
                            Text("Grid size", style = Niva.type.bodyStrong, color = Niva.colors.text)
                            Text("Or pinch the grid with two fingers", style = Niva.type.caption, color = Niva.colors.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(Space.s))
                    Row(Modifier.padding(start = 48.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (2..5).forEach { n -> Pill("$n", prefs.gridColumns == n, { container.settings.update { it.copy(gridColumns = n) } }) }
                    }
                }
            }

            Section("About") {
                SettingRow(Icons.Outlined.Shield, "How Niva protects you", subtitle = "What it does, and what no app can do", onClick = { nav.navigate(Routes.SECURITY_MODEL) }) { Chevron() }
                Hairline(Modifier.padding(start = 64.dp))
                SettingRow(Icons.Outlined.PhonelinkLock, "Niva ${BuildConfig.VERSION_NAME}", subtitle = "Offline · no accounts · no analytics")
                Hairline(Modifier.padding(start = 64.dp))
                SettingRow(Icons.Outlined.DeleteForever, "Erase vault", subtitle = "Destroy every key and file on this phone", tint = Niva.colors.danger, onClick = { erase = true })
            }
            Spacer(Modifier.height(Space.xl))
        }
        ToastHost(toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp))
    }

    if (erase) EraseDialog(onDismiss = { erase = false }) { container.eraseEverything() }
}

@Composable
private fun EraseDialog(onDismiss: () -> Unit, onErase: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    NivaDialog(
        onDismiss = onDismiss,
        title = "Erase the whole vault?",
        body = "Every photo, video, album and key on this phone is destroyed immediately. Only an encrypted backup plus your recovery key can bring them back. This cannot be undone.",
        icon = Icons.Outlined.WarningAmber,
        iconTint = Niva.colors.danger,
        content = {
            Spacer(Modifier.height(Space.m))
            Text("Type ERASE to confirm", style = Niva.type.caption, color = Niva.colors.textSecondary)
            Spacer(Modifier.height(Space.xs))
            NivaTextField(typed, { typed = it.take(10) }, "ERASE", Modifier.fillMaxWidth(), textStyle = Niva.type.headline.copy(fontFamily = FontFamily.Monospace))
        },
        actions = {
            QuietButton("Cancel", onDismiss)
            PrimaryButton("Erase", onErase, enabled = typed.trim() == "ERASE", color = Niva.colors.danger, contentColor = Niva.colors.background)
        },
    )
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(Space.xl))
    SectionLabel(title, Modifier.padding(horizontal = Space.page + 4.dp))
    Spacer(Modifier.height(Space.xs))
    Card(Modifier.padding(horizontal = Space.page).fillMaxWidth()) { Column { content() } }
}

@Composable
private fun StatusLine(ok: Boolean, text: String, warn: Boolean = false) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Icon(
            if (ok) Icons.Outlined.CheckCircle else if (warn) Icons.Outlined.WarningAmber else Icons.Outlined.CloudOff, null,
            tint = when { ok -> Niva.colors.success; warn -> Niva.colors.warning; else -> Niva.colors.danger },
            modifier = Modifier.size(18.dp).padding(top = 1.dp),
        )
        Spacer(Modifier.width(Space.s))
        Text(text, style = Niva.type.caption.copy(fontSize = Niva.type.body.fontSize * 0.93f), color = if (ok) Niva.colors.text else Niva.colors.warning)
    }
}

@Composable
private fun IconTile(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(Modifier.size(36.dp).clip(Shapes.small).background(Niva.colors.raised), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Niva.colors.text, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = Niva.colors.textTertiary, modifier = Modifier.size(18.dp))

@Composable
private fun StorageBar(s: VaultStats) {
    val total = (s.photoBytes + s.videoBytes + s.fileBytes + s.freeBytes).coerceAtLeast(1)
    val p = s.photoBytes.toFloat() / total
    val v = s.videoBytes.toFloat() / total
    val f = s.fileBytes.toFloat() / total
    Row(Modifier.fillMaxWidth().height(10.dp).clip(Shapes.pill).background(Niva.colors.line)) {
        if (p > 0) Box(Modifier.weight(p.coerceAtLeast(0.005f)).height(10.dp).background(Niva.colors.brass))
        if (v > 0) Box(Modifier.weight(v.coerceAtLeast(0.005f)).height(10.dp).background(Niva.colors.textSecondary))
        if (f > 0) Box(Modifier.weight(f.coerceAtLeast(0.005f)).height(10.dp).background(Niva.colors.success))
        Box(Modifier.weight((1f - p - v - f).coerceAtLeast(0.01f)).height(10.dp))
    }
}

@Composable
private fun Legend(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(Shapes.pill).background(color))
        Spacer(Modifier.width(6.dp))
        Text("$label $value", style = Niva.type.caption, color = Niva.colors.textSecondary)
    }
}


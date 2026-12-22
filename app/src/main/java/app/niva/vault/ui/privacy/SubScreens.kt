package app.niva.vault.ui.privacy

import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.niva.crypto.KeyEnvelope
import app.niva.vault.LocalContainer
import app.niva.vault.session.LocalSession
import app.niva.vault.storage.BackupEngine
import app.niva.vault.storage.StorageFullException
import app.niva.vault.ui.components.Card
import app.niva.vault.ui.components.EmptyState
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.MediaThumbnail
import app.niva.vault.ui.components.NivaDialog
import app.niva.vault.ui.components.NivaTextField
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.ProgressLine
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SecondaryButton
import app.niva.vault.ui.components.ToastHost
import app.niva.vault.ui.components.rememberToast
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.rememberExternalLauncher
import app.niva.vault.ui.relativeAgo
import app.niva.vault.ui.setup.RecoveryKeyStep
import app.niva.vault.ui.setup.SecretStep
import app.niva.vault.ui.setup.isWeakPin
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SubScreen(title: String, onBack: () -> Unit, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
        }
        Column(
            Modifier.fillMaxSize().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = Space.page),
        ) {
            Text(title, style = Niva.type.display, color = Niva.colors.text)
            Spacer(Modifier.height(Space.m))
            content()
        }
    }
}

// ---------------------------------------------------------------------------------------------------
// Backup & restore

private sealed interface BackupPhase {
    data object Idle : BackupPhase
    data class Working(val label: String, val done: Int, val total: Int) : BackupPhase
    data class NeedsKey(val uri: Uri, val error: String? = null) : BackupPhase
    data class Done(val title: String, val body: String, val ok: Boolean) : BackupPhase
}

@Composable
fun BackupScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val container = LocalContainer.current
    val prefs by container.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<BackupPhase>(BackupPhase.Idle) }
    var keyText by remember { mutableStateOf("") }

    fun runRestore(uri: Uri, key: String?) {
        phase = BackupPhase.Working("Restoring", 0, 0)
        scope.launch {
            phase = try {
                val r = session.backups.restore(uri, key) { d, t -> phase = BackupPhase.Working("Restoring", d, t) }
                BackupPhase.Done(
                    "Restore complete",
                    buildList {
                        add("${formatCount(r.restored, "item")} restored")
                        if (r.skippedExisting > 0) add("${r.skippedExisting} already in the vault")
                        if (r.albums > 0) add(formatCount(r.albums, "album") + " added")
                        if (r.failed > 0) add("${r.failed} damaged and skipped")
                    }.joinToString(" · "),
                    r.failed == 0,
                )
            } catch (_: BackupEngine.WrongRecoveryKeyException) {
                BackupPhase.NeedsKey(uri, if (key != null) "That recovery key doesn't open this backup." else null)
            } catch (_: StorageFullException) {
                BackupPhase.Done("Not enough space", "Free up storage on this phone and restore again. Items already restored are kept.", false)
            } catch (e: Exception) {
                BackupPhase.Done("Restore stopped", "The backup file couldn't be read to the end. Items already restored are kept.", false)
            }
        }
    }

    val create = rememberExternalLauncher(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri == null) return@rememberExternalLauncher
        phase = BackupPhase.Working("Backing up", 0, 0)
        scope.launch {
            phase = try {
                val r = session.backups.createBackup(uri) { d, t -> phase = BackupPhase.Working("Backing up", d, t) }
                BackupPhase.Done("Backup saved", "${formatCount(r.items, "item")} · ${formatBytes(r.bytes)}. Keep it with your recovery key somewhere other than this phone.", true)
            } catch (e: Exception) {
                BackupPhase.Done("Backup failed", "Nothing was changed in your vault. Check there is room where you saved it and try again.", false)
            }
        }
    }
    val open = rememberExternalLauncher(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberExternalLauncher
        phase = BackupPhase.Working("Checking backup", 0, 0)
        scope.launch {
            when (val i = session.backups.inspect(uri)) {
                is BackupEngine.Inspection.SameVault -> runRestore(uri, null)
                BackupEngine.Inspection.NeedsRecoveryKey -> phase = BackupPhase.NeedsKey(uri)
                is BackupEngine.Inspection.Invalid -> phase = BackupPhase.Done("Not a Niva backup", i.reason, false)
            }
        }
    }

    SubScreen("Backup", { nav.popBackStack() }) {
        Text(
            "A backup is a single encrypted .nivabak file. Save it to an SD card, a USB drive, your computer, or a cloud folder you trust: it stays encrypted wherever it goes, and opens only with this vault or your recovery key.",
            style = Niva.type.body, color = Niva.colors.textSecondary,
        )
        Spacer(Modifier.height(Space.xl))
        AnimatedContent(phase, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, contentKey = { it::class }, label = "bk") { p ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(Space.l)) {
                    when (p) {
                        BackupPhase.Idle -> {
                            Text(if (prefs.lastBackupAt > 0) "Last backup ${relativeAgo(prefs.lastBackupAt)}" else "You haven't made a backup yet", style = Niva.type.headline, color = Niva.colors.text)
                            Spacer(Modifier.height(Space.l))
                            PrimaryButton("Create backup", {
                                val name = "niva-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".nivabak"
                                create(name)
                            }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Backup)
                            Spacer(Modifier.height(Space.s))
                            SecondaryButton("Restore from a backup", { open(arrayOf("*/*")) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.SettingsBackupRestore)
                        }
                        is BackupPhase.Working -> {
                            Text("${p.label}…", style = Niva.type.headline, color = Niva.colors.text)
                            Spacer(Modifier.height(Space.xs))
                            Text(if (p.total > 0) "${p.done} of ${p.total}" else "Preparing", style = Niva.type.caption, color = Niva.colors.textSecondary)
                            Spacer(Modifier.height(Space.m))
                            ProgressLine(if (p.total > 0) p.done.toFloat() / p.total else 0f)
                            Spacer(Modifier.height(Space.s))
                            Text("Keep Niva open until this finishes.", style = Niva.type.caption, color = Niva.colors.textTertiary)
                        }
                        is BackupPhase.NeedsKey -> {
                            Text("This backup is from another vault", style = Niva.type.headline, color = Niva.colors.text)
                            Spacer(Modifier.height(Space.xs))
                            Text("Enter the recovery key of the vault that made it. Its items will be re-encrypted into this vault.", style = Niva.type.caption, color = Niva.colors.textSecondary)
                            if (p.error != null) { Spacer(Modifier.height(Space.xs)); Text(p.error, style = Niva.type.caption, color = Niva.colors.danger) }
                            Spacer(Modifier.height(Space.m))
                            NivaTextField(
                                keyText, { keyText = it.take(60) }, "XXXX-XXXX-…", Modifier.fillMaxWidth(), singleLine = false,
                                textStyle = Niva.type.headline.copy(fontFamily = FontFamily.Monospace),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                            )
                            Spacer(Modifier.height(Space.m))
                            PrimaryButton("Restore", { runRestore(p.uri, keyText) }, Modifier.fillMaxWidth(), enabled = keyText.count { it.isLetterOrDigit() } >= 34)
                            QuietButton("Cancel", { phase = BackupPhase.Idle; keyText = "" })
                        }
                        is BackupPhase.Done -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (p.ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null, tint = if (p.ok) Niva.colors.success else Niva.colors.warning, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(Space.s))
                                Text(p.title, style = Niva.type.headline, color = Niva.colors.text)
                            }
                            Spacer(Modifier.height(Space.xs))
                            Text(p.body, style = Niva.type.body, color = Niva.colors.textSecondary)
                            Spacer(Modifier.height(Space.m))
                            SecondaryButton("Done", { phase = BackupPhase.Idle; keyText = "" }, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.xl))
        Text("What's inside", style = Niva.type.headline, color = Niva.colors.text)
        Spacer(Modifier.height(Space.xs))
        Text(
            "Your photos and videos exactly as they're stored in the vault (still encrypted, each with its own key), plus albums, favourites and dates in an encrypted index. Restoring skips anything you already have.",
            style = Niva.type.body, color = Niva.colors.textSecondary,
        )
        Spacer(Modifier.height(Space.xxl))
    }
}

// ---------------------------------------------------------------------------------------------------
// Change PIN / passphrase

private enum class ChangeStep { Verify, Choose, Confirm, Saving, Done }

@Composable
fun ChangeSecretScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val currentKind = remember { container.keys.secretKind }
    var step by remember { mutableStateOf(ChangeStep.Verify) }
    var kind by remember { mutableStateOf(currentKind) }
    var first by remember { mutableStateOf<CharArray?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val label = { k: KeyEnvelope.SecretKind -> if (k == KeyEnvelope.SecretKind.PIN) "PIN" else "passphrase" }

    AnimatedContent(step, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, label = "chg") { s ->
        when (s) {
            ChangeStep.Verify -> SecretStep(
                "Enter your current ${label(currentKind)}", "To make sure it's you.", currentKind, errorKey, message, busy = busy,
                onBack = { nav.popBackStack() },
                onSubmit = { chars ->
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.Default) { container.keys.unlockWithSecret(chars) }
                        chars.fill(' ')
                        busy = false
                        when (r) {
                            is app.niva.vault.security.VaultKeys.UnlockResult.Success -> { r.masterKey.close(); message = null; step = ChangeStep.Choose }
                            else -> { message = "That's not your current ${label(currentKind)}."; errorKey++ }
                        }
                    }
                },
            )
            ChangeStep.Choose, ChangeStep.Confirm -> SecretStep(
                if (s == ChangeStep.Choose) "New ${label(kind)}" else "Enter it again",
                if (s == ChangeStep.Choose) "Everything stays encrypted; only the lock changes." else "Just to be sure.",
                kind, errorKey, message,
                onBack = { message = null; step = if (s == ChangeStep.Confirm) ChangeStep.Choose else ChangeStep.Verify; first?.fill(' '); first = null },
                switchLabel = if (s == ChangeStep.Choose) (if (kind == KeyEnvelope.SecretKind.PIN) "Use a passphrase instead" else "Use a 6-digit PIN instead") else null,
                onSwitch = { kind = if (kind == KeyEnvelope.SecretKind.PIN) KeyEnvelope.SecretKind.PASSPHRASE else KeyEnvelope.SecretKind.PIN; message = null },
                onSubmit = { chars ->
                    if (s == ChangeStep.Choose) {
                        if (kind == KeyEnvelope.SecretKind.PIN && isWeakPin(chars)) { chars.fill(' '); message = "That PIN is easy to guess. Try another."; errorKey++ }
                        else { first = chars; message = null; step = ChangeStep.Confirm }
                    } else {
                        val f = first
                        if (f != null && f.contentEquals(chars)) {
                            step = ChangeStep.Saving
                            scope.launch {
                                withContext(Dispatchers.Default) { container.keys.changeSecret(session.masterKey, chars, kind) }
                                chars.fill(' '); f.fill(' '); first = null
                                step = ChangeStep.Done
                            }
                        } else { chars.fill(' '); f?.fill(' '); first = null; message = "Those didn't match. Start again."; errorKey++; step = ChangeStep.Choose }
                    }
                },
            )
            ChangeStep.Saving -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Re-sealing your vault key…", style = Niva.type.body, color = Niva.colors.textSecondary)
            }
            ChangeStep.Done -> Column(Modifier.fillMaxSize().padding(Space.page), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.CheckCircle, null, tint = Niva.colors.success, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(Space.l))
                Text("${label(kind).replaceFirstChar { it.uppercase() }} changed", style = Niva.type.title, color = Niva.colors.text)
                Spacer(Modifier.height(Space.xs))
                Text("Use it next time you unlock. Your recovery key hasn't changed.", style = Niva.type.body, color = Niva.colors.textSecondary)
                Spacer(Modifier.height(Space.xxl))
                PrimaryButton("Done", { nav.popBackStack() }, Modifier.fillMaxWidth())
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------
// New recovery key

@Composable
fun NewRecoveryKeyScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val container = LocalContainer.current
    var newKey by remember { mutableStateOf<String?>(null) }
    val key = newKey
    if (key != null) {
        RecoveryKeyStep(key, onDone = { nav.popBackStack() }, title = "Your new recovery key")
        return
    }
    SubScreen("Recovery key", { nav.popBackStack() }) {
        Text(
            "Your recovery key opens the vault if you forget your PIN, and opens backups after a reinstall. Niva can't show the current key again: it is never stored in readable form.",
            style = Niva.type.body, color = Niva.colors.textSecondary,
        )
        Spacer(Modifier.height(Space.m))
        Text(
            "Create a new one if you lost the paper or think someone saw it. The old key stops working for this phone immediately. Backups you already made still open with the old key, and on this phone without any key.",
            style = Niva.type.body, color = Niva.colors.textSecondary,
        )
        Spacer(Modifier.height(Space.xl))
        PrimaryButton("Create a new recovery key", { newKey = container.keys.regenerateRecovery(session.masterKey) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.s))
        Text("Make a new backup afterwards so it opens with the new key.", style = Niva.type.caption, color = Niva.colors.textTertiary)
    }
}

// ---------------------------------------------------------------------------------------------------
// Recently deleted

@Composable
fun TrashScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val scope = rememberCoroutineScope()
    val trash by session.repo.trash().collectAsStateWithLifecycle(initialValue = null)
    var selection by remember { mutableStateOf(setOf<String>()) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val toast = rememberToast()
    val list = trash.orEmpty()

    Box(Modifier.fillMaxSize()) {
        SubScreen("Recently deleted", { nav.popBackStack() }, scroll = false) {
            Text(
                if (selection.isEmpty()) "Items are erased for good 30 days after you delete them. Tap to select." else "${selection.size} selected",
                style = Niva.type.body, color = Niva.colors.textSecondary,
            )
            Spacer(Modifier.height(Space.m))
            if (trash != null && list.isEmpty()) {
                EmptyState("Nothing here", "Deleted items wait here for 30 days, so mistakes can be undone.", modifier = Modifier.padding(top = Space.huge))
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(list, key = { it.id }) { m ->
                    Column {
                        MediaThumbnail(m, selected = m.id in selection, selectionMode = true, onClick = {
                            selection = if (m.id in selection) selection - m.id else selection + m.id
                        })
                        val left = 30 - ((System.currentTimeMillis() - (m.trashedAt ?: 0)) / 86_400_000L).toInt()
                        Text("${left.coerceAtLeast(0)} d", style = Niva.type.overline, color = Niva.colors.textTertiary, modifier = Modifier.padding(4.dp))
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(Space.m)) }
            }
        }
        if (list.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(Space.page),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                if (selection.isEmpty()) {
                    SecondaryButton("Empty now", { confirmEmpty = true }, icon = Icons.Outlined.DeleteForever, color = Niva.colors.danger)
                } else {
                    SecondaryButton("Delete forever", { confirmDelete = true }, color = Niva.colors.danger)
                    PrimaryButton("Restore", {
                        val ids = selection.toList(); selection = emptySet()
                        scope.launch { session.repo.restore(ids) }
                        toast.show("Restored ${formatCount(ids.size, "item")}")
                    }, icon = Icons.Outlined.Restore)
                }
            }
        }
        ToastHost(toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp))
    }
    if (confirmEmpty) NivaDialog(
        onDismiss = { confirmEmpty = false },
        title = "Erase ${formatCount(list.size, "item")} for good?",
        body = "Their encrypted files and keys are destroyed. This can't be undone.",
        actions = {
            QuietButton("Cancel", { confirmEmpty = false })
            PrimaryButton("Erase", { confirmEmpty = false; scope.launch { session.repo.emptyTrash() } }, color = Niva.colors.danger, contentColor = Niva.colors.background)
        },
    )
    if (confirmDelete) NivaDialog(
        onDismiss = { confirmDelete = false },
        title = "Erase ${formatCount(selection.size, "item")} for good?",
        body = "This can't be undone.",
        actions = {
            QuietButton("Cancel", { confirmDelete = false })
            PrimaryButton("Erase", {
                val ids = selection.toList(); selection = emptySet(); confirmDelete = false
                scope.launch { session.repo.deleteForever(ids) }
            }, color = Niva.colors.danger, contentColor = Niva.colors.background)
        },
    )
}

// ---------------------------------------------------------------------------------------------------
// Security model, in plain words

@Composable
fun SecurityModelScreen(nav: NavController) {
    SubScreen("How Niva protects you", { nav.popBackStack() }) {
        Para("What Niva does",
            "Every photo and video is encrypted with AES-256-GCM before it is written to storage, each with its own random key. Those keys are locked by a master key, which is locked by your PIN and by a key held in your phone's secure hardware. Thumbnails are encrypted too, and decrypted only in memory while you look at them. Names, dates and albums live in an encrypted database.")
        Para("What that means",
            "Someone who copies Niva's files off your phone sees only random data. Your PIN can't be guessed offline from those files, because the hardware key never leaves the phone. Screenshots, screen recording and the recent-apps preview are blocked, and the vault locks when you leave.")
        Para("Offline by design",
            "Niva has no internet permission at all, so it can't upload, sync or report anything. You can check this on the Privacy screen: it reads the permission list of this exact install.")
        Para("What no app can promise",
            "If someone has your unlocked phone and your PIN, they can open Niva. Malware with full control of the phone (rooted or compromised) can watch what you see. Photos you exported, or that are still in your gallery, are outside Niva's protection. After 5 wrong PINs Niva pauses attempts, but this delay is a convenience, not a cryptographic guarantee.")
        Para("If you lose access",
            "Forgot your PIN: use your recovery key. Fingerprint changed: use your PIN. New phone or reinstall: install Niva, create a vault, and restore your backup with its recovery key. Without both a backup and the recovery key, uninstalling Niva or losing the phone destroys the vault permanently. There is no back door, by design.")
        Spacer(Modifier.height(Space.xxl))
    }
}

@Composable
private fun Para(title: String, body: String) {
    Text(title, style = Niva.type.headline, color = Niva.colors.text)
    Spacer(Modifier.height(Space.xs))
    Text(body, style = Niva.type.body, color = Niva.colors.textSecondary)
    Spacer(Modifier.height(Space.xl))
}

package app.niva.vault.ui.lock

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.niva.crypto.KeyEnvelope
import app.niva.crypto.MasterKey
import app.niva.vault.LocalContainer
import app.niva.vault.security.BiometricKeyInvalidatedException
import app.niva.vault.security.LocalBiometric
import app.niva.vault.security.VaultKeys
import app.niva.vault.ui.components.Aperture
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.NivaTextField
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SecretEntry
import app.niva.vault.ui.setup.SecretStep
import app.niva.vault.ui.setup.isWeakPin
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class LockMode { Unlock, Recovery, NewSecret, ConfirmSecret }

@Composable
fun LockScreen() {
    val container = LocalContainer.current
    val keys = container.keys
    val biometric = LocalBiometric.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(LockMode.Unlock) }
    var errorKey by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var lockedMs by remember { mutableLongStateOf(container.lockout.remainingMillis()) }
    var recoveredKey by remember { mutableStateOf<MasterKey?>(null) }
    var newKind by remember { mutableStateOf(KeyEnvelope.SecretKind.PIN) }
    var firstNew by remember { mutableStateOf<CharArray?>(null) }
    val kind = remember { keys.secretKind }
    val bioAvailable = remember { keys.biometricEnabled && biometric?.isAvailable() == true }
    val openAnim = remember { Animatable(0.08f) }

    // Countdown while locked out.
    LaunchedEffect(lockedMs > 0) {
        while (lockedMs > 0) {
            delay(1000)
            lockedMs = container.lockout.remainingMillis()
        }
    }

    fun opened(mk: MasterKey) {
        container.lockout.reset()
        scope.launch {
            openAnim.animateTo(1f, Motion.standard(Motion.MEDIUM))
            container.sessions.open(mk)
        }
    }

    fun promptBiometric() {
        if (biometric == null) return
        val cipher = try {
            keys.biometricUnlockCipher()
        } catch (_: BiometricKeyInvalidatedException) {
            message = "Fingerprints changed on this phone, so fingerprint unlock was turned off. Use your PIN, then turn it on again in Privacy."
            return
        } catch (_: Exception) {
            return
        }
        biometric.authenticate(
            cipher, "Unlock Niva", "Use your fingerprint", if (kind == KeyEnvelope.SecretKind.PIN) "Use PIN" else "Use passphrase",
            onSuccess = { c -> keys.unlockWithBiometric(c)?.let(::opened) ?: run { message = "Couldn't unlock. Use your PIN." } },
            onFailure = { msg, cancelled -> if (!cancelled && msg != null) message = msg },
        )
    }

    LaunchedEffect(Unit) {
        if (bioAvailable && lockedMs == 0L) promptBiometric()
    }

    BackHandler(enabled = mode != LockMode.Unlock) {
        recoveredKey?.close(); recoveredKey = null
        mode = LockMode.Unlock; message = null
    }

    AnimatedContent(mode, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, label = "lock") { m ->
        when (m) {
            LockMode.Unlock -> Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = Space.page),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(0.5f))
                Aperture(size = 64.dp, openness = openAnim.value, rotation = openAnim.value * 60f)
                Spacer(Modifier.height(Space.l))
                Text("Niva", style = Niva.type.title, color = Niva.colors.text)
                Spacer(Modifier.height(Space.xxs))
                val prompt = when {
                    lockedMs > 0 -> "Too many attempts. Try again in ${formatWait(lockedMs)}."
                    message != null -> message!!
                    kind == KeyEnvelope.SecretKind.PIN -> "Enter your PIN"
                    else -> "Enter your passphrase"
                }
                Box(Modifier.height(48.dp).padding(horizontal = Space.m), contentAlignment = Alignment.Center) {
                    Text(prompt, style = Niva.type.body, color = if (lockedMs > 0 || message != null) Niva.colors.warning else Niva.colors.textSecondary, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.weight(0.3f))
                SecretEntry(
                    kind = kind,
                    errorKey = errorKey,
                    enabled = lockedMs == 0L,
                    busy = busy,
                    submitLabel = "Unlock",
                    onBiometric = if (bioAvailable) ({ promptBiometric() }) else null,
                    onSubmit = { secret ->
                        if (container.lockout.remainingMillis() > 0) { secret.fill(' '); return@SecretEntry }
                        busy = true
                        scope.launch {
                            val result = withContext(Dispatchers.Default) { keys.unlockWithSecret(secret) }
                            secret.fill(' ')
                            busy = false
                            when (result) {
                                is VaultKeys.UnlockResult.Success -> opened(result.masterKey)
                                VaultKeys.UnlockResult.WrongSecret -> {
                                    container.lockout.recordFailure()
                                    lockedMs = container.lockout.remainingMillis()
                                    val left = 5 - container.lockout.failedAttempts
                                    message = if (left in 1..2) "Wrong ${if (kind == KeyEnvelope.SecretKind.PIN) "PIN" else "passphrase"}. $left more before a pause." else "That's not it. Try again."
                                    errorKey++
                                }
                                VaultKeys.UnlockResult.NeedsRecovery -> {
                                    message = "This phone's secure key storage was reset. Use your recovery key to get back in."
                                    mode = LockMode.Recovery
                                }
                            }
                        }
                    },
                )
                Spacer(Modifier.weight(1f))
                QuietButton("Forgot ${if (kind == KeyEnvelope.SecretKind.PIN) "PIN" else "passphrase"}?", { message = null; mode = LockMode.Recovery })
                Spacer(Modifier.height(Space.s))
            }
            LockMode.Recovery -> RecoveryEntry(
                note = message,
                busy = busy,
                onBack = { mode = LockMode.Unlock; message = null },
                onSubmit = { text ->
                    busy = true
                    scope.launch {
                        val mk = withContext(Dispatchers.Default) { keys.unlockWithRecovery(text) }
                        busy = false
                        if (mk == null) {
                            message = "That recovery key doesn't open this vault. Check each group and try again."
                        } else {
                            recoveredKey = mk
                            message = null
                            mode = LockMode.NewSecret
                        }
                    }
                },
            )
            LockMode.NewSecret, LockMode.ConfirmSecret -> SecretStep(
                title = if (m == LockMode.NewSecret) "Set a new ${if (newKind == KeyEnvelope.SecretKind.PIN) "PIN" else "passphrase"}" else "Enter it again",
                body = if (m == LockMode.NewSecret) "Your recovery key worked. Choose what you'll use to unlock from now on." else "Just to be sure.",
                kind = newKind,
                errorKey = errorKey,
                message = message,
                busy = busy,
                onBack = null,
                switchLabel = if (m == LockMode.NewSecret) (if (newKind == KeyEnvelope.SecretKind.PIN) "Use a passphrase instead" else "Use a 6-digit PIN instead") else null,
                onSwitch = { newKind = if (newKind == KeyEnvelope.SecretKind.PIN) KeyEnvelope.SecretKind.PASSPHRASE else KeyEnvelope.SecretKind.PIN },
                onSubmit = { chars ->
                    if (m == LockMode.NewSecret) {
                        if (newKind == KeyEnvelope.SecretKind.PIN && isWeakPin(chars)) {
                            chars.fill(' '); message = "That PIN is easy to guess. Try another."; errorKey++
                        } else { firstNew = chars; message = null; mode = LockMode.ConfirmSecret }
                    } else {
                        val f = firstNew
                        val mk = recoveredKey
                        if (f != null && mk != null && f.contentEquals(chars)) {
                            busy = true
                            scope.launch {
                                withContext(Dispatchers.Default) { keys.changeSecret(mk, chars, newKind) }
                                chars.fill(' '); f.fill(' ')
                                busy = false
                                recoveredKey = null
                                opened(mk)
                            }
                        } else {
                            chars.fill(' '); f?.fill(' '); firstNew = null
                            message = "Those didn't match. Start again."; errorKey++
                            mode = LockMode.NewSecret
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun RecoveryEntry(note: String?, busy: Boolean, onBack: () -> Unit, onSubmit: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.page),
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
        }
        Spacer(Modifier.height(Space.m))
        Text("Use your recovery key", style = Niva.type.title, color = Niva.colors.text)
        Spacer(Modifier.height(Space.xs))
        Text(
            "Type the 9 groups you wrote down when you created the vault. Spaces, dashes and capital letters don't matter.",
            style = Niva.type.body, color = Niva.colors.textSecondary,
        )
        if (note != null) {
            Spacer(Modifier.height(Space.m))
            Text(note, style = Niva.type.caption, color = Niva.colors.warning)
        }
        Spacer(Modifier.height(Space.xl))
        NivaTextField(
            value = text,
            onValueChange = { text = it.take(60) },
            placeholder = "XXXX-XXXX-XXXX-…",
            singleLine = false,
            textStyle = Niva.type.headline.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.xl))
        PrimaryButton("Unlock with recovery key", { onSubmit(text) }, Modifier.fillMaxWidth(), enabled = text.count { it.isLetterOrDigit() } >= 34, loading = busy)
    }
}

private fun formatWait(ms: Long): String {
    val s = (ms + 999) / 1000
    return if (s >= 60) "${(s + 59) / 60} min" else "$s s"
}

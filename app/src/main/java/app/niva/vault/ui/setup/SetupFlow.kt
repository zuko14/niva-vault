package app.niva.vault.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.niva.crypto.KeyEnvelope
import app.niva.vault.LocalContainer
import app.niva.vault.security.LocalBiometric
import app.niva.vault.security.VaultKeys
import app.niva.vault.ui.components.Aperture
import app.niva.vault.ui.components.BreathingAperture
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.NivaTextField
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SecretEntry
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Step { Welcome, Choose, Confirm, Creating, Recovery, Biometric }

@Composable
fun SetupFlow() {
    val container = LocalContainer.current
    val biometric = LocalBiometric.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(Step.Welcome) }
    var kind by remember { mutableStateOf(KeyEnvelope.SecretKind.PIN) }
    var first by remember { mutableStateOf<CharArray?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var created by remember { mutableStateOf<VaultKeys.Created?>(null) }

    fun finish() {
        val c = created ?: return
        created = null
        container.sessions.open(c.masterKey)
    }

    BackHandler(enabled = step == Step.Choose || step == Step.Confirm) {
        message = null
        step = if (step == Step.Confirm) Step.Choose else Step.Welcome
        first?.fill(' ')
        first = null
    }

    AnimatedContent(
        step,
        transitionSpec = {
            (slideInHorizontally(Motion.enter(Motion.LONG)) { it / 5 } + fadeIn(Motion.enter())) togetherWith
                (slideOutHorizontally(Motion.exit()) { -it / 6 } + fadeOut(Motion.exit()))
        },
        label = "setup",
        modifier = Modifier.fillMaxSize().background(Niva.colors.background),
    ) { s ->
        when (s) {
            Step.Welcome -> Welcome(onBegin = { step = Step.Choose })
            Step.Choose, Step.Confirm -> SecretStep(
                title = if (s == Step.Choose) "Choose a ${if (kind == KeyEnvelope.SecretKind.PIN) "PIN" else "passphrase"}" else "Enter it again",
                body = if (s == Step.Choose) {
                    "This unlocks Niva. It never leaves this phone, and nobody can reset it for you, so pick one you'll remember."
                } else "Just to be sure.",
                kind = kind,
                errorKey = errorKey,
                message = message,
                onBack = {
                    message = null
                    step = if (s == Step.Confirm) Step.Choose else Step.Welcome
                    first = null
                },
                switchLabel = if (s == Step.Choose) {
                    if (kind == KeyEnvelope.SecretKind.PIN) "Use a passphrase instead" else "Use a 6-digit PIN instead"
                } else null,
                onSwitch = {
                    kind = if (kind == KeyEnvelope.SecretKind.PIN) KeyEnvelope.SecretKind.PASSPHRASE else KeyEnvelope.SecretKind.PIN
                    message = null
                },
                onSubmit = { chars ->
                    if (s == Step.Choose) {
                        if (kind == KeyEnvelope.SecretKind.PIN && isWeakPin(chars)) {
                            message = "That PIN is easy to guess. Try one without repeats or sequences."
                            errorKey++
                            chars.fill(' ')
                        } else {
                            first = chars
                            message = null
                            step = Step.Confirm
                        }
                    } else {
                        val f = first
                        if (f != null && f.contentEquals(chars)) {
                            step = Step.Creating
                            scope.launch {
                                val result = withContext(Dispatchers.Default) { container.keys.create(chars, kind) }
                                chars.fill(' '); f.fill(' ')
                                first = null
                                created = result
                                step = Step.Recovery
                            }
                        } else {
                            chars.fill(' ')
                            message = "Those didn't match. Start again."
                            errorKey++
                            first?.fill(' ')
                            first = null
                            step = Step.Choose
                        }
                    }
                },
            )
            Step.Creating -> Creating()
            Step.Recovery -> RecoveryKeyStep(
                recoveryKey = created?.recoveryKey.orEmpty(),
                onDone = {
                    if (biometric?.isAvailable() == true) step = Step.Biometric else finish()
                },
            )
            Step.Biometric -> BiometricStep(
                onEnable = {
                    val c = created ?: return@BiometricStep
                    val cipher = runCatching { container.keys.newBiometricEnrolCipher() }.getOrNull()
                    if (cipher == null || biometric == null) { finish(); return@BiometricStep }
                    biometric.authenticate(
                        cipher, "Turn on fingerprint unlock", "Confirm to link your fingerprint to Niva", "Cancel",
                        onSuccess = { authorised ->
                            runCatching { container.keys.completeBiometricEnrolment(c.masterKey, authorised) }
                            finish()
                        },
                        onFailure = { _, _ -> },
                    )
                },
                onSkip = { finish() },
            )
        }
    }
}

/** Rejects the most guessable 6-digit PINs: all same digit, simple runs, and a few famous ones. */
internal fun isWeakPin(chars: CharArray): Boolean {
    val s = String(chars)
    if (s.toSet().size <= 1) return true
    val digits = s.map { it - '0' }
    val asc = digits.zipWithNext().all { (a, b) -> b == (a + 1) % 10 }
    val desc = digits.zipWithNext().all { (a, b) -> b == (a + 9) % 10 }
    if (asc || desc) return true
    return s in setOf("121212", "112233", "123123", "696969", "111222", "102030", "147258", "159753", "789456", "000111")
}

@Composable
private fun Welcome(onBegin: () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Space.page).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.Start,
    ) {
        Spacer(Modifier.height(64.dp))
        BreathingAperture(size = 88.dp)
        Spacer(Modifier.height(Space.xxl))
        Text("Niva", style = Niva.type.display.copy(fontSize = Niva.type.display.fontSize * 1.5f), color = Niva.colors.text)
        Spacer(Modifier.height(Space.xs))
        Text("A private room for your photos and videos.", style = Niva.type.title.copy(fontSize = Niva.type.headline.fontSize * 1.2f), color = Niva.colors.textSecondary)
        Spacer(Modifier.height(40.dp))
        Promise(Icons.Outlined.Lock, "Encrypted on this phone", "Every photo and video is locked with its own key before it is saved.")
        Promise(Icons.Outlined.CloudOff, "No internet, no accounts", "Niva has no network access at all. Nothing is uploaded, ever.")
        Promise(Icons.Outlined.Key, "Only you hold the keys", "Your PIN and a recovery key you write down. There is no back door.")
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(Space.xxl))
        PrimaryButton("Create my vault", onBegin, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.s))
        Text(
            "Moving from another phone? Create a vault first, then restore your backup from Privacy.",
            style = Niva.type.caption, color = Niva.colors.textTertiary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.xl))
    }
}

@Composable
private fun Promise(icon: ImageVector, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.s), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(40.dp).clip(Shapes.medium).background(Niva.colors.brassMuted), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Niva.colors.brass, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = Niva.type.headline, color = Niva.colors.text)
            Spacer(Modifier.height(2.dp))
            Text(body, style = Niva.type.caption, color = Niva.colors.textSecondary)
        }
    }
}

@Composable
fun SecretStep(
    title: String,
    body: String,
    kind: KeyEnvelope.SecretKind,
    errorKey: Int,
    message: String?,
    onBack: (() -> Unit)?,
    onSubmit: (CharArray) -> Unit,
    switchLabel: String? = null,
    onSwitch: () -> Unit = {},
    busy: Boolean = false,
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = Space.page),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
        }
        Spacer(Modifier.height(Space.m))
        Text(title, style = Niva.type.title, color = Niva.colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.xs))
        Text(body, style = Niva.type.body, color = Niva.colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Space.m))
        Spacer(Modifier.height(Space.s))
        Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) {
            if (message != null) Text(message, style = Niva.type.caption, color = Niva.colors.danger, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.weight(0.4f))
        SecretEntry(kind = kind, onSubmit = onSubmit, errorKey = errorKey, busy = busy, resetKey = title)
        Spacer(Modifier.weight(1f))
        if (switchLabel != null) QuietButton(switchLabel, onSwitch, color = Niva.colors.brass)
        Spacer(Modifier.height(Space.m))
    }
}

@Composable
private fun Creating() {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        BreathingAperture(size = 96.dp)
        Spacer(Modifier.height(Space.xl))
        Text("Forging your keys", style = Niva.type.title, color = Niva.colors.text)
        Spacer(Modifier.height(Space.xs))
        Text("Tuning key strength to this phone…", style = Niva.type.body, color = Niva.colors.textSecondary)
    }
}

@Composable
fun RecoveryKeyStep(recoveryKey: String, onDone: () -> Unit, title: String = "Your recovery key") {
    val groups = recoveryKey.split("-")
    var typed by remember { mutableStateOf("") }
    val checkIndex = 2
    val expected = groups.getOrNull(checkIndex).orEmpty()
    val matches = typed.uppercase().replace(" ", "") == expected && expected.isNotEmpty()
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.page),
    ) {
        Spacer(Modifier.height(Space.xxl))
        Aperture(size = 44.dp, openness = 0.5f)
        Spacer(Modifier.height(Space.l))
        Text(title, style = Niva.type.title, color = Niva.colors.text)
        Spacer(Modifier.height(Space.xs))
        Text(
            "Write this down and keep it somewhere safe, away from your phone. If you forget your PIN, or restore a backup after reinstalling, this is the only way back in. Niva cannot recover it for you.",
            style = Niva.type.body, color = Niva.colors.textSecondary,
        )
        Spacer(Modifier.height(Space.xl))
        Column(
            Modifier.fillMaxWidth().clip(Shapes.large).background(Niva.colors.surface).border(1.dp, Niva.colors.brass.copy(alpha = 0.35f), Shapes.large).padding(Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            groups.chunked(3).forEachIndexed { row, chunk ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    chunk.forEachIndexed { col, g ->
                        val n = row * 3 + col + 1
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$n", style = Niva.type.overline, color = Niva.colors.textTertiary, modifier = Modifier.width(16.dp))
                            Text(g, style = Niva.type.headline.copy(fontFamily = FontFamily.Monospace, letterSpacing = Niva.type.overline.letterSpacing), color = Niva.colors.text)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.xl))
        Text("To confirm you've saved it, type group ${checkIndex + 1}.", style = Niva.type.bodyStrong, color = Niva.colors.text)
        Spacer(Modifier.height(Space.s))
        NivaTextField(
            value = typed,
            onValueChange = { typed = it.take(6) },
            placeholder = "Group ${checkIndex + 1}",
            textStyle = Niva.type.headline.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.xl))
        PrimaryButton("I've saved it", onDone, Modifier.fillMaxWidth(), enabled = matches)
        Spacer(Modifier.height(Space.xxl))
    }
}

@Composable
private fun BiometricStep(onEnable: () -> Unit, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Space.page),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(96.dp).clip(Shapes.pill).background(Niva.colors.brassMuted), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Fingerprint, null, tint = Niva.colors.brass, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(Space.xl))
        Text("Unlock with your fingerprint?", style = Niva.type.title, color = Niva.colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.xs))
        Text(
            "Faster day to day. Your PIN always works too. If you add or remove a fingerprint in Android settings, Niva turns this off and asks for your PIN.",
            style = Niva.type.body, color = Niva.colors.textSecondary, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1.4f))
        PrimaryButton("Turn on", onEnable, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.xs))
        QuietButton("Not now", onSkip)
        Spacer(Modifier.height(Space.l))
    }
}

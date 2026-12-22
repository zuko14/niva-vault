package app.niva.vault.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.niva.crypto.KeyEnvelope
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Space

const val PIN_LENGTH = 6
const val MIN_PASSPHRASE = 8

/**
 * Collects a PIN (fixed 6 digits, auto-submits) or a passphrase (text + Continue).
 * The value is held in a CharArray-backed buffer and cleared after submit.
 */
@Composable
fun SecretEntry(
    kind: KeyEnvelope.SecretKind,
    onSubmit: (CharArray) -> Unit,
    errorKey: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    onBiometric: (() -> Unit)? = null,
    submitLabel: String = "Continue",
    resetKey: Any = Unit,
) {
    var pin by remember(resetKey) { mutableStateOf("") }
    var pass by remember(resetKey) { mutableStateOf("") }
    LaunchedEffect(errorKey) { if (errorKey > 0) { pin = ""; pass = "" } }

    AnimatedContent(kind, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, label = "secret", modifier = modifier) { k ->
        when (k) {
            KeyEnvelope.SecretKind.PIN -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PinDots(PIN_LENGTH, pin.length, errorKey)
                Spacer(Modifier.height(Space.huge))
                PinPad(
                    enabled = enabled && !busy,
                    onBiometric = onBiometric,
                    onDigit = { d ->
                        if (pin.length < PIN_LENGTH) {
                            pin += d
                            if (pin.length == PIN_LENGTH) {
                                val chars = pin.toCharArray()
                                pin = ""
                                onSubmit(chars)
                            }
                        }
                    },
                    onDelete = { pin = pin.dropLast(1) },
                )
            }
            KeyEnvelope.SecretKind.PASSPHRASE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val focus = remember { FocusRequester() }
                var show by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                val submit = {
                    if (pass.length >= MIN_PASSPHRASE) {
                        val chars = pass.toCharArray()
                        pass = ""
                        onSubmit(chars)
                    }
                }
                NivaTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    placeholder = "Passphrase",
                    leading = Icons.Outlined.Key,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    trailing = {
                        IconAction(
                            if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            if (show) "Hide passphrase" else "Show passphrase",
                            { show = !show }, tint = Niva.colors.textTertiary, size = 36.dp,
                        )
                    },
                )
                Spacer(Modifier.height(Space.l))
                PrimaryButton(submitLabel, onClick = submit, enabled = enabled && pass.length >= MIN_PASSPHRASE, loading = busy, modifier = Modifier.fillMaxWidth())
                if (onBiometric != null) {
                    Spacer(Modifier.height(Space.s))
                    QuietButton("Use fingerprint", onBiometric, color = Niva.colors.brass)
                }
            }
        }
    }
}

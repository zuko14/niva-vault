package app.niva.vault.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva

/** Row of dots for a PIN. Filled dots turn brass; a wrong PIN shakes the row and flashes it red. */
@Composable
fun PinDots(length: Int, filled: Int, errorKey: Int, modifier: Modifier = Modifier) {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorKey) {
        if (errorKey > 0) {
            shake.animateTo(0f, keyframes {
                durationMillis = 420
                -18f at 50; 16f at 110; -12f at 170; 9f at 230; -5f at 290; 2f at 350; 0f at 420
            })
        }
    }
    val error = errorKey > 0 && shake.isRunning
    Row(
        modifier
            .offset { IntOffset(shake.value.dp.roundToPx(), 0) }
            .semantics { contentDescription = "$filled of $length digits entered" },
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until length) {
            val on = i < filled
            val color by animateColorAsState(
                when { error -> Niva.colors.danger; on -> Niva.colors.brass; else -> Niva.colors.line },
                Motion.standard(Motion.SHORT), label = "dot",
            )
            val scale by animateFloatAsState(if (on) 1f else 0.72f, Motion.press, label = "dotscale")
            Box(
                Modifier
                    .size(14.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(CircleShape)
                    .background(if (on || error) color else androidx.compose.ui.graphics.Color.Transparent)
                    .border(1.5.dp, color, CircleShape)
            )
        }
    }
}

@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onBiometric: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val rows = listOf("123", "456", "789")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                r.forEach { d ->
                    PadKey(enabled, label = d.toString(), onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onDigit(d) }) {
                        Text(d.toString(), style = Niva.type.numeral, color = Niva.colors.text)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            if (onBiometric != null) {
                PadKey(enabled, label = "Use fingerprint", filled = false, onClick = onBiometric) {
                    Icon(Icons.Outlined.Fingerprint, null, tint = Niva.colors.brass, modifier = Modifier.size(30.dp))
                }
            } else {
                Spacer(Modifier.size(KEY))
            }
            PadKey(enabled, label = "0", onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onDigit('0') }) {
                Text("0", style = Niva.type.numeral, color = Niva.colors.text)
            }
            PadKey(enabled, label = "Delete", filled = false, onClick = onDelete) {
                Icon(Icons.AutoMirrored.Outlined.Backspace, null, tint = Niva.colors.textSecondary, modifier = Modifier.size(24.dp))
            }
        }
    }
}

private val KEY = 76.dp

@Composable
private fun PadKey(
    enabled: Boolean,
    label: String,
    filled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(KEY)
            .pressScale(source, 0.9f)
            .clip(CircleShape)
            .background(if (filled) Niva.colors.surface else androidx.compose.ui.graphics.Color.Transparent)
            .border(1.dp, if (filled) Niva.colors.line.copy(alpha = 0.7f) else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
            .clickable(source, ripple(color = Niva.colors.brass), enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
        contentAlignment = Alignment.Center,
    ) { content() }
}


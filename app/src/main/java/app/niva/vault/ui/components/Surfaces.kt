package app.niva.vault.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space

@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    art: @Composable () -> Unit = { BreathingAperture(size = 112.dp) },
) {
    Column(
        modifier.padding(horizontal = Space.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        art()
        Spacer(Modifier.height(Space.xl))
        Text(title, style = Niva.type.title, color = Niva.colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.xs))
        Text(body, style = Niva.type.body, color = Niva.colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp))
        if (action != null) {
            Spacer(Modifier.height(Space.xl))
            action()
        }
    }
}

/** Large serif page title with an optional subtitle and trailing actions. */
@Composable
fun PageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    startPadding: androidx.compose.ui.unit.Dp = Space.page,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(start = startPadding, end = Space.xs, top = Space.xs, bottom = Space.s),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Niva.type.display, color = Niva.colors.text)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = Niva.type.caption, color = Niva.colors.textSecondary, modifier = Modifier.animateContentSize())
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

@Composable
fun NivaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    textStyle: androidx.compose.ui.text.TextStyle = Niva.type.body,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .clip(Shapes.medium)
            .background(Niva.colors.surface)
            .border(1.dp, Niva.colors.line, Shapes.medium)
            .padding(horizontal = Space.m, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, null, tint = Niva.colors.textTertiary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Space.s))
        }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = textStyle, color = Niva.colors.textTertiary)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = textStyle.copy(color = Niva.colors.text),
                cursorBrush = SolidColor(Niva.colors.brass),
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null) trailing()
    }
}

/** A modal sheet-style dialog used for confirmations and short forms. */
@Composable
fun NivaDialog(
    onDismiss: () -> Unit,
    title: String,
    body: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = Niva.colors.brass,
    content: @Composable () -> Unit = {},
    actions: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = Space.xl)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(Shapes.large)
                .background(Niva.colors.raised)
                .border(1.dp, Niva.colors.line.copy(alpha = 0.6f), Shapes.large)
                .padding(Space.xl),
        ) {
            if (icon != null) {
                Box(Modifier.size(44.dp).clip(Shapes.medium).background(iconTint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(Space.m))
            }
            Text(title, style = Niva.type.title.copy(fontSize = Niva.type.title.fontSize * 0.85f), color = Niva.colors.text)
            if (body != null) {
                Spacer(Modifier.height(Space.xs))
                Text(body, style = Niva.type.body, color = Niva.colors.textSecondary)
            }
            content()
            Spacer(Modifier.height(Space.xl))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                actions()
            }
        }
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color = Niva.colors.brass) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(4.dp).clip(Shapes.pill),
        color = color,
        trackColor = Niva.colors.line,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

package app.niva.vault.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space

/** Scales a pressed element down slightly, with a soft spring back. */
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.96f): Modifier = composed {
    val isPressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (isPressed) pressed else 1f, Motion.press, label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    color: Color = Niva.colors.brass,
    contentColor: Color = Niva.colors.onBrass,
) {
    val source = remember { MutableInteractionSource() }
    val alpha by animateFloatAsState(if (enabled) 1f else 0.38f, label = "alpha")
    Box(
        modifier
            .defaultMinSize(minHeight = 56.dp)
            .pressScale(source)
            .graphicsLayer { this.alpha = alpha }
            .clip(Shapes.pill)
            .background(color)
            .clickable(source, ripple(color = contentColor), enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.xl, vertical = Space.m),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(loading, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, label = "btn") { busy ->
            if (busy) {
                CircularProgressIndicator(Modifier.size(20.dp), color = contentColor, strokeWidth = 2.dp)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(icon, null, tint = contentColor, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(Space.xs))
                    }
                    Text(text, style = Niva.type.label.copy(fontSize = Niva.type.headline.fontSize), color = contentColor)
                }
            }
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    color: Color = Niva.colors.text,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .defaultMinSize(minHeight = 52.dp)
            .pressScale(source)
            .clip(Shapes.pill)
            .border(BorderStroke(1.dp, Niva.colors.line), Shapes.pill)
            .clickable(source, ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.l, vertical = Space.s)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Space.xs))
            }
            Text(text, style = Niva.type.label, color = color)
        }
    }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Niva.colors.textSecondary, enabled: Boolean = true) {
    Box(
        modifier
            .clip(Shapes.pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.m, vertical = Space.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Niva.type.label, color = if (enabled) color else color.copy(alpha = 0.4f), textAlign = TextAlign.Center)
    }
}

/** Circular icon button with a 48dp touch target. */
@Composable
fun IconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Niva.colors.text,
    background: Color = Color.Transparent,
    size: Dp = 44.dp,
    enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(size)
            .pressScale(source, 0.9f)
            .clip(CircleShape)
            .background(background)
            .clickable(source, ripple(bounded = false, radius = size / 2), enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(22.dp))
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = Niva.colors.textTertiary) {
    Text(text.uppercase(), style = Niva.type.overline, color = color, modifier = modifier)
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(0.dp), content: @Composable () -> Unit) {
    Box(
        modifier
            .clip(Shapes.large)
            .background(Niva.colors.surface)
            .border(1.dp, Niva.colors.line.copy(alpha = 0.6f), Shapes.large)
            .padding(padding)
    ) { content() }
}

@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tint: Color = Niva.colors.text,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = Space.m, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(Shapes.small).background(Niva.colors.raised),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp)) }
        Spacer(Modifier.width(Space.s))
        Column(Modifier.weight(1f)) {
            Text(title, style = Niva.type.bodyStrong, color = tint)
            if (subtitle != null) Text(subtitle, style = Niva.type.caption, color = Niva.colors.textSecondary)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End, content = trailing)
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Niva.colors.line.copy(alpha = 0.6f)))
}

@Composable
fun NivaSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true) {
    androidx.compose.material3.Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedThumbColor = Niva.colors.onBrass,
            checkedTrackColor = Niva.colors.brass,
            checkedBorderColor = Niva.colors.brass,
            uncheckedThumbColor = Niva.colors.textSecondary,
            uncheckedTrackColor = Niva.colors.raised,
            uncheckedBorderColor = Niva.colors.line,
        ),
    )
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val bg by androidx.compose.animation.animateColorAsState(if (selected) Niva.colors.text else Color.Transparent, Motion.standard(), label = "pill")
    val fg by androidx.compose.animation.animateColorAsState(if (selected) Niva.colors.background else Niva.colors.textSecondary, Motion.standard(), label = "pillfg")
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(36.dp)
            .pressScale(source, 0.94f)
            .clip(Shapes.pill)
            .background(bg)
            .border(1.dp, if (selected) Color.Transparent else Niva.colors.line, Shapes.pill)
            .clickable(source, ripple(), role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Niva.type.label, color = fg, maxLines = 1, softWrap = false)
    }
}

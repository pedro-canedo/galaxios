package com.watchbridge.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.watchbridge.R
import com.watchbridge.ui.theme.Elo
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.SystemColors
import com.watchbridge.ui.theme.contentOn
import com.watchbridge.ui.theme.NumberStyle
import androidx.compose.ui.unit.sp

val PlatterShape = RoundedCornerShape(26.dp)

/** Pressing makes a thing a little smaller and dimmer, in 100 ms. */
@Composable
fun Modifier.pressable(
    enabled: Boolean = true, label: String? = null, role: Role = Role.Button, onClick: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shrink by animateFloatAsState(if (pressed) 0.95f else 1f, tween(100), label = "press")
    return graphicsLayer {
        scaleX = shrink
        scaleY = shrink
        alpha = if (pressed) 0.7f else 1f
    }.clickable(source, null, enabled, label, role, onClick)
}

/** A card of a list. */
@Composable
fun Platter(
    modifier: Modifier = Modifier,
    brush: Brush? = null,
    padding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier)
            .then(
                if (brush != null) Modifier.background(brush, PlatterShape)
                else Modifier.background(SystemColors.Platter, PlatterShape)
            )
            .padding(padding),
        content = content
    )
}

/** A line symbol in the action color, where there used to be a colored badge. */
@Composable
fun IconBadge(@DrawableRes icon: Int, color: Color, size: Dp = 30.dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size * 0.72f), tint = color)
    }
}

/** An Elo line symbol, in the action color. */
@Composable
fun LineIcon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Elo.Action, size: Dp = 22.dp) =
    Icon(icon, null, modifier.size(size), tint = tint)

/** A list row that opens something: symbol, words that grow with the text, and a chevron. */
@Composable
fun NavigationRow(
    title: String, @DrawableRes icon: Int, color: Color, detail: String? = null, onClick: () -> Unit
) = NavigationRow(title, detail, onClick) {
    Icon(painterResource(icon), null, Modifier.size(22.dp), tint = Elo.Action)
}

/** The same row, with one of Elo's own symbols. */
@Composable
fun NavigationRow(title: String, icon: ImageVector, detail: String? = null, onClick: () -> Unit) =
    NavigationRow(title, detail, onClick) { LineIcon(icon) }

@Composable
private fun NavigationRow(title: String, detail: String?, onClick: () -> Unit, symbol: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).background(Elo.Surface, PlatterShape)
            .defaultMinSize(minHeight = 52.dp).padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        symbol()
        RowText(title, detail, Modifier.weight(1f).padding(start = 10.dp, end = 6.dp))
        Icon(EloIcons.Chevron, null, Modifier.size(16.dp), tint = Elo.SecondaryLabel)
    }
}

/** Never cut: a long title takes a second line, and the detail as many as it needs. */
@Composable
private fun RowText(title: String, detail: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.body1)
        if (detail != null) Text(
            detail, style = MaterialTheme.typography.caption2, color = MaterialTheme.colors.onSurfaceVariant
        )
    }
}

/** A list row that turns something on or off, saying which: a mint "Yes" or a gray "No". */
@Composable
fun SwitchRow(
    title: String, checked: Boolean, detail: String? = null, @DrawableRes icon: Int? = null,
    symbol: ImageVector? = null, onCheckedChange: (Boolean) -> Unit
) {
    val state = stringResource(if (checked) R.string.ui_on else R.string.ui_off)
    Row(
        Modifier.fillMaxWidth().semantics { stateDescription = state }
            .pressable(role = Role.Switch) { onCheckedChange(!checked) }
            .background(Elo.Surface, PlatterShape)
            .defaultMinSize(minHeight = 52.dp).padding(start = 14.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 9.dp).size(20.dp), tint = Elo.Action)
        if (symbol != null) Icon(symbol, null, Modifier.padding(end = 10.dp).size(22.dp), tint = Elo.Action)
        RowText(title, detail, Modifier.weight(1f).padding(end = 8.dp))
        YesNo(checked)
    }
}

@Composable
private fun YesNo(on: Boolean) {
    val color by animateColorAsState(if (on) Elo.Confirm else Elo.SecondaryLabel, tween(180), label = "yes")
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (on) Icon(EloIcons.Check, null, Modifier.padding(end = 3.dp).size(14.dp), tint = color)
        Text(
            stringResource(if (on) R.string.ui_yes else R.string.ui_no),
            style = if (on) MaterialTheme.typography.button else MaterialTheme.typography.caption1, color = color
        )
    }
}

/** The main thing to do is filled with lilac (mint to confirm, coral to end); the others are dark. */
@Composable
fun CapsuleButton(
    label: String, color: Color? = SystemColors.Blue, @DrawableRes icon: Int? = null,
    enabled: Boolean = true, onClick: () -> Unit
) = CapsuleButton(label, color, enabled, onClick) { tint ->
    if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 7.dp).size(18.dp), tint = tint)
}

/** The same button, with one of Elo's own symbols. */
@Composable
fun CapsuleButton(
    label: String, icon: ImageVector, color: Color? = SystemColors.Blue, enabled: Boolean = true, onClick: () -> Unit
) = CapsuleButton(label, color, enabled, onClick) { tint ->
    Icon(icon, null, Modifier.padding(end = 7.dp).size(18.dp), tint = tint)
}

@Composable
private fun CapsuleButton(
    label: String, color: Color?, enabled: Boolean, onClick: () -> Unit, symbol: @Composable (Color) -> Unit
) {
    val fill = color ?: Elo.Surface
    val tint = contentOn(fill).let { if (enabled) it else it.copy(alpha = 0.4f) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).pressable(enabled, onClick = onClick)
            .background(if (enabled) fill else Elo.Track, CircleShape)
            .defaultMinSize(minHeight = 48.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        symbol(tint)
        Text(label, style = MaterialTheme.typography.button, color = tint, textAlign = TextAlign.Center)
    }
}

/** A round button: filled with its color, or dark with the symbol in its color. */
@Composable
fun CircleButton(
    @DrawableRes icon: Int, label: String, color: Color = Color.White, size: Dp = 52.dp,
    filled: Boolean = false, enabled: Boolean = true, showLabel: Boolean = false, onClick: () -> Unit
) = CircleButton(label, color, size, filled, enabled, showLabel, onClick) { tint, modifier ->
    Icon(painterResource(icon), label, modifier, tint = tint)
}

/** The same button, with one of Elo's own symbols. */
@Composable
fun CircleButton(
    icon: ImageVector, label: String, color: Color = Elo.Action, size: Dp = 52.dp,
    filled: Boolean = false, enabled: Boolean = true, showLabel: Boolean = false, onClick: () -> Unit
) = CircleButton(label, color, size, filled, enabled, showLabel, onClick) { tint, modifier ->
    Icon(icon, label, modifier, tint = tint)
}

@Composable
private fun CircleButton(
    label: String, color: Color, size: Dp, filled: Boolean, enabled: Boolean, showLabel: Boolean,
    onClick: () -> Unit, symbol: @Composable (Color, Modifier) -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(size).pressable(enabled, label, onClick = onClick)
                .background(if (filled) color else Elo.Surface, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            val tint = if (filled) contentOn(color) else color
            symbol(if (enabled) tint else tint.copy(alpha = 0.35f), Modifier.size(size * 0.46f))
        }
        if (showLabel) Text(
            label, style = MaterialTheme.typography.caption3, maxLines = 1, modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/** Above a group of rows. */
@Composable
fun SectionHeader(title: String) = Text(
    title, style = MaterialTheme.typography.caption1, color = MaterialTheme.colors.onSurfaceVariant,
    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp)
)

/** An explanation below a row. */
@Composable
fun Footnote(text: String, color: Color = MaterialTheme.colors.onSurfaceVariant) = Text(
    text, style = MaterialTheme.typography.caption3, color = color, textAlign = TextAlign.Center,
    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
)

/** One health value: symbol and name in lilac, then a large number with a small unit. */
@Composable
fun MetricCard(
    name: String, @DrawableRes icon: Int, color: Color, value: String, unit: String, detail: String? = null
) = Platter {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(14.dp), tint = color)
        Text(
            name, style = MaterialTheme.typography.caption1, color = color, modifier = Modifier.padding(start = 5.dp)
        )
    }
    Row {
        Text(value, style = NumberStyle.copy(fontSize = 26.sp), modifier = Modifier.alignByBaseline())
        Text(
            unit, style = MaterialTheme.typography.caption1, color = MaterialTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp).alignByBaseline()
        )
    }
    if (detail != null) Text(
        detail, style = MaterialTheme.typography.caption3, color = MaterialTheme.colors.onSurfaceVariant
    )
}

/** A ring that closes as a goal gets nearer, as in the Activity app. */
@Composable
fun Ring(
    progress: Float, color: Color, modifier: Modifier, width: Dp = 10.dp, content: @Composable () -> Unit = {}
) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700), label = "ring")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = Stroke(width.toPx(), cap = StrokeCap.Round)
            val inset = width.toPx() / 2
            val area = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(color.copy(alpha = 0.25f), 0f, 360f, false, Offset(inset, inset), area, style = stroke)
            if (shown > 0f) drawArc(color, -90f, 360f * shown, false, Offset(inset, inset), area, style = stroke)
        }
        content()
    }
}

/** Busy: a lilac arc going round. */
@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 30.dp) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val turn by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "turn")
    Canvas(modifier.size(size)) {
        val width = this.size.minDimension * 0.12f
        val inset = width / 2
        val area = Size(this.size.width - width, this.size.height - width)
        drawArc(Elo.Track, 0f, 360f, false, Offset(inset, inset), area, style = Stroke(width))
        drawArc(Elo.Action, turn, 90f, false, Offset(inset, inset), area, style = Stroke(width, cap = StrokeCap.Round))
    }
}

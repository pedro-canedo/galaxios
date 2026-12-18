package com.watchbridge.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Typography
import com.watchbridge.R

/**
 * The colors of Elo on the watch. Black lets the edge of the AMOLED disappear; lilac marks the next
 * gesture, mint an answer from the other device, coral risk and ending, always with a symbol or a verb.
 */
object Elo {
    val Brand = Color(0xFF21183E)
    val Action = Color(0xFFBAAAFF)
    val Confirm = Color(0xFF6CEACA)
    val Attention = Color(0xFFFF918D)
    /** Text and symbols on a filled lilac, mint or coral surface. */
    val OnAction = Color(0xFF19132C)
    val Surface = Color(0xFF1C1B23)
    val Track = Color(0xFF2E2C38)
    val Label = Color(0xFFFCFBFF)
    val SecondaryLabel = Color(0xFFC1BFCE)
}

/**
 * The names the screens were written with, now on Elo's three accents: every category color is the
 * action lilac, green confirms and red warns.
 */
object SystemColors {
    val Blue = Elo.Action
    val Green = Elo.Confirm
    val Red = Elo.Attention
    val Orange = Elo.Action
    val Yellow = Elo.Action
    val Pink = Elo.Attention
    val Indigo = Elo.Action
    val Teal = Elo.Action
    val Gray = Elo.SecondaryLabel
    /** A list row or card. */
    val Platter = Elo.Surface
    /** The off state of switches and progress. */
    val Track = Elo.Track
    val SecondaryLabel = Elo.SecondaryLabel
}

/** The color of a symbol or label drawn on top of [fill]. */
fun contentOn(fill: Color): Color =
    if (fill == Elo.Surface || fill == Elo.Track || fill == Color.Black || fill == Color.Transparent) Elo.Label
    else Elo.OnAction

val AppFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_semibold, FontWeight.Bold)
)

private val EloColors = Colors(
    primary = Elo.Action,
    primaryVariant = Elo.Action,
    secondary = Elo.Confirm,
    secondaryVariant = Elo.Confirm,
    error = Elo.Attention,
    onPrimary = Elo.OnAction,
    onSecondary = Elo.OnAction,
    onError = Elo.OnAction,
    surface = Elo.Surface,
    onSurface = Elo.Label,
    onSurfaceVariant = Elo.SecondaryLabel,
    background = Color.Black,
    onBackground = Elo.Label
)

private fun style(size: TextUnit, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = AppFont, fontWeight = weight, fontSize = size, letterSpacing = (-0.01).em)

/** Tabular numbers of 30 to 34 sp, titles of 16, labels of 14 and support of 12. */
private val EloTypography = Typography(
    defaultFontFamily = AppFont,
    display1 = style(34.sp, FontWeight.SemiBold),
    display2 = style(32.sp, FontWeight.SemiBold),
    display3 = style(30.sp, FontWeight.SemiBold),
    title1 = style(26.sp, FontWeight.SemiBold),
    title2 = style(16.sp, FontWeight.SemiBold),
    title3 = style(15.sp, FontWeight.SemiBold),
    body1 = style(14.sp, FontWeight.SemiBold),
    body2 = style(14.sp),
    button = style(14.sp, FontWeight.SemiBold),
    caption1 = style(13.sp),
    caption2 = style(12.sp),
    caption3 = style(12.sp)
)

/** Digits of equal width, so running numbers don't jump. */
val NumberStyle = TextStyle(
    fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 30.sp,
    fontFeatureSettings = "tnum", letterSpacing = (-0.03).em, lineHeight = 1.12.em,
    platformStyle = PlatformTextStyle(includeFontPadding = false)
)

/** The 40 mm watches have less room. */
val isSmallWatch: Boolean @Composable get() = LocalConfiguration.current.screenWidthDp < 215

@Composable
fun WatchBridgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colors = EloColors, typography = EloTypography, content = content)
}

package com.watchbridge.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeTextDefaults
import com.watchbridge.ui.theme.NumberStyle
import androidx.compose.ui.unit.sp

/** The time at the top, in the same place on every screen. */
@Composable
fun BoxScope.Clock() {
    val format = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm"
    Text(
        TimeTextDefaults.timeSource(format).currentTime, style = NumberStyle.copy(fontSize = 14.sp),
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 7.dp)
    )
}

/** Pure black, so the edge of the AMOLED disappears; [tint] is kept for the screens that pass one. */
@Suppress("UNUSED_PARAMETER")
fun Modifier.screenBackground(tint: Color): Modifier = background(Color.Black)

/** A screen that isn't a list. */
@Composable
fun WatchScreen(tint: Color = Color.Transparent, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().screenBackground(tint), contentAlignment = Alignment.Center) {
        content()
    }
}

/** A list under its title, at the top where the clock was. */
@Composable
fun WatchList(title: String?, tint: Color = Color.Transparent, content: ScalingLazyListScope.() -> Unit) {
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    Box(Modifier.fillMaxSize().screenBackground(tint)) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize().fadeAtTop(),
            state = state,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Top),
            contentPadding = PaddingValues(top = 20.dp, start = 10.dp, end = 10.dp, bottom = 56.dp),
            autoCentering = null
        ) {
            if (title != null) item {
                Text(
                    title, style = MaterialTheme.typography.title2, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            content()
        }
        PositionIndicator(scalingLazyListState = state)
    }
}

/** Rows going up past the title fade into the black. */
private fun Modifier.fadeAtTop() =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.1f), 1f to Color.Black,
                endY = 22.dp.toPx()
            ),
            blendMode = BlendMode.DstIn
        )
    }

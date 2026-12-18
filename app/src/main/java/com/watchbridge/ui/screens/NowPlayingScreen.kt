package com.watchbridge.ui.screens

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.Elo
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.watchbridge.ams.AmsConstants
import com.watchbridge.ams.AmsMediaManager
import com.watchbridge.ui.components.CircleButton
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.Ring
import com.watchbridge.ui.components.WatchScreen
import com.watchbridge.ui.components.pressable
import com.watchbridge.ui.theme.SystemColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** Rotary scroll needed for one volume step; a bezel click or a short crown turn. */
private const val ROTARY_VOLUME_STEP_PX = 50f

private val MusicRed = com.watchbridge.ui.theme.Elo.Action

/**
 * Remote control for whatever is playing on the iPhone (via Apple Media Service).
 * The rotating bezel / crown changes the volume.
 */
@Composable
fun NowPlayingScreen(media: AmsMediaManager?) {
    val fallback = remember { MutableStateFlow(AmsMediaManager.MediaState()) }
    val state by (media?.state ?: fallback).collectAsState()

    // iOS only reports the position on changes, so tick it locally while playing
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle, state.isPlaying, state.elapsedReportedAt) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now = SystemClock.elapsedRealtime()
            while (state.isPlaying) {
                delay(1000)
                now = SystemClock.elapsedRealtime()
            }
        }
    }

    // iOS only sends changes; ask for the current track whenever the player is opened
    LaunchedEffect(media) { media?.refresh() }

    val focusRequester = remember { FocusRequester() }
    var rotaryScroll by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(
        Modifier.fillMaxSize().onRotaryScrollEvent { event ->
            rotaryScroll += event.verticalScrollPixels
            if (rotaryScroll >= ROTARY_VOLUME_STEP_PX) {
                media?.volumeUp()
                rotaryScroll = 0f
            } else if (rotaryScroll <= -ROTARY_VOLUME_STEP_PX) {
                media?.volumeDown()
                rotaryScroll = 0f
            }
            true
        }.focusRequester(focusRequester).focusable()
    ) {
        WatchScreen(MusicRed) {
            when {
                !state.available -> NothingPlaying(
                    stringResource(R.string.music_offline), stringResource(R.string.music_offline_detail), offline = true
                )
                !state.hasPlayer -> NothingPlaying(
                    stringResource(R.string.music_empty), stringResource(R.string.music_empty_detail), offline = false
                ) { media?.togglePlayPause() }
                else -> Player(
                    state, media,
                    if (state.durationSeconds > 0f) state.elapsedAt(now) / state.durationSeconds else null
                )
            }
        }
    }
}

@Composable
private fun Player(state: AmsMediaManager.MediaState, media: AmsMediaManager?, progress: Float?) {
    // Until iOS tells us which commands the player supports, allow everything
    fun supported(command: Byte) = state.supportedCommands.isEmpty() || state.supports(command)

    Column(
        Modifier.fillMaxSize().padding(top = 24.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(EloIcons.Music, null, Modifier.size(22.dp).padding(bottom = 2.dp), tint = Elo.Action)
            // Before a track is loaded the player's name is all there is
            Text(
                state.title.ifEmpty { state.playerName }, style = MaterialTheme.typography.title2,
                textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.basicMarquee(Int.MAX_VALUE)
            )
            val below = state.artist.ifEmpty { if (state.title.isEmpty()) "" else state.playerName }
            if (below.isNotEmpty()) Text(
                below, style = MaterialTheme.typography.caption2, color = Elo.SecondaryLabel,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircleButton(
                EloIcons.Previous, stringResource(R.string.music_previous), Elo.Label, size = 46.dp,
                enabled = supported(AmsConstants.COMMAND_PREVIOUS_TRACK)
            ) { media?.previousTrack() }
            // How far the track is, around the button
            Ring(progress ?: 0f, Elo.Confirm, Modifier.size(66.dp), 3.dp) {
                CircleButton(
                    if (state.isPlaying) EloIcons.Pause else EloIcons.Play,
                    stringResource(if (state.isPlaying) R.string.music_pause else R.string.music_play),
                    Elo.Confirm, size = 54.dp, filled = true
                ) { media?.togglePlayPause() }
            }
            CircleButton(
                EloIcons.Next, stringResource(R.string.music_next), Elo.Label, size = 46.dp,
                enabled = supported(AmsConstants.COMMAND_NEXT_TRACK)
            ) { media?.nextTrack() }
        }
        Volume(state, ::supported, { media?.volumeDown() }, { media?.volumeUp() })
    }
}

@Composable
private fun Volume(
    state: AmsMediaManager.MediaState, supported: (Byte) -> Boolean, onDown: () -> Unit, onUp: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        VolumeButton(EloIcons.Minus, stringResource(R.string.music_volume_down), supported(AmsConstants.COMMAND_VOLUME_DOWN), onDown)
        Box(Modifier.width(60.dp).height(5.dp).background(Elo.Track, CircleShape)) {
            Box(Modifier.fillMaxWidth(state.volume ?: 0f).fillMaxHeight().background(Elo.Action, CircleShape))
        }
        VolumeButton(EloIcons.Plus, stringResource(R.string.music_volume_up), supported(AmsConstants.COMMAND_VOLUME_UP), onUp)
    }
}

@Composable
private fun VolumeButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).pressable(enabled, label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(18.dp), tint = if (enabled) Elo.Action else Elo.Track)
    }
}

@Composable
private fun NothingPlaying(title: String, detail: String, offline: Boolean, onPlay: (() -> Unit)? = null) {
    Column(
        Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            if (offline) EloIcons.Warn else EloIcons.Music, null, Modifier.size(26.dp),
            tint = if (offline) Elo.Attention else Elo.Action
        )
        Text(title, style = MaterialTheme.typography.title2)
        Text(detail, style = MaterialTheme.typography.caption2, textAlign = TextAlign.Center)
        // iOS often still has the last player ready to resume
        if (onPlay != null) CapsuleButton(stringResource(R.string.music_play), EloIcons.Play, onClick = onPlay)
    }
}

package com.watchbridge.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.camera.CameraRemote
import com.watchbridge.phone.PhoneLink
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.components.CircleButton
import com.watchbridge.ui.components.Spinner
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.components.WatchScreen
import com.watchbridge.ui.screens.LiveCameraScreen
import com.watchbridge.ui.theme.Elo
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.NumberStyle
import com.watchbridge.ui.theme.WatchBridgeTheme
import kotlinx.coroutines.delay

/**
 * The "Camera Remote" launcher icon: a shutter button for the iPhone Camera app.
 * The remote is only active while this screen is open.
 */
class CameraRemoteActivity : ComponentActivity() {

    private companion object {
        const val PREFS_NAME = "camera_remote"
        const val KEY_TIMER_SECONDS = "timer_seconds"
    }

    private lateinit var remote: CameraRemote

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) remote.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        remote = CameraRemote(this)
        // Framing a shot takes a while; don't let the watch screen go dark meanwhile
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)

        setContent {
            WatchBridgeTheme {
                val status by remote.status.collectAsState()
                val canSee by PhoneLink.connected.collectAsState()
                var live by rememberSaveable { mutableStateOf(false) }
                if (live) {
                    BackHandler { live = false }
                    LiveCameraScreen()
                } else CameraRemoteScreen(
                    onLiveView = if (canSee) ({ live = true }) else null,
                    status = status,
                    initialTimerSeconds = prefs.getInt(KEY_TIMER_SECONDS, 0),
                    onTimerChange = { prefs.edit().putInt(KEY_TIMER_SECONDS, it).apply() },
                    onShutter = remote::shutter,
                    onRetry = remote::reconnect
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
            == PackageManager.PERMISSION_GRANTED
        ) {
            remote.start()
        } else {
            permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    override fun onStop() {
        // Don't stay connected to the iPhone as an input device in the background
        remote.stop()
        super.onStop()
    }
}

/** Self-timer choices: 0 = take the photo right away. */
private val TIMER_OPTIONS = listOf(0, 3, 10)

/**
 * First the reminder to open the Camera on the iPhone, since outside it the key only turns the
 * volume up; then the shutter, the timer, the countdown and a note that the command went.
 */
@Composable
private fun CameraRemoteScreen(
    /** Null without the Elo app on the iPhone. */
    onLiveView: (() -> Unit)?,
    status: CameraRemote.Status,
    initialTimerSeconds: Int,
    onTimerChange: (Int) -> Unit,
    onShutter: () -> Boolean,
    onRetry: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var timerSeconds by remember {
        mutableIntStateOf(initialTimerSeconds.takeIf { it in TIMER_OPTIONS } ?: 0)
    }
    var countdown by remember { mutableIntStateOf(0) }
    // Asked once each time the remote opens: the Camera app may have been closed meanwhile
    var cameraOpen by remember { mutableStateOf(false) }
    var choosingTimer by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }

    fun takePhoto() {
        if (onShutter()) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            sent = true
        }
    }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            if (countdown == 1) {
                takePhoto()
            } else {
                // A light tick each second, so the countdown can be felt without looking
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            countdown -= 1
        }
    }

    if (choosingTimer) {
        BackHandler { choosingTimer = false }
        WatchList(stringResource(R.string.camera_timer)) {
            TIMER_OPTIONS.forEach { seconds ->
                item {
                    CapsuleButton(
                        timerLabel(seconds), color = if (seconds == timerSeconds) Elo.Action else null
                    ) {
                        timerSeconds = seconds
                        onTimerChange(seconds)
                        choosingTimer = false
                    }
                }
            }
        }
        return
    }

    Centered {
        when {
            status == CameraRemote.Status.CONNECTING -> {
                Spinner(size = 28.dp)
                Title(stringResource(R.string.camera_connecting))
            }
            status != CameraRemote.Status.CONNECTED -> {
                Icon(EloIcons.Warn, null, Modifier.size(26.dp), tint = Elo.Attention)
                Title(
                    stringResource(
                        when (status) {
                            CameraRemote.Status.NO_IPHONE -> R.string.camera_no_iphone
                            CameraRemote.Status.UNSUPPORTED -> R.string.camera_unsupported
                            else -> R.string.camera_offline
                        }
                    )
                )
                if (status == CameraRemote.Status.DISCONNECTED) {
                    Body(stringResource(R.string.camera_offline_detail))
                    CapsuleButton(stringResource(R.string.camera_reconnect), EloIcons.Refresh, onClick = onRetry)
                }
            }
            !cameraOpen -> {
                Title(stringResource(R.string.camera_open_title))
                Body(stringResource(R.string.camera_open_detail))
                CapsuleButton(stringResource(R.string.camera_open_done)) { cameraOpen = true }
            }
            countdown > 0 -> {
                Title(stringResource(R.string.camera_title))
                Text("$countdown", style = NumberStyle.copy(fontSize = 40.sp))
                CapsuleButton(stringResource(R.string.camera_cancel)) { countdown = 0 }
            }
            sent -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(EloIcons.Check, null, Modifier.size(14.dp), tint = Elo.Confirm)
                    Text(
                        stringResource(R.string.camera_sent), style = MaterialTheme.typography.caption1,
                        color = Elo.Confirm, modifier = Modifier.padding(start = 4.dp)
                    )
                }
                Body(stringResource(R.string.camera_sent_detail))
                CapsuleButton(stringResource(R.string.camera_another)) { sent = false }
            }
            else -> {
                Title(stringResource(R.string.camera_ready))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(EloIcons.Time, stringResource(R.string.camera_timer), Elo.Label, size = 44.dp) {
                        choosingTimer = true
                    }
                    CircleButton(EloIcons.Camera, stringResource(R.string.camera_shutter), Elo.Confirm, size = 58.dp, filled = true) {
                        if (timerSeconds == 0) takePhoto() else countdown = timerSeconds
                    }
                    // What the iPhone sees, on the watch: needs the Elo app open on the iPhone
                    if (onLiveView != null) {
                        CircleButton(EloIcons.Watch, stringResource(R.string.camera_live), Elo.Label, size = 44.dp, onClick = onLiveView)
                    }
                }
                Text(timerLabel(timerSeconds), style = MaterialTheme.typography.caption2, color = Elo.SecondaryLabel)
                Body(stringResource(R.string.camera_keep_open))
            }
        }
    }
}

@Composable
private fun timerLabel(seconds: Int) =
    if (seconds == 0) stringResource(R.string.camera_no_timer) else stringResource(R.string.camera_timer_seconds, seconds)

/** Centered on a round screen, with room at the edges. */
@Composable
private fun Centered(content: @Composable () -> Unit) = WatchScreen {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
    ) { content() }
}

@Composable
private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.title2, textAlign = TextAlign.Center)

@Composable
private fun Body(text: String) =
    Text(text, style = MaterialTheme.typography.caption2, textAlign = TextAlign.Center, color = Elo.Label)

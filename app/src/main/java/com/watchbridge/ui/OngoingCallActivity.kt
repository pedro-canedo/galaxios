package com.watchbridge.ui

import com.watchbridge.words
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import androidx.compose.foundation.layout.fillMaxWidth
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.Elo
import androidx.compose.ui.res.stringResource
import com.watchbridge.ancs.AncsConstants
import com.watchbridge.notification.CallNotificationHandler
import com.watchbridge.ui.components.CircleButton
import com.watchbridge.ui.components.WatchScreen
import com.watchbridge.ui.theme.NumberStyle
import com.watchbridge.ui.theme.SystemColors
import com.watchbridge.ui.theme.WatchBridgeTheme
import kotlinx.coroutines.delay

class OngoingCallActivity : ComponentActivity() {

    private var callUid: Int = -1
    private var callerName by mutableStateOf(words(R.string.call_active))
    private var startedAt by mutableLongStateOf(System.currentTimeMillis())

    /** Listens for as long as the screen exists: a call can end while the watch's screen is off. */
    private val callDismissedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getStringExtra(CallNotificationHandler.EXTRA_KIND) == CallNotificationHandler.KIND_ACTIVE) finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readExtras(intent)
        registerReceiver(
            callDismissedReceiver,
            IntentFilter(CallNotificationHandler.ACTION_CALL_DISMISSED),
            RECEIVER_NOT_EXPORTED
        )
        setContent {
            WatchBridgeTheme {
                OngoingCallScreen(
                    callerName = callerName,
                    startedAt = startedAt,
                    onHangUp = { performAction(AncsConstants.ACTION_NEGATIVE) }
                )
            }
        }
    }

    /** Another call, or the same one again: its own name and its own start. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readExtras(intent)
    }

    override fun onDestroy() {
        unregisterReceiver(callDismissedReceiver)
        super.onDestroy()
    }

    private fun readExtras(intent: Intent) {
        callUid = intent.getIntExtra("call_uid", -1)
        callerName = intent.getStringExtra("caller_name") ?: ""
        startedAt = intent.getLongExtra(CallNotificationHandler.EXTRA_STARTED_AT, 0L)
            .takeIf { it > 0 } ?: System.currentTimeMillis()
    }

    private fun performAction(actionId: Byte) {
        val intent = Intent("com.watchbridge.ACTION_PERFORM").apply {
            setPackage(packageName)
            putExtra("notification_uid", callUid)
            putExtra("action_id", actionId)
            putExtra("is_call", true)
        }
        sendBroadcast(intent)
        finish()
    }
}

@Composable
private fun OngoingCallScreen(callerName: String, startedAt: Long, onHangUp: () -> Unit) {
    // Counted from when the call was answered, so it can't carry over from another call
    fun elapsed() = ((System.currentTimeMillis() - startedAt) / 1000).toInt().coerceAtLeast(0)
    var elapsedSeconds by remember(startedAt) { mutableIntStateOf(elapsed()) }
    LaunchedEffect(startedAt) {
        while (true) {
            elapsedSeconds = elapsed()
            delay(1000 - (System.currentTimeMillis() - startedAt) % 1000)
        }
    }
    WatchScreen {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Text(
                callerName.ifBlank { stringResource(R.string.call_active) },
                style = MaterialTheme.typography.title2, textAlign = TextAlign.Center
            )
            Text(
                "%d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60),
                style = NumberStyle.copy(fontSize = 34.sp)
            )
            CircleButton(
                EloIcons.Phone, stringResource(R.string.call_end), Elo.Attention, 56.dp,
                filled = true, showLabel = true, onClick = onHangUp
            )
        }
    }
}

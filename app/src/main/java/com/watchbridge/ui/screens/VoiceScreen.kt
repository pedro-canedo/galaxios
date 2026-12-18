package com.watchbridge.ui.screens

import com.watchbridge.words
import android.Manifest
import android.app.Activity
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.watchbridge.R
import com.watchbridge.phone.PhoneLink
import com.watchbridge.phone.VoiceMemo
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.SectionHeader
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.theme.SystemColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val WEAR_REMOTE_INPUT = "android.support.wearable.input.action.REMOTE_INPUT"
private const val WEAR_REMOTE_INPUTS = "android.support.wearable.input.extra.REMOTE_INPUTS"
private const val KEY_TEXT = "text"

/**
 * Speak to the iPhone: "Remind me to call Omar tomorrow at 5" lands in its Reminders, and
 * voice memos go to its Files. The microphone is on only while someone is talking to it.
 */
@Composable
fun VoiceScreen() {
    val context = LocalContext.current
    val connected by PhoneLink.connected.collectAsState()
    val answer by PhoneLink.reminderAnswer.collectAsState()
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    val memo = remember { VoiceMemo(context) }
    var recording by remember { mutableStateOf(false) }
    var seconds by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) { onDispose { memo.cancel() } }
    LaunchedEffect(Unit) { PhoneLink.clearReminderAnswer() }
    LaunchedEffect(recording) {
        while (recording) {
            seconds = (System.currentTimeMillis() - memo.startedAtMillis) / 1000
            delay(500)
        }
    }

    fun remind(text: String?) {
        val words = text?.trim().orEmpty()
        status = when {
            words.isEmpty() -> null
            PhoneLink.addReminder(words) -> words(R.string.voice_adding, words)
            else -> words(R.string.link_no_iphone_app)
        }
    }

    val keyboard = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            remind(result.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(KEY_TEXT)?.toString() })
        }
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            remind(result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull())
        }
    }
    fun listen() {
        PhoneLink.clearReminderAnswer()
        // The watch's own input, with voice and keyboard, as for replies; plain dictation if it has none
        try {
            val input = RemoteInput.Builder(KEY_TEXT).setLabel(words(R.string.voice_remind_prompt)).build()
            keyboard.launch(Intent(WEAR_REMOTE_INPUT).putExtra(WEAR_REMOTE_INPUTS, arrayOf(input)))
        } catch (_: ActivityNotFoundException) {
            speech.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, words(R.string.voice_remind_prompt))
            )
        }
    }

    fun record() {
        if (recording) {
            recording = false
            val done = memo.stop() ?: run {
                status = words(R.string.voice_nothing)
                return
            }
            if (!connected) {
                status = words(R.string.voice_kept)
                return
            }
            status = words(R.string.voice_sending)
            scope.launch {
                status = if (PhoneLink.sendFile(done.name, VoiceMemo.TYPE, done.bytes)) {
                    words(R.string.voice_sent)
                } else {
                    words(R.string.voice_kept)
                }
            }
        } else {
            recording = memo.start()
            seconds = 0
            status = if (recording) null else words(R.string.voice_no_mic)
        }
    }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) record() else status = words(R.string.voice_mic_denied)
    }

    WatchList(words(R.string.voice_title), SystemColors.Orange) {
        if (!connected) item { Footnote(words(R.string.link_open_iphone), SystemColors.Orange) }
        item { SectionHeader(words(R.string.voice_reminders)) }
        item { CapsuleButton(words(R.string.voice_remind_me), icon = R.drawable.ic_mic, enabled = connected) { listen() } }
        val shown = answer ?: status?.takeUnless { recording }
        shown?.let { item { Footnote(it) } }
        item { Footnote(words(R.string.voice_remind_hint)) }

        item { SectionHeader(words(R.string.voice_memo)) }
        item {
            CapsuleButton(
                if (recording) words(R.string.voice_stop).format(seconds / 60, seconds % 60) else words(R.string.voice_record),
                color = SystemColors.Red, icon = if (recording) R.drawable.ic_pause else R.drawable.ic_mic
            ) {
                if (recording || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) record() else microphone.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        item { Footnote(words(R.string.voice_memo_hint)) }
    }
}

package com.watchbridge.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.telecom.TelecomManager
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.ui.components.LineIcon
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.Elo
import androidx.compose.ui.res.stringResource
import com.watchbridge.call.CallLink
import com.watchbridge.classic.Phonebook
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.PlatterShape
import com.watchbridge.ui.components.SectionHeader
import com.watchbridge.ui.components.Spinner
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.components.pressable
import com.watchbridge.ui.theme.SystemColors
import kotlinx.coroutines.launch
import java.io.File

/**
 * Recent calls and contacts from the iPhone, like its Phone app. Tapping one calls through
 * the iPhone with the audio on the watch. The copy is refreshed when this opens: recent calls
 * every time (a few kilobytes), contacts once a day.
 */
@Composable
fun PhoneScreen() {
    val context = LocalContext.current
    val book = remember { Phonebook.get(context) }
    val contacts by book.contacts.collectAsState()
    val calls by book.calls.collectAsState()
    val state by book.state.collectAsState()
    val scope = rememberCoroutineScope()
    var pendingNumber by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val number = pendingNumber
        pendingNumber = null
        if (granted && number != null) dial(context, number)
    }
    fun call(number: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            dial(context, number)
        } else {
            pendingNumber = number
            permission.launch(Manifest.permission.CALL_PHONE)
        }
    }

    LaunchedEffect(Unit) {
        if (book.syncCalls()) book.syncContactsIfStale()
    }

    WatchList(stringResource(R.string.phone_title)) {
        when (val s = state) {
            is Phonebook.SyncState.Syncing -> item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spinner(size = 16.dp)
                    Footnote(stringResource(R.string.phone_updating))
                }
            }
            // With nothing to show, the empty state below says it instead
            is Phonebook.SyncState.Failed -> if (calls.isNotEmpty() || contacts.isNotEmpty()) {
                item { Footnote(stringResource(s.text), Elo.Attention) }
            }
            else -> Unit
        }

        if (calls.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.phone_recents)) }
            calls.take(MAX_RECENTS).forEach { recent ->
                item {
                    PersonRow(
                        name = recent.name.ifBlank { recent.number },
                        detail = "${stringResource(recent.type.label)} · ${DateUtils.getRelativeTimeSpanString(recent.at)}",
                        nameColor = if (recent.type == Phonebook.CallType.MISSED) Elo.Attention else Elo.Label,
                        photo = null
                    ) { if (recent.number.isNotBlank()) call(recent.number) }
                }
            }
        }

        if (contacts.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.phone_contacts)) }
            contacts.forEach { contact ->
                val number = contact.phones.firstOrNull() ?: return@forEach
                item {
                    PersonRow(contact.name, number, Elo.Label, book.photoFile(contact)) { call(number) }
                }
            }
        } else if (calls.isEmpty() && state !is Phonebook.SyncState.Syncing) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val failed = state as? Phonebook.SyncState.Failed
                    LineIcon(
                        if (failed != null) EloIcons.Warn else EloIcons.Phone,
                        tint = if (failed != null) Elo.Attention else Elo.Confirm, size = 26.dp
                    )
                    Text(stringResource(R.string.phone_empty_title), style = MaterialTheme.typography.title3)
                    Footnote(stringResource(failed?.text ?: R.string.phone_empty), Elo.Label)
                }
            }
        }

        item {
            CapsuleButton(
                stringResource(R.string.phone_update), EloIcons.Refresh, color = null,
                enabled = state !is Phonebook.SyncState.Syncing
            ) {
                scope.launch { if (book.syncContacts()) book.syncCalls() }
            }
        }
    }
}

private const val MAX_RECENTS = 12

private val Phonebook.SyncState.Failed.text
    get() = if (refused) R.string.phone_refused else R.string.phone_unreachable

private val Phonebook.CallType.label
    get() = when (this) {
        Phonebook.CallType.MISSED -> R.string.phone_missed
        Phonebook.CallType.RECEIVED -> R.string.phone_incoming
        Phonebook.CallType.DIALED -> R.string.phone_outgoing
    }

@Composable
private fun PersonRow(name: String, detail: String, nameColor: Color, photo: File?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).background(Elo.Surface, PlatterShape)
            .defaultMinSize(minHeight = 52.dp).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name, photo)
        Column(Modifier.padding(start = 10.dp, end = 6.dp).weight(1f)) {
            Text(name, color = nameColor, style = MaterialTheme.typography.body1)
            Text(detail, style = MaterialTheme.typography.caption2, color = Elo.SecondaryLabel)
        }
        Icon(EloIcons.Chevron, stringResource(R.string.phone_call), Modifier.size(16.dp), tint = Elo.SecondaryLabel)
    }
}

@Composable
private fun Avatar(name: String, photo: File?) {
    val bitmap = remember(photo) { photo?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap() }
    if (bitmap != null) {
        Image(bitmap, null, Modifier.size(32.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        Icon(EloIcons.Phone, null, Modifier.size(22.dp), tint = Elo.Action)
    }
}

/** Through the hands-free link: the iPhone places the call, the watch carries the audio. */
internal fun dial(context: Context, number: String) {
    if (!CallLink.isUp(context)) {
        Toast.makeText(context, context.getString(R.string.phone_connect_first), Toast.LENGTH_LONG).show()
        return
    }
    runCatching {
        @Suppress("MissingPermission")
        context.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), null)
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.phone_call_failed, it.message), Toast.LENGTH_LONG).show()
    }
}

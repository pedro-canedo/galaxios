package com.watchbridge.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.ams.AmsMediaManager
import com.watchbridge.ble.BondManager
import com.watchbridge.ble.ConnectionStateMachine.State
import com.watchbridge.health.HealthStore
import com.watchbridge.health.HealthSummary
import com.watchbridge.phone.Agenda
import com.watchbridge.phone.PhoneBattery
import com.watchbridge.phone.PhoneLink
import com.watchbridge.phone.Weather
import com.watchbridge.service.PhoneSwitch
import com.watchbridge.service.WatchBridgeService
import com.watchbridge.service.switchToIphone
import com.watchbridge.ui.CameraRemoteActivity
import com.watchbridge.ui.FindPhoneActivity
import com.watchbridge.ui.GlanceActivity
import com.watchbridge.ui.WorkoutActivity
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.components.LineIcon
import com.watchbridge.ui.components.NavigationRow
import com.watchbridge.ui.components.Platter
import com.watchbridge.ui.components.Ring
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.components.pressable
import com.watchbridge.ui.theme.Elo
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.NumberStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * In two seconds, whether the iPhone answers; in five, an action started. The iPhone's state on
 * top, three round buttons, today's steps and heart, and every function one row away. Music,
 * calendar, weather and the verse wait below the fold.
 */
@Composable
fun HomeScreen(
    onNavigateToPairing: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToMedia: () -> Unit,
    onNavigateToHealth: () -> Unit,
    onNavigateToPhone: () -> Unit,
    onNavigateToShare: () -> Unit,
    onReconnect: () -> Unit,
    onTurnOnBluetooth: () -> Unit,
    onNavigateTo: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val phone by PhoneSwitch.current(context).collectAsState()
    val noMedia = remember { MutableStateFlow(AmsMediaManager.MediaState()) }
    val media by (WatchBridgeService.mediaManager?.state ?: noMedia).collectAsState()
    val notStarted = remember { MutableStateFlow(State.IDLE) }
    val state by (WatchBridgeService.stateMachine?.state ?: notStarted).collectAsState()
    val unknown = remember { MutableStateFlow<PhoneBattery?>(null) }
    val battery by (WatchBridgeService.connectionManager?.phoneBattery ?: unknown).collectAsState()
    val weather by PhoneLink.weather.collectAsState()
    val agenda by PhoneLink.agenda.collectAsState()
    val now = System.currentTimeMillis() / 1000
    val usingAndroid = phone == PhoneSwitch.Phone.ANDROID
    val store = remember { HealthStore.get(context) }
    val revision by store.revision.collectAsState()
    val health by produceState(HealthSummary(), revision) {
        value = withContext(Dispatchers.IO) { HealthSummary.read(store) }
    }
    val goal by PhoneLink.stepGoal.collectAsState()

    WatchList(null) {
        item { StatusLine(state, usingAndroid, battery, onReconnect) }

        if (usingAndroid) {
            item {
                CapsuleButton(stringResource(R.string.home_switch_to_iphone), EloIcons.Refresh) {
                    switchToIphone(context)
                }
            }
        } else when (state) {
            State.BLUETOOTH_OFF -> item {
                CapsuleButton(stringResource(R.string.home_turn_on_bluetooth), EloIcons.Link, onClick = onTurnOnBluetooth)
            }
            State.IDLE, State.FAILED -> item {
                // A phone paired before is reconnected directly; pairing is only for a first phone
                val paired = remember(state) { BondManager(context).hasPairedPhone() }
                CapsuleButton(
                    stringResource(if (paired) R.string.home_reconnect else R.string.home_pair), EloIcons.Link,
                    onClick = if (paired) onReconnect else onNavigateToPairing
                )
            }
            State.NOT_SHARING -> item {
                Text(
                    stringResource(R.string.home_share_hint), style = MaterialTheme.typography.caption2,
                    color = Elo.SecondaryLabel, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
                )
            }
            else -> Unit
        }

        if (!usingAndroid) item {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                QuickButton(EloIcons.Phone, stringResource(R.string.home_phone), filled = true, onClick = onNavigateToPhone)
                QuickButton(EloIcons.Camera, stringResource(R.string.home_camera)) {
                    context.startActivity(Intent(context, CameraRemoteActivity::class.java))
                }
                QuickButton(EloIcons.Music, stringResource(R.string.home_music), tint = Elo.Label, onClick = onNavigateToMedia)
            }
        }

        item { ActivityCard(health, goal, onNavigateToHealth) }
        item { NavigationRow(stringResource(R.string.home_functions), EloIcons.Grid) { onNavigateTo("functions") } }

        if (!usingAndroid) {
            item { MediaCard(media, onNavigateToMedia) }
            item { AgendaCard(agenda, now) { context.startActivity(GlanceActivity.intent(context, calendar = true)) } }
            item { WeatherCard(weather, now) { context.startActivity(GlanceActivity.intent(context, calendar = false)) } }
            item {
                val verse by PhoneLink.verse.collectAsState()
                verse?.let { VerseCard(it) { onNavigateTo("verse") } }
            }
        }
    }
}

/** Every function of the app, one row each. */
@Composable
fun FunctionsScreen(onNavigateTo: (String) -> Unit) {
    val context = LocalContext.current
    val hasHealthSensors = remember { com.watchbridge.phone.HealthSensors.isInstalled(context) }
    val phone by PhoneSwitch.current(context).collectAsState()
    fun open(activity: Class<*>) = context.startActivity(Intent(context, activity))

    WatchList(stringResource(R.string.home_functions)) {
        item {
            NavigationRow(stringResource(R.string.fn_workout), EloIcons.Run, stringResource(R.string.fn_workout_detail)) {
                open(WorkoutActivity::class.java)
            }
        }
        // Samsung's health sensors, where Elo Health is installed (health/README.md)
        if (hasHealthSensors) item {
            NavigationRow(stringResource(R.string.fn_measure), EloIcons.Pulse, stringResource(R.string.fn_measure_detail)) {
                com.watchbridge.phone.HealthSensors.open(context)
            }
        }
        item {
            NavigationRow(stringResource(R.string.fn_health), EloIcons.Heart, stringResource(R.string.fn_health_detail)) {
                onNavigateTo("health")
            }
        }
        item { NavigationRow(stringResource(R.string.home_phone), EloIcons.Phone) { onNavigateTo("phone") } }
        item {
            NavigationRow(stringResource(R.string.fn_share), EloIcons.Share, stringResource(R.string.fn_share_detail)) {
                onNavigateTo("share")
            }
        }
        item {
            NavigationRow(stringResource(R.string.fn_voice), EloIcons.Mic, stringResource(R.string.fn_voice_detail)) {
                onNavigateTo("voice")
            }
        }
        item {
            NavigationRow(stringResource(R.string.fn_shortcuts), EloIcons.Star, stringResource(R.string.fn_shortcuts_detail)) {
                onNavigateTo("shortcuts")
            }
        }
        item { NavigationRow(stringResource(R.string.home_music), EloIcons.Music) { onNavigateTo("media") } }
        item {
            NavigationRow(stringResource(R.string.home_weather), EloIcons.Sun) {
                context.startActivity(GlanceActivity.intent(context, calendar = false))
            }
        }
        item {
            NavigationRow(stringResource(R.string.home_calendar), EloIcons.Time) {
                context.startActivity(GlanceActivity.intent(context, calendar = true))
            }
        }
        item { NavigationRow(stringResource(R.string.fn_find), EloIcons.Pin) { open(FindPhoneActivity::class.java) } }
        if (phone != PhoneSwitch.Phone.ANDROID) item {
            NavigationRow(stringResource(R.string.fn_use_android), EloIcons.Refresh) {
                PhoneSwitch.use(context, PhoneSwitch.Phone.ANDROID)
            }
        }
        item { NavigationRow(stringResource(R.string.fn_settings), EloIcons.Grid) { onNavigateTo("settings") } }
    }
}

/** A battery drawn as full as it is, then its percentage: coral when low, mint while charging. */
@Composable
private fun BatteryLevel(level: Int, charging: Boolean) {
    val color = when {
        charging -> Elo.Confirm
        level <= 20 -> Elo.Attention
        else -> Elo.Label
    }
    Canvas(Modifier.padding(start = 5.dp).size(width = 19.dp, height = 10.dp)) {
        val stroke = 1.4.dp.toPx()
        val nub = 2.dp.toPx()
        val body = androidx.compose.ui.geometry.Size(size.width - nub, size.height)
        drawRoundRect(
            color.copy(alpha = 0.7f), size = body, cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
        )
        drawRoundRect(
            color.copy(alpha = 0.7f), topLeft = androidx.compose.ui.geometry.Offset(body.width + 0.5.dp.toPx(), size.height * 0.3f),
            size = androidx.compose.ui.geometry.Size(nub - 0.5.dp.toPx(), size.height * 0.4f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx())
        )
        val inset = stroke + 1.dp.toPx()
        val inner = (body.width - inset * 2) * (level.coerceIn(0, 100) / 100f)
        if (inner > 0f) drawRoundRect(
            color, topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(inner.coerceAtLeast(1.5.dp.toPx()), size.height - inset * 2),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx())
        )
    }
    Text(
        "$level%", style = MaterialTheme.typography.caption1, color = if (charging) Elo.Confirm else Elo.Label,
        modifier = Modifier.padding(start = 4.dp)
    )
}

/** The watch's own battery, read again every minute and when it starts or stops charging. */
@Composable
private fun watchBattery(): PhoneBattery? {
    val context = LocalContext.current
    var now by remember { mutableStateOf(readWatchBattery(context)) }
    DisposableEffect(Unit) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, intent: android.content.Intent) { now = readWatchBattery(c) }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_POWER_CONNECTED)
            addAction(android.content.Intent.ACTION_POWER_DISCONNECTED)
        }
        context.registerReceiver(receiver, filter)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            now = readWatchBattery(context)
        }
    }
    return now
}

private fun readWatchBattery(context: Context): PhoneBattery? {
    val manager = context.getSystemService(android.os.BatteryManager::class.java) ?: return null
    val level = manager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 } ?: return null
    return PhoneBattery(level, manager.isCharging)
}

/**
 * The iPhone's state, read first: a mint check with its battery when all is well, a coral capsule
 * when it isn't, and a turning arrow while it connects.
 */
@Composable
private fun StatusLine(state: State, usingAndroid: Boolean, battery: PhoneBattery?, onReconnect: () -> Unit) {
    val ok = state == State.READY && !usingAndroid
    val busy = !usingAndroid &&
        (state == State.ADVERTISING || state == State.CONNECTING || state == State.CONNECTED || state == State.RECONNECTING)
    Box(Modifier.fillMaxWidth().padding(bottom = 2.dp), contentAlignment = Alignment.Center) {
        when {
            ok -> {
                val watch = watchBattery()
                val said = listOfNotNull(
                    battery?.let { stringResource(R.string.home_iphone_battery, it.level) }
                        ?: stringResource(R.string.home_iphone_connected),
                    watch?.let { stringResource(R.string.home_watch_battery, it.level) }
                ).joinToString(", ")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.semantics(mergeDescendants = true) { heading(); contentDescription = said }
                ) {
                    // Both batteries side by side: the iPhone's, in mint as it's connected, then the watch's
                    Icon(EloIcons.Smartphone, null, Modifier.size(14.dp), tint = Elo.Confirm)
                    if (battery != null) BatteryLevel(battery.level, battery.isCharging)
                    else Text(
                        stringResource(R.string.home_iphone_short), style = MaterialTheme.typography.caption1,
                        color = Elo.Confirm, modifier = Modifier.padding(start = 4.dp)
                    )
                    if (watch != null) {
                        Icon(EloIcons.Watch, null, Modifier.padding(start = 12.dp).size(14.dp), tint = Elo.Label)
                        BatteryLevel(watch.level, watch.isCharging)
                    }
                }
            }
            busy -> {
                val turn by rememberInfiniteTransition(label = "connecting")
                    .animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "turn")
                val label = stringResource(
                    if (state == State.ADVERTISING) R.string.home_ready_to_pair else R.string.home_connecting
                )
                Icon(
                    EloIcons.Refresh, label, Modifier.size(22.dp).rotate(turn), tint = Elo.Action
                )
            }
            else -> {
                val text = stringResource(
                    when {
                        usingAndroid -> R.string.home_using_android
                        state == State.BLUETOOTH_OFF -> R.string.home_bluetooth_off
                        state == State.FAILED -> R.string.home_not_paired
                        state == State.NOT_SHARING -> R.string.home_no_notifications
                        state == State.WAITING_FOR_PHONE -> R.string.home_out_of_reach
                        else -> R.string.home_offline
                    }
                )
                Row(
                    Modifier.pressable(enabled = !usingAndroid, onClick = onReconnect)
                        .background(if (usingAndroid) Elo.Surface else Elo.Attention, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val ink = if (usingAndroid) Elo.Label else Elo.OnAction
                    Icon(EloIcons.Warn, null, Modifier.size(16.dp), tint = ink)
                    Text(
                        text, style = MaterialTheme.typography.button, color = ink, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }
}

/** A round button of the three on top: the first filled, the others dark. */
@Composable
private fun QuickButton(
    icon: ImageVector, label: String, filled: Boolean = false, tint: Color = Elo.Action, onClick: () -> Unit
) = Box(
    Modifier.size(46.dp).pressable(label = label, onClick = onClick)
        .background(if (filled) Elo.Confirm else Elo.Surface, CircleShape),
    contentAlignment = Alignment.Center
) {
    Icon(icon, label, Modifier.size(22.dp), tint = if (filled) Elo.OnAction else tint)
}

/** Today's steps against the goal, with the last heart rate. */
@Composable
private fun ActivityCard(health: HealthSummary, goal: Int, onClick: () -> Unit) {
    val steps = "%,d".format(health.steps)
    val target = compact(LocalContext.current, goal)
    val description = stringResource(R.string.home_steps_a11y, steps, "%,d".format(goal))
    Platter(
        Modifier.clearAndSetSemantics { contentDescription = description },
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(health.steps.toFloat() / goal, Elo.Action, Modifier.size(44.dp), 5.dp) {
                LineIcon(EloIcons.Run, size = 20.dp)
            }
            Column(Modifier.padding(start = 10.dp)) {
                Row {
                    Text(steps, style = NumberStyle.copy(fontSize = 22.sp), modifier = Modifier.alignByBaseline())
                    Text(
                        stringResource(R.string.home_steps_of, target), style = MaterialTheme.typography.caption2,
                        color = Elo.SecondaryLabel, modifier = Modifier.padding(start = 3.dp).alignByBaseline()
                    )
                }
                if (health.bpm != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(EloIcons.Heart, null, Modifier.size(13.dp), tint = Elo.Attention)
                    Text(
                        stringResource(R.string.home_bpm, health.bpm), style = MaterialTheme.typography.caption1,
                        color = Elo.SecondaryLabel, modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }
        }
    }
}

/** 10000 as "10k", or "10 mil" in Portuguese. */
private fun compact(context: Context, value: Int): String {
    if (value < 1000 || value % 1000 != 0) return "%,d".format(value)
    val thousands = value / 1000
    return if (context.resources.configuration.locales[0].language == "pt") "$thousands mil" else "${thousands}k"
}

@Composable
private fun Detail(text: String) = Text(
    text, style = MaterialTheme.typography.caption2, color = MaterialTheme.colors.onSurfaceVariant
)

/** A card below the fold: a line symbol, a title and one line about it. */
@Composable
private fun InfoCard(icon: ImageVector, title: String, detail: String?, onClick: () -> Unit) =
    Platter(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LineIcon(icon)
            Column(Modifier.padding(start = 10.dp)) {
                Text(title, style = MaterialTheme.typography.body1)
                if (detail != null) Detail(detail)
            }
        }
    }

@Composable
private fun MediaCard(media: AmsMediaManager.MediaState, onClick: () -> Unit) = InfoCard(
    EloIcons.Music,
    // Nothing on: say so, and which app would play, instead of the app's name twice
    media.title.ifEmpty { stringResource(R.string.home_not_playing) },
    media.artist.ifEmpty { media.playerName.ifEmpty { null } },
    onClick
)

@Composable
private fun AgendaCard(agenda: Agenda?, now: Long, onClick: () -> Unit) {
    val context = LocalContext.current
    val next = agenda?.next(now)
    InfoCard(
        EloIcons.Time,
        next?.title ?: stringResource(if (agenda == null) R.string.home_calendar else R.string.home_no_events),
        when {
            next != null -> dayAndTime(context, next)
            agenda == null -> stringResource(R.string.home_turn_on_in_iphone)
            agenda.reminders.isEmpty() -> stringResource(R.string.home_nothing_else)
            else -> null
        },
        onClick
    )
}

@Composable
private fun WeatherCard(weather: Weather?, now: Long, onClick: () -> Unit) {
    val current = weather?.now(now)
    if (weather == null || current == null) {
        InfoCard(EloIcons.Sun, stringResource(R.string.home_weather), stringResource(R.string.home_turn_on_in_iphone), onClick)
        return
    }
    // The high and low get their own line: next to the number they squeezed it until the degree
    // sign fell off it
    Platter(onClick = onClick) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(weather.place, style = MaterialTheme.typography.caption1, color = Elo.SecondaryLabel, maxLines = 1)
                Text("${current.first}°", style = NumberStyle, maxLines = 1, softWrap = false)
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                Image(painterResource(current.second.icon), current.second.title, Modifier.size(30.dp))
                Text(current.second.title, style = MaterialTheme.typography.caption2, color = Elo.Label, maxLines = 1)
            }
        }
        Text(
            stringResource(R.string.home_high_low, weather.high, weather.low),
            style = MaterialTheme.typography.caption3, color = Elo.SecondaryLabel
        )
    }
}

/** Today's verse, as the iPhone sends it each day. */
@Composable
private fun VerseCard(verse: com.watchbridge.phone.Verse, onClick: () -> Unit) = Platter(onClick = onClick) {
    Text(stringResource(R.string.home_verse), style = MaterialTheme.typography.caption1, color = Elo.Action)
    Text(verse.english, style = MaterialTheme.typography.body2, modifier = Modifier.padding(top = 2.dp))
    Detail(verse.reference)
}


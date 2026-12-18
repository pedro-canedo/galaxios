package com.watchbridge.ui.screens

import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.phone.PhoneLink
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.NavigationRow
import com.watchbridge.ui.components.Platter
import com.watchbridge.ui.components.PlatterShape
import com.watchbridge.ui.components.SectionHeader
import com.watchbridge.ui.components.Spinner
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.components.WatchScreen
import com.watchbridge.ui.theme.Elo
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.NumberStyle
import com.watchbridge.workout.Sport
import com.watchbridge.workout.Units
import com.watchbridge.workout.Workout
import com.watchbridge.workout.WorkoutRecorder
import com.watchbridge.workout.WorkoutRecorder.Gps
import com.watchbridge.workout.WorkoutStore
import com.watchbridge.workout.formatDuration
import com.watchbridge.workout.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sports wear the action color, like every other symbol of Elo. */
@Suppress("UnusedReceiverParameter")
val Sport.color: Color get() = Elo.Action

/** Esportes: one row per sport, then the last workouts. */
@Composable
fun WorkoutListScreen(@StringRes problem: Int?, onStart: (Sport) -> Unit, onOpen: (Long) -> Unit) {
    val context = LocalContext.current
    val store = remember { WorkoutStore.get(context) }
    val revision by store.revision.collectAsState()
    val recent by produceState(emptyList<Workout>(), revision) {
        value = withContext(Dispatchers.IO) { store.ids().take(8).mapNotNull(store::load) }
    }
    val units by PhoneLink.units.collectAsState()
    WatchList(stringResource(R.string.wk_title)) {
        if (problem != null) item { Footnote(stringResource(problem), Elo.Attention) }
        items(Sport.entries) { sport ->
            NavigationRow(stringResource(sport.label), sport.icon, Elo.Action) { onStart(sport) }
        }
        if (recent.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.wk_recent)) }
            items(recent) { workout ->
                NavigationRow(
                    if (workout.distance > 100) "${units.distance(workout.distance.toDouble())} ${units.code}"
                    else formatDuration(workout.active),
                    workout.sport.icon, Elo.Action,
                    stringResource(workout.sport.label) + " • " + DateUtils.formatDateTime(
                        context, workout.start * 1000,
                        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL or DateUtils.FORMAT_SHOW_TIME
                    )
                ) { onOpen(workout.start) }
            }
        }
    }
}

/** Preparação: the sport, how GPS and the heart are doing, then start in mint. */
@Composable
fun ReadyScreen(
    live: WorkoutRecorder.Live, sport: Sport, needsPermission: Boolean, onStart: () -> Unit, onBack: () -> Unit
) = WatchScreen {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        Text(stringResource(sport.label), style = MaterialTheme.typography.title2, textAlign = TextAlign.Center)
        val bpm = if (live.heartRate > 0) " • ${live.heartRate} bpm" else ""
        when {
            live.gps == Gps.SEARCHING -> Row(verticalAlignment = Alignment.CenterVertically) {
                Spinner(size = 16.dp)
                Text(
                    stringResource(R.string.wk_finding_gps), style = MaterialTheme.typography.caption1,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
            needsPermission -> Text(
                stringResource(R.string.wk_no_permission), style = MaterialTheme.typography.caption2,
                color = Elo.Attention, textAlign = TextAlign.Center
            )
            live.gps == Gps.READY || live.heartRate > 0 -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(EloIcons.Check, null, Modifier.size(14.dp), tint = Elo.Confirm)
                Text(
                    (if (live.gps == Gps.READY) stringResource(R.string.wk_gps_ready) else "").let {
                        if (it.isEmpty()) bpm.removePrefix(" • ") else it + bpm
                    },
                    style = MaterialTheme.typography.caption1, color = Elo.Confirm,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            else -> Text(
                stringResource(R.string.wk_ready), style = MaterialTheme.typography.caption1,
                color = Elo.SecondaryLabel
            )
        }
        CapsuleButton(stringResource(R.string.wk_start), EloIcons.Play, Elo.Confirm, onClick = onStart)
        CapsuleButton(stringResource(R.string.wk_cancel), color = null, onClick = onBack)
    }
}

/** Resumo: map, totals, heart, elevation and splits, then whether the iPhone has it. */
@Composable
fun WorkoutSummaryScreen(id: Long, onDone: () -> Unit) {
    val context = LocalContext.current
    val store = remember { WorkoutStore.get(context) }
    val revision by store.revision.collectAsState()
    val max by PhoneLink.maxHeartRate.collectAsState()
    val units by PhoneLink.units.collectAsState()
    val workout by produceState<Workout?>(null, id) { value = withContext(Dispatchers.IO) { store.load(id) } }
    val map by produceState<ImageBitmap?>(null, id, revision) {
        value = withContext(Dispatchers.IO) {
            store.map(id)?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
        }
    }
    val done = workout ?: return WatchScreen { Spinner() }
    val splits = remember(done, units) { done.splits(units) }
    val hasRoute = remember(done) { done.points.count { it.latitude != null } > 1 }
    val hasClimbs = remember(done) { done.points.mapNotNull { it.altitude }.distinct().size > 5 }
    val synced = remember(revision) { store.isSynced(id) }
    WatchList(stringResource(done.sport.label)) {
        item { Totals(done, units, synced) }
        if (hasRoute) item {
            val box = Modifier.fillMaxWidth().aspectRatio(1.3f).clip(PlatterShape).background(Elo.Surface)
            val image = map
            if (image != null) Image(image, stringResource(R.string.wk_route_map), box, contentScale = ContentScale.Crop)
            else Box(box) { RouteView(done.points, Modifier.fillMaxSize().padding(18.dp)) }
        }
        if (done.heartRates.size > 5) item {
            ChartCard(stringResource(R.string.wk_heart_rate)) { HeartRateChart(done.points, max, it) }
        }
        if (hasClimbs) item { ChartCard(stringResource(R.string.wk_elevation)) { ElevationChart(done.points, it) } }
        if (splits.isNotEmpty()) item { SplitsCard(splits, done.sport) }
        item { CapsuleButton(stringResource(R.string.wk_done), onClick = onDone) }
    }
}

/** The headline number, the rest below it, and whether the iPhone has the workout yet. */
@Composable
private fun Totals(done: Workout, units: Units, synced: Boolean) = Column(
    Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally
) {
    val hasDistance = done.distance > 10
    Row {
        Text(
            if (hasDistance) units.distance(done.distance.toDouble()) else formatDuration(done.active),
            style = NumberStyle.copy(fontSize = 32.sp), modifier = Modifier.alignByBaseline()
        )
        if (hasDistance) Text(
            " " + units.code, style = NumberStyle.copy(fontSize = 16.sp), modifier = Modifier.alignByBaseline()
        )
    }
    val line = buildList {
        if (hasDistance) {
            add(formatDuration(done.active))
            val speed = done.distance.toDouble() / done.active.coerceAtLeast(1)
            add(units.rate(speed, done.sport) + units.rateUnit(done.sport).let { if (done.sport.showsSpeed) " $it" else it })
        }
        done.averageHeartRate?.let { add("$it bpm") }
        if (done.calories >= 1) add("${done.calories.toInt()} kcal")
        if (done.ascent >= 1) add("↑ ${units.height(done.ascent.toDouble())} ${units.heightUnit}")
    }
    if (line.isNotEmpty()) Text(
        line.joinToString(" • "), style = MaterialTheme.typography.caption2, textAlign = TextAlign.Center
    )
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (synced) Icon(EloIcons.Check, null, Modifier.size(13.dp), tint = Elo.Confirm)
        Text(
            stringResource(if (synced) R.string.wk_saved_iphone else R.string.wk_pending),
            style = MaterialTheme.typography.caption2, textAlign = TextAlign.Center,
            color = if (synced) Elo.Confirm else Elo.SecondaryLabel, modifier = Modifier.padding(start = 4.dp)
        )
    }
}

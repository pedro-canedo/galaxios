package com.watchbridge.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.workout.label
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.Elo
import androidx.compose.ui.res.stringResource
import com.watchbridge.phone.PhoneLink
import com.watchbridge.ui.components.Clock
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.PlatterShape
import com.watchbridge.ui.components.pressable
import com.watchbridge.ui.components.screenBackground
import com.watchbridge.ui.theme.NumberStyle
import com.watchbridge.ui.theme.SystemColors
import com.watchbridge.ui.theme.isSmallWatch
import com.watchbridge.workout.Sport
import com.watchbridge.workout.Units
import com.watchbridge.workout.WorkoutRecorder
import com.watchbridge.workout.WorkoutRecorder.Gps
import com.watchbridge.workout.WorkoutRecorder.Phase
import com.watchbridge.workout.formatDuration
import com.watchbridge.workout.formatPace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The running time: white, as every number of Elo. */
val WorkoutYellow = com.watchbridge.ui.theme.Elo.Label

/** Controls, numbers, map: swipe between them, starting at the numbers. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiveWorkoutScreen(
    live: WorkoutRecorder.Live, onPause: () -> Unit, onResume: () -> Unit, onEnd: () -> Unit
) {
    var seconds by remember { mutableIntStateOf(live.activeSeconds()) }
    val latest by rememberUpdatedState(live)
    // The workout goes on with the screen off, but its clock needn't
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                // Right after the clock moves on, and not more often: drawing costs battery
                val now = SystemClock.elapsedRealtime()
                seconds = latest.activeSeconds(now)
                delay(1000 - (latest.activeMs + now - latest.checkpointAt).mod(1000L) + 5)
            }
        }
    }
    val pager = rememberPagerState(initialPage = 1) { if (live.gps != Gps.OFF) 3 else 2 }
    var confirmEnd by remember { mutableStateOf(false) }
    if (confirmEnd) {
        androidx.activity.compose.BackHandler { confirmEnd = false }
        EndQuestion(onSave = {
            confirmEnd = false
            onEnd()
        }, onBack = { confirmEnd = false })
        return
    }
    val scope = rememberCoroutineScope()
    var announced by remember { mutableIntStateOf(live.splits.size) }
    var banner by remember { mutableStateOf<WorkoutRecorder.Split?>(null) }
    LaunchedEffect(live.splits.size) {
        if (live.splits.size > announced) {
            announced = live.splits.size
            banner = live.splits.last()
            delay(6000)
            banner = null
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            fun showNumbers() = scope.launch { pager.animateScrollToPage(1) }
            when (page) {
                0 -> Controls(live, {
                    onPause()
                    showNumbers()
                }, {
                    onResume()
                    showNumbers()
                }, { confirmEnd = true }, seconds)
                1 -> Numbers(live, seconds)
                else -> LiveMap(live)
            }
        }
        Clock()
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            repeat(pager.pageCount) { page ->
                val color = if (page == pager.currentPage) Elo.Label else Elo.Track
                Box(Modifier.size(5.dp).background(color, CircleShape))
            }
        }
        banner?.let { SplitBanner(it, live.sport, live.units) }
    }
}

@Composable
private fun SplitBanner(split: WorkoutRecorder.Split, sport: Sport, units: Units) {
    Column(
        Modifier.fillMaxSize().screenBackground(sport.color),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(
            stringResource(
                R.string.wk_split_title,
                stringResource(if (units == Units.MILES) R.string.wk_unit_mile else R.string.wk_unit_kilometre), split.number
            ),
            style = MaterialTheme.typography.title2
        )
        Text(
            if (sport.showsSpeed) "%.1f".format(3600.0 / split.seconds.coerceAtLeast(1))
            else formatPace(split.seconds.toDouble()),
            style = NumberStyle.copy(fontSize = 44.sp), color = WorkoutYellow
        )
        Text(
            if (sport.showsSpeed) units.speedUnit else stringResource(R.string.wk_split_pace),
            style = MaterialTheme.typography.caption1, color = MaterialTheme.colors.onSurfaceVariant
        )
    }
}

@Composable
private fun Numbers(live: WorkoutRecorder.Live, seconds: Int) {
    val paused = live.phase == Phase.PAUSED
    val max by PhoneLink.maxHeartRate.collectAsState()
    Column(
        Modifier.fillMaxSize().padding(start = if (isSmallWatch) 26.dp else 30.dp, end = 12.dp, top = 8.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(22.dp), contentAlignment = Alignment.Center
            ) { Icon(painterResource(live.sport.icon), null, Modifier.size(18.dp), tint = Elo.Action) }
            Text(
                when {
                    live.autoPaused -> stringResource(R.string.wk_auto_paused)
                    paused -> stringResource(R.string.wk_paused)
                    live.phase == Phase.ENDING -> stringResource(R.string.wk_saving)
                    live.gps == Gps.SEARCHING -> stringResource(R.string.wk_finding_gps)
                    else -> stringResource(live.sport.label)
                },
                style = MaterialTheme.typography.caption1,
                color = if (paused) Elo.Attention else Elo.SecondaryLabel,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        Text(
            formatDuration(seconds), style = NumberStyle.copy(fontSize = if (isSmallWatch) 33.sp else 37.sp),
            color = if (paused) Elo.SecondaryLabel else Elo.Label
        )
        if (live.sport.hasDistance) {
            LiveValue(live.units.distance(live.distance), live.units.code)
            LiveValue(live.units.rate(live.speed, live.sport), live.units.rateUnit(live.sport))
        } else {
            LiveValue(live.calories.toInt().toString(), "kcal")
        }
        val zone = zoneOf(live.heartRate, max)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (live.heartRate > 0) live.heartRate.toString() else "--", style = NumberStyle)
            Icon(
                EloIcons.Heart, "bpm", Modifier.padding(start = 4.dp).size(17.dp),
                tint = if (live.heartRate > 0) ZoneColors[zone] else Elo.SecondaryLabel
            )
            if (live.heartRate > 0) {
                Spacer(Modifier.width(7.dp))
                ZoneBar(zone)
            }
        }
    }
}

@Composable
private fun LiveValue(value: String, unit: String) {
    Row {
        Text(value, style = NumberStyle, modifier = Modifier.alignByBaseline())
        Text(
            unit, style = NumberStyle.copy(fontSize = 14.sp), color = Elo.SecondaryLabel,
            modifier = Modifier.padding(start = 3.dp).alignByBaseline()
        )
    }
}

@Composable
private fun ZoneBar(zone: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        ZoneColors.forEachIndexed { index, color ->
            Box(
                Modifier.size(width = if (index == zone) 16.dp else 8.dp, height = 6.dp)
                    .background(if (index == zone) color else color.copy(alpha = 0.3f), CircleShape)
            )
        }
    }
}

/** Controles: the time on top, then pause or resume in lilac and end in coral. */
@Composable
private fun Controls(
    live: WorkoutRecorder.Live, onPause: () -> Unit, onResume: () -> Unit, onEnd: () -> Unit, seconds: Int
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        Text(formatDuration(seconds), style = NumberStyle.copy(fontSize = 32.sp))
        if (live.phase == Phase.PAUSED) {
            CapsuleButton(stringResource(R.string.wk_resume), EloIcons.Play, onClick = onResume)
        } else {
            CapsuleButton(stringResource(R.string.wk_pause), EloIcons.Pause, enabled = live.isRunning, onClick = onPause)
        }
        CapsuleButton(stringResource(R.string.wk_end), EloIcons.Close, Elo.Attention, enabled = live.isRunning, onClick = onEnd)
    }
}

/** Encerrar treino? Saving is the mint way out; back keeps the workout going. */
@Composable
private fun EndQuestion(onSave: () -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        Text(stringResource(R.string.wk_end_title), style = MaterialTheme.typography.title2)
        CapsuleButton(stringResource(R.string.wk_save), EloIcons.Check, Elo.Confirm, onClick = onSave)
        CapsuleButton(stringResource(R.string.wk_back), onClick = onBack)
    }
}

@Composable
private fun LiveMap(live: WorkoutRecorder.Live) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (live.route.isEmpty()) {
            Footnote(stringResource(if (live.gps == Gps.READY) R.string.wk_move_to_draw else R.string.wk_finding_gps))
        } else {
            RouteView(live.route, Modifier.fillMaxSize().padding(40.dp), showPosition = true)
            Text(
                "${live.units.distance(live.distance)} ${live.units.code}",
                style = NumberStyle.copy(fontSize = 15.sp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
            )
        }
    }
}

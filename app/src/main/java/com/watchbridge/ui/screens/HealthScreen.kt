package com.watchbridge.ui.screens

import com.watchbridge.words
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.health.HealthGattServer
import com.watchbridge.health.HealthRecorder
import com.watchbridge.health.HealthStore
import com.watchbridge.health.HealthSummary
import com.watchbridge.phone.PhoneLink
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.MetricCard
import com.watchbridge.ui.components.NavigationRow
import com.watchbridge.ui.components.Ring
import com.watchbridge.ui.components.SwitchRow
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.theme.NumberStyle
import com.watchbridge.ui.theme.Elo
import com.watchbridge.ui.theme.SystemColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun ago(seconds: Long): String = DateUtils.getRelativeTimeSpanString(
    seconds * 1000, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
).toString()

@Composable
fun HealthScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { HealthStore.get(context) }
    val revision by store.revision.collectAsState()
    val health by produceState(HealthSummary(), revision) {
        value = withContext(Dispatchers.IO) { HealthSummary.read(store) }
    }
    val problem by HealthRecorder.problem.collectAsState()
    val units by PhoneLink.units.collectAsState()
    val goal by PhoneLink.stepGoal.collectAsState()
    var enabled by remember { mutableStateOf(HealthRecorder.isEnabled(context)) }

    fun backgroundGranted() =
        HealthRecorder.BACKGROUND_PERMISSION?.let { HealthRecorder.isGranted(context, it) } ?: true
    var inBackground by remember { mutableStateOf(backgroundGranted()) }

    fun setRecording(on: Boolean) {
        HealthRecorder.setEnabled(context, on)
        enabled = on
        HealthGattServer.instance?.monitor?.refreshRecording()
        scope.launch { HealthRecorder.apply(context.applicationContext) }
    }

    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        inBackground = backgroundGranted()
        if (enabled) setRecording(true)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { it }) {
            setRecording(true)
            // Android only lets an app ask for background access after the normal one
            if (!backgroundGranted()) backgroundLauncher.launch(HealthRecorder.BACKGROUND_PERMISSION!!)
        }
    }

    WatchList(if (enabled) null else words(R.string.health_title), Elo.Action) {
        if (enabled) {
            item { StepRing(health.steps, goal) }
            item {
                MetricCard(
                    words(R.string.health_heart), R.drawable.ic_health, SystemColors.Red, health.bpm?.toString() ?: "--", "BPM",
                    when {
                        health.bpm == null -> words(R.string.health_wear)
                        health.range != null -> "${ago(health.bpmAt)} · ${health.range!!.first}–${health.range!!.last} today"
                        else -> ago(health.bpmAt)
                    }
                )
            }
            item {
                MetricCard(
                    words(R.string.health_distance), R.drawable.ic_distance, SystemColors.Teal, units.distance(health.distanceM), units.code
                )
            }
            if (health.floors > 0) item {
                MetricCard(words(R.string.health_floors), R.drawable.ic_hike, SystemColors.Green, health.floors.toString(), words(R.string.health_climbed))
            }
        }
        item {
            SwitchRow(words(R.string.health_record), enabled, words(R.string.health_record_detail)) { on ->
                val missing = HealthRecorder.PERMISSIONS.filterNot { HealthRecorder.isGranted(context, it) }
                when {
                    !on -> setRecording(false)
                    missing.isNotEmpty() -> permissionLauncher.launch(missing.toTypedArray())
                    else -> setRecording(true)
                }
            }
        }
        if (enabled && !inBackground) item {
            NavigationRow(
                words(R.string.health_allow_always), R.drawable.ic_health, SystemColors.Blue, words(R.string.health_allow_detail)
            ) { backgroundLauncher.launch(HealthRecorder.BACKGROUND_PERMISSION!!) }
        }
        item {
            Footnote(
                problem ?: when {
                    !enabled -> words(R.string.health_stays)
                    health.syncedAt == 0L -> words(R.string.health_not_sent)
                    health.waiting > 0 -> words(R.string.health_last_sent, ago(health.syncedAt), health.waiting)
                    else -> words(R.string.health_up_to_date, ago(health.syncedAt))
                },
                if (problem != null) SystemColors.Orange else MaterialTheme.colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StepRing(steps: Int, goal: Int) {
    Ring(
        steps.toFloat() / goal, Elo.Action, Modifier.padding(top = 4.dp, bottom = 6.dp).size(124.dp), 15.dp
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(R.drawable.ic_steps), null, Modifier.size(16.dp), tint = Elo.Action)
            Text("%,d".format(steps), style = NumberStyle.copy(fontSize = 23.sp))
            Text(
                if (steps >= goal) words(R.string.health_goal_reached) else words(R.string.health_of_goal).format(goal),
                style = MaterialTheme.typography.caption3, color = MaterialTheme.colors.onSurfaceVariant
            )
        }
    }
}

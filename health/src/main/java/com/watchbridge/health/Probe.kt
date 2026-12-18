package com.watchbridge.health

import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Text
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.PpgType
import com.samsung.android.service.health.tracking.data.ValueKey
import com.watchbridge.ui.theme.WatchBridgeTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/**
 * For working out blood pressure: how fast the raw pulse sensor runs on this watch, and whether
 * it can run next to the ECG. Started only from adb (the manifest asks for DUMP, which only the
 * shell has), it saves nothing anywhere but its own folder and the log.
 */
class ProbeActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var step by mutableStateOf("Starting…")
    private var service: HealthTrackingService? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            WatchBridgeTheme {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(step, textAlign = TextAlign.Center)
                }
            }
        }
        scope.launch { run() }
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { service?.disconnectService() }
        super.onDestroy()
    }

    private suspend fun connect(): HealthTrackingService = suspendCancellableCoroutine { done ->
        lateinit var created: HealthTrackingService
        created = HealthTrackingService(object : ConnectionListener {
            override fun onConnectionSuccess() { if (done.isActive) done.resume(created) }
            override fun onConnectionEnded() {}
            override fun onConnectionFailed(e: HealthTrackerException) {
                if (done.isActive) done.resumeWith(Result.failure(e))
            }
        }, this)
        created.connectService()
    }

    private suspend fun run() {
        val service = runCatching { connect() }.getOrElse {
            step = "No Health Platform: ${it.message}"
            Log.w(TAG, step, it)
            return
        }
        this.service = service
        val types = service.trackingCapability.supportHealthTrackerTypes
        Log.i(TAG, "Supported: $types")
        val colors = setOf(PpgType.GREEN, PpgType.IR, PpgType.RED)

        // "pair": only ECG and pulse together, for 30 s, named by the time, to repeat
        if (intent.getStringExtra("mode") == "pair") {
            step = "Fingertip on the top key\nECG and pulse, 30 s"
            delay(2_000)
            val name = "pair-" + System.currentTimeMillis()
            record(
                name, 30,
                listOf(
                    tracker(service, HealthTrackerType.ECG_ON_DEMAND, null),
                    tracker(service, HealthTrackerType.PPG_ON_DEMAND, setOf(PpgType.GREEN))
                )
            )
            step = "Done. You can take your finger off."
            Log.i(TAG, "Done $name")
            return
        }

        step = "1/3 · Keep still\nPulse, on demand"
        record("ppg-on-demand", 12, listOf(tracker(service, HealthTrackerType.PPG_ON_DEMAND, colors)))

        step = "2/3 · Keep still\nPulse, continuous"
        record("ppg-continuous", 12, listOf(tracker(service, HealthTrackerType.PPG_CONTINUOUS, colors)))

        step = "3/3 · Fingertip on the top key\nECG and pulse together"
        delay(3_000)
        record(
            "ecg-and-ppg", 20,
            listOf(
                tracker(service, HealthTrackerType.ECG_ON_DEMAND, null),
                tracker(service, HealthTrackerType.PPG_ON_DEMAND, setOf(PpgType.GREEN, PpgType.IR))
            )
        )
        step = "Done. You can take your finger off."
        Log.i(TAG, "Done")
    }

    private fun tracker(service: HealthTrackingService, type: HealthTrackerType, colors: Set<PpgType>?): Pair<String, HealthTracker?> =
        type.name to runCatching {
            if (colors != null) service.getHealthTracker(type, colors) else service.getHealthTracker(type)
        }.onFailure { Log.w(TAG, "No tracker for $type", it) }.getOrNull()

    /** Listens to every tracker at once for [seconds], then writes what came in, one file each. */
    private suspend fun record(name: String, seconds: Int, trackers: List<Pair<String, HealthTracker?>>) {
        val rows = trackers.map { mutableListOf<String>() }
        val errors = trackers.map { mutableListOf<String>() }
        trackers.forEachIndexed { index, (type, tracker) ->
            if (tracker == null) {
                errors[index] += "unavailable"
                return@forEachIndexed
            }
            runCatching {
                tracker.setEventListener(object : HealthTracker.TrackerEventListener {
                    override fun onDataReceived(points: MutableList<DataPoint>) {
                        synchronized(rows[index]) { points.forEach { rows[index] += row(type, it) } }
                    }
                    override fun onFlushCompleted() {}
                    override fun onError(error: HealthTracker.TrackerError) {
                        errors[index] += error.name
                    }
                })
            }.onFailure { errors[index] += "listen: ${it.message}" }
        }
        delay(seconds * 1000L)
        trackers.forEach { (_, tracker) -> runCatching { tracker?.unsetEventListener() } }
        delay(500)

        trackers.forEachIndexed { index, (type, _) ->
            val lines = synchronized(rows[index]) { rows[index].toList() }
            val times = lines.mapNotNull { it.substringBefore(',').toLongOrNull() }
            val span = if (times.size >= 2) (times.last() - times.first()) / 1000.0 else 0.0
            val rate = if (span > 0) (times.size - 1) / span else 0.0
            Log.i(
                TAG,
                "$name / $type: ${lines.size} samples over %.1f s = %.1f Hz, errors ${errors[index]}".format(span, rate) +
                    (lines.take(3).joinToString(prefix = ", first: ", separator = " | "))
            )
            File(getExternalFilesDir(null), "$name-$type.csv").writeText(lines.joinToString("\n"))
        }
    }

    /** Time, then every value this kind of point has. */
    private fun row(type: String, point: DataPoint): String {
        fun <T> value(key: ValueKey<T>): Any? = runCatching { point.getValue(key) }.getOrNull()
        val values: List<Any?> = when (type) {
            "ECG_ON_DEMAND" -> listOf(
                value(ValueKey.EcgSet.ECG_MV), value(ValueKey.EcgSet.LEAD_OFF), value(ValueKey.EcgSet.SEQUENCE)
            )
            else -> listOf(
                value(ValueKey.PpgSet.PPG_GREEN), value(ValueKey.PpgSet.PPG_IR), value(ValueKey.PpgSet.PPG_RED),
                value(ValueKey.PpgSet.GREEN_STATUS), value(ValueKey.PpgSet.IR_STATUS), value(ValueKey.PpgSet.RED_STATUS)
            )
        }
        return (listOf(point.timestamp) + values).joinToString(",")
    }

    companion object {
        private const val TAG = "EloProbe"
    }
}

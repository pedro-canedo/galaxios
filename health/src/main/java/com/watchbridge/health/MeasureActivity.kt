package com.watchbridge.health

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.watchbridge.R
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.components.CircleButton
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.NavigationRow
import com.watchbridge.ui.components.Ring
import com.watchbridge.ui.components.SwitchRow
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.components.WatchScreen
import com.watchbridge.ui.theme.Elo
import com.watchbridge.ui.theme.EloIcons
import com.watchbridge.ui.theme.NumberStyle
import com.watchbridge.ui.theme.WatchBridgeTheme
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Elo Health: the measurements, or one measurement when Elo opened it for the iPhone. Readings go
 * to Elo, which sends them on to the iPhone. The profile for body composition can be filled in
 * here, on the watch.
 */
class MeasureActivity : ComponentActivity() {
    private lateinit var sensors: Sensors
    /** For breathing, when the iPhone chose. */
    private var minutes = 0
    private var asked by mutableStateOf<Kind?>(null)
    /** Counts the iPhone's requests, so a new one moves the open screen to it. */
    private var requests by mutableIntStateOf(0)
    private val askSensors = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    /** Closed from the iPhone: it knows already, so the watch doesn't tell it. */
    private var closedByPhone = false
    private val closeFromPhone = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (asked == null) return
            closedByPhone = true
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Opened from a notification while the screen was off
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        sensors = Sensors(this)
        registerReceiver(closeFromPhone, IntentFilter(ACTION_CLOSE), Galaxios.PERMISSION, null, RECEIVER_EXPORTED)
        read(intent)
        if (checkSelfPermission(Manifest.permission.BODY_SENSORS) != PackageManager.PERMISSION_GRANTED) {
            askSensors.launch(Manifest.permission.BODY_SENSORS)
        }
        val start = asked?.let { if (it == Kind.BREATHE) "breathe" else "measure/${it.name}" } ?: "menu"
        setContent {
            WatchBridgeTheme {
                val nav = rememberSwipeDismissableNavController()
                val close = { if (nav.previousBackStackEntry == null) finish() else nav.popBackStack() }
                // Already open, and the iPhone asked for something else: go straight there
                LaunchedEffect(requests) {
                    val kind = asked
                    if (requests > 0 && kind != null) {
                        nav.navigate(if (kind == Kind.BREATHE) "breathe" else "measure/${kind.name}") {
                            popUpTo(nav.graph.id) { inclusive = true }
                        }
                    }
                }
                SwipeDismissableNavHost(nav, start) {
                    composable("menu") {
                        Menu(lastReadings(this@MeasureActivity), onProfile = { nav.navigate("profile") }) { kind ->
                            nav.navigate(if (kind == Kind.BREATHE) "breathe" else "measure/${kind.name}")
                        }
                    }
                    composable("measure/{kind}") { entry ->
                        // Opened with a route as the start, the kind doesn't come through as an
                        // argument: it is the one the iPhone asked for
                        val kind = entry.arguments?.getString("kind")
                            ?.let { name -> Kind.entries.firstOrNull { it.name == name } }
                            ?: asked ?: Kind.HEART
                        Measure(
                            kind, sensors, profile(this@MeasureActivity), fromPhone = kind == asked,
                            onReading = ::deliver, onClose = { close() },
                            onProfile = { nav.navigate("profile") }
                        )
                    }
                    composable("breathe") {
                        Breathe(sensors, minutes, onReading = ::deliver, onClose = { close() })
                    }
                    composable("profile") {
                        ProfileScreen(onEdit = { nav.navigate("edit") })
                    }
                    composable("edit") {
                        EditProfile(onSaved = { nav.popBackStack() })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
        if (asked != null) requests++
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(closeFromPhone) }
        // Closed here, on a measurement the iPhone asked for: its screen closes too
        val kind = asked
        if (isFinishing && kind != null && !closedByPhone) Galaxios.closed(this, kind)
        sensors.close()
        super.onDestroy()
    }

    private fun read(intent: Intent) {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        // The iPhone's profile, from Apple Health, unless one was filled in on the watch
        if (intent.hasExtra(EXTRA_HEIGHT) && !prefs.getBoolean(FROM_WATCH, false)) prefs.edit()
            .putFloat(EXTRA_HEIGHT, intent.getFloatExtra(EXTRA_HEIGHT, 0f))
            .putFloat(EXTRA_WEIGHT, intent.getFloatExtra(EXTRA_WEIGHT, 0f))
            .putBoolean(EXTRA_MALE, intent.getBooleanExtra(EXTRA_MALE, true))
            .putInt(EXTRA_AGE, intent.getIntExtra(EXTRA_AGE, 30))
            .apply()
        minutes = intent.getIntExtra(EXTRA_MINUTES, 0)
        asked = intent.getStringExtra(EXTRA_KIND)
            ?.let { name -> Kind.entries.firstOrNull { it.name.equals(name, true) && it.onDemand } }
        android.util.Log.i("GalaxiosHealth", "Opened for ${intent.getStringExtra(EXTRA_KIND)}: $asked")
        asked?.let { Galaxios.opened(this, it) }
    }

    private fun deliver(reading: Reading) = Galaxios.deliver(this, reading)

    companion object {
        const val GALAXIOS = "com.watchbridge"
        const val ACTION_READING = "com.watchbridge.action.HEALTH_READING"
        /** From Elo: the iPhone closed its measurement screen. */
        const val ACTION_CLOSE = "com.watchbridge.health.CLOSE_MEASURE"
        const val PERMISSION_READINGS = "com.watchbridge.permission.HEALTH_READINGS"
        const val EXTRA_READING = "reading"
        const val EXTRA_KIND = "kind"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_WEIGHT = "weight"
        const val EXTRA_MALE = "male"
        const val EXTRA_AGE = "age"
        const val EXTRA_MINUTES = "minutes"
        private const val PREFS = "health"
        /** The profile was filled in on the watch: the iPhone's doesn't replace it. */
        const val FROM_WATCH = "profile_from_watch"

        fun profile(context: Context): Profile? {
            val prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE)
            return Profile(
                prefs.getFloat(EXTRA_HEIGHT, 0f), prefs.getFloat(EXTRA_WEIGHT, 0f),
                prefs.getBoolean(EXTRA_MALE, true), prefs.getInt(EXTRA_AGE, 30)
            ).takeIf { it.height > 50 && it.weight > 20 }
        }

        fun saveProfile(context: Context, profile: Profile, fromWatch: Boolean) {
            context.getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putFloat(EXTRA_HEIGHT, profile.height).putFloat(EXTRA_WEIGHT, profile.weight)
                .putBoolean(EXTRA_MALE, profile.male).putInt(EXTRA_AGE, profile.age)
                .putBoolean(FROM_WATCH, fromWatch).apply()
        }

        fun isFromWatch(context: Context) =
            context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(FROM_WATCH, false)

        fun useIphoneProfile(context: Context) =
            context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(FROM_WATCH, false).apply()

        fun lastReadings(context: Context): Map<Kind, String> {
            val prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE)
            return Kind.entries.mapNotNull { kind ->
                prefs.getString("last_${kind.name}", null)?.let { saved ->
                    runCatching {
                        val json = JSONObject(saved)
                        val values = json.keys().asSequence().filter { it !in setOf("id", "kind", "at") }
                            .associateWith { json.get(it) as Number }
                        kind to Reading(kind, json.getLong("at") * 1000, values).value(context)
                    }.getOrNull()
                }
            }.toMap()
        }
    }
}

/** What to do, in a few words, while it measures. */
private fun Kind.how(): Int = when (this) {
    Kind.HEART -> R.string.how_heart
    Kind.OXYGEN -> R.string.how_oxygen
    Kind.SKIN -> R.string.how_skin
    Kind.HRV -> R.string.how_hrv
    Kind.BODY -> R.string.how_body
    Kind.ECG -> R.string.how_ecg
    Kind.PRESSURE -> R.string.how_ecg
    Kind.BREATHE, Kind.NIGHT, Kind.SWEAT -> R.string.how_breathe
}

/**
 * Those that need the arm placed first wait for Start; the others begin at once. ECG and body
 * composition begin at once too: the watch feels the fingers land, and counts from then.
 */
private val Kind.startsAtOnce get() = this == Kind.HEART || this == Kind.SKIN || this.waitsForFingers

/** Each measurement's own symbol, in the menu and over its screens. */
private val Kind.symbol get() = when (this) {
    Kind.HEART -> EloIcons.Heart
    Kind.OXYGEN -> EloIcons.Drop
    Kind.SKIN -> EloIcons.Thermometer
    Kind.HRV -> EloIcons.Wave
    Kind.BODY -> EloIcons.Body
    Kind.ECG -> EloIcons.Ecg
    Kind.BREATHE -> EloIcons.Wind
    Kind.NIGHT -> EloIcons.Moon
    Kind.SWEAT -> EloIcons.Drop
    Kind.PRESSURE -> EloIcons.Gauge
}

/** The symbol in a soft lilac circle, over a measurement's title. */
@Composable
private fun KindBadge(kind: Kind, color: androidx.compose.ui.graphics.Color = Elo.Action) =
    androidx.compose.foundation.layout.Box(
        Modifier.size(34.dp).background(color.copy(alpha = 0.18f), androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center
    ) { Icon(kind.symbol, null, Modifier.size(20.dp), tint = color) }

private val Kind.waitsForFingers get() = this == Kind.ECG || this == Kind.BODY || this == Kind.PRESSURE

/**
 * Where the hands go, drawn where they go: the keys are on the right edge of the screen, the top
 * one at about two o'clock and the bottom one at four, so a glow sits there with a chevron
 * pointing out at it. Oxygen shows the arm resting flat.
 */
@Composable
private fun Placement(kind: Kind, modifier: Modifier = Modifier) {
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "place")
    val beat by pulse.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1400, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "beat"
    )
    Canvas(modifier.fillMaxSize()) {
        val centre = Offset(size.width / 2, size.height / 2)
        val radius = size.minDimension / 2
        fun key(degrees: Float) {
            val angle = Math.toRadians(degrees.toDouble())
            val cos = kotlin.math.cos(angle).toFloat()
            val sin = kotlin.math.sin(angle).toFloat()
            // The glow on the rim, by the key
            drawArc(
                Elo.Action.copy(alpha = 0.35f + 0.45f * (1 - beat)),
                startAngle = degrees - 14f, sweepAngle = 28f, useCenter = false,
                topLeft = Offset(centre.x - radius + 5.dp.toPx(), centre.y - radius + 5.dp.toPx()),
                size = androidx.compose.ui.geometry.Size((radius - 5.dp.toPx()) * 2, (radius - 5.dp.toPx()) * 2),
                style = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
            )
            // A ripple going out through the key
            drawArc(
                Elo.Action.copy(alpha = 0.5f * (1 - beat)),
                startAngle = degrees - 10f, sweepAngle = 20f, useCenter = false,
                topLeft = Offset(centre.x - radius + 5.dp.toPx() - beat * 6.dp.toPx(), centre.y - radius + 5.dp.toPx() - beat * 6.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(
                    (radius - 5.dp.toPx() + beat * 6.dp.toPx()) * 2, (radius - 5.dp.toPx() + beat * 6.dp.toPx()) * 2
                ),
                style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            )
            // The chevron, sliding out toward the key
            val at = radius - 22.dp.toPx() + beat * 6.dp.toPx()
            val tip = Offset(centre.x + cos * at, centre.y + sin * at)
            val back = 7.dp.toPx()
            val side = 6.dp.toPx()
            val path = Path().apply {
                moveTo(tip.x - cos * back - sin * side, tip.y - sin * back + cos * side)
                lineTo(tip.x, tip.y)
                lineTo(tip.x - cos * back + sin * side, tip.y - sin * back - cos * side)
            }
            drawPath(path, Elo.Action.copy(alpha = 0.4f + 0.6f * beat), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        when (kind) {
            Kind.ECG, Kind.PRESSURE -> key(-30f)
            Kind.BODY -> { key(-30f); key(30f) }
            Kind.OXYGEN -> {
                // The arm, flat on a table, with the watch on it
                val y = size.height * 0.80f
                val arm = 9.dp.toPx()
                drawLine(Elo.Track, Offset(size.width * 0.18f, y + arm), Offset(size.width * 0.82f, y + arm), 2.dp.toPx())
                drawLine(
                    Elo.SecondaryLabel.copy(alpha = 0.6f), Offset(size.width * 0.24f, y), Offset(size.width * 0.76f, y),
                    arm * 1.4f, cap = StrokeCap.Round
                )
                drawCircle(Elo.Action, 8.dp.toPx(), Offset(centre.x, y - 2.dp.toPx()))
                drawCircle(
                    Elo.Action.copy(alpha = 0.5f * (1 - beat)), 8.dp.toPx() + beat * 10.dp.toPx(),
                    Offset(centre.x, y - 2.dp.toPx()), style = Stroke(2.dp.toPx())
                )
            }
            else -> {}
        }
    }
}

private fun Kind.place(): Int = when (this) {
    Kind.ECG, Kind.PRESSURE -> R.string.place_ecg
    Kind.BODY -> R.string.place_body
    else -> R.string.place_oxygen
}

@Composable
private fun Menu(last: Map<Kind, String>, onProfile: () -> Unit, onStart: (Kind) -> Unit) {
    val context = LocalContext.current
    var night by remember { mutableStateOf(Night.settings(context)) }
    WatchList(stringResource(R.string.measure_title)) {
        // Pressure is measured from the iPhone's calibration, where the cuff's values go in
        Kind.entries.filter { it.onDemand && it != Kind.BREATHE && it != Kind.PRESSURE }.forEach { kind ->
            item {
                val seconds = stringResource(R.string.unit_seconds, kind.seconds)
                val detail = last[kind]?.let { "$seconds\n" + stringResource(R.string.measure_last, it) } ?: seconds
                NavigationRow(stringResource(kind.title), kind.symbol, detail) { onStart(kind) }
            }
        }
        item {
            NavigationRow(stringResource(R.string.kind_breathe), EloIcons.Wind, stringResource(R.string.breathe_detail)) {
                onStart(Kind.BREATHE)
            }
        }
        item {
            val profile = MeasureActivity.profile(context)
            NavigationRow(
                stringResource(R.string.profile_title), EloIcons.User,
                profile?.let { summary(context, it) } ?: stringResource(R.string.profile_missing_short),
                onClick = onProfile
            )
        }
        item {
            SwitchRow(
                stringResource(R.string.night_title), night.on,
                stringResource(R.string.night_detail, clock(night.start), clock(night.end)),
                symbol = EloIcons.Moon
            ) { on ->
                night = night.copy(on = on)
                Night.set(context, night)
            }
        }
        last[Kind.NIGHT]?.let { item { Footnote(stringResource(R.string.night_last, it)) } }
        item { Footnote(stringResource(R.string.measure_footnote)) }
    }
}

private fun clock(minutes: Int) = "%d:%02d".format(minutes / 60, minutes % 60)

private fun summary(context: Context, profile: Profile) = context.getString(
    R.string.profile_summary, profile.height.roundToInt(), weight(profile.weight)
)

private fun weight(kg: Float) = if (kg % 1f == 0f) "%d".format(kg.toInt()) else "%.1f".format(kg)

/** The title and the words under it, centered, as every Elo screen that isn't a list. */
@Composable
private fun Centered(content: @Composable () -> Unit) = WatchScreen {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
    ) { content() }
}

@Composable
private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.title2, textAlign = TextAlign.Center)

@Composable
private fun Body(text: String) = Text(
    text, style = MaterialTheme.typography.caption2, textAlign = TextAlign.Center, color = Elo.Label,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
)

/** Readings that agree so far, of the three wanted, in the same ring. */
@Composable
private fun Readings(done: Int, size: Int = 60) {
    val shown by androidx.compose.animation.core.animateFloatAsState(done / 3f, label = "readings")
    Ring(shown, Elo.Confirm, Modifier.size(size.dp), width = 6.dp) {
        Text(stringResource(R.string.unit_of, done.coerceIn(0, 3), 3), style = MaterialTheme.typography.title3)
    }
}

/** Seconds left, in a mint ring that closes as they run out. */
@Composable
private fun Countdown(progress: Float, seconds: Int, size: Int = 60) {
    val left = ceil(seconds * (1 - progress)).toInt().coerceAtLeast(1)
    Ring(progress, Elo.Confirm, Modifier.size(size.dp), width = 6.dp) {
        Text(stringResource(R.string.unit_seconds, left), style = MaterialTheme.typography.title3)
    }
}

@Composable
private fun Measure(
    kind: Kind, sensors: Sensors, profile: Profile?, onReading: (Reading) -> Unit, onClose: () -> Unit,
    onProfile: () -> Unit, fromPhone: Boolean = false
) {
    val context = LocalContext.current
    var state by remember(kind) { mutableStateOf<Measuring?>(null) }
    // Asked for on the iPhone, Measure there was the start; body composition still waits for the
    // fingers on both keys
    var started by remember(kind) { mutableStateOf(kind.startsAtOnce || (fromPhone && kind != Kind.BODY)) }
    var attempt by remember(kind) { mutableIntStateOf(0) }

    if (started) LaunchedEffect(kind, attempt) {
        sensors.measure(kind, profile).collect {
            state = it
            when (it) {
                is Measuring.Done -> { onReading(it.reading); pulse(context, 1) }
                is Measuring.Failed -> pulse(context, 2)
                else -> {}
            }
        }
    }

    // Waiting for the fingers, or for the arm before Start: show where they go
    val now = state
    val placing = (kind.waitsForFingers && (now == null || (now is Measuring.Going && !now.placed))) ||
        (kind == Kind.OXYGEN && now == null && !started)
    // Felt, so the eyes can stay off the screen: one buzz when the fingers are right, two when
    // they slip or something is wrong. Not more than one pair every two seconds
    var wasPlaced by remember(kind, attempt) { mutableStateOf(false) }
    var lastAlert by remember(kind, attempt) { mutableStateOf(0L) }
    LaunchedEffect(placing) {
        if (!placing && kind.waitsForFingers && now is Measuring.Going && !wasPlaced) { pulse(context, 1); wasPlaced = true }
    }
    val alerts = (now as? Measuring.Going)?.alerts ?: 0
    LaunchedEffect(alerts) {
        val at = System.currentTimeMillis()
        if (alerts > 0 && kind.waitsForFingers && at - lastAlert > 2_000) {
            lastAlert = at
            pulse(context, 2)
            wasPlaced = false
        }
    }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    Centered {
        when {
            placing -> {
                KindBadge(kind, if (kind == Kind.ECG || kind == Kind.PRESSURE) Elo.Attention else Elo.Action)
                Title(stringResource(kind.title))
                // Where the hands go stays in view; the watch's own advice goes under it. Body
                // composition says "tighter" even with no finger near the keys, so for it the advice
                // waits until the fingers are on them
                Body(stringResource(kind.place()))
                val advice = (now as? Measuring.Going)?.hint?.takeIf { kind != Kind.ECG && kind != Kind.PRESSURE }
                if (kind.waitsForFingers) Text(
                    advice ?: stringResource(R.string.place_starts), style = MaterialTheme.typography.caption2,
                    color = if (advice != null) Elo.Attention else Elo.SecondaryLabel, textAlign = TextAlign.Center
                )
                if (started) CapsuleButton(stringResource(R.string.action_cancel), onClick = onClose)
                else CapsuleButton(stringResource(R.string.action_start), EloIcons.Play) { started = true }
            }
            now == null -> {
                if (!started) KindBadge(kind)
                Title(stringResource(kind.title))
                if (started) Countdown(0f, kind.seconds)
                Body(stringResource(kind.how()))
                if (started) CapsuleButton(stringResource(R.string.action_cancel), onClick = onClose)
                else CapsuleButton(stringResource(R.string.action_start), EloIcons.Play) { started = true }
            }
            now is Measuring.Going -> {
                Title(stringResource(kind.title))
                // Body composition counts readings, about a second each, not seconds
                if (kind == Kind.BODY) Readings((now.progress * 3).roundToInt())
                else Countdown(now.progress, kind.seconds)
                Body(now.hint ?: stringResource(kind.how()))
                CapsuleButton(stringResource(R.string.action_cancel), onClick = onClose)
            }
            now is Measuring.Done -> Result(now.reading, onClose)
            now is Measuring.Failed -> Failure(now, onClose, onProfile) {
                state = null
                attempt++
                started = kind.startsAtOnce
            }
        }
    }
    // Over the screen, not under it: the screen's own background would hide it
    if (placing) Placement(kind)
    }
}

@Composable
private fun Result(reading: Reading, onClose: () -> Unit) {
    val context = LocalContext.current
    Title(stringResource(reading.kind.title))
    Text(reading.value(context), style = NumberStyle.copy(fontSize = 32.sp), textAlign = TextAlign.Center)
    reading.caption(context)?.let {
        Text(it, style = MaterialTheme.typography.caption2, color = Elo.SecondaryLabel, textAlign = TextAlign.Center)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(EloIcons.Check, null, Modifier.size(14.dp), tint = Elo.Confirm)
        Text(
            stringResource(R.string.result_saved), style = MaterialTheme.typography.caption1, color = Elo.Confirm,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
    reading.trace()?.let { (trace, hz) -> Trace(trace, hz) }
    CapsuleButton(stringResource(R.string.action_done), onClick = onClose)
}

/** Three seconds from the middle of the ECG, in coral. */
@Composable
private fun Trace(trace: FloatArray, hz: Float) {
    val count = (hz * 3).toInt().coerceAtMost(trace.size)
    if (count < 10) return
    val from = (trace.size - count) / 2
    val part = trace.copyOfRange(from, from + count)
    val mean = part.average().toFloat()
    val span = part.maxOf { kotlin.math.abs(it - mean) }.coerceAtLeast(0.1f)
    Canvas(Modifier.fillMaxWidth().height(30.dp)) {
        val path = Path()
        part.forEachIndexed { i, v ->
            val x = size.width * i / (count - 1)
            val y = size.height / 2 - (v - mean) / span * size.height / 2
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Elo.Attention, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(Elo.Track, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    }
}

@Composable
private fun Failure(failed: Measuring.Failed, onClose: () -> Unit, onProfile: () -> Unit, onRetry: () -> Unit) {
    Icon(EloIcons.Warn, null, Modifier.size(26.dp), tint = Elo.Attention)
    Title(
        stringResource(
            when (failed.problem) {
                Problem.NO_CONTACT -> R.string.fail_no_contact
                Problem.MOTION -> R.string.fail_motion
                Problem.NO_PROFILE -> R.string.fail_no_profile
                Problem.UNAVAILABLE -> R.string.fail_unavailable
                Problem.OTHER -> R.string.fail_other
            }
        )
    )
    Body(failed.message)
    when (failed.problem) {
        Problem.NO_PROFILE -> CapsuleButton(stringResource(R.string.profile_title), EloIcons.User, onClick = onProfile)
        Problem.UNAVAILABLE -> CapsuleButton(stringResource(R.string.action_done), onClick = onClose)
        else -> CapsuleButton(stringResource(R.string.action_retry), EloIcons.Refresh, onClick = onRetry)
    }
}

/** One pulse when it's done, two when it fails. */
private fun pulse(context: Context, times: Int) {
    runCatching {
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return
        vibrator.vibrate(
            if (times == 1) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            else VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
        )
    }
}

private fun tick(context: Context) {
    runCatching {
        context.getSystemService(Vibrator::class.java)
            ?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    }
}

/** Slow breathing, six breaths a minute: four seconds in, six out. */
@Composable
private fun Breathe(sensors: Sensors, preset: Int, onReading: (Reading) -> Unit, onClose: () -> Unit) {
    var length by remember { mutableStateOf(preset.takeIf { it in 1..10 }) }
    var state by remember { mutableStateOf<Measuring?>(null) }
    val context = LocalContext.current

    val chosen = length
    if (chosen != null) LaunchedEffect(chosen) {
        sensors.measure(Kind.BREATHE, null, chosen * 60).collect {
            state = it
            if (it is Measuring.Done) { onReading(it.reading); pulse(context, 1) }
        }
    }

    if (chosen == null) {
        WatchList(stringResource(R.string.kind_breathe)) {
            listOf(1, 3, 5).forEach { minutes ->
                item {
                    CapsuleButton(
                        stringResource(R.string.unit_min, minutes), color = if (minutes == 1) Elo.Action else null
                    ) { length = minutes }
                }
            }
            item { Footnote(stringResource(R.string.how_breathe)) }
        }
        return
    }

    Centered {
        when (val now = state) {
            is Measuring.Done -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(EloIcons.Check, null, Modifier.size(14.dp), tint = Elo.Confirm)
                    Text(
                        androidx.compose.ui.res.pluralStringResource(R.plurals.breathe_done, chosen, chosen),
                        style = MaterialTheme.typography.caption1, color = Elo.Confirm,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
                now.reading.values["rmssd"]?.let {
                    Body(stringResource(R.string.breathe_stress, stringResource(Sensors.stress(it.toFloat()))))
                }
                CapsuleButton(stringResource(R.string.action_done), onClick = onClose)
            }
            is Measuring.Failed -> Failure(now, onClose, onClose, onClose)
            else -> {
                var inhale by remember { mutableStateOf(true) }
                var second by remember { mutableIntStateOf(0) }
                LaunchedEffect(Unit) {
                    while (true) {
                        inhale = true
                        tick(context)
                        for (s in 0 until 4) { second = s; delay(1_000) }
                        inhale = false
                        tick(context)
                        for (s in 0 until 6) { second = s; delay(1_000) }
                    }
                }
                val total = if (inhale) 4 else 6
                Title(stringResource(if (inhale) R.string.breathe_in else R.string.breathe_out))
                Ring(
                    if (inhale) (second + 1) / 4f else 1f - (second + 1) / 6f, Elo.Confirm,
                    Modifier.size(64.dp), width = 6.dp
                ) {
                    Text(stringResource(R.string.unit_seconds, total - second), style = MaterialTheme.typography.title3)
                }
                CapsuleButton(stringResource(R.string.action_end), onClick = onClose)
            }
        }
    }
}

/** The height, weight, sex and age that body composition needs. */
@Composable
private fun ProfileScreen(onEdit: () -> Unit) {
    val context = LocalContext.current
    val profile = remember { MeasureActivity.profile(context) }
    var fromWatch by remember { mutableStateOf(MeasureActivity.isFromWatch(context)) }
    Centered {
        Title(stringResource(R.string.profile_title))
        if (profile == null) {
            Body(stringResource(R.string.profile_missing))
            CapsuleButton(stringResource(R.string.profile_fill), EloIcons.User, onClick = onEdit)
        } else {
            Text(summary(context, profile), style = MaterialTheme.typography.body2)
            Text(
                stringResource(if (profile.male) R.string.profile_male else R.string.profile_female),
                style = MaterialTheme.typography.body2
            )
            Text(stringResource(R.string.profile_age_value, profile.age), style = MaterialTheme.typography.body2)
            CapsuleButton(stringResource(R.string.profile_edit), onClick = onEdit)
            Footnote(stringResource(if (fromWatch) R.string.profile_from_watch else R.string.profile_from_iphone))
            if (fromWatch) CapsuleButton(stringResource(R.string.profile_use_iphone), color = null) {
                MeasureActivity.useIphoneProfile(context)
                fromWatch = false
            }
        }
    }
}

/** Each value with minus and plus; sex with two choices. Saved on the watch, ahead of the iPhone's. */
@Composable
private fun EditProfile(onSaved: () -> Unit) {
    val context = LocalContext.current
    val start = remember { MeasureActivity.profile(context) ?: Profile(170f, 70f, true, 30) }
    var height by remember { mutableIntStateOf(start.height.roundToInt()) }
    var weight by remember { mutableStateOf(start.weight) }
    var male by remember { mutableStateOf(start.male) }
    var age by remember { mutableIntStateOf(start.age) }

    WatchList(stringResource(R.string.profile_title)) {
        item {
            Stepper(stringResource(R.string.profile_height), stringResource(R.string.unit_cm, height),
                onMinus = { height = (height - 1).coerceAtLeast(100) }, onPlus = { height = (height + 1).coerceAtMost(230) })
        }
        item {
            Stepper(stringResource(R.string.profile_weight), stringResource(R.string.unit_kg, weight(weight)),
                onMinus = { weight = (weight - 0.5f).coerceAtLeast(30f) }, onPlus = { weight = (weight + 0.5f).coerceAtMost(250f) })
        }
        item {
            Stepper(stringResource(R.string.profile_age), stringResource(R.string.profile_age_value, age),
                onMinus = { age = (age - 1).coerceAtLeast(10) }, onPlus = { age = (age + 1).coerceAtMost(100) })
        }
        item { SwitchRow(stringResource(R.string.profile_male), male) { male = true } }
        item { SwitchRow(stringResource(R.string.profile_female), !male) { male = false } }
        item {
            CapsuleButton(stringResource(R.string.action_save), EloIcons.Check) {
                MeasureActivity.saveProfile(context, Profile(height.toFloat(), weight, male, age), fromWatch = true)
                pulse(context, 1)
                onSaved()
            }
        }
        item { Footnote(stringResource(R.string.profile_note)) }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.caption1, color = Elo.SecondaryLabel)
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            CircleButton(EloIcons.Minus, stringResource(R.string.action_less), size = 40.dp, onClick = onMinus)
            Text(value, style = NumberStyle.copy(fontSize = 22.sp), textAlign = TextAlign.Center)
            CircleButton(EloIcons.Plus, stringResource(R.string.action_more), size = 40.dp, onClick = onPlus)
        }
    }
}

package com.watchbridge.health

import android.content.Context
import android.util.Log
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.ExerciseType
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.PpgType
import com.samsung.android.service.health.tracking.data.TrackerUserProfile
import com.samsung.android.service.health.tracking.data.ValueKey
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import androidx.annotation.StringRes
import com.watchbridge.R
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What a measurement is doing. [progress] is 0 to 1. */
sealed interface Measuring {
    /**
     * [placed]: the fingers are on the keys, for those that wait for them. [alerts] goes up each
     * time they slip or the watch has advice, so the screen can buzz twice.
     */
    data class Going(val progress: Float, val hint: String?, val placed: Boolean = true, val alerts: Int = 0) : Measuring
    data class Done(val reading: Reading) : Measuring
    data class Failed(val problem: Problem, val message: String) : Measuring
}

/** Why a measurement failed, which decides the title and the way out. */
enum class Problem { NO_CONTACT, MOTION, NO_PROFILE, UNAVAILABLE, OTHER }

/** [onDemand]: measured from the menu. The others come from tracking in the background. */
enum class Kind(@StringRes val title: Int, val seconds: Int, val onDemand: Boolean = true) {
    HEART(R.string.kind_heart, 20),
    OXYGEN(R.string.kind_oxygen, 30),
    SKIN(R.string.kind_skin, 10),
    HRV(R.string.kind_hrv, 60),
    BODY(R.string.kind_body, 30),
    ECG(R.string.kind_ecg, 30),
    BREATHE(R.string.kind_breathe, 60),
    /** ECG and pulse together, for blood pressure: started from the iPhone's calibration. */
    PRESSURE(R.string.kind_pressure, 30),
    NIGHT(R.string.kind_night, 0, onDemand = false),
    SWEAT(R.string.kind_sweat, 0, onDemand = false)
}

/** A finished measurement, as Galaxios sends it to the iPhone. */
data class Reading(
    val kind: Kind, val at: Long, val values: Map<String, Number>,
    /** Lists and traces, which the watch doesn't keep as its last reading. */
    val extra: JSONObject? = null
) {
    fun json(withExtra: Boolean = true): JSONObject = JSONObject().apply {
        put("id", "${kind.name.lowercase()}-$at")
        put("kind", kind.name.lowercase())
        put("at", at / 1000)
        values.forEach { (key, value) -> put(key, value) }
        if (withExtra) extra?.let { more -> more.keys().forEach { put(it, more.get(it)) } }
    }

    /** The main number, as the watch shows it. */
    fun value(context: Context): String = when (kind) {
        Kind.HEART -> context.getString(R.string.unit_bpm, values["hr"]!!.toInt())
        Kind.OXYGEN -> context.getString(R.string.unit_percent, values["spo2"]!!.toInt())
        Kind.SKIN -> context.getString(R.string.unit_celsius, values["temp"]!!.toFloat())
        Kind.HRV -> context.getString(R.string.unit_ms, values["sdnn"]!!.toFloat().roundToInt())
        Kind.BODY -> context.getString(R.string.unit_percent_1, values["fat"]!!.toFloat())
        Kind.ECG -> values["hr"]?.let { context.getString(R.string.unit_bpm, it.toInt()) }
            ?: context.getString(R.string.result_recorded)
        Kind.BREATHE -> context.getString(R.string.unit_min, values["minutes"]!!.toInt())
        Kind.NIGHT -> values["sdnn"]?.let { context.getString(R.string.unit_ms, it.toFloat().roundToInt()) }
            ?: context.getString(R.string.unit_celsius, values["temp"]!!.toFloat())
        Kind.SWEAT -> context.getString(R.string.unit_ml, values["ml"]!!.toInt())
        Kind.PRESSURE -> context.getString(R.string.unit_ms, values["pat"]!!.toFloat().roundToInt())
    }

    /** A line under the number, saying what it is. */
    fun caption(context: Context): String? = when (kind) {
        Kind.HEART -> null
        Kind.OXYGEN -> values["hr"]?.let { context.getString(R.string.result_oxygen_hr, it.toInt()) }
            ?: context.getString(R.string.result_oxygen)
        Kind.SKIN -> context.getString(R.string.result_skin)
        Kind.HRV -> context.getString(
            R.string.result_hrv, context.getString(Sensors.stress(values["rmssd"]!!.toFloat()))
        )
        Kind.BODY -> values["spread"]?.let { context.getString(R.string.result_body_spread, it.toFloat()) }
            ?: context.getString(R.string.result_body)
        Kind.ECG -> context.getString(R.string.result_ecg, values["seconds"]?.toInt() ?: 30)
        Kind.BREATHE -> values["hr"]?.let { context.getString(R.string.unit_bpm, it.toInt()) }
        Kind.NIGHT, Kind.SWEAT -> null
        Kind.PRESSURE -> context.getString(R.string.result_pressure)
    }

    /** The ECG trace in millivolts, and its samples a second, when there is one. */
    fun trace(): Pair<FloatArray, Float>? {
        val more = extra ?: return null
        if (!more.has("trace")) return null
        val bytes = android.util.Base64.decode(more.getString("trace"), android.util.Base64.NO_WRAP)
        val shorts = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(shorts.remaining()) { shorts.get(it) / 1000f } to more.getDouble("hz").toFloat()
    }
}

/** Height in cm, weight in kg, sex as the iPhone's Health has it. */
data class Profile(val height: Float, val weight: Float, val male: Boolean, val age: Int) {
    fun tracker(): TrackerUserProfile = TrackerUserProfile.Builder()
        .setHeight(height).setWeight(weight).setGender(if (male) 1 else 0).setAge(age).build()
}

/** Samsung's Health Sensor SDK, one measurement at a time. */
class Sensors(private val context: Context) {
    private var service: HealthTrackingService? = null

    private suspend fun service(): HealthTrackingService = service ?: suspendCancellableCoroutine { done ->
        lateinit var created: HealthTrackingService
        created = HealthTrackingService(object : ConnectionListener {
            override fun onConnectionSuccess() {
                service = created
                if (done.isActive) done.resume(created)
            }
            override fun onConnectionEnded() { service = null }
            override fun onConnectionFailed(e: HealthTrackerException) {
                Log.w(TAG, "Health Platform: ${e.errorCode} ${e.message}")
                if (done.isActive) done.resumeWith(Result.failure(e))
            }
        }, context)
        created.connectService()
    }

    fun close() {
        runCatching { service?.disconnectService() }
        service = null
    }

    /** For tracking in the background; null when the watch can't. */
    suspend fun tracker(
        type: HealthTrackerType, profile: Profile? = null, exercise: ExerciseType? = null
    ): HealthTracker? {
        val service = runCatching { service() }.getOrNull() ?: return null
        if (type !in service.trackingCapability.supportHealthTrackerTypes) return null
        return runCatching {
            when {
                exercise != null -> service.getHealthTracker(type, profile!!.tracker(), exercise)
                profile != null -> service.getHealthTracker(type, profile.tracker())
                else -> service.getHealthTracker(type)
            }
        }.onFailure { Log.w(TAG, "No $type tracker", it) }.getOrNull()
    }

    /** [length] in seconds, for breathing. */
    fun measure(kind: Kind, profile: Profile?, length: Int = kind.seconds): Flow<Measuring> =
        if (kind == Kind.PRESSURE) pressure() else one(kind, profile, length)

    /**
     * ECG and pulse at once, for 30 s from when the fingertip lands, then the pulse's arrival time.
     * Both recordings are also kept in the app's own folder, to work the fit out away from the
     * watch; they never leave it on their own.
     */
    private fun pressure(): Flow<Measuring> = callbackFlow {
        val started = System.currentTimeMillis()
        val service = try {
            service()
        } catch (e: Exception) {
            trySend(Measuring.Failed(Problem.UNAVAILABLE, context.getString(R.string.m_fail_platform)))
            close()
            return@callbackFlow
        }
        val types = service.trackingCapability.supportHealthTrackerTypes
        if (HealthTrackerType.ECG_ON_DEMAND !in types || HealthTrackerType.PPG_ON_DEMAND !in types) {
            trySend(Measuring.Failed(Problem.UNAVAILABLE, context.getString(R.string.m_fail_cant)))
            close()
            return@callbackFlow
        }
        val ecgTracker = service.getHealthTracker(HealthTrackerType.ECG_ON_DEMAND)
        val ppgTracker = service.getHealthTracker(HealthTrackerType.PPG_ON_DEMAND, setOf(PpgType.GREEN))
        val record = PulseArrival()
        var leadOn = false
        var alerts = 0
        var settling = 0
        var offSince = 0L
        // The ECG comes in batches of ten that share one time: each is 2 ms after the one before
        var batchAt = 0L
        var inBatch = 0
        var hint: String? = context.getString(R.string.m_hint_finger)
        var ended = false

        fun fail(problem: Problem, message: String) {
            if (ended) return
            ended = true
            trySend(Measuring.Failed(problem, message))
            close()
        }

        ecgTracker.setEventListener(object : HealthTracker.TrackerEventListener {
            override fun onDataReceived(points: MutableList<DataPoint>) = points.forEach { point ->
                when (point.value(ValueKey.EcgSet.LEAD_OFF)) {
                    0 -> leadOn = true
                    5 -> { if (leadOn) alerts++; leadOn = false }
                    else -> {}
                }
                val at = point.timestamp
                inBatch = if (at == batchAt) inBatch + 1 else 0
                batchAt = at
                val mv = point.value(ValueKey.EcgSet.ECG_MV)
                synchronized(record) {
                    if (leadOn && mv != null) {
                        offSince = 0
                        // The first two seconds after the finger lands are the circuit settling
                        if (settling < 1000) settling++ else record.ecg(at + 2L * inBatch, mv)
                        hint = context.getString(R.string.m_hint_finger_still)
                    } else {
                        val now = System.currentTimeMillis()
                        if (offSince == 0L) offSince = now
                        // A short lift is fine; a long one starts again
                        if (now - offSince > 2000) { record.clear(); settling = 0 }
                        hint = context.getString(if (record.ecgCount > 0) R.string.m_hint_finger_keep else R.string.m_hint_finger)
                    }
                }
            }
            override fun onFlushCompleted() {}
            override fun onError(error: HealthTracker.TrackerError) = fail(Problem.UNAVAILABLE, context.getString(R.string.m_fail_no_access))
        })
        ppgTracker.setEventListener(object : HealthTracker.TrackerEventListener {
            override fun onDataReceived(points: MutableList<DataPoint>) = points.forEach { point ->
                val green = point.value(ValueKey.PpgSet.PPG_GREEN) ?: return@forEach
                synchronized(record) { if (record.ecgCount > 0 || settling >= 900) record.ppg(point.timestamp, green.toFloat()) }
            }
            override fun onFlushCompleted() {}
            override fun onError(error: HealthTracker.TrackerError) = fail(Problem.UNAVAILABLE, context.getString(R.string.m_fail_no_access))
        })

        launch {
            while (!ended) {
                delay(500)
                val elapsed = (System.currentTimeMillis() - started) / 1000
                val seconds = synchronized(record) { record.seconds }
                when {
                    seconds >= Kind.PRESSURE.seconds -> {
                        val (values, files) = synchronized(record) { record.result() to record.csv() }
                        val at = System.currentTimeMillis()
                        runCatching {
                            val folder = java.io.File(context.getExternalFilesDir(null), "pressure").apply { mkdirs() }
                            java.io.File(folder, "$at-ecg.csv").writeText(files.first)
                            java.io.File(folder, "$at-ppg.csv").writeText(files.second)
                        }
                        if (values == null) fail(Problem.MOTION, context.getString(R.string.m_fail_ecg_unclear))
                        else {
                            ended = true
                            Log.i(TAG, "PRESSURE: $values")
                            trySend(Measuring.Done(Reading(Kind.PRESSURE, at, values)))
                            close()
                        }
                    }
                    record.ecgCount == 0 && settling == 0 && elapsed >= 60 ->
                        fail(Problem.NO_CONTACT, context.getString(R.string.m_fail_no_finger))
                    else -> trySend(Measuring.Going((seconds / Kind.PRESSURE.seconds).coerceIn(0f, 0.99f), hint, leadOn, alerts))
                }
            }
        }
        awaitClose {
            runCatching { ecgTracker.unsetEventListener() }
            runCatching { ppgTracker.unsetEventListener() }
        }
    }

    private fun one(kind: Kind, profile: Profile?, length: Int): Flow<Measuring> = callbackFlow {
        val started = System.currentTimeMillis()
        // The pulse takes 5 to 20 seconds to lock on: HRV's minute counts from then
        var locked = 0L
        fun progress(): Float {
            val from = if (kind == Kind.HRV) locked.takeIf { it > 0 } ?: return 0f else started
            return ((System.currentTimeMillis() - from) / (length * 1000f)).coerceIn(0f, 0.99f)
        }
        var hint: String? = when (kind) {
            Kind.HEART, Kind.HRV -> context.getString(R.string.m_hint_pulse)
            Kind.ECG -> context.getString(R.string.m_hint_finger)
            else -> null
        }

        val service = try {
            service()
        } catch (e: Exception) {
            trySend(Measuring.Failed(
                Problem.UNAVAILABLE,
                if ((e as? HealthTrackerException)?.hasResolution() == true) context.getString(R.string.m_fail_update)
                else context.getString(R.string.m_fail_platform)
            ))
            close()
            return@callbackFlow
        }
        val type = when (kind) {
            Kind.OXYGEN -> HealthTrackerType.SPO2_ON_DEMAND
            Kind.SKIN -> HealthTrackerType.SKIN_TEMPERATURE_ON_DEMAND
            Kind.HEART, Kind.HRV, Kind.BREATHE -> HealthTrackerType.HEART_RATE_CONTINUOUS
            Kind.BODY -> HealthTrackerType.BIA_ON_DEMAND
            Kind.ECG -> HealthTrackerType.ECG_ON_DEMAND
            Kind.NIGHT, Kind.SWEAT -> error("$kind is tracked, not measured")
            Kind.PRESSURE -> error("measured by pressure()")
        }
        if (type !in service.trackingCapability.supportHealthTrackerTypes) {
            trySend(Measuring.Failed(Problem.UNAVAILABLE, context.getString(R.string.m_fail_cant)))
            close()
            return@callbackFlow
        }
        if (kind == Kind.BODY && profile == null) {
            trySend(Measuring.Failed(Problem.NO_PROFILE, context.getString(R.string.m_fail_profile)))
            close()
            return@callbackFlow
        }
        val tracker: HealthTracker = if (kind == Kind.BODY) service.getHealthTracker(type, profile!!.tracker())
            else service.getHealthTracker(type)

        val beats = mutableListOf<Int>()
        val rates = mutableListOf<Int>()
        val temperatures = mutableListOf<Pair<Float, Float>>()
        val ecg = Ecg()
        var leadOn = false
        var alerts = 0
        // Body composition: the last state the watch gave, and when both fingers first landed
        var bodyStatus: Int? = null
        var bodyProgress = 0f
        // Each reading takes about a second: several, while the fingers stay, and three that agree
        val bodyReads = mutableListOf<Map<String, Number>>()
        var bodyRefused = 0
        var rearm = false
        var placedAt = 0L
        // When the sensor was last (re)started: it gives up quietly if no finger lands soon
        var armedAt = System.currentTimeMillis()

        var ended = false

        fun finish(values: Map<String, Number>) {
            if (ended) return
            ended = true
            Log.i(TAG, "$kind: $values")
            trySend(Measuring.Done(Reading(kind, System.currentTimeMillis(), values)))
            close()
        }

        fun fail(problem: Problem, message: String) {
            if (ended) return
            ended = true
            Log.i(TAG, "$kind failed: $problem")
            trySend(Measuring.Failed(problem, message))
            close()
        }

        fun received(point: DataPoint) {
            when (kind) {
                Kind.OXYGEN -> when (point.value(ValueKey.SpO2Set.STATUS)) {
                    2 -> {
                        val spo2 = point.value(ValueKey.SpO2Set.SPO2) ?: 0
                        if (spo2 in 70..100) finish(buildMap {
                            put("spo2", spo2)
                            point.value(ValueKey.SpO2Set.HEART_RATE)?.takeIf { it in 30..220 }?.let { put("hr", it) }
                            point.value(ValueKey.SpO2Set.ACCURACY_FLAG)?.let { put("accuracy", it) }
                        }) else fail(Problem.MOTION, context.getString(R.string.m_fail_unclear))
                    }
                    -4 -> hint = context.getString(R.string.m_hint_arm_still)
                    -5 -> hint = context.getString(R.string.m_hint_higher)
                    -6 -> fail(Problem.MOTION, context.getString(R.string.m_fail_slow_arm))
                    else -> {}
                }
                Kind.SKIN -> if (point.value(ValueKey.SkinTemperatureSet.STATUS) == 0) {
                    val skin = point.value(ValueKey.SkinTemperatureSet.OBJECT_TEMPERATURE)
                    val air = point.value(ValueKey.SkinTemperatureSet.AMBIENT_TEMPERATURE)
                    if (skin != null && skin in 20f..45f) temperatures += skin to (air ?: Float.NaN)
                }
                Kind.ECG -> {
                    // The watch reports contact (0) or no contact (5) only on the first point of
                    // each batch of 10, and -1 on the rest: those keep the last state it reported
                    when (point.value(ValueKey.EcgSet.LEAD_OFF)) {
                        0 -> leadOn = true
                        5 -> { if (leadOn) alerts++; leadOn = false }
                        else -> {}
                    }
                    val on = leadOn
                    val mv = point.value(ValueKey.EcgSet.ECG_MV)
                    if (on && mv != null) {
                        ecg.add(point.timestamp, mv)
                        hint = context.getString(R.string.m_hint_finger_still)
                    } else {
                        ecg.touchLost()
                        hint = if (ecg.started) context.getString(R.string.m_hint_finger_keep) else context.getString(R.string.m_hint_finger)
                    }
                }
                Kind.NIGHT, Kind.SWEAT, Kind.PRESSURE -> {}
                Kind.HEART, Kind.HRV, Kind.BREATHE -> {
                    val ibis = point.value(ValueKey.HeartRateSet.IBI_LIST).orEmpty()
                    val states = point.value(ValueKey.HeartRateSet.IBI_STATUS_LIST).orEmpty()
                    ibis.forEachIndexed { i, ibi -> if (states.getOrNull(i) == 0 && ibi in 300..2000) beats += ibi }
                    when (point.value(ValueKey.HeartRateSet.HEART_RATE_STATUS)) {
                        1 -> {
                            point.value(ValueKey.HeartRateSet.HEART_RATE)?.takeIf { it in 30..220 }?.let { rates += it }
                            if (locked == 0L) {
                                locked = System.currentTimeMillis()
                                beats.clear()   // those before the lock are mostly noise
                            }
                            hint = null
                        }
                        -2, -8, -10 -> hint = context.getString(R.string.m_hint_rest_arm)
                        -3 -> hint = context.getString(R.string.m_hint_put_on)
                        else -> {}
                    }
                }
                Kind.BODY -> {
                    val status = point.value(ValueKey.BiaSet.STATUS)
                    val progress = point.value(ValueKey.BiaSet.PROGRESS)
                    val ohms = point.value(ValueKey.BiaSet.BODY_IMPEDANCE_MAGNITUDE)
                    val phase = point.value(ValueKey.BiaSet.BODY_IMPEDANCE_DEGREE)
                    Log.i(TAG, "BODY status $status, progress $progress, impedance $ohms Ω at $phase°")
                    // Advice once the readings have begun: a finger slipped. Before that, "one finger on
                    // each key" passes by on the way to every good touch, and is no mistake
                    if (status != null && status in BODY_ADVICE && status != bodyStatus &&
                        (bodyReads.isNotEmpty() || bodyRefused > 0)) alerts++
                    bodyStatus = status
                    if (progress != null && progress > bodyProgress) bodyProgress = progress
                    val fat = point.value(ValueKey.BiaSet.BODY_FAT_RATIO)
                    // A poor contact still gives numbers, far off: a fat ratio no adult body has, or a
                    // phase angle no living tissue shows (the watch gives it negative: about -5° to
                    // -12° through the body, -20° and beyond through a fingertip barely touching).
                    // Those go back as a bad contact
                    val plausible = fat != null && fat in 5f..50f &&
                        (phase == null || abs(phase) in 3f..15f) && (ohms == null || ohms >= 250f)
                    if (status == 0) Log.i(TAG, "BODY result: fat $fat, ${if (plausible) "kept" else "refused"}")
                    if (status == 0 && fat != null && fat > 0f && !plausible) {
                        // A bad touch: try again while the fingers are still there, up to a point
                        bodyRefused++
                        alerts++
                        if (bodyRefused >= 6) fail(Problem.NO_CONTACT, context.getString(R.string.m_fail_body_contact))
                        else { rearm = true; hint = context.getString(R.string.m_hint_keys_stay) }
                    } else if (status == 0 && fat != null && fat > 0f) {
                        bodyReads += buildMap {
                            put("fat", fat)
                            point.value(ValueKey.BiaSet.BODY_FAT_MASS)?.let { put("fatMass", it) }
                            point.value(ValueKey.BiaSet.FAT_FREE_MASS)?.let { put("lean", it) }
                            point.value(ValueKey.BiaSet.SKELETAL_MUSCLE_MASS)?.let { put("muscle", it) }
                            point.value(ValueKey.BiaSet.TOTAL_BODY_WATER)?.let { put("water", it) }
                            point.value(ValueKey.BiaSet.BASAL_METABOLIC_RATE)?.let { put("bmr", it) }
                            put("weight", profile!!.weight)
                        }
                        val agreed = agreeing(bodyReads)
                        when {
                            agreed != null -> finish(agreed)
                            bodyReads.size >= 6 ->
                                fail(Problem.MOTION, context.getString(R.string.m_fail_body_spread))
                            else -> { rearm = true; hint = context.getString(R.string.m_hint_keys_stay) }
                        }
                    } else hint = when (status) {
                        4, 10 -> context.getString(R.string.m_hint_tighter)
                        7, 8, 9 -> context.getString(R.string.m_hint_each_key)
                        11 -> context.getString(R.string.m_hint_dry)
                        14 -> context.getString(R.string.m_hint_hands)
                        15 -> context.getString(R.string.m_hint_case)
                        13, 17 -> context.getString(R.string.m_hint_hold)
                        18 -> context.getString(R.string.m_hint_profile)
                        else -> hint
                    }
                }
            }
        }

        val listener = object : HealthTracker.TrackerEventListener {
            override fun onDataReceived(points: MutableList<DataPoint>) = points.forEach(::received)
            override fun onFlushCompleted() {}
            override fun onError(error: HealthTracker.TrackerError) = fail(
                Problem.UNAVAILABLE,
                if (error == HealthTracker.TrackerError.SDK_POLICY_ERROR) context.getString(R.string.m_fail_dev_mode)
                else context.getString(R.string.m_fail_no_access)
            )
        }
        tracker.setEventListener(listener)

        // The clock: progress, and the end of the measurements that run for a set time
        launch {
            while (true) {
                delay(500)
                val elapsed = (System.currentTimeMillis() - started) / 1000
                when {
                    // One value every 5 seconds: the second is steadier than the first
                    kind == Kind.SKIN && (temperatures.size >= 2 || temperatures.size == 1 && elapsed >= 12) -> {
                        val recent = temperatures.takeLast(2)
                        finish(buildMap {
                            put("temp", recent.map { it.first }.average().toFloat().round1())
                            recent.map { it.second }.filter { !it.isNaN() }.takeIf { it.isNotEmpty() }
                                ?.let { put("ambient", it.average().toFloat().round1()) }
                        })
                    }
                    kind == Kind.HEART && rates.size >= 6 ->
                        finish(mapOf("hr" to rates.takeLast(4).average().roundToInt()))
                    kind == Kind.HEART && elapsed >= 40 ->
                        fail(Problem.NO_CONTACT, context.getString(R.string.m_fail_no_pulse))
                    kind == Kind.HRV && locked == 0L && elapsed >= 40 ->
                        fail(Problem.NO_CONTACT, context.getString(R.string.m_fail_no_pulse))
                    kind == Kind.ECG && ecg.isDone -> ecg.result()?.let { (values, trace) ->
                        if (ended) return@let
                        ended = true
                        Log.i(TAG, "ECG: $values, ${ecg.count} samples")
                        trySend(Measuring.Done(Reading(kind, System.currentTimeMillis(), values, trace)))
                        close()
                    } ?: fail(Problem.MOTION, context.getString(R.string.m_fail_ecg_unclear))
                    kind == Kind.ECG && !ecg.started && elapsed >= 60 ->
                        fail(Problem.NO_CONTACT, context.getString(R.string.m_fail_no_finger))
                    kind == Kind.ECG -> trySend(Measuring.Going(ecg.progress, hint, leadOn, alerts))
                    // Body composition starts when both fingers are on the keys, and counts from then
                    kind == Kind.BODY -> {
                        // Every state that comes with advice means the fingers aren't right yet: the
                        // watch says "tighter" even with no finger near the keys
                        // 2 comes as soon as it starts, fingers or not; progress means they're on
                        val placed = bodyReads.isNotEmpty() || bodyRefused > 0 || bodyProgress > 0f ||
                            bodyStatus.let { it != null && it != 2 && it !in BODY_ADVICE }
                        // A reading came and another is wanted: start the next one
                        if (rearm) {
                            rearm = false
                            armedAt = System.currentTimeMillis()
                            runCatching { tracker.unsetEventListener() }
                            runCatching { tracker.setEventListener(listener) }
                        }
                        // No finger yet, and the sensor may have given up: start it again
                        if (!placed && placedAt == 0L && System.currentTimeMillis() - armedAt >= 10_000) {
                            armedAt = System.currentTimeMillis()
                            runCatching { tracker.unsetEventListener() }
                            runCatching { tracker.setEventListener(listener) }
                            Log.i(TAG, "BODY restarted")
                        }
                        if (placed && placedAt == 0L) placedAt = System.currentTimeMillis()
                        val since = if (placedAt > 0) System.currentTimeMillis() - placedAt else 0L
                        when {
                            placedAt == 0L && elapsed >= 60 ->
                                fail(Problem.NO_CONTACT, context.getString(R.string.m_fail_no_keys))
                            placedAt > 0 && since >= (kind.seconds + 20) * 1000L ->
                                fail(Problem.OTHER, context.getString(R.string.m_fail_slow))
                            else -> trySend(Measuring.Going(
                                (bodyReads.size / 3f).coerceIn(0f, 0.99f),
                                hint, placed, alerts
                            ))
                        }
                    }
                    kind == Kind.BREATHE && elapsed >= length -> {
                        val clean = steady(beats)
                        finish(buildMap {
                            put("minutes", length / 60)
                            put("start", started / 1000)
                            if (rates.isNotEmpty()) put("hr", rates.average().roundToInt())
                            if (clean.size >= 30) put("rmssd", rmssd(clean).round1())
                        })
                    }
                    kind == Kind.BREATHE -> trySend(Measuring.Going(progress(), null))
                    kind == Kind.HRV && locked > 0 && System.currentTimeMillis() - locked >= kind.seconds * 1000L -> {
                        val clean = steady(beats)
                        if (clean.size < 30) fail(Problem.MOTION, context.getString(R.string.m_fail_few_beats))
                        else finish(buildMap {
                            put("sdnn", sdnn(clean).round1())
                            put("rmssd", rmssd(clean).round1())
                            put("hr", if (rates.isNotEmpty()) rates.average().roundToInt() else (60_000.0 / clean.average()).roundToInt())
                            put("beats", clean.size)
                        })
                    }
                    kind != Kind.HRV && kind != Kind.HEART && elapsed >= kind.seconds + 20 ->
                        if (kind == Kind.SKIN) fail(Problem.NO_CONTACT, context.getString(R.string.m_fail_skin))
                        else fail(Problem.OTHER, context.getString(R.string.m_fail_slow))
                    else -> trySend(Measuring.Going(progress(), hint))
                }
            }
        }

        awaitClose { runCatching { tracker.unsetEventListener() } }
    }

    companion object {
        private const val TAG = "GalaxiosHealth"

        const val TAG_PUBLIC = TAG

        /**
         * Three of the readings within two points of fat of each other: the middle one, with half
         * their spread as its margin. Null while no three agree.
         */
        fun agreeing(reads: List<Map<String, Number>>): Map<String, Number>? {
            if (reads.size < 3) return null
            val sorted = reads.sortedBy { it["fat"]!!.toFloat() }
            val best = (0..sorted.size - 3).minBy { sorted[it + 2]["fat"]!!.toFloat() - sorted[it]["fat"]!!.toFloat() }
            val range = sorted[best + 2]["fat"]!!.toFloat() - sorted[best]["fat"]!!.toFloat()
            if (range > 2f) return null
            return sorted[best + 1] + mapOf("spread" to (range / 2).round1(), "reads" to reads.size)
        }

        /** Body composition's states that come with advice, below: none of them is a good contact. */
        private val BODY_ADVICE = setOf(4, 7, 8, 9, 10, 11, 13, 14, 15, 17, 18)

        fun <T> DataPoint.value(key: ValueKey<T>): T? = runCatching { getValue(key) }.getOrNull()

        /**
         * Galaxios's own estimate, from how much the heartbeat varies at rest: a calm body varies
         * it more. Samsung's stress score stays inside Samsung Health.
         */
        @StringRes
        fun stress(rmssd: Float): Int = when {
            rmssd >= 40 -> R.string.stress_low
            rmssd >= 20 -> R.string.stress_medium
            else -> R.string.stress_high
        }

        fun Float.round1() = (this * 10).roundToInt() / 10f

        /** Drops beats more than a fifth off the one before: missed or extra beats, not variability. */
        fun steady(ibis: List<Int>): List<Int> = ibis.filterIndexed { i, ibi ->
            i == 0 || abs(ibi - ibis[i - 1]) <= ibis[i - 1] / 5
        }

        /** Standard deviation of the beat-to-beat intervals: what Apple Health keeps as HRV. */
        fun sdnn(ibis: List<Int>): Float {
            val mean = ibis.average()
            return sqrt(ibis.sumOf { (it - mean) * (it - mean) } / (ibis.size - 1)).toFloat()
        }

        fun median(values: List<Float>): Float = values.sorted().let { sorted ->
            if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
        }

        fun rmssd(ibis: List<Int>): Float =
            sqrt(ibis.zipWithNext { a, b -> ((b - a) * (b - a)).toDouble() }.average()).toFloat()
    }
}

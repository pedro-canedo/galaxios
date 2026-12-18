package com.watchbridge.health

import kotlin.math.roundToInt

/**
 * For blood pressure: how long each heartbeat's pulse takes to reach the wrist, from the ECG's R
 * peak to the steepest rise of the pulse under the watch. When pressure rises the arteries
 * stiffen and the pulse arrives sooner. It is not a pressure by itself: the iPhone fits it to the
 * user's own cuff readings, and shows nothing until that fit has proved itself.
 *
 * Every filter here is centred (each value against the ones on both sides of it), so nothing is
 * shifted in time: a shift would show up as a different arrival time.
 */
class PulseArrival {
    private val ecgTimes = ArrayList<Long>(20_000)
    private val ecgValues = ArrayList<Float>(20_000)
    private val ppgTimes = ArrayList<Long>(4_000)
    private val ppgValues = ArrayList<Float>(4_000)

    val ecgCount get() = ecgTimes.size
    val seconds get() = if (ecgTimes.size < 2) 0f else (ecgTimes.last() - ecgTimes.first()) / 1000f

    fun ecg(at: Long, mv: Float) { ecgTimes += at; ecgValues += mv }

    fun ppg(at: Long, green: Float) { ppgTimes += at; ppgValues += green }

    fun clear() {
        ecgTimes.clear(); ecgValues.clear(); ppgTimes.clear(); ppgValues.clear()
    }

    /** Both signals as recorded, for working out the fit away from the watch. */
    fun csv(): Pair<String, String> =
        ecgTimes.indices.joinToString("\n") { "${ecgTimes[it]},${ecgValues[it]}" } to
            ppgTimes.indices.joinToString("\n") { "${ppgTimes[it]},${ppgValues[it]}" }

    /** pat: the median arrival in ms; spread: its interquartile range; hr; beats used. */
    fun result(): Map<String, Number>? {
        if (ecgTimes.size < 5_000 || ppgTimes.size < 1_000) return null
        val hz = (ecgTimes.size - 1) / seconds
        val peaks = Ecg.peaks(ecgValues, hz)
        if (peaks.size < 10) return null

        // The pulse: the raw green light falls as blood arrives, so turned over it rises
        val pulse = ppgValues.map { -it }
        val centred = minusAverage(pulse, 50)          // 1 s around each value, at 100 a second
        val smooth = average(average(centred, 2), 2)   // 50 ms, twice
        val slope = FloatArray(smooth.size).also { d ->
            for (i in 1 until smooth.size - 1) d[i] = (smooth[i + 1] - smooth[i - 1]) / 2
        }

        val arrivals = mutableListOf<Long>()
        var from = 0
        for (peak in peaks) {
            val r = ecgTimes[peak]
            while (from < ppgTimes.size && ppgTimes[from] <= r + 80) from++
            var best = -1
            var i = from
            while (i < ppgTimes.size && ppgTimes[i] <= r + 600) {
                if (best < 0 || slope[i] > slope[best]) best = i
                i++
            }
            if (best < 0 || i - from < 5) continue
            val arrival = ppgTimes[best] - r
            if (arrival in 150..500) arrivals += arrival
        }
        if (arrivals.size < 10) return null
        arrivals.sort()
        val quarter = arrivals[arrivals.size / 4]
        val threeQuarters = arrivals[arrivals.size * 3 / 4]
        val intervals = peaks.zipWithNext { a, b -> ecgTimes[b] - ecgTimes[a] }.sorted()
        return mapOf(
            "pat" to arrivals[arrivals.size / 2],
            "spread" to threeQuarters - quarter,
            "hr" to (60_000.0 / intervals[intervals.size / 2]).roundToInt(),
            "beats" to arrivals.size
        )
    }

    companion object {
        /** Each value's average over [half] values on each side. */
        fun average(values: List<Float>, half: Int): List<Float> {
            val sums = DoubleArray(values.size + 1)
            values.forEachIndexed { i, v -> sums[i + 1] = sums[i] + v }
            return values.indices.map { i ->
                val from = maxOf(0, i - half)
                val to = minOf(values.size, i + half + 1)
                ((sums[to] - sums[from]) / (to - from)).toFloat()
            }
        }

        fun minusAverage(values: List<Float>, half: Int): List<Float> =
            average(values, half).let { mean -> values.indices.map { values[it] - mean[it] } }
    }
}

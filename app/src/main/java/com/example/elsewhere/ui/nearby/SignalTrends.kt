package com.example.elsewhere.ui.nearby

/** Whether a Beacon's signal is getting stronger or weaker: a hot/cold cue, not a direction. */
enum class SignalTrend { Closer, Farther, Steady }

/**
 * Tracks each Beacon's smoothed signal over the last few seconds. Bluetooth signal is noisy even
 * after smoothing, so it only reports a trend once the change over [windowMillis] passes
 * [thresholdDb].
 */
class SignalTrends(
    private val windowMillis: Long = 10_000,
    private val thresholdDb: Int = 5,
) {
    private val history = mutableMapOf<String, ArrayDeque<Pair<Long, Int>>>()

    /** Records the latest readings and returns the trend for every Beacon that has one. */
    fun update(readings: Map<String, Int>, nowMillis: Long): Map<String, SignalTrend> {
        history.keys.retainAll(readings.keys)
        return readings.mapValues { (id, rssi) ->
            val samples = history.getOrPut(id) { ArrayDeque() }
            samples.addLast(nowMillis to rssi)
            while (samples.size > 1 && nowMillis - samples.first().first > windowMillis) samples.removeFirst()
            val change = rssi - samples.first().second
            when {
                change >= thresholdDb -> SignalTrend.Closer
                change <= -thresholdDb -> SignalTrend.Farther
                else -> SignalTrend.Steady
            }
        }
    }
}

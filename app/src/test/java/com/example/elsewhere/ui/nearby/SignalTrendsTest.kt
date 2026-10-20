package com.example.elsewhere.ui.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SignalTrendsTest {

    @Test
    fun `a rising signal reads as getting closer, a falling one as farther`() {
        val trends = SignalTrends(windowMillis = 10_000, thresholdDb = 5)
        trends.update(mapOf("a" to -85, "b" to -60), nowMillis = 0)
        val result = trends.update(mapOf("a" to -72, "b" to -70), nowMillis = 4_000)

        assertEquals(SignalTrend.Closer, result["a"])
        assertEquals(SignalTrend.Farther, result["b"])
    }

    @Test
    fun `small wobbles stay steady`() {
        val trends = SignalTrends(thresholdDb = 5)
        trends.update(mapOf("a" to -70), nowMillis = 0)
        assertEquals(SignalTrend.Steady, trends.update(mapOf("a" to -67), nowMillis = 2_000)["a"])
    }

    @Test
    fun `only the recent window counts`() {
        val trends = SignalTrends(windowMillis = 10_000, thresholdDb = 5)
        trends.update(mapOf("a" to -90), nowMillis = 0)
        trends.update(mapOf("a" to -70), nowMillis = 5_000)
        // The -90 reading has aged out; -70 to -69 is steady.
        assertEquals(SignalTrend.Steady, trends.update(mapOf("a" to -69), nowMillis = 14_000)["a"])
    }

    @Test
    fun `beacons that leave are forgotten`() {
        val trends = SignalTrends(thresholdDb = 5)
        trends.update(mapOf("a" to -90), nowMillis = 0)
        trends.update(emptyMap(), nowMillis = 1_000)
        // Back later: no stale -90 to compare against.
        assertEquals(SignalTrend.Steady, trends.update(mapOf("a" to -60), nowMillis = 2_000)["a"])
        assertFalse(trends.update(emptyMap(), nowMillis = 3_000).containsKey("a"))
    }
}

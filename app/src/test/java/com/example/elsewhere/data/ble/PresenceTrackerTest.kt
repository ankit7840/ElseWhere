package com.example.elsewhere.data.ble

import com.example.elsewhere.data.ble.PresenceTracker.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresenceTrackerTest {

    @Test
    fun `out of range only after the grace period, and reported once`() {
        val tracker = PresenceTracker(graceMillis = 20_000)
        tracker.connected("g", nowMillis = 0)
        tracker.disconnected("g", nowMillis = 1_000)

        assertNull(tracker.expire("g", nowMillis = 10_000))
        assertEquals(Change.WentAway, tracker.expire("g", nowMillis = 21_000))
        assertNull(tracker.expire("g", nowMillis = 30_000))
        assertEquals(1_000L, tracker.awaySince("g"))
    }

    @Test
    fun `a quick reconnect is not reported at all`() {
        val tracker = PresenceTracker(graceMillis = 20_000)
        tracker.connected("g", nowMillis = 0)
        tracker.disconnected("g", nowMillis = 1_000)
        assertNull(tracker.connected("g", nowMillis = 4_000))

        // The check scheduled for the first drop finds them connected again.
        assertNull(tracker.expire("g", nowMillis = 21_000))
        assertNull(tracker.awaySince("g"))
    }

    @Test
    fun `coming back after being reported away is reported`() {
        val tracker = PresenceTracker(graceMillis = 20_000)
        tracker.connected("g", nowMillis = 0)
        tracker.disconnected("g", nowMillis = 1_000)
        tracker.expire("g", nowMillis = 21_000)

        assertEquals(Change.CameBack, tracker.connected("g", nowMillis = 60_000))
        assertNull(tracker.awaySince("g"))
    }

    @Test
    fun `stays in range while any connection is up`() {
        val tracker = PresenceTracker(graceMillis = 20_000)
        tracker.connected("g", nowMillis = 0)
        tracker.connected("g", nowMillis = 0)
        tracker.disconnected("g", nowMillis = 1_000)

        assertNull(tracker.expire("g", nowMillis = 30_000))
    }

    @Test
    fun `someone never connected is never reported`() {
        val tracker = PresenceTracker(graceMillis = 20_000)
        tracker.disconnected("g", nowMillis = 0)
        assertNull(tracker.expire("g", nowMillis = 30_000))
        assertNull(tracker.awaySince("g"))
    }
}

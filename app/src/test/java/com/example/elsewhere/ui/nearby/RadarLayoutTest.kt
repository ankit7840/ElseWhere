package com.example.elsewhere.ui.nearby

import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.Closeness
import com.example.elsewhere.domain.model.NearbyBeacon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarLayoutTest {

    @Test
    fun `beacons keep their slot while others come and go`() {
        val first = RadarLayout.assignSlots(emptyMap(), listOf("a", "b"))
        val second = RadarLayout.assignSlots(first, listOf("c", "b"))

        assertEquals(first["b"], second["b"])
        // "a" left, so "c" takes its freed slot.
        assertEquals(first["a"], second["c"])
    }

    @Test
    fun `only the closest five get a slot, each a different one`() {
        val slots = RadarLayout.assignSlots(emptyMap(), (1..7).map { "b$it" })

        assertEquals(setOf("b1", "b2", "b3", "b4", "b5"), slots.keys)
        assertEquals(RadarLayout.SLOT_COUNT, slots.values.toSet().size)
    }

    @Test
    fun `stronger signal sits closer to the center`() {
        val near = beacon(rssi = -55)
        val far = beacon(rssi = -90)
        assertTrue(RadarLayout.radiusFraction(near) < RadarLayout.radiusFraction(far))
        // Without RSSI (fake mode) it falls back to the closeness band.
        assertTrue(
            RadarLayout.radiusFraction(beacon(rssi = null, closeness = Closeness.VeryClose)) <
                RadarLayout.radiusFraction(beacon(rssi = null, closeness = Closeness.InThisArea)),
        )
    }

    @Test
    fun `glow peaks as the sweep crosses a node and fades behind it`() {
        assertEquals(1f, RadarLayout.sweepGlow(sweepDegrees = 90f, nodeDegrees = 90f), 0.001f)
        assertTrue(RadarLayout.sweepGlow(sweepDegrees = 120f, nodeDegrees = 90f) in 0.01f..0.99f)
        // Not yet reached, or long passed: dark. Also across the 0°/360° seam.
        assertEquals(0f, RadarLayout.sweepGlow(sweepDegrees = 80f, nodeDegrees = 90f), 0.001f)
        assertEquals(0f, RadarLayout.sweepGlow(sweepDegrees = 200f, nodeDegrees = 90f), 0.001f)
        assertEquals(1f, RadarLayout.sweepGlow(sweepDegrees = 270f, nodeDegrees = -90f), 0.001f)
    }

    private fun beacon(rssi: Int?, closeness: Closeness = Closeness.Nearby) = NearbyBeacon(
        id = "x",
        text = "Hi",
        category = BeaconCategory.Info,
        range = BeaconRange.Room,
        closeness = closeness,
        wavedByMe = false,
        rssi = rssi,
    )
}

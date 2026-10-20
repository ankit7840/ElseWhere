package com.example.elsewhere.ui.nearby

import com.example.elsewhere.domain.model.Closeness
import com.example.elsewhere.domain.model.NearbyBeacon

/**
 * Where Beacons sit on the Nearby radar.
 *
 * Bluetooth gives signal strength but no direction, so distance from the center is real (closer
 * means stronger signal) while the angle is only a stable slot. Five slots spaced 72° apart keep
 * nodes and their callouts from overlapping on a phone-width radar, and a Beacon keeps its slot
 * while it stays among the closest five so nodes don't jump when others come and go.
 */
object RadarLayout {
    const val SLOT_COUNT = 5

    // Screen angles in degrees: 0 is 3 o'clock, positive is clockwise (y grows downward).
    // Fill order spreads the first few Beacons: top, lower right, lower left, right, left.
    private val slotAngles = listOf(-90f, 54f, 126f, -18f, 198f)

    fun angleOf(slot: Int): Float = slotAngles[slot]

    /** True for slots in the top half; their callouts go above the node, the rest below. */
    fun isUpper(slot: Int): Boolean = kotlin.math.sin(Math.toRadians(angleOf(slot).toDouble())) < 0

    /**
     * Keeps existing slots for Beacons still among the closest [SLOT_COUNT], frees the rest, and
     * gives newcomers the free slots in fill order. [closestFirst] is the list Nearby shows.
     */
    fun assignSlots(previous: Map<String, Int>, closestFirst: List<String>): Map<String, Int> {
        val shown = closestFirst.take(SLOT_COUNT)
        val kept = previous.filterKeys { it in shown }
        val free = (0 until SLOT_COUNT).filterNot { it in kept.values }.toMutableList()
        val added = shown.filterNot { it in kept }.associateWith { free.removeAt(0) }
        return kept + added
    }

    /** Distance from the center as a fraction of the radar radius; stronger signal sits closer. */
    fun radiusFraction(beacon: NearbyBeacon): Float {
        val rssi = beacon.rssi ?: return when (beacon.closeness) {
            Closeness.VeryClose -> 0.36f
            Closeness.Nearby -> 0.62f
            Closeness.InThisArea -> 0.88f
        }
        val strength = ((rssi - WEAKEST_RSSI) / (STRONGEST_RSSI - WEAKEST_RSSI)).coerceIn(0f, 1f)
        return MAX_FRACTION - (MAX_FRACTION - MIN_FRACTION) * strength
    }

    /**
     * How brightly a node glows as the sweep passes: 1 right as the line crosses it, fading to 0
     * over the trailing [GLOW_TRAIL_DEGREES].
     */
    fun sweepGlow(sweepDegrees: Float, nodeDegrees: Float): Float {
        val behind = ((sweepDegrees - nodeDegrees) % 360f + 360f) % 360f
        return (1f - behind / GLOW_TRAIL_DEGREES).coerceIn(0f, 1f)
    }

    const val GLOW_TRAIL_DEGREES = 70f
    private const val STRONGEST_RSSI = -50f
    private const val WEAKEST_RSSI = -95f
    private const val MIN_FRACTION = 0.3f
    private const val MAX_FRACTION = 0.92f
}

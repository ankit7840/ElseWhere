package com.example.elsewhere.data

import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.LiveBeacon
import com.example.elsewhere.domain.model.NearbyBeacon
import kotlinx.coroutines.flow.StateFlow

interface BeaconRepository {
    /** The user's own Beacon while broadcasting, or null. */
    val liveBeacon: StateFlow<LiveBeacon?>

    /** Beacons in range, closest first (BCN-2). */
    val nearbyBeacons: StateFlow<List<NearbyBeacon>>

    /** Starts listening for Beacons in range. Needs Bluetooth permissions; safe to call repeatedly. */
    fun startScanning()

    fun stopScanning()

    /** @throws com.example.elsewhere.domain.model.BeaconException if this phone can't broadcast. */
    suspend fun goLive(draft: BeaconDraft): LiveBeacon

    /** Ends the broadcast early (BCN-6). It also ends on its own when time runs out. */
    suspend fun stop()

    /** One wave per Beacon (BCN-4); calling again takes it back. */
    suspend fun toggleWave(beaconId: String)

    suspend fun report(beaconId: String)
}

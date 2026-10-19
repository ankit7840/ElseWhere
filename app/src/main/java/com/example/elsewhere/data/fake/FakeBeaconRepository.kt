package com.example.elsewhere.data.fake

import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.di.ApplicationScope
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.Closeness
import com.example.elsewhere.domain.model.LiveBeacon
import com.example.elsewhere.domain.model.NearbyBeacon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * In-memory stand-in for the Bluetooth layer. Simulates receivers viewing and waving at the
 * user's live Beacon, and a fixed set of Beacons in range.
 */
@Singleton
class FakeBeaconRepository @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
) : BeaconRepository {

    private val _liveBeacon = MutableStateFlow<LiveBeacon?>(null)
    override val liveBeacon: StateFlow<LiveBeacon?> = _liveBeacon.asStateFlow()

    private val _nearbyBeacons = MutableStateFlow(sampleNearby)
    override val nearbyBeacons: StateFlow<List<NearbyBeacon>> = _nearbyBeacons.asStateFlow()

    private var broadcastJob: Job? = null

    override fun startScanning() = Unit

    override fun stopScanning() = Unit

    override suspend fun goLive(draft: BeaconDraft): LiveBeacon {
        require(draft.canGoLive) { "Beacon needs a message and a valid duration" }
        val now = System.currentTimeMillis()
        val beacon = LiveBeacon(
            id = UUID.randomUUID().toString(),
            text = draft.text.trim(),
            category = draft.category,
            range = draft.range,
            startedAtMillis = now,
            endsAtMillis = now + draft.durationMinutes * 60_000L,
            views = 0,
            waves = 0,
        )
        _liveBeacon.value = beacon
        broadcastJob?.cancel()
        broadcastJob = scope.launch { simulateAudience(beacon.endsAtMillis) }
        return beacon
    }

    override suspend fun stop() {
        broadcastJob?.cancel()
        broadcastJob = null
        _liveBeacon.value = null
    }

    override suspend fun toggleWave(beaconId: String) {
        _nearbyBeacons.update { list ->
            list.map { if (it.id == beaconId) it.copy(wavedByMe = !it.wavedByMe) else it }
        }
    }

    override suspend fun report(beaconId: String) {
        _nearbyBeacons.update { list -> list.filterNot { it.id == beaconId } }
    }

    private suspend fun simulateAudience(endsAtMillis: Long) {
        while (scope.isActive && System.currentTimeMillis() < endsAtMillis) {
            delay(Random.nextLong(2_000, 5_000))
            _liveBeacon.update { live ->
                live?.copy(
                    views = live.views + 1,
                    waves = live.waves + if (Random.nextInt(3) == 0) 1 else 0,
                )
            }
        }
        _liveBeacon.value = null
    }

    private companion object {
        val sampleNearby = listOf(
            NearbyBeacon(
                "b1", "Free chai at the Music Club stall till 6. Come say hi!",
                BeaconCategory.Event, BeaconRange.Room, Closeness.VeryClose, wavedByMe = false,
            ),
            NearbyBeacon(
                "b2", "Anyone have a spare phone charger (USB-C)? Back row, hall B.",
                BeaconCategory.Help, BeaconRange.Room, Closeness.Nearby, wavedByMe = false,
            ),
            NearbyBeacon(
                "b3", "Found a blue water bottle near the entrance. Left it at the help desk.",
                BeaconCategory.LostFound, BeaconRange.Room, Closeness.InThisArea, wavedByMe = false,
            ),
            NearbyBeacon(
                "b4", "Quiz starts in 15 min in the main hall. Teams of 2.",
                BeaconCategory.Info, BeaconRange.Room, Closeness.InThisArea, wavedByMe = false,
            ),
        )
    }
}

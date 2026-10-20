package com.example.elsewhere.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.NearbyBeacon
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class NearbyView(val label: String) { Radar("Radar"), List("List") }

data class NearbyUiState(
    /** Null means all categories. */
    val category: BeaconCategory? = null,
    val beacons: List<NearbyBeacon> = emptyList(),
    val view: NearbyView = NearbyView.Radar,
    val selectedId: String? = null,
    /** Beacons with a chat open, shown with a green dot. */
    val chatting: Set<String> = emptySet(),
    /** Radar slot per Beacon; only the closest few get one. See [RadarLayout]. */
    val radarSlots: Map<String, Int> = emptyMap(),
    /** Getting closer or farther, for Beacons with a signal reading. */
    val trends: Map<String, SignalTrend> = emptyMap(),
) {
    val selected: NearbyBeacon? get() = beacons.find { it.id == selectedId }
    val radarBeacons: List<NearbyBeacon> get() = beacons.filter { it.id in radarSlots }
    val offRadarCount: Int get() = beacons.size - radarSlots.size
}

@HiltViewModel
class NearbyViewModel @Inject constructor(
    private val beaconRepository: BeaconRepository,
) : ViewModel() {

    private val category = MutableStateFlow<BeaconCategory?>(null)
    private val view = MutableStateFlow(NearbyView.Radar)
    private val selectedId = MutableStateFlow<String?>(null)

    // Only touched inside the combine below, which runs one emission at a time.
    private var slots = emptyMap<String, Int>()
    private val signalTrends = SignalTrends()

    val uiState: StateFlow<NearbyUiState> = combine(
        beaconRepository.nearbyBeacons,
        category,
        view,
        selectedId,
        beaconRepository.openChats,
    ) { all, category, view, selectedId, openChats ->
        val beacons = if (category == null) all else all.filter { it.category == category }
        slots = RadarLayout.assignSlots(slots, beacons.map { it.id })
        // Track every Beacon, not just the filtered ones, so trends survive changing the filter.
        val readings = all.mapNotNull { beacon -> beacon.rssi?.let { beacon.id to it } }.toMap()
        val trends = signalTrends.update(readings, System.currentTimeMillis())
        NearbyUiState(
            category = category,
            beacons = beacons,
            view = view,
            selectedId = selectedId?.takeIf { id -> beacons.any { it.id == id } },
            chatting = openChats,
            radarSlots = slots,
            trends = trends,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NearbyUiState())

    fun startScanning() = beaconRepository.startScanning()

    fun stopScanning() = beaconRepository.stopScanning()

    fun selectCategory(selected: BeaconCategory?) {
        category.value = selected
    }

    fun selectView(selected: NearbyView) {
        view.value = selected
    }

    /** Tapping the selected node again clears the selection. */
    fun select(beaconId: String) {
        selectedId.value = if (selectedId.value == beaconId) null else beaconId
    }

    fun toggleWave(beaconId: String) {
        viewModelScope.launch { beaconRepository.toggleWave(beaconId) }
    }

    fun report(beaconId: String) {
        viewModelScope.launch { beaconRepository.report(beaconId) }
    }
}

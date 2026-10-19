package com.example.elsewhere.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.data.EchoRepository
import com.example.elsewhere.domain.model.Spot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MapUiState(
    val spots: List<Spot> = emptyList(),
    val selectedSpot: Spot? = null,
    val nearbyBeaconCount: Int = 0,
)

@HiltViewModel
class MapViewModel @Inject constructor(
    private val echoRepository: EchoRepository,
    beaconRepository: BeaconRepository,
) : ViewModel() {

    private val selectedSpotId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<MapUiState> = combine(
        echoRepository.spots,
        selectedSpotId,
        beaconRepository.nearbyBeacons,
    ) { spots, selectedId, beacons ->
        MapUiState(
            spots = spots,
            selectedSpot = spots.find { it.id == selectedId },
            nearbyBeaconCount = beacons.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapUiState())

    fun selectSpot(spotId: String?) {
        selectedSpotId.value = spotId
    }

    /** Stands in for the geofence firing until real location is wired up (ECH-7). */
    fun simulateArrival(spotId: String) {
        viewModelScope.launch { echoRepository.unlockSpot(spotId) }
    }
}

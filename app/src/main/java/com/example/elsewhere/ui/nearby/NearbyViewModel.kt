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

data class NearbyUiState(
    /** Null means all categories. */
    val category: BeaconCategory? = null,
    val beacons: List<NearbyBeacon> = emptyList(),
)

@HiltViewModel
class NearbyViewModel @Inject constructor(
    private val beaconRepository: BeaconRepository,
) : ViewModel() {

    private val category = MutableStateFlow<BeaconCategory?>(null)

    val uiState: StateFlow<NearbyUiState> = combine(beaconRepository.nearbyBeacons, category) { beacons, selected ->
        NearbyUiState(
            category = selected,
            beacons = if (selected == null) beacons else beacons.filter { it.category == selected },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NearbyUiState())

    fun startScanning() = beaconRepository.startScanning()

    fun stopScanning() = beaconRepository.stopScanning()

    fun selectCategory(selected: BeaconCategory?) {
        category.value = selected
    }

    fun toggleWave(beaconId: String) {
        viewModelScope.launch { beaconRepository.toggleWave(beaconId) }
    }

    fun report(beaconId: String) {
        viewModelScope.launch { beaconRepository.report(beaconId) }
    }
}

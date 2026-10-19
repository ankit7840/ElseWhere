package com.example.elsewhere.ui.beacon

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.domain.model.LiveBeacon
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LiveBeaconViewModel @Inject constructor(
    private val beaconRepository: BeaconRepository,
) : ViewModel() {

    val liveBeacon: StateFlow<LiveBeacon?> = beaconRepository.liveBeacon

    fun stop() {
        viewModelScope.launch { beaconRepository.stop() }
    }
}

package com.example.elsewhere.ui.create

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.data.EchoRepository
import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.BeaconException
import com.example.elsewhere.domain.model.EchoDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class CreateMode { Echo, Beacon }

data class CreateUiState(
    val mode: CreateMode = CreateMode.Echo,
    val echoDraft: EchoDraft = EchoDraft(),
    val beaconDraft: BeaconDraft = BeaconDraft(),
    val isSubmitting: Boolean = false,
    val isBeaconLive: Boolean = false,
    val beaconError: String? = null,
)

@HiltViewModel
class CreateViewModel @Inject constructor(
    private val echoRepository: EchoRepository,
    private val beaconRepository: BeaconRepository,
) : ViewModel() {

    private val form = MutableStateFlow(CreateUiState())

    val uiState: StateFlow<CreateUiState> = combine(form, beaconRepository.liveBeacon) { state, live ->
        state.copy(isBeaconLive = live != null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreateUiState())

    fun setMode(mode: CreateMode) = form.update { it.copy(mode = mode) }

    fun updateEcho(transform: (EchoDraft) -> EchoDraft) = form.update { it.copy(echoDraft = transform(it.echoDraft)) }

    fun updateBeacon(transform: (BeaconDraft) -> BeaconDraft) =
        form.update { it.copy(beaconDraft = transform(it.beaconDraft)) }

    // TODO: GPS accuracy and mock-location check (ECH-5), safe zones, content filter, rate limits.
    fun postEcho(onPosted: () -> Unit) {
        val draft = form.value.echoDraft
        if (!draft.canPost || form.value.isSubmitting) return
        form.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            echoRepository.post(draft)
            form.update { it.copy(isSubmitting = false, echoDraft = EchoDraft()) }
            onPosted()
        }
    }

    fun goLive(onLive: () -> Unit) {
        val draft = form.value.beaconDraft
        if (!draft.canGoLive || form.value.isSubmitting) return
        form.update { it.copy(isSubmitting = true, beaconError = null) }
        viewModelScope.launch {
            try {
                beaconRepository.goLive(draft)
                form.update { it.copy(isSubmitting = false, beaconDraft = BeaconDraft()) }
                onLive()
            } catch (e: BeaconException) {
                form.update { it.copy(isSubmitting = false, beaconError = e.message) }
            }
        }
    }
}

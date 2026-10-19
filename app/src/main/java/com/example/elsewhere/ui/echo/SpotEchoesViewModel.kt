package com.example.elsewhere.ui.echo

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.elsewhere.data.EchoRepository
import com.example.elsewhere.domain.model.Echo
import com.example.elsewhere.ui.navigation.SpotEchoesRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SpotEchoesUiState(
    val spotName: String? = null,
    val echoes: List<Echo> = emptyList(),
)

@HiltViewModel
class SpotEchoesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val echoRepository: EchoRepository,
) : ViewModel() {

    private val spotId = savedStateHandle.toRoute<SpotEchoesRoute>().spotId

    val uiState: StateFlow<SpotEchoesUiState> = combine(
        echoRepository.spot(spotId),
        echoRepository.echoesAt(spotId),
    ) { spot, echoes ->
        SpotEchoesUiState(spotName = spot?.name, echoes = echoes)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpotEchoesUiState())

    fun toggleResonate(echoId: String) = launch { echoRepository.toggleResonate(echoId) }

    fun toggleSave(echoId: String) = launch { echoRepository.toggleSave(echoId) }

    fun report(echoId: String) = launch { echoRepository.report(echoId) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

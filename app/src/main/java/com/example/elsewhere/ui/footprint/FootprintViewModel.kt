package com.example.elsewhere.ui.footprint

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.elsewhere.data.EchoRepository
import com.example.elsewhere.domain.model.Echo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FootprintUiState(
    val left: List<Echo> = emptyList(),
    val unlocked: List<Echo> = emptyList(),
)

@HiltViewModel
class FootprintViewModel @Inject constructor(
    private val echoRepository: EchoRepository,
) : ViewModel() {

    val uiState: StateFlow<FootprintUiState> = combine(
        echoRepository.myEchoes,
        echoRepository.unlockedEchoes,
    ) { mine, unlocked ->
        FootprintUiState(left = mine, unlocked = unlocked)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FootprintUiState())

    fun delete(echoId: String) = launch { echoRepository.delete(echoId) }

    fun toggleResonate(echoId: String) = launch { echoRepository.toggleResonate(echoId) }

    fun toggleSave(echoId: String) = launch { echoRepository.toggleSave(echoId) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

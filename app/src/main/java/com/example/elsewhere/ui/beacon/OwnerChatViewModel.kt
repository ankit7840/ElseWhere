package com.example.elsewhere.ui.beacon

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.elsewhere.background.BeaconNotifications
import com.example.elsewhere.background.ChatScreenTracker
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.domain.model.BeaconChat
import com.example.elsewhere.domain.model.BeaconException
import com.example.elsewhere.ui.navigation.OwnerChatRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OwnerChatUiState(
    val isLive: Boolean = true,
    /** Null once the chat is blocked or the Beacon ends. */
    val chat: BeaconChat? = null,
    val draft: String = "",
    val isSending: Boolean = false,
    val error: String? = null,
) {
    val canSend: Boolean get() = isLive && chat != null && !isSending
}

@HiltViewModel
class OwnerChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val beaconRepository: BeaconRepository,
    private val screens: ChatScreenTracker,
    private val notifications: BeaconNotifications,
) : ViewModel() {

    private val guestId = savedStateHandle.toRoute<OwnerChatRoute>().guestId
    private val screenKey = ChatScreenTracker.ownerKey(guestId)

    private val form = MutableStateFlow(OwnerChatUiState())

    val uiState: StateFlow<OwnerChatUiState> = combine(form, beaconRepository.liveBeacon) { form, live ->
        form.copy(isLive = live != null, chat = live?.chats?.find { it.guestId == guestId })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OwnerChatUiState())

    /** Called while the chat is on screen, so new lines don't count as unread. */
    fun markRead() = beaconRepository.markChatRead(guestId)

    fun onShown() {
        screens.onShown(screenKey)
        notifications.cancelMessages(screenKey)
    }

    fun onHidden() = screens.onHidden(screenKey)

    fun block() = beaconRepository.blockGuest(guestId)

    fun updateDraft(text: String) {
        form.update { it.copy(draft = text, error = null) }
    }

    fun send() {
        val text = form.value.draft.trim()
        if (text.isEmpty() || form.value.isSending) return
        form.update { it.copy(isSending = true, error = null) }
        viewModelScope.launch {
            try {
                beaconRepository.replyAsOwner(guestId, text)
                form.update { it.copy(draft = "", isSending = false) }
            } catch (e: BeaconException) {
                form.update { it.copy(isSending = false, error = e.message) }
            }
        }
    }
}

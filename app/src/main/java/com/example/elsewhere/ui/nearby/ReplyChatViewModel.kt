package com.example.elsewhere.ui.nearby

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.elsewhere.background.BeaconNotifications
import com.example.elsewhere.background.ChatScreenTracker
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.domain.model.BeaconException
import com.example.elsewhere.domain.model.ChatStatus
import com.example.elsewhere.domain.model.NearbyBeacon
import com.example.elsewhere.domain.model.ReplyChat
import com.example.elsewhere.ui.navigation.ReplyChatRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ReplyChatUiState(
    /** The Beacon as last seen; kept when it drops out of range. */
    val beacon: NearbyBeacon? = null,
    val chat: ReplyChat = ReplyChat(),
    val draft: String = "",
    val isSending: Boolean = false,
    val error: String? = null,
) {
    val canSend: Boolean get() = chat.status == ChatStatus.Connected && !isSending
}

@HiltViewModel
class ReplyChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val beaconRepository: BeaconRepository,
    private val screens: ChatScreenTracker,
    private val notifications: BeaconNotifications,
) : ViewModel() {

    private val beaconId = savedStateHandle.toRoute<ReplyChatRoute>().beaconId
    private val screenKey = ChatScreenTracker.replyKey(beaconId)

    private val form = MutableStateFlow(ReplyChatUiState())

    private val lastSeenBeacon = beaconRepository.nearbyBeacons.scan(null as NearbyBeacon?) { last, list ->
        list.find { it.id == beaconId } ?: last
    }

    val uiState: StateFlow<ReplyChatUiState> = combine(
        form,
        lastSeenBeacon,
        beaconRepository.replyChat(beaconId),
    ) { form, beacon, chat ->
        form.copy(beacon = beacon, chat = chat)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReplyChatUiState())

    init {
        beaconRepository.openChat(beaconId)
    }

    fun onShown() {
        screens.onShown(screenKey)
        notifications.cancelMessages(screenKey)
    }

    fun onHidden() = screens.onHidden(screenKey)

    fun reconnect() = beaconRepository.openChat(beaconId)

    /** Ends the chat; it no longer runs in the background. */
    fun leave() = beaconRepository.closeChat(beaconId)

    fun updateDraft(text: String) {
        form.update { it.copy(draft = text, error = null) }
    }

    fun send() {
        val text = form.value.draft.trim()
        if (text.isEmpty() || form.value.isSending) return
        form.update { it.copy(isSending = true, error = null) }
        viewModelScope.launch {
            try {
                beaconRepository.sendReply(beaconId, text)
                form.update { it.copy(draft = "", isSending = false) }
            } catch (e: BeaconException) {
                form.update { it.copy(isSending = false, error = e.message) }
            }
        }
    }

    override fun onCleared() {
        // Only a chat the user took part in stays open in the background after the screen goes.
        if (uiState.value.chat.messages.none { it.fromMe }) beaconRepository.closeChat(beaconId)
    }
}

package com.example.elsewhere.ui.nearby

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.domain.model.ChatStatus
import com.example.elsewhere.domain.model.NearbyBeacon
import com.example.elsewhere.ui.components.ChatInput
import com.example.elsewhere.ui.components.ChatMessages
import com.example.elsewhere.ui.components.OutOfRangeBanner
import com.example.elsewhere.ui.components.clockTime
import com.example.elsewhere.ui.permissions.BluetoothGate
import com.example.elsewhere.ui.permissions.RequestNotificationPermission
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplyChatScreen(
    onBack: () -> Unit,
    viewModel: ReplyChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = Ground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Private chat")
                        val awaySince = state.chat.ownerOutOfRangeSinceMillis
                        Text(
                            if (awaySince != null) {
                                "Owner out of range since ${clockTime(awaySince)}"
                            } else {
                                statusLabel(state.chat.status, state.hasPending)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MutedText,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.chat.status == ChatStatus.Closed) {
                        TextButton(onClick = viewModel::reconnect) { Text("Reconnect", color = BeaconTeal) }
                    } else {
                        TextButton(
                            onClick = {
                                viewModel.leave()
                                onBack()
                            },
                        ) { Text("Leave", color = MutedText) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ground),
            )
        },
        bottomBar = {
            Column {
                if (state.chat.ownerOutOfRangeSinceMillis != null) {
                    OutOfRangeBanner(
                        "The Beacon owner has gone out of range, or their Beacon ended. " +
                            "Messages you send wait and go out if they come back.",
                    )
                }
                // Sending always works: out of range, the line waits in the outbox.
                ChatInput(
                    value = state.draft,
                    onValueChange = viewModel::updateDraft,
                    canSend = true,
                    onSend = viewModel::send,
                )
            }
        },
    ) { padding ->
        RequestNotificationPermission()
        LifecycleResumeEffect(viewModel) {
            viewModel.onShown()
            onPauseOrDispose { viewModel.onHidden() }
        }
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            BluetoothGate(explanation = "Elsewhere uses Bluetooth to chat with people right around you.") {
                ChatMessages(
                    messages = state.chat.messages,
                    modifier = Modifier.fillMaxSize(),
                    onDeletePending = viewModel::deletePending,
                    header = { BeaconHeader(state.beacon, hasMessages = state.chat.messages.isNotEmpty()) },
                )
            }
        }
    }
}

@Composable
private fun BeaconHeader(beacon: NearbyBeacon?, hasMessages: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        if (beacon != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Surface, RoundedCornerShape(20.dp))
                    .border(1.dp, BeaconTeal.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(beacon.category.label, style = MaterialTheme.typography.labelMedium, color = BeaconTeal)
                Text(beacon.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (!hasMessages) {
            Text(
                "Only the person who sent this Beacon sees your replies. Neither of you sees who the other is.",
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
            )
        }
    }
}

private fun statusLabel(status: ChatStatus, hasPending: Boolean): String = when (status) {
    ChatStatus.Connecting -> "Connecting…"
    ChatStatus.Connected -> "Connected over Bluetooth"
    ChatStatus.OutOfRange ->
        if (hasPending) "Out of range. Pending messages send when you're close again." else "Out of range. Move closer to reconnect."
    ChatStatus.Closed ->
        if (hasPending) "Paused. Pending messages send when the Beacon is nearby." else "Chat ended"
}

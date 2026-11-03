package com.example.elsewhere.ui.beacon

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.ui.components.ChatInput
import com.example.elsewhere.ui.components.ChatMessages
import com.example.elsewhere.ui.components.EmptyState
import com.example.elsewhere.ui.components.OutOfRangeBanner
import com.example.elsewhere.ui.components.clockTime
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.MutedText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerChatScreen(
    onBack: () -> Unit,
    viewModel: OwnerChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmBlock by remember { mutableStateOf(false) }
    val chat = state.chat

    LifecycleResumeEffect(viewModel) {
        viewModel.onShown()
        onPauseOrDispose { viewModel.onHidden() }
    }
    LaunchedEffect(chat?.messages?.size) {
        if (chat != null && chat.unread > 0) viewModel.markRead()
    }

    Scaffold(
        containerColor = Ground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(chat?.label ?: "Chat")
                        if (chat != null) {
                            val since = chat.outOfRangeSinceMillis
                            Text(
                                if (since == null) "Nearby" else "Out of range since ${clockTime(since)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MutedText,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (chat != null) {
                        IconButton(onClick = { confirmBlock = true }) {
                            Icon(Icons.Outlined.Block, contentDescription = "Block", tint = MutedText)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ground),
            )
        },
        bottomBar = {
            if (chat != null) {
                Column {
                    if (!chat.inRange) {
                        OutOfRangeBanner(
                            "${chat.label} has gone out of range, or closed the chat. " +
                                "Your replies wait here and reach them if they come back.",
                        )
                    }
                    ChatInput(
                        value = state.draft,
                        onValueChange = viewModel::updateDraft,
                        canSend = state.canSend,
                        onSend = viewModel::send,
                        error = state.error,
                    )
                }
            }
        },
    ) { padding ->
        if (chat == null) {
            EmptyState(
                title = if (state.isLive) "Chat closed" else "Broadcast ended",
                body = if (state.isLive) "You blocked this person." else "Chats end with your Beacon.",
                modifier = Modifier.padding(padding),
            )
        } else {
            ChatMessages(
                messages = chat.messages,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                header = {
                    Text(
                        "Only you see this chat. ${chat.label} doesn't know who you are.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                },
            )
        }
    }

    if (confirmBlock) {
        AlertDialog(
            onDismissRequest = { confirmBlock = false },
            title = { Text("Block ${chat?.label ?: "this person"}?") },
            text = { Text("Their messages are removed and they can't reply to this Beacon again.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmBlock = false
                        viewModel.block()
                        onBack()
                    },
                ) { Text("Block") }
            },
            dismissButton = { TextButton(onClick = { confirmBlock = false }) { Text("Cancel") } },
        )
    }
}

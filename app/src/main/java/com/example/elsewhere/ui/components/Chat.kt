package com.example.elsewhere.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.elsewhere.domain.model.ChatMessage
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface

/** A private Beacon chat: messages oldest first, with [header] above them. */
@Composable
fun ChatMessages(
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val listState = rememberLazyListState()
    // Keep the newest message in view as lines arrive. The header is item 0.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size)
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { header() }
        items(messages, key = { it.seq }) { ChatBubble(it) }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (message.fromMe) Alignment.CenterEnd else Alignment.CenterStart) {
        val shape = RoundedCornerShape(18.dp)
        Text(
            message.text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (message.fromMe) Ground else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .then(
                    if (message.fromMe) {
                        Modifier.background(BeaconTeal, shape)
                    } else {
                        Modifier.background(Surface, shape).border(1.dp, Line, shape)
                    },
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun ChatInput(
    value: String,
    onValueChange: (String) -> Unit,
    canSend: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    placeholder: String = "Reply privately…",
) {
    Column(
        modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = value,
                onValueChange = { onValueChange(it.take(ChatMessage.MAX_TEXT_LENGTH)) },
                placeholder = { Text(placeholder, color = MutedText) },
                maxLines = 4,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onSend, enabled = canSend && value.isNotBlank()) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send", tint = if (canSend) BeaconTeal else MutedText)
            }
        }
    }
}

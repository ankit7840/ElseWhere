package com.example.elsewhere.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.elsewhere.domain.model.ChatMessage
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface
import java.util.Date

/**
 * A private Beacon chat: messages oldest first, with [header] above them. With
 * [onDeletePending], the user's own lines show Pending or Delivered and pending ones can be deleted.
 */
@Composable
fun ChatMessages(
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier,
    onDeletePending: ((pendingId: Int) -> Unit)? = null,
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
        items(messages, key = { it.key }) { message ->
            ChatBubble(
                message = message,
                showDelivery = onDeletePending != null,
                onDelete = { message.pendingId?.let { onDeletePending?.invoke(it) } },
            )
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage, showDelivery: Boolean, onDelete: () -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.fromMe) Alignment.End else Alignment.Start,
    ) {
        val shape = RoundedCornerShape(18.dp)
        Text(
            message.text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (message.fromMe) Ground else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .alpha(if (message.isPending) 0.6f else 1f)
                .then(
                    if (message.fromMe) {
                        Modifier.background(BeaconTeal, shape)
                    } else {
                        Modifier.background(Surface, shape).border(1.dp, Line, shape)
                    },
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
        if (showDelivery && message.fromMe) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (message.isPending) "Pending" else "Delivered",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedText,
                )
                if (message.isPending) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", style = MaterialTheme.typography.labelSmall, color = MutedText)
                    }
                }
            }
        }
    }
}

/** Shown above the input while the other person is out of Bluetooth range. */
@Composable
fun OutOfRangeBanner(text: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .background(Surface, RoundedCornerShape(12.dp))
            .border(1.dp, Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(Icons.Outlined.BluetoothDisabled, contentDescription = null, tint = MutedText)
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** A short wall-clock time like "5:40 PM", in the phone's 12/24-hour setting. */
@Composable
fun clockTime(millis: Long): String {
    val context = LocalContext.current
    return remember(millis) { DateFormat.getTimeFormat(context).format(Date(millis)) }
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

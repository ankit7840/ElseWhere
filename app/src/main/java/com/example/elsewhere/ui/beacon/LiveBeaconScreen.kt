package com.example.elsewhere.ui.beacon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.domain.model.BeaconChat
import com.example.elsewhere.domain.model.LiveBeacon
import com.example.elsewhere.ui.components.EmptyState
import com.example.elsewhere.ui.components.clockTime
import com.example.elsewhere.ui.permissions.RequestNotificationPermission
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.Danger
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.OnlineGreen
import com.example.elsewhere.ui.theme.Surface
import kotlinx.coroutines.delay

@Composable
fun LiveBeaconScreen(
    onBack: () -> Unit,
    onOpenChat: (guestId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LiveBeaconViewModel = hiltViewModel(),
) {
    val beacon by viewModel.liveBeacon.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
        }
        val live = beacon
        if (live == null) {
            EmptyState("Broadcast ended", "Your Beacon is no longer visible to anyone nearby.")
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        } else {
            RequestNotificationPermission()
            LiveContent(live, onStop = viewModel::stop, onOpenChat = onOpenChat)
        }
    }
}

@Composable
private fun LiveContent(beacon: LiveBeacon, onStop: () -> Unit, onOpenChat: (guestId: String) -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(beacon.id) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("● Live", style = MaterialTheme.typography.labelLarge, color = BeaconTeal)
        Text(formatRemaining(beacon.endsAtMillis - now), style = MaterialTheme.typography.displaySmall)
        Text(
            "${beacon.category.label} · ${beacon.range.label} (~${beacon.range.approxMeters} m)",
            style = MaterialTheme.typography.bodyMedium,
            color = MutedText,
        )
        Text(
            beacon.text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .background(Surface, RoundedCornerShape(20.dp))
                .border(1.dp, BeaconTeal.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .padding(20.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Views", beacon.views, Modifier.weight(1f))
            Stat("Waves", beacon.waves, Modifier.weight(1f))
        }
        Replies(beacon.chats, onOpenChat)
        Text(
            "Stays live with the screen off or in another app, until it ends or you stop it. Nobody can see who you are.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onStop,
            colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Ground),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text("Stop broadcasting")
        }
    }
}

@Composable
private fun Replies(chats: List<BeaconChat>, onOpenChat: (guestId: String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Replies", style = MaterialTheme.typography.titleMedium)
        if (chats.isEmpty()) {
            Text(
                "People nearby can reply to you privately. Their chats show up here.",
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
            )
        }
        chats.forEach { chat ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Surface)
                    .border(1.dp, Line, RoundedCornerShape(16.dp))
                    .clickable { onOpenChat(chat.guestId) }
                    .padding(16.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Green while their phone is connected, grey once they've left range.
                        Box(
                            Modifier
                                .padding(end = 8.dp)
                                .size(8.dp)
                                .background(if (chat.inRange) OnlineGreen else MutedText, CircleShape),
                        )
                        Text(chat.label, style = MaterialTheme.typography.labelLarge)
                        chat.outOfRangeSinceMillis?.let { since ->
                            Text(
                                " · Out of range · ${clockTime(since)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MutedText,
                            )
                        }
                    }
                    Text(
                        chat.messages.lastOrNull()?.let { if (it.fromMe) "You: ${it.text}" else it.text }.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (chat.unread > 0) {
                    Text(
                        chat.unread.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Ground,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .background(BeaconTeal, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Surface, RoundedCornerShape(16.dp))
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(value.toString(), style = MaterialTheme.typography.headlineMedium, color = BeaconTeal)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MutedText)
    }
}

private fun formatRemaining(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d left".format(hours, minutes, seconds)
    } else {
        "%d:%02d left".format(minutes, seconds)
    }
}

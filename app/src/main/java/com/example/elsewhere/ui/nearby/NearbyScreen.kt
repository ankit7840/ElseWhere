package com.example.elsewhere.ui.nearby

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.WavingHand
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.BuildConfig
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.NearbyBeacon
import com.example.elsewhere.ui.components.ChoiceChips
import com.example.elsewhere.ui.components.EmptyState
import com.example.elsewhere.ui.components.MissionHeader
import com.example.elsewhere.ui.components.ReportDialog
import com.example.elsewhere.ui.permissions.BluetoothGate
import com.example.elsewhere.ui.permissions.LanGate
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface

@Composable
fun NearbyScreen(
    onReply: (beaconId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NearbyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            MissionHeader(
                title = "Nearby",
                subtitle = "SCAN SIGNALS · FIND CREWMATES",
                accent = BeaconTeal,
                trailing = {
                    ChoiceChips(
                        options = NearbyView.entries,
                        selected = state.view,
                        label = NearbyView::label,
                        onSelect = viewModel::selectView,
                        accent = BeaconTeal,
                    )
                },
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (BuildConfig.LAN_BEACONS) "Beacons from people on this Wi-Fi network."
                    else "Beacons from people within Bluetooth range.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedText,
                )
            }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (BuildConfig.LAN_BEACONS) {
                LanGate(explanation = "Elsewhere uses Wi-Fi to find Beacons from people on this network.") {
                    NearbyLanContent(viewModel, state, onReply)
                }
            } else {
                BluetoothGate(explanation = "Elsewhere uses Bluetooth to find Beacons from people right around you.") {
                    NearbyLanContent(viewModel, state, onReply)
                }
            }
        }
    }
}

@Composable
private fun NearbyLanContent(
    viewModel: NearbyViewModel,
    state: NearbyUiState,
    onReply: (String) -> Unit,
) {
    LifecycleStartEffect(viewModel) {
        viewModel.startScanning()
        onStopOrDispose { viewModel.stopScanning() }
    }
    NearbyContent(state, viewModel, onReply)
}

@Composable
private fun NearbyContent(state: NearbyUiState, viewModel: NearbyViewModel, onReply: (beaconId: String) -> Unit) {
    var reportingId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            // One line that scrolls sideways, so the radar starts higher up the screen.
            ChoiceChips(
                options = listOf<BeaconCategory?>(null) + BeaconCategory.entries,
                selected = state.category,
                label = { it?.label ?: "All" },
                onSelect = viewModel::selectCategory,
                accent = BeaconTeal,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            )
        }
        when (state.view) {
            NearbyView.Radar -> {
                item(key = "radar") {
                    BeaconRadar(
                        beacons = state.radarBeacons,
                        slots = state.radarSlots,
                        chatting = state.chatting,
                        selectedId = state.selectedId,
                        onSelect = viewModel::select,
                        trends = state.trends,
                    )
                }
                item(key = "hint") { RadarHint(state) }
                state.selected?.let { beacon ->
                    item(key = "selected-${beacon.id}") {
                        BeaconCard(
                            beacon = beacon,
                            trend = state.trends[beacon.id] ?: SignalTrend.Steady,
                            onWave = { viewModel.toggleWave(beacon.id) },
                            onReply = { onReply(beacon.id) },
                            onReport = { reportingId = beacon.id },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
            NearbyView.List -> {
                if (state.beacons.isEmpty()) {
                    item { EmptyState("Listening for Beacons…", "When someone nearby goes live, it shows up here.") }
                }
                items(state.beacons, key = { it.id }) { beacon ->
                    BeaconCard(
                        beacon = beacon,
                        trend = state.trends[beacon.id] ?: SignalTrend.Steady,
                        onWave = { viewModel.toggleWave(beacon.id) },
                        onReply = { onReply(beacon.id) },
                        onReport = { reportingId = beacon.id },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    reportingId?.let { id ->
        ReportDialog(
            onConfirm = {
                viewModel.report(id)
                reportingId = null
            },
            onDismiss = { reportingId = null },
        )
    }
}

@Composable
private fun RadarHint(state: NearbyUiState) {
    val (title, body) = when {
        state.beacons.isEmpty() -> "Listening for Beacons…" to "When someone nearby goes live, it appears on the radar."
        state.selected == null -> "Tap a Beacon to read it" to "↑ means you're getting closer. A green dot means you're chatting."
        else -> return
    }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MutedText, textAlign = TextAlign.Center)
        // Bluetooth gives signal strength only, so say plainly what the radar can't show.
        Text(
            "Closer to the center means a stronger signal. Position around the circle isn't direction.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
            textAlign = TextAlign.Center,
        )
        if (state.offRadarCount > 0) {
            Text(
                "+${state.offRadarCount} more further away. See them in List.",
                style = MaterialTheme.typography.bodySmall,
                color = BeaconTeal,
            )
        }
    }
}

@Composable
private fun BeaconCard(
    beacon: NearbyBeacon,
    trend: SignalTrend,
    onWave: () -> Unit,
    onReply: () -> Unit,
    onReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Surface, RoundedCornerShape(20.dp))
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(beacon.category.icon, contentDescription = null, tint = BeaconTeal, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(beacon.category.label, style = MaterialTheme.typography.labelMedium, color = BeaconTeal)
            Text(" · ${beacon.closeness.label}", style = MaterialTheme.typography.labelMedium, color = MutedText)
            if (trend != SignalTrend.Steady) {
                Spacer(Modifier.width(8.dp))
                TrendArrow(trend)
                Text(
                    " ${trend.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (trend == SignalTrend.Closer) BeaconTeal else MutedText,
                )
            }
        }
        Text(beacon.text, style = MaterialTheme.typography.bodyLarge)
        if (BuildConfig.DEBUG && beacon.rssi != null) {
            Text(
                "Debug: ${beacon.rssi} dBm · sent as ${beacon.range.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (beacon.wavedByMe) {
                Button(
                    onClick = onWave,
                    colors = ButtonDefaults.buttonColors(containerColor = BeaconTeal, contentColor = Ground),
                ) {
                    Icon(Icons.Outlined.WavingHand, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Waved")
                }
            } else {
                OutlinedButton(onClick = onWave) {
                    Icon(Icons.Outlined.WavingHand, contentDescription = null, tint = BeaconTeal)
                    Spacer(Modifier.width(8.dp))
                    Text("Wave", color = BeaconTeal)
                }
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onReply) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, tint = BeaconTeal)
                Spacer(Modifier.width(8.dp))
                Text("Reply", color = BeaconTeal)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onReport) {
                Icon(Icons.Outlined.Flag, contentDescription = "Report", tint = MutedText)
            }
        }
    }
}

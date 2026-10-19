package com.example.elsewhere.ui.nearby

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.BuildConfig
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.NearbyBeacon
import com.example.elsewhere.ui.components.ChoiceChips
import com.example.elsewhere.ui.components.EmptyState
import com.example.elsewhere.ui.components.ReportDialog
import com.example.elsewhere.ui.permissions.BluetoothGate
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
    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
            Text("Nearby", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Beacons from people within Bluetooth range, closest first.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedText,
            )
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            BluetoothGate(explanation = "Elsewhere uses Bluetooth to find Beacons from people right around you.") {
                // Scan only while this screen is visible, to save battery.
                LifecycleStartEffect(viewModel) {
                    viewModel.startScanning()
                    onStopOrDispose { viewModel.stopScanning() }
                }
                BeaconList(viewModel, onReply)
            }
        }
    }
}

@Composable
private fun BeaconList(viewModel: NearbyViewModel, onReply: (beaconId: String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var reportingId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ChoiceChips(
                options = listOf<BeaconCategory?>(null) + BeaconCategory.entries,
                selected = state.category,
                label = { it?.label ?: "All" },
                onSelect = viewModel::selectCategory,
                accent = BeaconTeal,
            )
        }
        if (state.beacons.isEmpty()) {
            item { EmptyState("Listening for Beacons…", "When someone nearby goes live, it shows up here.") }
        }
        items(state.beacons, key = { it.id }) { beacon ->
            BeaconCard(
                beacon = beacon,
                onWave = { viewModel.toggleWave(beacon.id) },
                onReply = { onReply(beacon.id) },
                onReport = { reportingId = beacon.id },
            )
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
private fun BeaconCard(beacon: NearbyBeacon, onWave: () -> Unit, onReply: () -> Unit, onReport: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface, RoundedCornerShape(20.dp))
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(beacon.category.label, style = MaterialTheme.typography.labelMedium, color = BeaconTeal)
            Text(" · ${beacon.closeness.label}", style = MaterialTheme.typography.labelMedium, color = MutedText)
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

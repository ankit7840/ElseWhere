package com.example.elsewhere.ui.create

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.domain.model.Audience
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.EchoDraft
import com.example.elsewhere.domain.model.EchoRadius
import com.example.elsewhere.ui.components.ChoiceChips
import com.example.elsewhere.ui.components.EchoPhoto
import com.example.elsewhere.ui.components.MissionHeader
import com.example.elsewhere.ui.permissions.BluetoothGate
import com.example.elsewhere.ui.permissions.LanGate
import com.example.elsewhere.BuildConfig
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.EchoAmber
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface

@Composable
fun CreateScreen(
    onEchoPosted: () -> Unit,
    onBeaconLive: () -> Unit,
    onOpenLiveBeacon: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreateViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MissionHeader(
            title = "Create",
            subtitle = "CHOOSE YOUR TASK",
            accent = if (state.mode == CreateMode.Echo) EchoAmber else BeaconTeal,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            CreateMode.entries.forEachIndexed { index, mode ->
                val accent = if (mode == CreateMode.Echo) EchoAmber else BeaconTeal
                SegmentedButton(
                    selected = state.mode == mode,
                    onClick = { viewModel.setMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, CreateMode.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = accent,
                        activeContentColor = Ground,
                        inactiveContainerColor = Surface,
                    ),
                ) {
                    Text(mode.name)
                }
            }
        }

        when (state.mode) {
            CreateMode.Echo -> EchoForm(
                draft = state.echoDraft,
                isSubmitting = state.isSubmitting,
                onChange = viewModel::updateEcho,
                onPost = { viewModel.postEcho(onEchoPosted) },
            )
            CreateMode.Beacon -> if (BuildConfig.LAN_BEACONS) {
                LanGate(explanation = "Elsewhere uses this Wi-Fi network to send your Beacon to nearby phones.") {
                    BeaconCreateContent(state, viewModel, onOpenLiveBeacon, onBeaconLive)
                }
            } else {
                BluetoothGate(
                    explanation = "Elsewhere uses Bluetooth to send your Beacon to phones right around you.",
                ) {
                    BeaconCreateContent(state, viewModel, onOpenLiveBeacon, onBeaconLive)
                }
            }
        }
    }
}

@Composable
private fun BeaconCreateContent(
    state: CreateUiState,
    viewModel: CreateViewModel,
    onOpenLiveBeacon: () -> Unit,
    onBeaconLive: () -> Unit,
) {
    if (state.isBeaconLive) {
        AlreadyLive(onOpenLiveBeacon)
    } else {
        BeaconForm(
            draft = state.beaconDraft,
            isSubmitting = state.isSubmitting,
            error = state.beaconError,
            onChange = viewModel::updateBeacon,
            onGoLive = { viewModel.goLive(onBeaconLive) },
        )
    }
}

@Composable
private fun EchoForm(
    draft: EchoDraft,
    isSubmitting: Boolean,
    onChange: ((EchoDraft) -> EchoDraft) -> Unit,
    onPost: () -> Unit,
) {
    // The system photo picker needs no storage permission.
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onChange { it.copy(photoUri = uri.toString()) }
    }

    Text(
        "Leave a thought here. Anyone who stands in this spot later can read it. It's anonymous and stays until you delete it.",
        style = MaterialTheme.typography.bodyMedium,
        color = MutedText,
    )
    OutlinedTextField(
        value = draft.text,
        onValueChange = { text -> onChange { it.copy(text = text.take(EchoDraft.MAX_TEXT_LENGTH)) } },
        label = { Text("What happened here?") },
        supportingText = { Text("${draft.text.length} / ${EchoDraft.MAX_TEXT_LENGTH}") },
        minLines = 4,
        modifier = Modifier.fillMaxWidth(),
    )

    val photo = draft.photoUri
    if (photo != null) {
        Box {
            EchoPhoto(photo)
            IconButton(
                onClick = { onChange { it.copy(photoUri = null) } },
                colors = IconButtonDefaults.iconButtonColors(containerColor = Ground.copy(alpha = 0.7f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Remove photo")
            }
        }
    } else {
        // TODO: compress to 1 MB or less before upload (ECH-1).
        OutlinedButton(
            onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null)
            Spacer(Modifier.padding(4.dp))
            Text("Add a photo")
        }
    }

    OutlinedTextField(
        value = draft.spotName,
        onValueChange = { name -> onChange { it.copy(spotName = name.take(EchoDraft.MAX_SPOT_NAME_LENGTH)) } },
        label = { Text("Name this spot (optional)") },
        supportingText = { Text("${draft.spotName.length} / ${EchoDraft.MAX_SPOT_NAME_LENGTH}") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )

    FieldLabel("Unlock radius")
    ChoiceChips(
        options = EchoRadius.entries,
        selected = draft.radius,
        label = { "${it.meters} m" },
        onSelect = { radius -> onChange { it.copy(radius = radius) } },
        accent = EchoAmber,
    )

    FieldLabel("Who can unlock it")
    ChoiceChips(
        options = Audience.entries,
        selected = draft.audience,
        label = Audience::label,
        onSelect = { audience -> onChange { it.copy(audience = audience) } },
        accent = EchoAmber,
    )

    SubmitButton(
        text = "Post Echo",
        enabled = draft.canPost && !isSubmitting,
        accent = EchoAmber,
        onClick = onPost,
    )
    if (!draft.hasContent) {
        Text("Add some text or a photo to post.", style = MaterialTheme.typography.bodySmall, color = MutedText)
    }
}

@Composable
private fun BeaconForm(
    draft: BeaconDraft,
    isSubmitting: Boolean,
    error: String?,
    onChange: ((BeaconDraft) -> BeaconDraft) -> Unit,
    onGoLive: () -> Unit,
) {
    Text(
        "Broadcast to people around you over Bluetooth. No internet needed. It's anonymous and ends when you stop.",
        style = MaterialTheme.typography.bodyMedium,
        color = MutedText,
    )
    OutlinedTextField(
        value = draft.text,
        onValueChange = { text -> onChange { it.copy(text = text.take(BeaconDraft.MAX_TEXT_LENGTH)) } },
        label = { Text("Your message") },
        supportingText = { Text("${draft.text.length} / ${BeaconDraft.MAX_TEXT_LENGTH}") },
        minLines = 3,
        modifier = Modifier.fillMaxWidth(),
    )

    FieldLabel("Category")
    ChoiceChips(
        options = BeaconCategory.entries,
        selected = draft.category,
        label = BeaconCategory::label,
        onSelect = { category -> onChange { it.copy(category = category) } },
        accent = BeaconTeal,
    )

    FieldLabel("Range")
    ChoiceChips(
        options = BeaconRange.entries,
        selected = draft.range,
        label = { "${it.label} · ~${it.approxMeters} m" },
        onSelect = { range -> onChange { it.copy(range = range) } },
        accent = BeaconTeal,
    )

    FieldLabel("Stay live for")
    ChoiceChips(
        options = BeaconDraft.DURATION_OPTIONS_MINUTES,
        selected = draft.durationMinutes,
        label = ::formatDuration,
        onSelect = { minutes -> onChange { it.copy(durationMinutes = minutes) } },
        accent = BeaconTeal,
    )

    SubmitButton(
        text = "Go live",
        enabled = draft.canGoLive && !isSubmitting,
        accent = BeaconTeal,
        onClick = onGoLive,
    )
    if (error != null) {
        Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun AlreadyLive(onOpen: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface, RoundedCornerShape(20.dp))
            .border(1.dp, BeaconTeal, RoundedCornerShape(20.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Your Beacon is live", style = MaterialTheme.typography.titleLarge, color = BeaconTeal)
        Text(
            "You can send one Beacon at a time. Stop it to start a new one.",
            style = MaterialTheme.typography.bodyMedium,
            color = MutedText,
        )
        SubmitButton(text = "Open live Beacon", enabled = true, accent = BeaconTeal, onClick = onOpen)
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun SubmitButton(text: String, enabled: Boolean, accent: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = Ground,
            disabledContainerColor = Line,
            disabledContentColor = MutedText,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Text(text)
    }
}

internal fun formatDuration(minutes: Int): String =
    if (minutes < 60) "$minutes min" else "${minutes / 60} h"

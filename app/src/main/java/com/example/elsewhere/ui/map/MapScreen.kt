package com.example.elsewhere.ui.map

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.domain.model.Spot
import com.example.elsewhere.ui.components.rememberReduceMotion
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.EchoAmber
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface
import com.example.elsewhere.ui.theme.WarmText
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun MapScreen(
    onReadEchoes: (spotId: String) -> Unit,
    onOpenNearby: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MapViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Box(modifier.fillMaxSize()) {
        // Placeholder map until Google Maps is added; it keeps the pins' relative positions.
        SketchMap(
            spots = state.spots,
            selectedSpotId = state.selectedSpot?.id,
            onSpotClick = viewModel::selectSpot,
        )

        AssistChip(
            onClick = onOpenNearby,
            label = {
                Text(if (state.nearbyBeaconCount > 0) "${state.nearbyBeaconCount} Beacons nearby" else "Find Beacons nearby")
            },
            leadingIcon = { Icon(Icons.Outlined.WifiTethering, contentDescription = null, tint = BeaconTeal) },
            colors = AssistChipDefaults.assistChipColors(containerColor = Surface, labelColor = BeaconTeal),
            border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = BeaconTeal),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp),
        )

        state.selectedSpot?.let { spot ->
            SpotSheet(
                spot = spot,
                onClose = { viewModel.selectSpot(null) },
                onSimulateArrival = { viewModel.simulateArrival(spot.id) },
                onRead = { onReadEchoes(spot.id) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
            )
        }
    }
}

@Composable
private fun SketchMap(
    spots: List<Spot>,
    selectedSpotId: String?,
    onSpotClick: (String) -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val transition = rememberInfiniteTransition(label = "map markers")
    val moving = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing)),
        label = "marker cycle",
    )
    val still = remember { mutableFloatStateOf(0f) }
    val cycle: State<Float> = if (reduceMotion) still else moving

    BoxWithConstraints(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 72.dp.toPx()
            var x = step / 2
            while (x < size.width) {
                drawLine(Line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
                x += step
            }
            var y = step / 3
            while (y < size.height) {
                drawLine(Line, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f)
                y += step * 1.4f
            }
            drawLine(Line, Offset(0f, size.height * 0.8f), Offset(size.width, size.height * 0.2f), strokeWidth = 10f)
            // The user's own position.
            drawCircle(WarmText, radius = 7.dp.toPx(), center = center)
            drawCircle(WarmText.copy(alpha = 0.2f), radius = 18.dp.toPx(), center = center)
        }

        if (spots.isEmpty()) return@BoxWithConstraints
        val minLat = spots.minOf { it.location.latitude }
        val maxLat = spots.maxOf { it.location.latitude }
        val minLng = spots.minOf { it.location.longitude }
        val maxLng = spots.maxOf { it.location.longitude }
        val pinSize = 64.dp

        spots.forEach { spot ->
            val fx = fraction(spot.location.longitude, minLng, maxLng)
            val fy = 1f - fraction(spot.location.latitude, minLat, maxLat)
            val x = maxWidth * (0.15f + 0.7f * fx) - pinSize / 2
            val y = maxHeight * (0.2f + 0.5f * fy) - pinSize / 2
            SealedPin(
                spot = spot,
                selected = spot.id == selectedSpotId,
                cycle = cycle,
                onClick = { onSpotClick(spot.id) },
                modifier = Modifier
                    .offset(x, y)
                    .size(pinSize),
            )
        }
    }
}

private fun fraction(value: Double, min: Double, max: Double): Float =
    if (max == min) 0.5f else ((value - min) / (max - min)).toFloat()

/** A glowing blur that says something is here without revealing what. */
@Composable
private fun SealedPin(
    spot: Spot,
    selected: Boolean,
    cycle: State<Float>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sealed = spot.sealedCount > 0
    val glow = if (sealed) EchoAmber else EchoAmber.copy(alpha = 0.5f)
    Box(
        modifier = modifier
            .drawBehind {
                repeat(2) { index ->
                    val phase = (cycle.value + index * 0.5f) % 1f
                    drawCircle(
                        color = glow.copy(alpha = 0.35f * (1f - phase)),
                        radius = size.minDimension * (0.16f + phase * 0.42f),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
            .graphicsLayer {
                translationY = sin(cycle.value * 2f * PI).toFloat() * 2.dp.toPx()
            }
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = if (sealed) "${spot.sealedCount} sealed Echoes" else "${spot.unlockedCount} unlocked Echoes"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(glow.copy(alpha = if (selected) 0.75f else 0.5f), glow.copy(alpha = 0f)))),
        )
        Box(
            Modifier
                .size(if (selected) 18.dp else 14.dp)
                .clip(CircleShape)
                .background(glow)
                .border(2.dp, Ground, CircleShape),
        )
    }
}

@Composable
private fun SpotSheet(
    spot: Spot,
    onClose: () -> Unit,
    onSimulateArrival: () -> Unit,
    onRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Surface)
            .border(1.dp, Line, RoundedCornerShape(24.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = spot.name ?: "Unnamed spot",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoAmber,
                )
                Text(
                    text = if (spot.sealedCount > 0) {
                        "${spot.sealedCount} sealed ${if (spot.sealedCount == 1) "Echo" else "Echoes"}"
                    } else {
                        "${spot.unlockedCount} ${if (spot.unlockedCount == 1) "Echo" else "Echoes"} unlocked"
                    },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "Close")
            }
        }
        if (spot.sealedCount > 0) {
            Text(
                "Walk inside the unlock radius to read them.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedText,
            )
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onSimulateArrival, modifier = Modifier.fillMaxWidth()) {
                Text("Simulate walking there")
            }
        } else {
            Spacer(Modifier.height(4.dp))
            Button(onClick = onRead, modifier = Modifier.fillMaxWidth()) {
                Text("Read them")
            }
        }
    }
}

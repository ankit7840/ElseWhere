package com.example.elsewhere.ui.nearby

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.NearbyBeacon
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.OnlineGreen
import com.example.elsewhere.ui.theme.Surface
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val NodeSize = 52.dp
private val CalloutWidth = 124.dp
private val CalloutGap = 6.dp
private const val SWEEP_MS = 4_000
private const val PULSE_MS = 2_600

/**
 * Nearby as a radar: you in the middle, Beacons placed by signal strength. Animation is read in
 * the draw and layout phases only, so the sweep, pulses and glows redraw without recomposing.
 */
@Composable
fun BeaconRadar(
    beacons: List<NearbyBeacon>,
    slots: Map<String, Int>,
    chatting: Set<String>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    trends: Map<String, SignalTrend> = emptyMap(),
) {
    val reduceMotion = rememberReduceMotion()
    val transition = rememberInfiniteTransition(label = "radar")
    val sweeping = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(SWEEP_MS, easing = LinearEasing)),
        label = "sweep",
    )
    val pulsing = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = LinearEasing)),
        label = "pulse",
    )
    val still = remember { mutableFloatStateOf(0f) }
    val sweep: State<Float> = if (reduceMotion) remember { mutableFloatStateOf(-45f) } else sweeping
    val pulse: State<Float> = if (reduceMotion) still else pulsing

    // Taller than wide, so callouts above the top node and below the bottom ones fit.
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(0.78f)) {
        val width = constraints.maxWidth.toFloat()
        val center = Offset(width / 2f, constraints.maxHeight / 2f)
        val radius = width * 0.40f

        RadarBackdrop(center, radius, sweep, pulse, Modifier.matchParentSize())

        beacons.forEach { beacon ->
            val slot = slots[beacon.id] ?: return@forEach
            key(beacon.id) {
                RadarBeacon(
                    beacon = beacon,
                    slot = slot,
                    center = center,
                    radius = radius,
                    width = width,
                    sweep = sweep,
                    pulse = pulse,
                    chatting = beacon.id in chatting,
                    trend = trends[beacon.id] ?: SignalTrend.Steady,
                    selected = beacon.id == selectedId,
                    onSelect = { onSelect(beacon.id) },
                )
            }
        }
    }
}

@Composable
private fun RadarBackdrop(center: Offset, radius: Float, sweep: State<Float>, pulse: State<Float>, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = "Radar scanning for Beacons nearby" }) {
        val hairline = 1.dp.toPx()
        drawCircle(
            Brush.radialGradient(listOf(BeaconTeal.copy(alpha = 0.10f), Color.Transparent), center, radius * 1.2f),
            radius * 1.2f,
            center,
        )
        // Dashed orbit just outside the radar, then rings that get stronger toward the edge.
        drawCircle(
            Line,
            radius * 1.1f,
            center,
            style = Stroke(hairline, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 8.dp.toPx()))),
        )
        for (i in 1..4) {
            drawCircle(BeaconTeal.copy(alpha = 0.08f + 0.05f * i), radius * i / 4f, center, style = Stroke(hairline))
        }
        drawCircle(BeaconTeal.copy(alpha = 0.55f), radius, center, style = Stroke(2.dp.toPx()))
        val cross = BeaconTeal.copy(alpha = 0.12f)
        drawLine(cross, Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), hairline)
        drawLine(cross, Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), hairline)

        // Two staggered rings pulse out from you: this phone is listening.
        repeat(2) { k ->
            val p = (pulse.value + k * 0.5f) % 1f
            drawCircle(BeaconTeal.copy(alpha = 0.35f * (1f - p)), radius * p, center, style = Stroke(2.dp.toPx()))
        }

        // The sweep: a fading wedge trailing a bright line.
        rotate(sweep.value, pivot = center) {
            val trail = RadarLayout.GLOW_TRAIL_DEGREES
            drawArc(
                brush = Brush.sweepGradient(
                    0f to Color.Transparent,
                    (1f - trail / 360f) to Color.Transparent,
                    1f to BeaconTeal.copy(alpha = 0.32f),
                    center = center,
                ),
                startAngle = -trail,
                sweepAngle = trail,
                useCenter = true,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
            )
            drawLine(BeaconTeal, center, Offset(center.x + radius, center.y), 2.dp.toPx(), StrokeCap.Round)
        }

        // You.
        drawCircle(
            Brush.radialGradient(listOf(Color.White, BeaconTeal, Color.Transparent), center, 22.dp.toPx()),
            22.dp.toPx(),
            center,
        )
        drawCircle(Color.White, 5.dp.toPx(), center)
    }
}

@Composable
private fun RadarBeacon(
    beacon: NearbyBeacon,
    slot: Int,
    center: Offset,
    radius: Float,
    width: Float,
    sweep: State<Float>,
    pulse: State<Float>,
    chatting: Boolean,
    trend: SignalTrend,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val density = LocalDensity.current
    val nodePx = with(density) { NodeSize.toPx() }
    val gapPx = with(density) { CalloutGap.toPx() }

    // Glide when the signal changes (walking closer or away) or the slot changes.
    val angle by animateFloatAsState(RadarLayout.angleOf(slot), tween(600), label = "angle")
    val fraction by animateFloatAsState(RadarLayout.radiusFraction(beacon), tween(900), label = "distance")
    // Pop in with a little bounce the first time this Beacon is seen.
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
    }

    fun nodeCenter(): Offset {
        val r = radius * fraction
        val rad = Math.toRadians(angle.toDouble())
        return Offset(center.x + r * cos(rad).toFloat(), center.y + r * sin(rad).toFloat())
    }

    Box(
        Modifier
            .offset {
                val c = nodeCenter()
                IntOffset((c.x - nodePx / 2).roundToInt(), (c.y - nodePx / 2).roundToInt())
            }
            .size(NodeSize)
            .graphicsLayer {
                scaleX = appear.value
                scaleY = appear.value
                alpha = appear.value.coerceIn(0f, 1f)
            }
            .drawBehind {
                // Light up as the sweep passes, like a radar contact.
                val glow = RadarLayout.sweepGlow(sweep.value, angle)
                val base = size.minDimension / 2
                drawCircle(
                    Brush.radialGradient(
                        listOf(BeaconTeal.copy(alpha = 0.18f + 0.45f * glow), Color.Transparent),
                        this.center,
                        base * (1.35f + 0.35f * glow),
                    ),
                    base * (1.35f + 0.35f * glow),
                )
                if (selected) {
                    val p = pulse.value
                    drawCircle(BeaconTeal.copy(alpha = 0.6f * (1f - p)), base * (1.05f + 0.45f * p), style = Stroke(2.dp.toPx()))
                }
            }
            .semantics { contentDescription = "${beacon.category.label} Beacon, ${beacon.closeness.label}" },
    ) {
        Box(
            Modifier
                .matchParentSize()
                .clip(CircleShape)
                .background(Surface)
                .border(if (selected) 3.dp else 2.dp, BeaconTeal.copy(alpha = if (selected) 1f else 0.75f), CircleShape)
                .clickable(onClick = onSelect),
            contentAlignment = Alignment.Center,
        ) {
            Icon(beacon.category.icon, contentDescription = null, tint = BeaconTeal)
        }
        if (chatting) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(14.dp)
                    .background(OnlineGreen, CircleShape)
                    .border(2.dp, Ground, CircleShape),
            )
        }
    }

    val upper = RadarLayout.isUpper(slot)
    Column(
        Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(placeable.width, placeable.height) {
                    val c = nodeCenter()
                    val x = (c.x - placeable.width / 2f).coerceIn(0f, (width - placeable.width).coerceAtLeast(0f))
                    val y = if (upper) c.y - nodePx / 2 - gapPx - placeable.height else c.y + nodePx / 2 + gapPx
                    placeable.place(x.roundToInt(), y.roundToInt())
                }
            }
            .width(CalloutWidth)
            .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
            .clip(RoundedCornerShape(14.dp))
            .background(Surface.copy(alpha = 0.92f))
            .border(1.dp, if (selected) BeaconTeal else Line, RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(beacon.category.label, style = MaterialTheme.typography.labelMedium, color = BeaconTeal, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text(beacon.closeness.label, style = MaterialTheme.typography.labelSmall, color = MutedText, maxLines = 1)
            TrendArrow(trend)
        }
        Text(beacon.text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small up or down arrow for a signal trend; nothing while steady. */
@Composable
fun TrendArrow(trend: SignalTrend, modifier: Modifier = Modifier) {
    val (icon, tint) = when (trend) {
        SignalTrend.Closer -> Icons.Outlined.ArrowUpward to BeaconTeal
        SignalTrend.Farther -> Icons.Outlined.ArrowDownward to MutedText
        SignalTrend.Steady -> return
    }
    Icon(icon, contentDescription = trend.label, tint = tint, modifier = modifier.size(12.dp))
}

val SignalTrend.label: String
    get() = when (this) {
        SignalTrend.Closer -> "Getting closer"
        SignalTrend.Farther -> "Getting farther"
        SignalTrend.Steady -> "Steady"
    }

val BeaconCategory.icon: ImageVector
    get() = when (this) {
        BeaconCategory.Info -> Icons.Outlined.Info
        BeaconCategory.Help -> Icons.AutoMirrored.Outlined.HelpOutline
        BeaconCategory.Event -> Icons.Outlined.Event
        BeaconCategory.LostFound -> Icons.Outlined.Search
        BeaconCategory.Hangout -> Icons.Outlined.Groups
    }

/** Honors "Remove animations" in accessibility settings with a still radar. */
@Composable
private fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

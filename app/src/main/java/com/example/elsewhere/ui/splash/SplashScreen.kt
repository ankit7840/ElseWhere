package com.example.elsewhere.ui.splash

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.EchoAmber
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.WarmText
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

private const val STORY_DURATION_MS = 2_400
private const val HOLD_DURATION_MS = 600L
private const val STAR_COUNT = 90

private data class Star(
    val x: Float,
    val y: Float,
    val radius: Float,
    val phase: Float,
    val alpha: Float,
)

private data class Neighbour(
    val angleDegrees: Float,
    val distance: Float,
    val color: Color,
    val appearsAt: Float,
)

private val neighbours = listOf(
    Neighbour(-145f, 0.95f, Color(0xFFED54BA), 0.34f),
    Neighbour(-35f, 0.85f, Color(0xFF50EF39), 0.42f),
    Neighbour(150f, 0.8f, Color(0xFFF5F557), 0.5f),
    Neighbour(30f, 1f, Color(0xFFEF7D0D), 0.58f),
)

@Composable
fun SplashScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val reduceMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val progress = remember { Animatable(0f) }
    val interactionSource = remember { MutableInteractionSource() }
    val transition = rememberInfiniteTransition(label = "splash idle")
    val idle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cycle",
    )
    val starCycle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "stars",
    )

    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            progress.snapTo(1f)
            delay(1_000L)
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = STORY_DURATION_MS, easing = LinearEasing),
            )
            delay(HOLD_DURATION_MS)
        }
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Ground)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onFinished,
            )
            .semantics {
                contentDescription = "Elsewhere. Talk to the people right around you."
            },
        contentAlignment = Alignment.Center,
    ) {
        Starfield(
            modifier = Modifier.fillMaxSize(),
            cycle = if (reduceMotion) 0f else starCycle,
            reduceMotion = reduceMotion,
        )
        Canvas(Modifier.fillMaxSize()) {
            drawSplashStory(progress.value, if (reduceMotion) 0f else idle)
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 32.dp, vertical = 96.dp)
                .graphicsLayer {
                    val reveal = easeOutCubic(phase(progress.value, 0.62f, 0.9f))
                    alpha = reveal
                    translationY = (1f - reveal) * 18.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Elsewhere",
                style = MaterialTheme.typography.displaySmall,
                color = EchoAmber,
            )
            Text(
                text = "Talk to the people right around you.",
                style = MaterialTheme.typography.bodyLarge,
                color = WarmText,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "No names. No numbers. Just nearby.",
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Starfield(modifier: Modifier, cycle: Float, reduceMotion: Boolean) {
    val stars = remember {
        val random = Random(7)
        List(STAR_COUNT) {
            Star(
                x = random.nextFloat(),
                y = random.nextFloat(),
                radius = random.nextFloat() * 1.4f + 0.6f,
                phase = random.nextFloat(),
                alpha = random.nextFloat() * 0.6f + 0.4f,
            )
        }
    }

    Canvas(modifier) {
        stars.forEach { star ->
            val twinkle = if (reduceMotion) 1f else {
                0.55f + 0.45f * sin((cycle + star.phase) * 2f * PI).toFloat()
            }
            val drift = if (reduceMotion) 0f else bob(cycle, star.phase) * 2.dp.toPx()
            drawCircle(
                color = WarmText.copy(alpha = star.alpha * twinkle),
                radius = star.radius.dp.toPx(),
                center = Offset(star.x * size.width, star.y * size.height + drift),
            )
        }
    }
}

private fun DrawScope.drawSplashStory(progress: Float, cycle: Float) {
    val center = Offset(size.width / 2f, size.height * 0.42f)
    val reach = size.minDimension * 0.34f
    val self = easeOutBack(phase(progress, 0f, 0.18f))
    val glow = BeaconTeal.copy(alpha = self * 0.45f)

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glow, Color.Transparent),
            center = center,
            radius = 60.dp.toPx(),
        ),
        radius = 60.dp.toPx(),
        center = center,
    )
    repeat(3) { index ->
        val ring = phase(progress, 0.14f + index * 0.12f, 0.6f + index * 0.12f)
        if (ring > 0f && ring < 1f) {
            drawCircle(
                color = BeaconTeal.copy(alpha = (1f - ring) * 0.6f),
                radius = reach * 1.15f * easeOutCubic(ring),
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }

    neighbours.forEachIndexed { index, neighbour ->
        val radians = neighbour.angleDegrees * (PI / 180f).toFloat()
        val node = center + Offset(
            x = cos(radians) * reach * neighbour.distance,
            y = sin(radians) * reach * neighbour.distance,
        )
        val link = phase(progress, neighbour.appearsAt + 0.06f, neighbour.appearsAt + 0.24f)
        if (link > 0f) {
            drawLine(
                color = BeaconTeal.copy(alpha = 0.55f),
                start = center,
                end = center + (node - center) * link,
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(6.dp.toPx(), 6.dp.toPx()),
                    phase = -cycle * 12.dp.toPx(),
                ),
            )
        }

        val pop = easeOutBack(phase(progress, neighbour.appearsAt, neighbour.appearsAt + 0.24f))
        if (pop > 0f) {
            val bobY = bob(cycle, index * 0.27f) * 2.dp.toPx()
            withTransform({
                scale(pop, pop, pivot = node + Offset(0f, bobY))
            }) {
                drawCrewmate(node + Offset(0f, bobY), 44.dp.toPx(), neighbour.color)
            }
        }

        val bubble = easeOutBack(phase(progress, neighbour.appearsAt, neighbour.appearsAt + 0.3f))
        if (bubble > 0f) {
            drawTypingBubble(
                center = node + Offset(0f, bob(cycle, index * 0.27f) * 2.dp.toPx()) +
                    Offset(0f, -30.dp.toPx()),
                scale = bubble,
                cycle = cycle,
            )
        }
    }

    if (self > 0f) {
        val bobY = bob(cycle, 0f) * 1.5.dp.toPx()
        withTransform({
            scale(self, self, pivot = center + Offset(0f, bobY))
        }) {
            drawCrewmate(center + Offset(0f, bobY), 44.dp.toPx(), Color(0xFF38FEDC))
        }
    }
}

private fun DrawScope.drawCrewmate(center: Offset, height: Float, color: Color) {
    val width = height * 0.72f
    val bodyTop = center.y - height * 0.43f
    val bodyLeft = center.x - width * 0.5f
    val bodySize = Size(width, height * 0.86f)
    val outline = Color(0xFF0A0B14)
    val stroke = Stroke(width = 1.5.dp.toPx())

    drawRoundRect(
        color = outline,
        topLeft = Offset(bodyLeft - 3.dp.toPx(), center.y - height * 0.2f),
        size = Size(width * 0.2f, height * 0.52f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(height * 0.1f),
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(bodyLeft, bodyTop),
        size = bodySize,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(height * 0.28f),
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(bodyLeft, bodyTop),
        size = bodySize,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(height * 0.28f),
        style = stroke,
    )
    drawRoundRect(
        color = Color(0xFFEEF2F8),
        topLeft = Offset(center.x - width * 0.32f, center.y - height * 0.3f),
        size = Size(width * 0.62f, height * 0.31f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(height * 0.16f),
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(center.x - width * 0.32f, center.y - height * 0.3f),
        size = Size(width * 0.62f, height * 0.31f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(height * 0.16f),
        style = stroke,
    )
}

private fun DrawScope.drawTypingBubble(center: Offset, scale: Float, cycle: Float) {
    val width = 30.dp.toPx() * scale
    val height = 16.dp.toPx() * scale
    val topLeft = center - Offset(width / 2f, height / 2f)
    val outline = Color(0xFF0A0B14)

    drawRoundRect(
        color = Color(0xFFEEF2F8),
        topLeft = topLeft,
        size = Size(width, height),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f),
    )
    drawRoundRect(
        color = outline,
        topLeft = topLeft,
        size = Size(width, height),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f),
        style = Stroke(width = 1.5.dp.toPx()),
    )
    repeat(3) { index ->
        val lift = maxOf(0f, bob(cycle, index * 0.2f)) * 2.dp.toPx() * scale
        drawCircle(
            color = outline,
            radius = 2.dp.toPx() * scale,
            center = Offset(
                x = center.x + (index - 1) * 7.dp.toPx() * scale,
                y = center.y - lift,
            ),
        )
    }
}

private fun phase(value: Float, start: Float, end: Float): Float =
    ((value - start) / (end - start)).coerceIn(0f, 1f)

private fun easeOutCubic(value: Float): Float {
    val inverse = 1f - value
    return 1f - inverse * inverse * inverse
}

private fun easeOutBack(value: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val shifted = value - 1f
    return 1f + c3 * shifted * shifted * shifted + c1 * shifted * shifted
}

private fun bob(value: Float, offset: Float): Float =
    sin((value + offset) * 2f * PI).toFloat()

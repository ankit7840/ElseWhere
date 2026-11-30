package com.example.elsewhere.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText

@Composable
fun Starfield(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "starfield")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 24f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "star drift",
    )
    Canvas(modifier = modifier) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF090D1F), Color(0xFF10152E))))
        val xs = listOf(0.08f, 0.16f, 0.29f, 0.38f, 0.47f, 0.61f, 0.72f, 0.84f, 0.93f)
        val ys = listOf(0.12f, 0.31f, 0.09f, 0.68f, 0.43f, 0.77f, 0.21f, 0.58f, 0.86f)
        xs.forEachIndexed { index, fx ->
            val y = ((ys[index] * size.height + drift * (1 + index % 3)) % size.height)
            val radius = if (index % 4 == 0) 2.2f else 1.2f
            drawCircle(
                color = if (index % 5 == 0) BeaconTeal.copy(alpha = 0.8f) else MutedText.copy(alpha = 0.55f),
                radius = radius,
                center = Offset(fx * size.width, y),
            )
        }
    }
}

@Composable
fun CrewAgent(
    accent: Color,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val transition = rememberInfiniteTransition(label = "crew agent")
    val bob by transition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "crew bob",
    )
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f + bob
            val bodyWidth = w * 0.42f
            val bodyHeight = h * 0.58f

            rotate(-8f, pivot = Offset(cx - bodyWidth * 0.72f, cy)) {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(cx - bodyWidth * 1.02f, cy - bodyHeight * 0.05f),
                    size = Size(bodyWidth * 0.28f, bodyHeight * 0.48f),
                    cornerRadius = CornerRadius(bodyWidth * 0.12f),
                )
            }
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - bodyWidth / 2f, cy - bodyHeight * 0.36f),
                size = Size(bodyWidth, bodyHeight),
                cornerRadius = CornerRadius(bodyWidth * 0.28f),
            )
            drawRoundRect(
                color = Line,
                topLeft = Offset(cx - bodyWidth * 0.58f, cy - bodyHeight * 0.55f),
                size = Size(bodyWidth * 1.16f, bodyHeight * 0.46f),
                cornerRadius = CornerRadius(bodyWidth * 0.34f),
            )
            drawRoundRect(
                color = BeaconTeal.copy(alpha = 0.95f),
                topLeft = Offset(cx - bodyWidth * 0.42f, cy - bodyHeight * 0.44f),
                size = Size(bodyWidth * 0.84f, bodyHeight * 0.20f),
                cornerRadius = CornerRadius(bodyWidth * 0.18f),
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - bodyWidth * 0.30f, cy + bodyHeight * 0.52f),
                size = Size(bodyWidth * 0.20f, bodyHeight * 0.28f),
                cornerRadius = CornerRadius(bodyWidth * 0.08f),
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx + bodyWidth * 0.10f, cy + bodyHeight * 0.52f),
                size = Size(bodyWidth * 0.20f, bodyHeight * 0.28f),
                cornerRadius = CornerRadius(bodyWidth * 0.08f),
            )
        }
    }
}

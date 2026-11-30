package com.example.elsewhere.ui.splash

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.EchoAmber
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.components.CrewAgent
import com.example.elsewhere.ui.components.Starfield
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "Elsewhere splash")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
        ),
        label = "Radar sweep",
    )
    val pulseFraction by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Radar pulse",
    )

    LaunchedEffect(Unit) {
        delay(2200)
        onFinished()
    }

    Box(modifier = Modifier.fillMaxSize().background(Ground)) {
            Starfield(modifier = Modifier.fillMaxSize())
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
        Canvas(modifier = Modifier.size(210.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f

            drawCircle(color = Ground, radius = radius)
            for (ring in 1..3) {
                drawCircle(
                    color = Line,
                    radius = radius * ring / 3f,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
            drawLine(
                color = Line,
                start = Offset(center.x - radius, center.y),
                end = Offset(center.x + radius, center.y),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = Line,
                start = Offset(center.x, center.y - radius),
                end = Offset(center.x, center.y + radius),
                strokeWidth = 1.dp.toPx(),
            )

            val pulseRadius = radius * (0.15f + pulseFraction * 0.75f)
            drawCircle(
                color = BeaconTeal.copy(alpha = (1f - pulseFraction) * 0.45f),
                radius = pulseRadius,
                style = Stroke(width = 3.dp.toPx()),
            )

            val sweepRadians = Math.toRadians(sweepAngle.toDouble())
            drawLine(
                color = BeaconTeal,
                start = center,
                end = Offset(
                    center.x + radius * kotlin.math.cos(sweepRadians).toFloat(),
                    center.y + radius * kotlin.math.sin(sweepRadians).toFloat(),
                ),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = BeaconTeal,
                radius = 7.dp.toPx(),
                center = center,
            )
        }
        Spacer(Modifier.height(8.dp))
        CrewAgent(accent = BeaconTeal, modifier = Modifier.size(88.dp))
        Spacer(Modifier.height(12.dp))
        Text(
                text = "ELSEWHERE SECTOR",
            style = MaterialTheme.typography.headlineMedium,
                color = BeaconTeal,
        )
        Text(
                text = "Scanning local signals",
            style = MaterialTheme.typography.bodyMedium,
            color = MutedText,
        )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "TASK: FIND SIGNALS",
                style = MaterialTheme.typography.labelMedium,
                color = EchoAmber,
            )
        }
    }
}

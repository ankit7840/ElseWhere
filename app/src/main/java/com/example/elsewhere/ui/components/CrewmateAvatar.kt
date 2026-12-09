package com.example.elsewhere.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.elsewhere.domain.model.BeaconCategory

@Composable
fun CrewmateAvatar(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawCrewmate(center = this.center, height = size.minDimension * 0.86f, color = color)
    }
}

fun DrawScope.drawCrewmate(center: Offset, height: Float, color: Color) {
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
        cornerRadius = CornerRadius(height * 0.1f),
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(bodyLeft, bodyTop),
        size = bodySize,
        cornerRadius = CornerRadius(height * 0.28f),
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(bodyLeft, bodyTop),
        size = bodySize,
        cornerRadius = CornerRadius(height * 0.28f),
        style = stroke,
    )
    drawRoundRect(
        color = Color(0xFFEEF2F8),
        topLeft = Offset(center.x - width * 0.32f, center.y - height * 0.3f),
        size = Size(width * 0.62f, height * 0.31f),
        cornerRadius = CornerRadius(height * 0.16f),
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(center.x - width * 0.32f, center.y - height * 0.3f),
        size = Size(width * 0.62f, height * 0.31f),
        cornerRadius = CornerRadius(height * 0.16f),
        style = stroke,
    )
}

val BeaconCategory.crewmateColor: Color
    get() = when (this) {
        BeaconCategory.Info -> Color(0xFF132ED1)
        BeaconCategory.Help -> Color(0xFFC51111)
        BeaconCategory.Event -> Color(0xFFED54BA)
        BeaconCategory.LostFound -> Color(0xFFEF7D0D)
        BeaconCategory.Hangout -> Color(0xFF6B2FBB)
    }

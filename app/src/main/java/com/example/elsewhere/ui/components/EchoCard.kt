package com.example.elsewhere.ui.components

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.elsewhere.domain.model.Echo
import com.example.elsewhere.ui.theme.EchoAmber
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface

/**
 * One Echo. Never shows who posted it. Pass [onDelete] only for the author's own Echoes;
 * other people's Echoes get Resonate, Save and Report.
 */
@Composable
fun EchoCard(
    echo: Echo,
    modifier: Modifier = Modifier,
    onResonate: (() -> Unit)? = null,
    onSave: (() -> Unit)? = null,
    onReport: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Surface)
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        echo.spotName?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = EchoAmber)
            Spacer(Modifier.height(8.dp))
        }
        echo.photoUri?.let {
            EchoPhoto(it)
            Spacer(Modifier.height(12.dp))
        }
        echo.text?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
        }
        Text(
            text = "${relativeTime(echo.createdAtMillis)} · ${echo.radius.meters} m radius",
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onResonate != null) {
                TextButton(onClick = onResonate) {
                    Icon(
                        imageVector = if (echo.resonatedByMe) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = if (echo.resonatedByMe) EchoAmber else MutedText,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (echo.resonatedByMe) "Resonated · ${echo.resonateCount}" else "Resonate · ${echo.resonateCount}",
                        color = if (echo.resonatedByMe) EchoAmber else MutedText,
                    )
                }
            } else {
                Text(
                    text = "${echo.resonateCount} resonated",
                    style = MaterialTheme.typography.labelMedium,
                    color = MutedText,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            if (onSave != null) {
                IconButton(onClick = onSave) {
                    Icon(
                        imageVector = if (echo.savedByMe) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (echo.savedByMe) "Unsave" else "Save",
                        tint = if (echo.savedByMe) EchoAmber else MutedText,
                    )
                }
            }
            if (onReport != null) {
                IconButton(onClick = onReport) {
                    Icon(Icons.Outlined.Flag, contentDescription = "Report", tint = MutedText)
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = MutedText)
                }
            }
        }
    }
}

/** Sample data uses "sample:" URIs, drawn as a dusk gradient until real photos come from the API. */
@Composable
fun EchoPhoto(uri: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val photoModifier = modifier
        .fillMaxWidth()
        .height(200.dp)
        .clip(shape)
    if (uri.startsWith("sample:")) {
        Box(
            modifier = photoModifier.background(
                Brush.verticalGradient(listOf(Color(0xFF3B3F7A), Color(0xFFB0695A), EchoAmber)),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Image, contentDescription = "Photo", tint = Ground, modifier = Modifier.size(40.dp))
        }
    } else {
        AsyncImage(
            model = uri,
            contentDescription = "Photo",
            contentScale = ContentScale.Crop,
            modifier = photoModifier,
        )
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MutedText)
    }
}

private fun relativeTime(millis: Long): String =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

package com.c7c9d5.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.c7c9d5.ui.theme.LocalTelemetryColors
import com.c7c9d5.ui.theme.TelemetryMonoSmall

private const val CHUNK_SIZE_BYTES = 4L * 1024L * 1024L

/**
 * Deterministic 4MB chunk progress bar with segmented tick marks and tabular telemetry readout.
 */
@Composable
fun ChunkProgressBar(
    committedBytes: Long,
    totalBytes: Long,
    speedBytesPerSec: Double,
    etaSeconds: Long,
    accentColor: Color = LocalTelemetryColors.current.usbAccent,
    modifier: Modifier = Modifier,
) {
    val rawFraction = if (totalBytes > 0L) {
        (committedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "chunkProgressFraction",
    )

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val tickColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
    val totalChunks = ((totalBytes + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES).coerceAtLeast(1L)
    val currentChunk = (committedBytes / CHUNK_SIZE_BYTES).coerceAtMost(totalChunks)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = radius,
            )
            val fillWidth = size.width * animatedFraction
            if (fillWidth > 0f) {
                drawRoundRect(
                    color = accentColor,
                    size = Size(fillWidth, size.height),
                    cornerRadius = radius,
                )
            }
            // Draw subtle 4MB chunk boundary ticks when chunk count is reasonable to visualize
            val visibleTicks = totalChunks.coerceAtMost(24L).toInt()
            if (visibleTicks > 1) {
                val step = size.width / visibleTicks
                for (i in 1 until visibleTicks) {
                    val x = i * step
                    drawLine(
                        color = tickColor,
                        start = Offset(x, 1.dp.toPx()),
                        end = Offset(x, size.height - 1.dp.toPx()),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${TelemetryFormatters.formatBytes(committedBytes)} / ${TelemetryFormatters.formatBytes(totalBytes)}  •  Chunk $currentChunk/$totalChunks",
                style = TelemetryMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${TelemetryFormatters.formatSpeed(speedBytesPerSec)}  •  ETA ${TelemetryFormatters.formatEta(etaSeconds)}",
                style = TelemetryMonoSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

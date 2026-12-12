package com.c7c9d5.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.c7c9d5.ui.theme.LocalTelemetryColors

enum class EmptyIllustrationKind {
    NO_HUBS,
    NO_PROFILES,
    NO_DROPS,
    NO_LOGS,
}

@Composable
fun IllustratedEmptyState(
    kind: EmptyIllustrationKind,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val telemetry = LocalTelemetryColors.current
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(modifier = Modifier.size(92.dp)) {
            val w = size.width
            val h = size.height
            drawCircle(
                color = surfaceHigh,
                radius = w * 0.44f,
                center = Offset(w / 2f, h / 2f),
            )
            when (kind) {
                EmptyIllustrationKind.NO_HUBS -> {
                    // Phone + PC Hub with dashed link
                    drawRoundRect(
                        color = primary,
                        topLeft = Offset(w * 0.16f, h * 0.28f),
                        size = Size(w * 0.22f, h * 0.42f),
                        cornerRadius = CornerRadius(8f, 8f),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                    drawRoundRect(
                        color = secondary,
                        topLeft = Offset(w * 0.56f, h * 0.32f),
                        size = Size(w * 0.28f, h * 0.34f),
                        cornerRadius = CornerRadius(8f, 8f),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                    drawLine(
                        color = telemetry.usbAccent,
                        start = Offset(w * 0.40f, h * 0.49f),
                        end = Offset(w * 0.54f, h * 0.49f),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                    )
                }
                EmptyIllustrationKind.NO_PROFILES -> {
                    // Layered folder stack
                    drawRoundRect(
                        color = primary.copy(alpha = 0.25f),
                        topLeft = Offset(w * 0.22f, h * 0.30f),
                        size = Size(w * 0.56f, h * 0.38f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                    drawRoundRect(
                        color = primary,
                        topLeft = Offset(w * 0.26f, h * 0.36f),
                        size = Size(w * 0.52f, h * 0.36f),
                        cornerRadius = CornerRadius(10f, 10f),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                    drawLine(
                        color = telemetry.verifiedAccent,
                        start = Offset(w * 0.36f, h * 0.54f),
                        end = Offset(w * 0.64f, h * 0.54f),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                EmptyIllustrationKind.NO_DROPS -> {
                    // Drop tray + downward telemetry arrow
                    drawRoundRect(
                        color = secondary,
                        topLeft = Offset(w * 0.22f, h * 0.54f),
                        size = Size(w * 0.56f, h * 0.20f),
                        cornerRadius = CornerRadius(10f, 10f),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                    drawLine(
                        color = primary,
                        start = Offset(w * 0.50f, h * 0.22f),
                        end = Offset(w * 0.50f, h * 0.52f),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = primary,
                        start = Offset(w * 0.40f, h * 0.42f),
                        end = Offset(w * 0.50f, h * 0.52f),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = primary,
                        start = Offset(w * 0.60f, h * 0.42f),
                        end = Offset(w * 0.50f, h * 0.52f),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                EmptyIllustrationKind.NO_LOGS -> {
                    // Telemetry bars
                    val barW = w * 0.10f
                    drawRoundRect(
                        color = primary.copy(alpha = 0.5f),
                        topLeft = Offset(w * 0.26f, h * 0.50f),
                        size = Size(barW, h * 0.22f),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                    drawRoundRect(
                        color = secondary,
                        topLeft = Offset(w * 0.45f, h * 0.36f),
                        size = Size(barW, h * 0.36f),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                    drawRoundRect(
                        color = telemetry.verifiedAccent,
                        topLeft = Offset(w * 0.64f, h * 0.26f),
                        size = Size(barW, h * 0.46f),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            FilledTonalButton(onClick = onAction) {
                Text(text = actionLabel)
            }
        }
    }
}

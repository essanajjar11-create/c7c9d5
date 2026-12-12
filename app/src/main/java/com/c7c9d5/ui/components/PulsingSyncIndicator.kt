package com.c7c9d5.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Live pulsing sync indicator ring for the Dashboard hero card.
 */
@Composable
fun PulsingSyncIndicator(
    isActive: Boolean,
    ringColor: Color,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "syncPulse")
    val pulseScale by transition.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseScale",
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseAlpha",
    )
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sweepAngle",
    )

    val idleTrack = MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 3.5.dp.toPx()
            val baseRadius = (this.size.minDimension / 2f) - strokePx

            if (isActive) {
                drawCircle(
                    color = ringColor.copy(alpha = pulseAlpha),
                    radius = (this.size.minDimension / 2f) * pulseScale,
                    style = Stroke(width = 2.dp.toPx()),
                )
                drawCircle(
                    color = ringColor.copy(alpha = 0.18f),
                    radius = baseRadius * 0.82f,
                    style = Stroke(width = strokePx),
                )
                drawArc(
                    color = ringColor,
                    startAngle = sweepAngle,
                    sweepAngle = 110f,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            } else {
                drawCircle(
                    color = idleTrack,
                    radius = baseRadius * 0.82f,
                    style = Stroke(width = strokePx),
                )
            }
        }

        Icon(
            imageVector = if (isActive) Icons.Rounded.Sync else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = if (isActive) ringColor else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.42f),
        )
    }
}

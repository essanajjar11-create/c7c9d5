package com.c7c9d5.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.c7c9d5.ui.theme.LocalTelemetryColors

enum class TransportDisplayKind {
    USB_ADB,
    WIFI,
    USB_OTG,
    USB_MTP,
    FAILOVER,
    IDLE,
}

@Composable
fun TransportHandoffPill(
    transport: TransportDisplayKind,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val (label, icon, containerColor, contentColor, borderColor) = when (transport) {
        TransportDisplayKind.USB_ADB -> PillStyle(
            label = "USB (ADB)",
            icon = Icons.Rounded.Usb,
            container = telemetry.usbContainer,
            content = telemetry.onUsbContainer,
            border = telemetry.usbAccent,
        )
        TransportDisplayKind.WIFI -> PillStyle(
            label = "Wi-Fi LAN",
            icon = Icons.Rounded.Wifi,
            container = telemetry.wifiContainer,
            content = telemetry.onWifiContainer,
            border = telemetry.wifiAccent,
        )
        TransportDisplayKind.USB_OTG -> PillStyle(
            label = "USB OTG",
            icon = Icons.Rounded.Storage,
            container = telemetry.usbContainer,
            content = telemetry.onUsbContainer,
            border = telemetry.usbAccent,
        )
        TransportDisplayKind.USB_MTP -> PillStyle(
            label = "MTP Camera",
            icon = Icons.Rounded.CameraAlt,
            container = telemetry.wifiContainer,
            content = telemetry.onWifiContainer,
            border = telemetry.wifiAccent,
        )
        TransportDisplayKind.FAILOVER -> PillStyle(
            label = "Failover Handoff",
            icon = Icons.Rounded.SwapHoriz,
            container = telemetry.failoverContainer,
            content = telemetry.onFailoverContainer,
            border = telemetry.failoverAccent,
        )
        TransportDisplayKind.IDLE -> PillStyle(
            label = "Standby",
            icon = Icons.Rounded.Wifi,
            container = MaterialTheme.colorScheme.surfaceContainerHigh,
            content = MaterialTheme.colorScheme.onSurfaceVariant,
            border = MaterialTheme.colorScheme.outlineVariant,
        )
    }

    val animatedContainer by animateColorAsState(
        targetValue = containerColor,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "transportContainerColor",
    )
    val animatedContent by animateColorAsState(
        targetValue = contentColor,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "transportContentColor",
    )
    val animatedBorder by animateColorAsState(
        targetValue = borderColor,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "transportBorderColor",
    )

    Surface(
        modifier = modifier.heightIn(min = 34.dp),
        shape = RoundedCornerShape(999.dp),
        color = animatedContainer,
        border = BorderStroke(1.dp, animatedBorder.copy(alpha = 0.65f)),
    ) {
        AnimatedContent(
            targetState = Pair(label, icon),
            transitionSpec = {
                (fadeIn(spring(stiffness = Spring.StiffnessMedium)) +
                    scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)))
                    .togetherWith(
                        fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                            scaleOut(targetScale = 0.88f)
                    )
            },
            label = "transportPillContent",
        ) { (text, vec) ->
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = vec,
                    contentDescription = null,
                    tint = animatedContent,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = animatedContent,
                )
            }
        }
    }
}

@Composable
fun AdaptiveZstdBadge(
    isZstdActive: Boolean,
    level: Int = 3,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val container = if (isZstdActive) telemetry.zstdContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (isZstdActive) telemetry.onZstdContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val label = if (isZstdActive) "Zstd L$level" else "Bypass"

    Surface(
        modifier = modifier.heightIn(min = 32.dp),
        shape = RoundedCornerShape(999.dp),
        color = container,
        border = BorderStroke(
            width = 1.dp,
            color = if (isZstdActive) telemetry.zstdAccent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Compress,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = content,
            )
        }
    }
}

@Composable
fun TurboModeChip(
    modeLabel: String,
    isPrivileged: Boolean,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val container = if (isPrivileged) telemetry.turboContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (isPrivileged) telemetry.onTurboContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val icon = when {
        modeLabel.contains("Root", ignoreCase = true) -> Icons.Rounded.Bolt
        modeLabel.contains("Shizuku", ignoreCase = true) -> Icons.Rounded.Memory
        else -> Icons.Rounded.Shield
    }

    Surface(
        modifier = modifier.heightIn(min = 34.dp),
        shape = RoundedCornerShape(999.dp),
        color = container,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPrivileged) telemetry.turboAccent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Turbo: $modeLabel",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = content,
            )
        }
    }
}

private data class PillStyle(
    val label: String,
    val icon: ImageVector,
    val container: Color,
    val content: Color,
    val border: Color,
)

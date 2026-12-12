package com.c7c9d5.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Curated Light Posture (Material You Adaptive Telemetry Fallback)
val LightBackground = Color(0xFFF6F8FA)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF0F3F6)
val LightSurfaceContainer = Color(0xFFEAEFF4)
val LightSurfaceContainerHigh = Color(0xFFE1E8F0)
val LightPrimary = Color(0xFF0F52BA)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFD8E6FF)
val LightOnPrimaryContainer = Color(0xFF001B47)
val LightSecondary = Color(0xFF0E7490)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFCFF3FC)
val LightOnSecondaryContainer = Color(0xFF002029)
val LightTertiary = Color(0xFF059669)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFD1FAE5)
val LightOnTertiaryContainer = Color(0xFF002114)
val LightOnBackground = Color(0xFF0F172A)
val LightOnSurface = Color(0xFF0F172A)
val LightOnSurfaceVariant = Color(0xFF475569)
val LightOutline = Color(0xFF94A3B8)
val LightOutlineVariant = Color(0xFFCBD5E1)
val LightError = Color(0xFFDC2626)
val LightErrorContainer = Color(0xFFFEE2E2)
val LightOnErrorContainer = Color(0xFF7F1D1D)

// Curated Dark Posture (Material You Adaptive Telemetry Fallback)
val DarkBackground = Color(0xFF0D1117)
val DarkSurface = Color(0xFF161B22)
val DarkSurfaceContainerLow = Color(0xFF131820)
val DarkSurfaceContainer = Color(0xFF1C232D)
val DarkSurfaceContainerHigh = Color(0xFF242D3A)
val DarkPrimary = Color(0xFF6CB4FF)
val DarkOnPrimary = Color(0xFF002E5C)
val DarkPrimaryContainer = Color(0xFF0A3A7D)
val DarkOnPrimaryContainer = Color(0xFFD8E6FF)
val DarkSecondary = Color(0xFF38BDF8)
val DarkOnSecondary = Color(0xFF003547)
val DarkSecondaryContainer = Color(0xFF084C61)
val DarkOnSecondaryContainer = Color(0xFFCFF3FC)
val DarkTertiary = Color(0xFF34D399)
val DarkOnTertiary = Color(0xFF003824)
val DarkTertiaryContainer = Color(0xFF065F46)
val DarkOnTertiaryContainer = Color(0xFFD1FAE5)
val DarkOnBackground = Color(0xFFE6EDF3)
val DarkOnSurface = Color(0xFFE6EDF3)
val DarkOnSurfaceVariant = Color(0xFF94A3B8)
val DarkOutline = Color(0xFF475569)
val DarkOutlineVariant = Color(0xFF30363D)
val DarkError = Color(0xFFF87171)
val DarkErrorContainer = Color(0xFF7F1D1D)
val DarkOnErrorContainer = Color(0xFFFEE2E2)

/**
 * Semantic transport & telemetry status accents that remain visually consistent
 * even when Android 12+ dynamic wallpaper colors are active.
 */
@Immutable
data class TelemetryColors(
    val usbAccent: Color,
    val usbContainer: Color,
    val onUsbContainer: Color,
    val wifiAccent: Color,
    val wifiContainer: Color,
    val onWifiContainer: Color,
    val failoverAccent: Color,
    val failoverContainer: Color,
    val onFailoverContainer: Color,
    val turboAccent: Color,
    val turboContainer: Color,
    val onTurboContainer: Color,
    val verifiedAccent: Color,
    val verifiedContainer: Color,
    val onVerifiedContainer: Color,
    val zstdAccent: Color,
    val zstdContainer: Color,
    val onZstdContainer: Color,
)

val LightTelemetryColors = TelemetryColors(
    usbAccent = Color(0xFF059669),
    usbContainer = Color(0xFFD1FAE5),
    onUsbContainer = Color(0xFF064E3B),
    wifiAccent = Color(0xFF0E7490),
    wifiContainer = Color(0xFFCFFAFE),
    onWifiContainer = Color(0xFF164E63),
    failoverAccent = Color(0xFFD97706),
    failoverContainer = Color(0xFFFEF3C7),
    onFailoverContainer = Color(0xFF78350F),
    turboAccent = Color(0xFF4F46E5),
    turboContainer = Color(0xFFE0E7FF),
    onTurboContainer = Color(0xFF312E81),
    verifiedAccent = Color(0xFF059669),
    verifiedContainer = Color(0xFFECFDF5),
    onVerifiedContainer = Color(0xFF065F46),
    zstdAccent = Color(0xFF6366F1),
    zstdContainer = Color(0xFFEEF2FF),
    onZstdContainer = Color(0xFF3730A3),
)

val DarkTelemetryColors = TelemetryColors(
    usbAccent = Color(0xFF34D399),
    usbContainer = Color(0xFF064E3B),
    onUsbContainer = Color(0xFFA7F3D0),
    wifiAccent = Color(0xFF38BDF8),
    wifiContainer = Color(0xFF0C4A6E),
    onWifiContainer = Color(0xFFBAE6FD),
    failoverAccent = Color(0xFFFBBF24),
    failoverContainer = Color(0xFF78350F),
    onFailoverContainer = Color(0xFFFEF3C7),
    turboAccent = Color(0xFF818CF8),
    turboContainer = Color(0xFF312E81),
    onTurboContainer = Color(0xFFE0E7FF),
    verifiedAccent = Color(0xFF34D399),
    verifiedContainer = Color(0xFF064E3B),
    onVerifiedContainer = Color(0xFFD1FAE5),
    zstdAccent = Color(0xFFA5B4FC),
    zstdContainer = Color(0xFF312E81),
    onZstdContainer = Color(0xFFE0E7FF),
)

val LocalTelemetryColors = staticCompositionLocalOf { LightTelemetryColors }

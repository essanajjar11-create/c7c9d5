package com.c7c9d5.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object TelemetryFormatters {
    fun formatBytes(bytes: Long): String {
        val v = abs(bytes).toDouble()
        return when {
            v >= 1_000_000_000_000.0 -> String.format(Locale.US, "%.2f TB", v / 1_000_000_000_000.0)
            v >= 1_000_000_000.0 -> String.format(Locale.US, "%.2f GB", v / 1_000_000_000.0)
            v >= 1_000_000.0 -> String.format(Locale.US, "%.1f MB", v / 1_000_000.0)
            v >= 1_000.0 -> String.format(Locale.US, "%.1f KB", v / 1_000.0)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Double): String {
        if (bytesPerSec <= 0.0) return "0.0 MB/s"
        val mbps = bytesPerSec / (1024.0 * 1024.0)
        return when {
            mbps >= 100.0 -> String.format(Locale.US, "%.0f MB/s", mbps)
            mbps >= 1.0 -> String.format(Locale.US, "%.1f MB/s", mbps)
            else -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
        }
    }

    fun formatEta(etaSeconds: Long): String {
        if (etaSeconds <= 0L) return "--:--"
        val hrs = etaSeconds / 3600
        val mins = (etaSeconds % 3600) / 60
        val secs = etaSeconds % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%dh %02dm", hrs, mins)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatTimestamp(epochMs: Long): String {
        if (epochMs <= 0L) return "Never"
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return sdf.format(Date(epochMs))
    }

    fun formatShortFingerprint(fp: String): String {
        val clean = fp.replace(":", "").uppercase(Locale.US)
        if (clean.length <= 16) return clean
        return "${clean.take(8)}…${clean.takeLast(8)}"
    }

    fun formatSavingsPercent(rawBytes: Long, wireBytes: Long): String {
        if (rawBytes <= 0L || wireBytes >= rawBytes) return "0%"
        val pct = ((rawBytes - wireBytes).toDouble() / rawBytes.toDouble()) * 100.0
        return String.format(Locale.US, "%.1f%%", pct)
    }
}

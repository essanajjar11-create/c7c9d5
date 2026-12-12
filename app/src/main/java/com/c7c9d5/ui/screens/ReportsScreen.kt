package com.c7c9d5.ui.screens

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.c7c9d5.data.entity.TransferLogEntity
import com.c7c9d5.data.model.ActiveTransport
import com.c7c9d5.ui.components.DropIntentHelper
import com.c7c9d5.ui.components.EmptyIllustrationKind
import com.c7c9d5.ui.components.IllustratedEmptyState
import com.c7c9d5.ui.components.TelemetryFormatters
import com.c7c9d5.ui.components.TelemetryMetricTile
import com.c7c9d5.ui.components.TelemetrySectionCard
import com.c7c9d5.ui.components.TransportDisplayKind
import com.c7c9d5.ui.components.TransportHandoffPill
import com.c7c9d5.ui.theme.LocalTelemetryColors
import com.c7c9d5.ui.theme.TelemetryMonoSmall
import com.c7c9d5.ui.theme.ThemePreference
import com.c7c9d5.ui.viewmodel.ReportsUiState
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(
    uiState: ReportsUiState,
    themePreference: ThemePreference,
    dynamicColorEnabled: Boolean,
    onThemePreferenceChange: (ThemePreference) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onExportCsv: ((File, String) -> Unit) -> Unit,
    onExportJson: ((File, String) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val telemetry = LocalTelemetryColors.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "reports_header") {
            Column {
                Text(
                    text = "Reports, Logs & Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Verified SHA-256 history, Zstd savings & failover audit",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Zstd & Verified Analytics Summary
        item(key = "analytics_summary") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TelemetryMetricTile(
                    label = "RAW TRANSFERRED",
                    value = TelemetryFormatters.formatBytes(uiState.analytics.totalRawBytes),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TelemetryMetricTile(
                    label = "ZSTD SAVED",
                    value = "${TelemetryFormatters.formatBytes(uiState.analytics.bytesSavedByZstd)} (${TelemetryFormatters.formatSavingsPercent(uiState.analytics.totalRawBytes, uiState.analytics.totalWireBytes)})",
                    accent = telemetry.zstdAccent,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Export Actions
        item(key = "export_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        onExportCsv { file, mime ->
                            if (!DropIntentHelper.shareExportFile(context, file, mime)) {
                                Toast.makeText(context, "Saved CSV: ${file.name}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export CSV")
                }
                OutlinedButton(
                    onClick = {
                        onExportJson { file, mime ->
                            if (!DropIntentHelper.shareExportFile(context, file, mime)) {
                                Toast.makeText(context, "Saved JSON: ${file.name}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON")
                }
            }
        }

        // Monthly Photo / Video Breakdown
        item(key = "monthly_breakdown") {
            TelemetrySectionCard(
                title = "Monthly Media Breakdown",
                subtitle = "Indexed by capture timestamp (5-tier extractor)",
            ) {
                if (uiState.monthlyBreakdown.isEmpty()) {
                    Text(
                        text = "Monthly photo, RAW, and video counts appear once your first verified sync completes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val maxBytes = uiState.monthlyBreakdown.maxOf { it.totalBytes }.coerceAtLeast(1L)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        uiState.monthlyBreakdown.forEach { row ->
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = row.monthLabel,
                                        style = TelemetryMonoSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${row.photoCount} photos • ${row.videoCount} videos • ${TelemetryFormatters.formatBytes(row.totalBytes)}",
                                        style = TelemetryMonoSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { (row.totalBytes.toFloat() / maxBytes.toFloat()).coerceIn(0.05f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Failover Event Timeline
        if (uiState.failoverLogs.isNotEmpty()) {
            item(key = "failover_timeline") {
                TelemetrySectionCard(
                    title = "Failover Event Timeline",
                    subtitle = "Seamless Wi-Fi ↔ USB handoffs without byte loss",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.failoverLogs.take(5).forEach { log ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    tint = telemetry.failoverAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${log.failoverCount} handoff(s) • Ended on ${log.activeTransport.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = TelemetryFormatters.formatTimestamp(log.startedEpochMs),
                                        style = TelemetryMonoSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Verified Transfer History
        item(key = "history_header") {
            Text(
                text = "Verified Transfer History (${uiState.transferLogs.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (uiState.transferLogs.isEmpty()) {
            item(key = "empty_logs") {
                IllustratedEmptyState(
                    kind = EmptyIllustrationKind.NO_LOGS,
                    title = "No transfer logs yet",
                    subtitle = "Completed sync sessions and Quick Drop deliveries will be audited here with SHA-256 verification and Zstd savings.",
                )
            }
        } else {
            items(uiState.transferLogs.take(25), key = { it.sessionId }) { log ->
                TransferLogCard(log = log)
            }
        }

        // App Settings Card
        item(key = "app_settings") {
            TelemetrySectionCard(
                title = "Appearance & Safety Settings",
                subtitle = "Material You Adaptive Telemetry",
            ) {
                Text("Theme Posture", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreference.entries.forEach { pref ->
                        FilterChip(
                            selected = themePreference == pref,
                            onClick = { onThemePreferenceChange(pref) },
                            label = { Text(pref.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dynamic Wallpaper Colors", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Extract Material You tones from system wallpaper",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = dynamicColorEnabled, onCheckedChange = onDynamicColorChange)
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = telemetry.verifiedContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = telemetry.onVerifiedContainer,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Strictly Non-Destructive Mode: User files are never deleted or moved on source or destination.",
                            style = MaterialTheme.typography.bodySmall,
                            color = telemetry.onVerifiedContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferLogCard(log: TransferLogEntity) {
    val transportKind = when (log.activeTransport) {
        ActiveTransport.USB_ADB -> TransportDisplayKind.USB_ADB
        ActiveTransport.WIFI -> TransportDisplayKind.WIFI
        ActiveTransport.USB_OTG -> TransportDisplayKind.USB_OTG
        ActiveTransport.USB_MTP -> TransportDisplayKind.USB_MTP
        ActiveTransport.NONE -> TransportDisplayKind.IDLE
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${log.direction.name} • ${log.status.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TransportHandoffPill(transport = transportKind)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${log.filesTransferred} files  •  Raw ${TelemetryFormatters.formatBytes(log.rawBytes)}  •  Wire ${TelemetryFormatters.formatBytes(log.wireBytes)}",
                style = TelemetryMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${TelemetryFormatters.formatTimestamp(log.startedEpochMs)}  •  Saved ${TelemetryFormatters.formatBytes(log.bytesSavedByZstd)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

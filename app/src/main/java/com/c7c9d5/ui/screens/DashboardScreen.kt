package com.c7c9d5.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.c7c9d5.R
import com.c7c9d5.data.entity.IncomingDropEntity
import com.c7c9d5.data.model.ActiveTransport
import com.c7c9d5.engine.ZstdDecision
import com.c7c9d5.ui.components.AdaptiveZstdBadge
import com.c7c9d5.ui.components.ChunkProgressBar
import com.c7c9d5.ui.components.DropIntentHelper
import com.c7c9d5.ui.components.EmptyIllustrationKind
import com.c7c9d5.ui.components.IllustratedEmptyState
import com.c7c9d5.ui.components.PulsingSyncIndicator
import com.c7c9d5.ui.components.TelemetryFormatters
import com.c7c9d5.ui.components.TelemetryMetricTile
import com.c7c9d5.ui.components.TelemetrySectionCard
import com.c7c9d5.ui.components.TransportDisplayKind
import com.c7c9d5.ui.components.TransportHandoffPill
import com.c7c9d5.ui.components.TurboModeChip
import com.c7c9d5.ui.theme.LocalTelemetryColors
import com.c7c9d5.ui.theme.TelemetryMonoSmall
import com.c7c9d5.ui.viewmodel.DashboardUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    isExpanded: Boolean,
    onRefreshChecks: () -> Unit,
    onStartSync: () -> Unit,
    onPauseSync: () -> Unit,
    onResumeSync: () -> Unit,
    onCancelSync: () -> Unit,
    onPollDrops: () -> Unit,
    onNavigateToPairing: () -> Unit,
    onNavigateToProfiles: () -> Unit,
    onClearBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val telemetry = LocalTelemetryColors.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshChecks()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val sync = uiState.syncState
    val transportKind = when {
        sync.isFailoverInProgress -> TransportDisplayKind.FAILOVER
        sync.activeTransport == ActiveTransport.USB_ADB -> TransportDisplayKind.USB_ADB
        sync.activeTransport == ActiveTransport.WIFI -> TransportDisplayKind.WIFI
        sync.activeTransport == ActiveTransport.USB_OTG -> TransportDisplayKind.USB_OTG
        sync.activeTransport == ActiveTransport.USB_MTP -> TransportDisplayKind.USB_MTP
        else -> TransportDisplayKind.IDLE
    }

    val heroAccent = when (transportKind) {
        TransportDisplayKind.USB_ADB, TransportDisplayKind.USB_OTG -> telemetry.usbAccent
        TransportDisplayKind.WIFI, TransportDisplayKind.USB_MTP -> telemetry.wifiAccent
        TransportDisplayKind.FAILOVER -> telemetry.failoverAccent
        TransportDisplayKind.IDLE -> MaterialTheme.colorScheme.primary
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header row with brand + Turbo Mode status chip
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.c7c9d5_logo),
                            contentDescription = "c7c9d5 logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "c7c9d5",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Non-Destructive Photo & File Sync",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TurboModeChip(
                    modeLabel = uiState.turboState.backend.label,
                    isPrivileged = uiState.turboState.isTurboActive,
                    onClick = {
                        onRefreshChecks()
                        Toast.makeText(context, uiState.turboState.detail, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }

        // Optional status banner
        item(key = "status_banner") {
            AnimatedVisibility(
                visible = !uiState.statusBanner.isNullOrBlank(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = uiState.statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onClearBanner) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        // Asymmetric Transport Status Hero Card
        item(key = "hero") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                border = BorderStroke(1.2.dp, heroAccent.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            PulsingSyncIndicator(
                                isActive = sync.isRunning && !sync.isPaused,
                                ringColor = heroAccent,
                                size = 56.dp,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = when {
                                        sync.isRunning && sync.isPaused -> "Sync Paused"
                                        sync.isRunning -> sync.activeProfileName.ifBlank { "Syncing to Hub" }
                                        uiState.pairedHubs.isNotEmpty() -> "Ready • ${uiState.pairedHubs.first().displayName}"
                                        else -> "No PC Hub Paired"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    TransportHandoffPill(transport = transportKind)
                                    AdaptiveZstdBadge(
                                        isZstdActive = sync.activeZstdDecision == ZstdDecision.ZSTD_L3,
                                    )
                                }
                            }
                        }
                    }

                    // Live Failover Banner
                    AnimatedVisibility(
                        visible = sync.isFailoverInProgress || !sync.failoverBannerMessage.isNullOrBlank(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = telemetry.failoverContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    tint = telemetry.onFailoverContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = sync.failoverBannerMessage
                                        ?: "Seamless transport handoff preserving 4 MiB chunk offset…",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = telemetry.onFailoverContainer,
                                )
                            }
                        }
                    }

                    // Active transfer progress & chunk telemetry
                    if (sync.isRunning) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "${sync.filesCompleted}/${sync.totalFiles} files  •  ${sync.currentFileName.ifBlank { "Scanning…" }}",
                            style = TelemetryMonoSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        ChunkProgressBar(
                            committedBytes = sync.currentFileCommittedOffset,
                            totalBytes = sync.currentFileTotalBytes,
                            speedBytesPerSec = sync.currentSpeedBytesPerSec.toDouble(),
                            etaSeconds = sync.etaSeconds,
                            accentColor = heroAccent,
                        )
                    } else if (!sync.lastError.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Last note: ${sync.lastError}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    // Primary Controls (48dp+ touch targets)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!sync.isRunning) {
                            Button(
                                onClick = {
                                    if (uiState.profiles.isEmpty()) {
                                        onNavigateToProfiles()
                                    } else {
                                        onStartSync()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (uiState.profiles.isEmpty()) "Create Profile" else "Sync Now")
                            }
                            if (uiState.pairedHubs.isEmpty()) {
                                FilledTonalButton(
                                    onClick = onNavigateToPairing,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Pair PC Hub")
                                }
                            }
                        } else {
                            FilledTonalButton(
                                onClick = if (sync.isPaused) onResumeSync else onPauseSync,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Icon(
                                    imageVector = if (sync.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (sync.isPaused) "Resume" else "Pause")
                            }
                            OutlinedButton(
                                onClick = onCancelSync,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        }

        // OEM Battery & All Files Access Guard Banner
        item(key = "oem_guard") {
            AnimatedVisibility(
                visible = !uiState.guardStatus.allClear || uiState.guardStatus.actions.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (uiState.guardStatus.allClear) {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        } else {
                            telemetry.failoverContainer.copy(alpha = 0.72f)
                        },
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.guardStatus.allClear) MaterialTheme.colorScheme.outlineVariant else telemetry.failoverAccent,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (uiState.guardStatus.allClear) Icons.Rounded.Shield else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (uiState.guardStatus.allClear) telemetry.verifiedAccent else telemetry.onFailoverContainer,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "OEM & Storage Guard (${uiState.guardStatus.oemSkin.displayName})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (uiState.guardStatus.allClear) MaterialTheme.colorScheme.onSurface else telemetry.onFailoverContainer,
                                )
                                Text(
                                    text = if (uiState.guardStatus.allClear) {
                                        "All Files Access & Battery Exemption active."
                                    } else {
                                        "Grant exemptions for uninterrupted overnight 4K & RAW sync."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (uiState.guardStatus.allClear) MaterialTheme.colorScheme.onSurfaceVariant else telemetry.onFailoverContainer,
                                )
                            }
                        }
                        if (uiState.guardStatus.actions.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                uiState.guardStatus.actions.forEach { action ->
                                    AssistChip(
                                        onClick = {
                                            runCatching { context.startActivity(action.intent) }
                                                .onFailure {
                                                    Toast.makeText(
                                                        context,
                                                        "Open system settings to enable ${action.title}",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                        },
                                        label = { Text(action.title) },
                                        modifier = Modifier.heightIn(min = 40.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Telemetry KPI Grid
        item(key = "kpis") {
            val cols = if (isExpanded) 4 else 2
            if (cols == 4) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TelemetryMetricTile(
                        label = "VERIFIED VOLUME",
                        value = TelemetryFormatters.formatBytes(uiState.analytics.totalRawBytes),
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryMetricTile(
                        label = "ZSTD SAVED",
                        value = TelemetryFormatters.formatBytes(uiState.analytics.bytesSavedByZstd),
                        accent = telemetry.zstdAccent,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryMetricTile(
                        label = "PAIRED HUBS",
                        value = uiState.pairedHubs.size.toString(),
                        accent = telemetry.usbAccent,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryMetricTile(
                        label = "FAILOVERS",
                        value = uiState.analytics.totalFailovers.toString(),
                        accent = telemetry.failoverAccent,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryMetricTile(
                            label = "VERIFIED VOLUME",
                            value = TelemetryFormatters.formatBytes(uiState.analytics.totalRawBytes),
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryMetricTile(
                            label = "ZSTD SAVED",
                            value = TelemetryFormatters.formatBytes(uiState.analytics.bytesSavedByZstd),
                            accent = telemetry.zstdAccent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryMetricTile(
                            label = "PAIRED HUBS",
                            value = uiState.pairedHubs.size.toString(),
                            accent = telemetry.usbAccent,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryMetricTile(
                            label = "FAILOVERS",
                            value = uiState.analytics.totalFailovers.toString(),
                            accent = telemetry.failoverAccent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Incoming Drops Card (PC -> Phone Quick Drop)
        item(key = "drops_card") {
            TelemetrySectionCard(
                title = "Incoming Drops",
                subtitle = "Download/c7c9d5Drop • SHA-256 verified",
                trailing = {
                    FilledTonalButton(
                        onClick = onPollDrops,
                        enabled = !uiState.isPollingDrops,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (uiState.isPollingDrops) "Checking…" else "Check Drops")
                    }
                },
            ) {
                if (uiState.incomingDrops.isEmpty()) {
                    IllustratedEmptyState(
                        kind = EmptyIllustrationKind.NO_DROPS,
                        title = "No Quick Drops yet",
                        subtitle = "Drop any file or APK onto your Windows PC Companion Hub to push it directly here.",
                        actionLabel = "Open Drop Folder",
                        onAction = { DropIntentHelper.openDropFolder(context) },
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        uiState.incomingDrops.take(6).forEachIndexed { idx, drop ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            IncomingDropRow(
                                drop = drop,
                                onOpen = {
                                    if (!DropIntentHelper.openFile(context, drop.savedLocalPath, drop.mimeType)) {
                                        Toast.makeText(context, "File not found on storage", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onInstallApk = {
                                    if (!DropIntentHelper.installApk(context, drop.savedLocalPath)) {
                                        Toast.makeText(context, "APK not found on storage", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onOpenFolder = { DropIntentHelper.openDropFolder(context) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IncomingDropRow(
    drop: IncomingDropEntity,
    onOpen: () -> Unit,
    onInstallApk: () -> Unit,
    onOpenFolder: () -> Unit,
) {
    val telemetry = LocalTelemetryColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (drop.isApk) Icons.Rounded.Android else Icons.Rounded.DownloadDone,
                contentDescription = null,
                tint = telemetry.verifiedAccent,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = drop.filename,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${TelemetryFormatters.formatBytes(drop.sizeBytes)}  •  ${TelemetryFormatters.formatTimestamp(drop.receivedEpochMs)}",
                    style = TelemetryMonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AssistChip(
                onClick = onOpen,
                label = { Text("Open") },
                leadingIcon = { Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp)) },
            )
            if (drop.isApk) {
                AssistChip(
                    onClick = onInstallApk,
                    label = { Text("Install APK") },
                    leadingIcon = { Icon(Icons.Rounded.Android, null, modifier = Modifier.size(16.dp)) },
                )
            }
            AssistChip(
                onClick = onOpenFolder,
                label = { Text("Open Folder") },
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp)) },
            )
        }
    }
}

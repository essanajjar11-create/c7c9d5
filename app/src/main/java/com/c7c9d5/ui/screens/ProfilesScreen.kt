package com.c7c9d5.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.model.ConflictPolicy
import com.c7c9d5.data.model.DestinationType
import com.c7c9d5.data.model.SortingTemplate
import com.c7c9d5.data.model.SyncDirection
import com.c7c9d5.engine.DryRunPreviewState
import com.c7c9d5.engine.ZstdDecision
import com.c7c9d5.ui.components.AdaptiveZstdBadge
import com.c7c9d5.ui.components.EmptyIllustrationKind
import com.c7c9d5.ui.components.IllustratedEmptyState
import com.c7c9d5.ui.components.TelemetryFormatters
import com.c7c9d5.ui.components.TelemetryMetricTile
import com.c7c9d5.ui.components.TelemetrySectionCard
import com.c7c9d5.ui.theme.LocalTelemetryColors
import com.c7c9d5.ui.theme.TelemetryMonoSmall
import com.c7c9d5.ui.viewmodel.ProfilesUiState
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun ProfilesScreen(
    uiState: ProfilesUiState,
    isExpanded: Boolean,
    onSaveProfile: (SyncProfileEntity) -> Unit,
    onRemoveProfile: (SyncProfileEntity) -> Unit,
    onRunDryRun: (SyncProfileEntity) -> Unit,
    onClearDryRun: () -> Unit,
    onStartSync: (Long) -> Unit,
    onPreviewSortedPath: (SortingTemplate) -> String,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingProfile by remember { mutableStateOf<SyncProfileEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val openNewEditor = {
        val defaultHub = uiState.pairedHubs.firstOrNull()
        editingProfile = SyncProfileEntity(
            name = "Camera & Media Backup",
            sourceUrisCsv = "/sdcard/DCIM/Camera",
            destinationType = DestinationType.PC_HUB,
            destinationId = defaultHub?.hubId ?: "pc_hub_default",
            destinationDisplayName = defaultHub?.displayName ?: "Paired PC Hub",
            sortingTemplate = SortingTemplate.YYYY_MM,
        )
        showEditor = true
    }

    if (isExpanded) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ProfilesListColumn(
                uiState = uiState,
                onNewProfile = openNewEditor,
                onEditProfile = {
                    editingProfile = it
                    showEditor = true
                },
                onRemoveProfile = onRemoveProfile,
                onRunDryRun = onRunDryRun,
                onStartSync = onStartSync,
                onClearMessage = onClearMessage,
                modifier = Modifier.weight(1.1f),
            )
            DryRunPreviewPane(
                dryRun = uiState.dryRunPreview,
                onClear = onClearDryRun,
                onStartSync = onStartSync,
                modifier = Modifier.weight(0.9f),
            )
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            ProfilesListColumn(
                uiState = uiState,
                onNewProfile = openNewEditor,
                onEditProfile = {
                    editingProfile = it
                    showEditor = true
                },
                onRemoveProfile = onRemoveProfile,
                onRunDryRun = onRunDryRun,
                onStartSync = onStartSync,
                onClearMessage = onClearMessage,
                dryRunInline = uiState.dryRunPreview,
                onClearDryRun = onClearDryRun,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (showEditor && editingProfile != null) {
        ProfileEditorDialog(
            initial = editingProfile!!,
            pairedHubs = uiState.pairedHubs,
            onPreviewPath = onPreviewSortedPath,
            onDismiss = { showEditor = false },
            onSave = {
                onSaveProfile(it)
                showEditor = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfilesListColumn(
    uiState: ProfilesUiState,
    onNewProfile: () -> Unit,
    onEditProfile: (SyncProfileEntity) -> Unit,
    onRemoveProfile: (SyncProfileEntity) -> Unit,
    onRunDryRun: (SyncProfileEntity) -> Unit,
    onStartSync: (Long) -> Unit,
    onClearMessage: () -> Unit,
    dryRunInline: DryRunPreviewState? = null,
    onClearDryRun: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "profiles_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sync Profiles",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Non-destructive append/update pipelines",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onNewProfile,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Profile")
                }
            }
        }

        if (!uiState.message.isNullOrBlank()) {
            item(key = "profile_msg") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = uiState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onClearMessage) { Text("OK") }
                    }
                }
            }
        }

        if (dryRunInline != null && onClearDryRun != null) {
            item(key = "inline_dry_run") {
                DryRunPreviewPane(
                    dryRun = dryRunInline,
                    onClear = onClearDryRun,
                    onStartSync = onStartSync,
                )
            }
        }

        if (uiState.profiles.isEmpty()) {
            item(key = "empty_profiles") {
                IllustratedEmptyState(
                    kind = EmptyIllustrationKind.NO_PROFILES,
                    title = "No sync profiles yet",
                    subtitle = "Configure Camera, Screenshots, or RAW folders to back up to your PC Hub, USB OTG SSD, or MTP camera.",
                    actionLabel = "Create First Profile",
                    onAction = onNewProfile,
                )
            }
        } else {
            items(uiState.profiles, key = { it.id }) { profile ->
                ProfileCard(
                    profile = profile,
                    onDryRun = { onRunDryRun(profile) },
                    onSyncNow = { onStartSync(profile.id) },
                    onEdit = { onEditProfile(profile) },
                    onRemove = { onRemoveProfile(profile) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(
    profile: SyncProfileEntity,
    onDryRun: () -> Unit,
    onSyncNow: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${profile.destinationType.name} • ${profile.destinationDisplayName.ifBlank { profile.destinationId }}",
                        style = TelemetryMonoSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit profile")
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove profile config")
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "Sources: ${profile.sourceList().joinToString(", ").ifBlank { "None" }}",
                style = TelemetryMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AssistChip(onClick = {}, label = { Text("Sort: ${profile.sortingTemplate.pattern}") })
                AssistChip(onClick = {}, label = { Text("Zstd L${profile.zstdLevel}") })
                if (profile.wifiOnly) AssistChip(onClick = {}, label = { Text("Wi-Fi Only") })
                if (profile.requireUnmetered) AssistChip(onClick = {}, label = { Text("Unmetered") })
                if (profile.requireCharging) AssistChip(onClick = {}, label = { Text("Charging") })
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDryRun,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dry Run")
                }
                FilledTonalButton(
                    onClick = onSyncNow,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync")
                }
            }
        }
    }
}

@Composable
private fun DryRunPreviewPane(
    dryRun: DryRunPreviewState?,
    onClear: () -> Unit,
    onStartSync: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    TelemetrySectionCard(
        title = "Dry Run Preview",
        subtitle = dryRun?.profileName?.ifBlank { "Zero-write simulation" } ?: "Select a profile and tap Dry Run",
        trailing = if (dryRun != null) {
            {
                IconButton(onClick = onClear) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close dry run")
                }
            }
        } else {
            null
        },
        modifier = modifier,
    ) {
        when {
            dryRun == null -> {
                Text(
                    text = "Dry Run scans source folders against the Room multi-destination index, calculates fast partial SHA-256 duplicate skips, and previews resolved destination paths before copying a single byte.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            dryRun.isScanning -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Scanning sources & checking Room index…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            !dryRun.errorMessage.isNullOrBlank() -> {
                Text(
                    text = "Dry Run error: ${dryRun.errorMessage}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            else -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TelemetryMetricTile(
                        label = "TO COPY",
                        value = "${dryRun.filesToCopy}",
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryMetricTile(
                        label = "DUPLICATES",
                        value = "${dryRun.duplicatesSkipped}",
                        accent = telemetry.verifiedAccent,
                        modifier = Modifier.weight(1f),
                    )
                    TelemetryMetricTile(
                        label = "IGNORED",
                        value = "${dryRun.ignoredCount}",
                        accent = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Payload: ${TelemetryFormatters.formatBytes(dryRun.totalBytesToCopy)}  •  Duplicate bytes saved: ${TelemetryFormatters.formatBytes(dryRun.duplicateBytesSaved)}",
                    style = TelemetryMonoSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (dryRun.sampleItems.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Sample Resolved Paths (${dryRun.sampleItems.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        dryRun.sampleItems.take(8).forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.resolvedDestinationPath,
                                        style = TelemetryMonoSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = TelemetryFormatters.formatBytes(item.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                AdaptiveZstdBadge(isZstdActive = item.zstdDecision == ZstdDecision.ZSTD_L3)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onStartSync(dryRun.profileId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text("Start Verified Sync (${dryRun.filesToCopy} files)")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileEditorDialog(
    initial: SyncProfileEntity,
    pairedHubs: List<PairedHubEntity>,
    onPreviewPath: (SortingTemplate) -> String,
    onDismiss: () -> Unit,
    onSave: (SyncProfileEntity) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var sources by remember { mutableStateOf(initial.sourceUrisCsv) }
    var destinationType by remember { mutableStateOf(initial.destinationType) }
    var destinationId by remember { mutableStateOf(initial.destinationId) }
    var destinationDisplayName by remember { mutableStateOf(initial.destinationDisplayName) }
    var sortingTemplate by remember { mutableStateOf(initial.sortingTemplate) }
    var ignoreThumbnails by remember { mutableStateOf(initial.ignoreThumbnails) }
    var ignoreHidden by remember { mutableStateOf(initial.ignoreHiddenAndNomedia) }
    var ignoreTrashed by remember { mutableStateOf(initial.ignoreTrashed) }
    var minSizeKb by remember { mutableStateOf((initial.minFileSizeBytes / 1024L).toString()) }
    var ignoreGlobs by remember { mutableStateOf(initial.ignoreGlobsCsv) }
    var syncFromDateText by remember {
        mutableStateOf(
            initial.syncFromEpochMs?.let {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).format(it)
            }.orEmpty(),
        )
    }
    var wifiOnly by remember { mutableStateOf(initial.wifiOnly) }
    var requireUnmetered by remember { mutableStateOf(initial.requireUnmetered) }
    var requireCharging by remember { mutableStateOf(initial.requireCharging) }
    var allowedSsid by remember { mutableStateOf(initial.allowedSsid.orEmpty()) }
    var conflictPolicy by remember { mutableStateOf(initial.conflictPolicy) }
    var syncDirection by remember { mutableStateOf(initial.syncDirection) }
    var zstdLevel by remember { mutableFloatStateOf(initial.zstdLevel.toFloat()) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val current = sources.trim()
            sources = if (current.isEmpty()) uri.toString() else "$current\n$uri"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "New Sync Profile" else "Edit Sync Profile") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = sources,
                    onValueChange = { sources = it },
                    label = { Text("Source Folders (one per line)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = { folderPicker.launch(null) },
                        label = { Text("SAF Picker") },
                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = {
                            sources = listOf(sources, "/sdcard/DCIM/Camera")
                                .filter { it.isNotBlank() }.distinct().joinToString("\n")
                        },
                        label = { Text("+ Camera") },
                    )
                    AssistChip(
                        onClick = {
                            sources = listOf(sources, "/sdcard/Pictures/Screenshots")
                                .filter { it.isNotBlank() }.distinct().joinToString("\n")
                        },
                        label = { Text("+ Screenshots") },
                    )
                }

                Text("Destination", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DestinationType.entries.forEach { dt ->
                        FilterChip(
                            selected = destinationType == dt,
                            onClick = {
                                destinationType = dt
                                if (dt == DestinationType.PC_HUB) {
                                    pairedHubs.firstOrNull()?.let {
                                        destinationId = it.hubId
                                        destinationDisplayName = it.displayName
                                    }
                                }
                            },
                            label = { Text(dt.name) },
                        )
                    }
                }
                if (destinationType == DestinationType.PC_HUB && pairedHubs.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pairedHubs.forEach { hub ->
                            FilterChip(
                                selected = destinationId == hub.hubId,
                                onClick = {
                                    destinationId = hub.hubId
                                    destinationDisplayName = hub.displayName
                                },
                                label = { Text(hub.displayName) },
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = destinationId,
                        onValueChange = { destinationId = it },
                        label = { Text("Destination ID / Volume UUID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text("Sorting Template", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SortingTemplate.entries.forEach { tpl ->
                        FilterChip(
                            selected = sortingTemplate == tpl,
                            onClick = { sortingTemplate = tpl },
                            label = { Text(tpl.pattern) },
                        )
                    }
                }
                Text(
                    text = "Preview: ${onPreviewPath(sortingTemplate)}",
                    style = TelemetryMonoSmall,
                    color = MaterialTheme.colorScheme.primary,
                )

                Text("Ignore Rules & Cutoff", style = MaterialTheme.typography.titleSmall)
                ToggleRow("Ignore .thumbnails", ignoreThumbnails) { ignoreThumbnails = it }
                ToggleRow("Ignore hidden & .nomedia", ignoreHidden) { ignoreHidden = it }
                ToggleRow("Ignore .trashed / .pending", ignoreTrashed) { ignoreTrashed = it }

                OutlinedTextField(
                    value = minSizeKb,
                    onValueChange = { minSizeKb = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Min File Size (KB, 0 = all)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = ignoreGlobs,
                    onValueChange = { ignoreGlobs = it },
                    label = { Text("Ignore Globs (e.g. *.tmp, *.bak)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = syncFromDateText,
                    onValueChange = { syncFromDateText = it },
                    label = { Text("Sync From Date (YYYY-MM-DD, optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Network & Power Constraints", style = MaterialTheme.typography.titleSmall)
                ToggleRow("Wi-Fi Only", wifiOnly) { wifiOnly = it }
                ToggleRow("Require Unmetered Network", requireUnmetered) { requireUnmetered = it }
                ToggleRow("Require Charging (Overnight)", requireCharging) { requireCharging = it }
                OutlinedTextField(
                    value = allowedSsid,
                    onValueChange = { allowedSsid = it },
                    label = { Text("Allowed Wi-Fi SSID (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Conflict & Zstd Level (L${zstdLevel.toInt()})", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConflictPolicy.entries.forEach { cp ->
                        FilterChip(
                            selected = conflictPolicy == cp,
                            onClick = { conflictPolicy = cp },
                            label = { Text(cp.name) },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SyncDirection.entries.forEach { sd ->
                        FilterChip(
                            selected = syncDirection == sd,
                            onClick = { syncDirection = sd },
                            label = { Text(sd.name) },
                        )
                    }
                }
                Slider(
                    value = zstdLevel,
                    onValueChange = { zstdLevel = it },
                    valueRange = 1f..9f,
                    steps = 7,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedDate = syncFromDateText.trim().takeIf { it.isNotEmpty() }?.let {
                        runCatching {
                            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(it)?.time
                        }.getOrNull()
                    }
                    onSave(
                        initial.copy(
                            name = name.trim().ifBlank { "Sync Profile" },
                            sourceUrisCsv = sources.trim(),
                            destinationType = destinationType,
                            destinationId = destinationId.trim().ifBlank { "default" },
                            destinationDisplayName = destinationDisplayName.trim(),
                            sortingTemplate = sortingTemplate,
                            ignoreThumbnails = ignoreThumbnails,
                            ignoreHiddenAndNomedia = ignoreHidden,
                            ignoreTrashed = ignoreTrashed,
                            minFileSizeBytes = (minSizeKb.toLongOrNull() ?: 0L) * 1024L,
                            ignoreGlobsCsv = ignoreGlobs.trim(),
                            syncFromEpochMs = parsedDate,
                            wifiOnly = wifiOnly,
                            requireUnmetered = requireUnmetered,
                            requireCharging = requireCharging,
                            allowedSsid = allowedSsid.trim().ifBlank { null },
                            conflictPolicy = conflictPolicy,
                            syncDirection = syncDirection,
                            zstdLevel = zstdLevel.toInt().coerceIn(1, 9),
                        ),
                    )
                },
            ) {
                Text("Save Profile")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

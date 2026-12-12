package com.c7c9d5.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.transport.DiscoveredHub
import com.c7c9d5.transport.PairingQrPayload
import com.c7c9d5.ui.components.EmptyIllustrationKind
import com.c7c9d5.ui.components.IllustratedEmptyState
import com.c7c9d5.ui.components.TelemetryFormatters
import com.c7c9d5.ui.components.TelemetrySectionCard
import com.c7c9d5.ui.theme.LocalTelemetryColors
import com.c7c9d5.ui.theme.TelemetryMonoSmall
import com.c7c9d5.ui.viewmodel.PairingUiState

@Composable
fun PairingScreen(
    uiState: PairingUiState,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onParseUri: (String) -> Unit,
    onClaimPairing: () -> Unit,
    onUnpairHub: (String) -> Unit,
    onClearMessages: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val telemetry = LocalTelemetryColors.current
    var rawUri by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "pairing_header") {
            Column {
                Text(
                    text = "Pairing & Discovery",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "mDNS (_c7c9d5._tcp.) + Pinned TLS SHA-256 Verification",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Feedback banners
        if (!uiState.errorMessage.isNullOrBlank() || !uiState.successMessage.isNullOrBlank()) {
            item(key = "pairing_banner") {
                val isError = !uiState.errorMessage.isNullOrBlank()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isError) MaterialTheme.colorScheme.errorContainer else telemetry.verifiedContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = uiState.errorMessage ?: uiState.successMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else telemetry.onVerifiedContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onClearMessages) { Text("Dismiss") }
                    }
                }
            }
        }

        // QR Pairing URI & Pinned TLS Verification Card
        item(key = "qr_input") {
            TelemetrySectionCard(
                title = "QR Pairing URI",
                subtitle = "Scan or paste c7c9d5://pair?... from PC Hub Security Center",
            ) {
                OutlinedTextField(
                    value = rawUri,
                    onValueChange = { rawUri = it },
                    label = { Text("c7c9d5://pair?host=...&port=8443&fp=...&nonce=...") },
                    minLines = 2,
                    maxLines = 4,
                    textStyle = TelemetryMonoSmall,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) {
                                rawUri = clip
                                onParseUri(clip)
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paste")
                    }
                    Button(
                        onClick = { onParseUri(rawUri) },
                        enabled = rawUri.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Inspect Fingerprint")
                    }
                }

                AnimatedVisibility(visible = uiState.parsedPayload != null) {
                    uiState.parsedPayload?.let { payload ->
                        Spacer(Modifier.height(14.dp))
                        PinnedTlsVerificationCard(
                            payload = payload,
                            isClaiming = uiState.isClaiming,
                            onClaim = onClaimPairing,
                        )
                    }
                }
            }
        }

        // Live mDNS/NSD Discovery Card
        item(key = "mdns_discovery") {
            TelemetrySectionCard(
                title = "Nearby PC Hubs (LAN)",
                subtitle = "Service: _c7c9d5._tcp.",
                trailing = {
                    FilledTonalButton(
                        onClick = if (uiState.isDiscovering) onStopDiscovery else onStartDiscovery,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (uiState.isDiscovering) "Stop" else "Scan LAN")
                    }
                },
            ) {
                if (uiState.discoveredHubs.isEmpty()) {
                    Text(
                        text = if (uiState.isDiscovering) {
                            "Listening for _c7c9d5._tcp. broadcasts on your local Wi-Fi network…"
                        } else {
                            "Tap Scan LAN to discover running Windows PC Companion Hubs automatically."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        uiState.discoveredHubs.forEachIndexed { idx, hub ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            DiscoveredHubRow(
                                hub = hub,
                                onSelect = {
                                    rawUri = "c7c9d5://pair?host=${hub.host}&port=${hub.port}&fp=${hub.certSha256Fingerprint}&nonce=PASTE_NONCE&hubId=${hub.hubId}&name=${hub.displayName}"
                                },
                            )
                        }
                    }
                }
            }
        }

        // Paired Hubs List
        item(key = "paired_hubs_header") {
            Text(
                text = "Paired PC Hubs (${uiState.pairedHubs.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (uiState.pairedHubs.isEmpty()) {
            item(key = "no_hubs") {
                IllustratedEmptyState(
                    kind = EmptyIllustrationKind.NO_HUBS,
                    title = "No paired PC Hubs",
                    subtitle = "Open the c7c9d5 Windows PC Companion Security Center and copy or scan its pairing QR URI.",
                )
            }
        } else {
            items(uiState.pairedHubs, key = { it.hubId }) { hub ->
                PairedHubCard(
                    hub = hub,
                    onUnpair = { onUnpairHub(hub.hubId) },
                )
            }
        }
    }
}

@Composable
private fun PinnedTlsVerificationCard(
    payload: PairingQrPayload,
    isClaiming: Boolean,
    onClaim: () -> Unit,
) {
    val telemetry = LocalTelemetryColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = telemetry.verifiedContainer,
        border = BorderStroke(1.dp, telemetry.verifiedAccent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = telemetry.onVerifiedContainer,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Verify Pinned TLS Certificate",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = telemetry.onVerifiedContainer,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Hub: ${payload.displayName} (${payload.host}:${payload.port})",
                style = MaterialTheme.typography.bodySmall,
                color = telemetry.onVerifiedContainer,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "SHA-256: ${payload.certSha256Fingerprint.chunked(8).joinToString(" ")}",
                style = TelemetryMonoSmall,
                color = telemetry.onVerifiedContainer,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onClaim,
                enabled = !isClaiming,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                if (isClaiming) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Claiming Token…")
                } else {
                    Text("Verify & Pair Hub")
                }
            }
        }
    }
}

@Composable
private fun DiscoveredHubRow(
    hub: DiscoveredHub,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = hub.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${hub.host}:${hub.port} • fp ${TelemetryFormatters.formatShortFingerprint(hub.certSha256Fingerprint)}",
                style = TelemetryMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onSelect) {
            Text("Use Host")
        }
    }
}

@Composable
private fun PairedHubCard(
    hub: PairedHubEntity,
    onUnpair: () -> Unit,
) {
    val telemetry = LocalTelemetryColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Computer,
                contentDescription = null,
                tint = telemetry.verifiedAccent,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = hub.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${hub.lanHost}:${hub.lanPort} (USB :${hub.usbTunnelPort})",
                    style = TelemetryMonoSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "TLS SHA-256: ${TelemetryFormatters.formatShortFingerprint(hub.certSha256Fingerprint)}",
                    style = TelemetryMonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Last seen: ${TelemetryFormatters.formatTimestamp(hub.lastSeenEpochMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onUnpair) {
                Icon(Icons.Rounded.LinkOff, contentDescription = "Unpair hub")
            }
        }
    }
}

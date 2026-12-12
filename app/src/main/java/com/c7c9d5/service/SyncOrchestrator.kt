package com.c7c9d5.service

import android.content.Context
import android.net.Uri
import android.os.Build
import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.entity.SyncedFileRecordEntity
import com.c7c9d5.data.entity.TransferLogEntity
import com.c7c9d5.data.model.ActiveTransport
import com.c7c9d5.data.model.DestinationType
import com.c7c9d5.data.model.TransferDirection
import com.c7c9d5.data.model.TransferStatus
import com.c7c9d5.data.repository.C7C9D5Repository
import com.c7c9d5.engine.DryRunPlanner
import com.c7c9d5.engine.FastFingerprintEngine
import com.c7c9d5.engine.SortingAndIgnoreEngine
import com.c7c9d5.engine.TimestampEngine
import com.c7c9d5.engine.UsbOtgEngine
import com.c7c9d5.transport.DropZoneReceiver
import com.c7c9d5.transport.PinnedTlsClientFactory
import com.c7c9d5.transport.SyncEngineStateFlow
import com.c7c9d5.transport.TransportEndpoint
import com.c7c9d5.transport.TransportFailoverController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Orchestrates end-to-end non-destructive sync runs for a SyncProfileEntity:
 * - PC_HUB: 4 MiB chunked HTTPS + Adaptive Zstd + Wi-Fi <-> USB ADB failover + Quick Drop poll.
 * - USB_OTG: SAF volume copy with full SHA-256 readback verification.
 * - Records every verified file in Room `(destinationId, fastFingerprint)` and logs session telemetry.
 */
class SyncOrchestrator(
    private val context: Context,
    private val repository: C7C9D5Repository,
    private val timestampEngine: TimestampEngine,
    private val fingerprintEngine: FastFingerprintEngine,
    private val sortingAndIgnoreEngine: SortingAndIgnoreEngine,
    private val dryRunPlanner: DryRunPlanner,
    private val tlsClientFactory: PinnedTlsClientFactory,
    private val failoverController: TransportFailoverController,
    private val usbOtgEngine: UsbOtgEngine,
    private val dropZoneReceiver: DropZoneReceiver,
    val stateFlow: SyncEngineStateFlow
) {
    suspend fun runProfileSync(profileId: Long): Result<TransferLogEntity> = withContext(Dispatchers.IO) {
        val profile = repository.getProfile(profileId)
            ?: return@withContext Result.failure(IllegalArgumentException("Profile $profileId not found"))
        runProfileSync(profile)
    }

    suspend fun runProfileSync(profile: SyncProfileEntity): Result<TransferLogEntity> = withContext(Dispatchers.IO) {
        failoverController.resetControlFlags()
        val runSessionId = UUID.randomUUID().toString()
        val startedMs = System.currentTimeMillis()
        val deviceLabel = Build.MODEL?.ifBlank { "Android" } ?: "Android"

        val dryRun = dryRunPlanner.plan(profile, deviceLabel = deviceLabel, maxSamples = Int.MAX_VALUE)
        if (dryRun.errorMessage != null) {
            return@withContext Result.failure(IllegalStateException(dryRun.errorMessage))
        }

        stateFlow.update {
            it.copy(
                isRunning = true,
                isPaused = false,
                activeProfileId = profile.id,
                activeProfileName = profile.name,
                filesCompleted = 0,
                totalFiles = dryRun.filesToCopy,
                totalRawBytesTransferred = 0L,
                totalWireBytesTransferred = 0L,
                failoverCount = 0,
                lastError = null
            )
        }

        var filesTransferred = 0
        var totalRaw = 0L
        var totalWire = 0L
        var totalFailovers = 0
        var lastTransport = ActiveTransport.NONE
        var finalStatus = TransferStatus.VERIFIED
        var note = "Completed ${dryRun.filesToCopy} files (${dryRun.duplicatesSkipped} duplicates skipped)"

        try {
            when (profile.destinationType) {
                DestinationType.PC_HUB -> {
                    val hub = repository.getPairedHub(profile.destinationId)
                        ?: return@withContext Result.failure(
                            IllegalStateException("Paired PC Hub '${profile.destinationId}' not found")
                        )
                    val token = repository.getHubBearerToken(hub)
                        ?: return@withContext Result.failure(
                            IllegalStateException("Missing auth token for hub '${hub.displayName}'")
                        )
                    val client = tlsClientFactory.createClient(hub.certSha256Fingerprint, token)
                    val wifiEndpoint = TransportEndpoint(
                        transport = ActiveTransport.WIFI,
                        baseUrl = "https://${hub.lanHost}:${hub.lanPort}"
                    )
                    val usbEndpoint = TransportEndpoint(
                        transport = ActiveTransport.USB_ADB,
                        baseUrl = "https://127.0.0.1:${hub.usbTunnelPort}"
                    )

                    for (item in dryRun.sampleItems) {
                        val file = File(item.sourcePath)
                        if (!file.exists() || !file.canRead()) continue

                        val uploadResult = failoverController.uploadFileWithFailover(
                            client = client,
                            wifiEndpoint = wifiEndpoint,
                            usbEndpoint = usbEndpoint,
                            sourceFile = file,
                            relativeDestinationPath = item.resolvedDestinationPath,
                            captureEpochMs = item.captureEpochMs,
                            conflictPolicy = profile.conflictPolicy,
                            zstdLevel = profile.zstdLevel
                        ).getOrThrow()

                        filesTransferred++
                        totalRaw += uploadResult.rawBytes
                        totalWire += uploadResult.wireBytes
                        totalFailovers += uploadResult.failoverCount
                        lastTransport = uploadResult.finalTransport

                        val fullSha = fingerprintEngine.computeFullSha256(file)
                        repository.recordSyncedFile(
                            SyncedFileRecordEntity(
                                destinationId = profile.destinationId,
                                fastFingerprint = item.fastFingerprint,
                                relativePath = item.resolvedDestinationPath,
                                fileSizeBytes = item.sizeBytes,
                                fullSha256 = fullSha,
                                captureEpochMs = item.captureEpochMs,
                                destinationResolvedPath = uploadResult.resolvedPath,
                                verified = uploadResult.verified
                            )
                        )
                    }

                    // Also poll pending PC -> Phone Quick Drops over the same paired hub
                    runCatching { dropZoneReceiver.pollAndReceiveDrops(hub) }
                }

                DestinationType.USB_OTG -> {
                    val treeUri = Uri.parse(profile.destinationId)
                    lastTransport = ActiveTransport.USB_OTG
                    stateFlow.update { it.copy(activeTransport = ActiveTransport.USB_OTG) }

                    for (item in dryRun.sampleItems) {
                        val file = File(item.sourcePath)
                        if (!file.exists() || !file.canRead()) continue

                        val copyResult = usbOtgEngine.copyFileNonDestructive(
                            sourceFile = file,
                            otgTreeUri = treeUri,
                            relativeDestinationPath = item.resolvedDestinationPath
                        ).getOrThrow()

                        filesTransferred++
                        totalRaw += copyResult.rawBytes
                        totalWire += copyResult.rawBytes

                        repository.recordSyncedFile(
                            SyncedFileRecordEntity(
                                destinationId = profile.destinationId,
                                fastFingerprint = item.fastFingerprint,
                                relativePath = item.resolvedDestinationPath,
                                fileSizeBytes = item.sizeBytes,
                                fullSha256 = copyResult.verifiedSha256,
                                captureEpochMs = item.captureEpochMs,
                                destinationResolvedPath = copyResult.destinationRelativePath,
                                verified = true
                            )
                        )
                        stateFlow.update {
                            it.copy(
                                filesCompleted = filesTransferred,
                                currentFileName = file.name,
                                totalRawBytesTransferred = totalRaw,
                                totalWireBytesTransferred = totalWire
                            )
                        }
                    }
                }

                DestinationType.MTP_DEVICE -> {
                    lastTransport = ActiveTransport.USB_MTP
                    note = "MTP import ready via UsbMtpEngine when camera USB permission is granted"
                }
            }
            repository.markProfileSynced(profile.id)
        } catch (ce: CancellationException) {
            finalStatus = TransferStatus.ABORTED
            note = "Cancelled by user after $filesTransferred files"
        } catch (t: Throwable) {
            finalStatus = TransferStatus.FAILED
            note = t.message ?: "Sync failed"
        } finally {
            stateFlow.update {
                it.copy(
                    isRunning = false,
                    isPaused = false,
                    isFailoverInProgress = false
                )
            }
        }

        val direction = when (profile.destinationType) {
            DestinationType.PC_HUB -> TransferDirection.PHONE_TO_PC
            DestinationType.USB_OTG -> TransferDirection.OTG_BACKUP
            DestinationType.MTP_DEVICE -> TransferDirection.MTP_IMPORT
        }
        val log = TransferLogEntity(
            sessionId = runSessionId,
            profileId = profile.id,
            direction = direction,
            activeTransport = lastTransport,
            failoverCount = totalFailovers,
            filesTransferred = filesTransferred,
            rawBytes = totalRaw,
            wireBytes = totalWire,
            startedEpochMs = startedMs,
            finishedEpochMs = System.currentTimeMillis(),
            status = finalStatus,
            summaryNote = note
        )
        repository.recordTransferLog(log)
        if (finalStatus == TransferStatus.FAILED) {
            Result.failure(IllegalStateException(note))
        } else {
            Result.success(log)
        }
    }
}

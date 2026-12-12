package com.c7c9d5.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.c7c9d5.data.model.ActiveTransport
import com.c7c9d5.data.model.ConflictPolicy
import com.c7c9d5.data.model.DestinationType
import com.c7c9d5.data.model.DropDeliveryStatus
import com.c7c9d5.data.model.SortingTemplate
import com.c7c9d5.data.model.SyncDirection
import com.c7c9d5.data.model.TransferDirection
import com.c7c9d5.data.model.TransferStatus
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "sync_profiles")
data class SyncProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sourceUrisCsv: String,
    val destinationType: DestinationType,
    val destinationId: String,
    val destinationDisplayName: String = "",
    val sortingTemplate: SortingTemplate = SortingTemplate.YYYY_MM,
    val ignoreHiddenAndNomedia: Boolean = true,
    val ignoreTrashed: Boolean = true,
    val ignoreThumbnails: Boolean = true,
    val minFileSizeBytes: Long = 0L,
    val ignoreGlobsCsv: String = "",
    val syncFromEpochMs: Long? = null,
    val wifiOnly: Boolean = true,
    val allowedSsid: String? = null,
    val requireUnmetered: Boolean = true,
    val requireCharging: Boolean = false,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.SKIP_IDENTICAL,
    val syncDirection: SyncDirection = SyncDirection.ONE_WAY_APPEND,
    val zstdLevel: Int = 3,
    val enabled: Boolean = true,
    val lastSyncedEpochMs: Long? = null,
    val createdEpochMs: Long = System.currentTimeMillis()
) {
    fun sourceList(): List<String> = sourceUrisCsv
        .split('\n', ',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    fun ignoreGlobs(): List<String> = ignoreGlobsCsv
        .split('\n', ',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

@Serializable
@Entity(tableName = "paired_hubs")
data class PairedHubEntity(
    @PrimaryKey val hubId: String,
    val displayName: String,
    val lanHost: String,
    val lanPort: Int = 8443,
    val usbTunnelPort: Int = 8443,
    val certSha256Fingerprint: String,
    val isolatedRoot: String = "",
    val tokenKeyAlias: String,
    val capabilitiesJson: String = "{}",
    val lastSeenEpochMs: Long = System.currentTimeMillis(),
    val pairedEpochMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "synced_file_records",
    indices = [
        Index(value = ["destinationId", "fastFingerprint"], unique = true),
        Index(value = ["destinationId"]),
        Index(value = ["captureEpochMs"])
    ]
)
data class SyncedFileRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val destinationId: String,
    val fastFingerprint: String,
    val relativePath: String,
    val fileSizeBytes: Long,
    val fullSha256: String,
    val captureEpochMs: Long,
    val destinationResolvedPath: String,
    val verified: Boolean = true,
    val syncedEpochMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "transfer_logs",
    indices = [
        Index(value = ["startedEpochMs"]),
        Index(value = ["profileId"])
    ]
)
data class TransferLogEntity(
    @PrimaryKey val sessionId: String,
    val profileId: Long? = null,
    val direction: TransferDirection,
    val activeTransport: ActiveTransport,
    val failoverCount: Int = 0,
    val filesTransferred: Int = 0,
    val rawBytes: Long = 0L,
    val wireBytes: Long = 0L,
    val startedEpochMs: Long,
    val finishedEpochMs: Long? = null,
    val status: TransferStatus,
    val summaryNote: String = ""
) {
    val bytesSavedByZstd: Long
        get() = (rawBytes - wireBytes).coerceAtLeast(0L)
}

@Serializable
@Entity(
    tableName = "incoming_drops",
    indices = [Index(value = ["receivedEpochMs"])]
)
data class IncomingDropEntity(
    @PrimaryKey val dropId: String,
    val hubId: String,
    val filename: String,
    val savedLocalPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val originalMtimeEpochMs: Long,
    val verifiedSha256: String,
    val deliveryStatus: DropDeliveryStatus,
    val isApk: Boolean = false,
    val receivedEpochMs: Long = System.currentTimeMillis()
)

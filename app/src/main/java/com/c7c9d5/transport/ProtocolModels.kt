package com.c7c9d5.transport

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class V1CapabilitiesDto(
    val chunkedSync: Boolean = true,
    val adaptiveZstd: Boolean = true,
    val wifiUsbFailover: Boolean = true,
    val quickDrop: Boolean = true,
    val timestampRestore: Boolean = true
)

@Serializable
data class V2CapabilitiesDto(
    val hardlinkDualViews: Boolean = false,
    val burstGrouping: Boolean = false,
    val heicPreviews: Boolean = false,
    val secondaryMirror: Boolean = false,
    val bitRotVerifier: Boolean = false,
    val webhooks: Boolean = false,
    val versionArchiving: Boolean = false,
    val aes256GcmVault: Boolean = false,
    val offlineGeoTagging: Boolean = false
)

@Serializable
data class CapabilitiesDto(
    val v1: V1CapabilitiesDto = V1CapabilitiesDto(),
    val v2: V2CapabilitiesDto = V2CapabilitiesDto()
)

@Serializable
data class HealthResponse(
    val hubId: String,
    val hubName: String,
    val version: String,
    val protocolVersion: String = "1.0",
    val status: String = "ok",
    val capabilities: CapabilitiesDto = CapabilitiesDto()
)

@Serializable
data class PairClaimRequest(
    val nonce: String,
    val deviceId: String,
    val deviceName: String
)

@Serializable
data class PairClaimResponse(
    val deviceToken: String,
    val hubId: String,
    val hubName: String,
    val isolatedRoot: String = ""
)

@Serializable
data class SessionInitRequest(
    val sessionId: String,
    val relativePath: String,
    val totalBytes: Long,
    val compression: String,
    val expectedSha256: String,
    val captureEpochMs: Long,
    val mtimeEpochMs: Long,
    val conflictPolicy: String,
    val transport: String
)

@Serializable
data class SessionInitResponse(
    val sessionId: String,
    val committedOffset: Long,
    val status: String
)

@Serializable
data class SessionStatusResponse(
    val sessionId: String,
    val committedOffset: Long,
    val totalBytes: Long,
    val status: String,
    val transport: String
)

@Serializable
data class ChunkUploadResponse(
    val sessionId: String,
    val committedOffset: Long,
    val rawBytes: Long,
    val wireBytes: Long
)

@Serializable
data class SessionCommitRequest(
    val expectedSha256: String,
    val captureEpochMs: Long,
    val mtimeEpochMs: Long
)

@Serializable
data class SessionCommitResponse(
    val verified: Boolean,
    val resolvedPath: String,
    val rawBytes: Long,
    val wireBytes: Long
)

@Serializable
data class SessionAbortRequest(
    val reason: String? = null
)

@Serializable
data class SessionAbortResponse(
    val sessionId: String,
    val status: String,
    val stagingCleaned: Boolean
)

@Serializable
data class FailoverSignalRequest(
    val sessionId: String,
    val targetTransport: String,
    val usbPort: Int,
    val reason: String? = null
)

@Serializable
data class FailoverSignalResponse(
    val accepted: Boolean,
    val sessionId: String,
    val targetTransport: String,
    val usbPort: Int,
    val committedOffset: Long
)

@Serializable
data class DropItemDto(
    val dropId: String,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val mtimeEpochMs: Long,
    val status: String,
    val createdAtEpochMs: Long
)

@Serializable
data class PendingDropsResponse(
    val drops: List<DropItemDto> = emptyList()
)

@Serializable
data class DropAckRequest(
    val status: String = "DELIVERED",
    val savedPath: String,
    val verifiedSha256: String
)

@Serializable
data class DropAckResponse(
    val dropId: String,
    val status: String,
    val acknowledged: Boolean
)

@Serializable
data class AuditSummaryResponse(
    val totalTransfers: Long = 0L,
    val totalFilesVerified: Long = 0L,
    val totalRawBytes: Long = 0L,
    val totalWireBytes: Long = 0L,
    val zstdBytesSaved: Long = 0L,
    val failoverCount: Long = 0L,
    val dropsDelivered: Long = 0L
)

@Serializable
data class ApiErrorResponse(
    val error: String,
    val message: String,
    val details: JsonElement? = null
)

object ProtocolHeaders {
    const val AUTHORIZATION = "Authorization"
    const val CHUNK_COMPRESSION = "X-Chunk-Compression"
    const val CHUNK_RAW_SIZE = "X-Chunk-Raw-Size"
    const val TRANSPORT = "X-Transport"
    const val DROP_SHA256 = "X-Drop-Sha256"
    const val DROP_MTIME_MS = "X-Drop-Mtime-Ms"
    const val DROP_FILENAME = "X-Drop-Filename"
    const val DROP_MIME = "X-Drop-Mime"
}

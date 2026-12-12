package com.c7c9d5.transport

import com.c7c9d5.data.model.ActiveTransport
import com.c7c9d5.data.model.CompressionMode
import com.c7c9d5.data.model.ConflictPolicy
import com.c7c9d5.engine.AdaptiveZstdClassifier
import com.c7c9d5.engine.FastFingerprintEngine
import com.c7c9d5.engine.NativeZstdCodec
import com.c7c9d5.engine.PathConfinement
import com.c7c9d5.engine.ZstdCodec
import com.c7c9d5.engine.ZstdDecision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID

data class SyncEngineUiState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val activeProfileId: Long? = null,
    val activeProfileName: String = "",
    val activeTransport: ActiveTransport = ActiveTransport.NONE,
    val isFailoverInProgress: Boolean = false,
    val failoverBannerMessage: String? = null,
    val failoverCount: Int = 0,
    val currentFileName: String = "",
    val currentRelativePath: String = "",
    val filesCompleted: Int = 0,
    val totalFiles: Int = 0,
    val currentFileCommittedOffset: Long = 0L,
    val currentFileTotalBytes: Long = 0L,
    val totalRawBytesTransferred: Long = 0L,
    val totalWireBytesTransferred: Long = 0L,
    val currentSpeedBytesPerSec: Long = 0L,
    val etaSeconds: Long = 0L,
    val activeZstdDecision: ZstdDecision = ZstdDecision.BYPASS,
    val lastError: String? = null
) {
    val currentFileProgress: Float
        get() = if (currentFileTotalBytes > 0L) {
            (currentFileCommittedOffset.toFloat() / currentFileTotalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val zstdBytesSaved: Long
        get() = (totalRawBytesTransferred - totalWireBytesTransferred).coerceAtLeast(0L)
}

/**
 * Exposes the live reactive sync telemetry stream consumed by DashboardViewModel & SyncForegroundService.
 */
class SyncEngineStateFlow {
    private val _state = MutableStateFlow(SyncEngineUiState())
    val state: StateFlow<SyncEngineUiState> = _state.asStateFlow()

    fun update(transform: (SyncEngineUiState) -> SyncEngineUiState) {
        _state.update(transform)
    }

    fun reset() {
        _state.value = SyncEngineUiState()
    }
}

data class TransportEndpoint(
    val transport: ActiveTransport,
    val baseUrl: String
)

data class ChunkedUploadResult(
    val sessionId: String,
    val resolvedPath: String,
    val rawBytes: Long,
    val wireBytes: Long,
    val verified: Boolean,
    val finalTransport: ActiveTransport,
    val failoverCount: Int
)

/**
 * Speaks the shared `/api/v1/sessions/...` and `/api/v1/failover/signal` wire protocol
 * using 4 MiB chunks, Adaptive Zstd framing, and seamless Wi-Fi <-> USB ADB failover.
 */
class ChunkedSyncClient(
    private val zstdClassifier: AdaptiveZstdClassifier,
    private val fingerprintEngine: FastFingerprintEngine,
    private val zstdCodec: ZstdCodec = NativeZstdCodec()
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun initSession(
        client: OkHttpClient,
        baseUrl: String,
        request: SessionInitRequest
    ): SessionInitResponse {
        val body = json.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v1/sessions/init")
            .post(body)
            .build()
        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("sessions/init failed (${resp.code}): $raw")
            json.decodeFromString(SessionInitResponse.serializer(), raw)
        }
    }

    fun queryStatus(
        client: OkHttpClient,
        baseUrl: String,
        sessionId: String
    ): SessionStatusResponse {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/status")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("sessions/status failed (${resp.code}): $raw")
            json.decodeFromString(SessionStatusResponse.serializer(), raw)
        }
    }

    fun uploadChunk(
        client: OkHttpClient,
        baseUrl: String,
        sessionId: String,
        offset: Long,
        rawChunk: ByteArray,
        compressionMode: CompressionMode,
        zstdLevel: Int,
        transport: ActiveTransport
    ): ChunkUploadResponse {
        val wirePayload: ByteArray
        val effectiveMode: CompressionMode

        if (compressionMode == CompressionMode.ZSTD && rawChunk.isNotEmpty()) {
            val compressed = zstdCodec.compress(rawChunk, zstdLevel)
            if (compressed.size < rawChunk.size) {
                wirePayload = compressed
                effectiveMode = CompressionMode.ZSTD
            } else {
                wirePayload = rawChunk
                effectiveMode = CompressionMode.RAW
            }
        } else {
            wirePayload = rawChunk
            effectiveMode = CompressionMode.RAW
        }

        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/chunks/$offset")
            .put(wirePayload.toRequestBody(OCTET_STREAM))
            .header(ProtocolHeaders.CHUNK_COMPRESSION, effectiveMode.name)
            .header(ProtocolHeaders.CHUNK_RAW_SIZE, rawChunk.size.toString())
            .header(ProtocolHeaders.TRANSPORT, transport.name)
            .build()

        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("sessions/chunks failed (${resp.code}): $raw")
            json.decodeFromString(ChunkUploadResponse.serializer(), raw)
        }
    }

    fun commitSession(
        client: OkHttpClient,
        baseUrl: String,
        sessionId: String,
        expectedSha256: String,
        captureEpochMs: Long,
        mtimeEpochMs: Long
    ): SessionCommitResponse {
        val body = json.encodeToString(
            SessionCommitRequest(
                expectedSha256 = expectedSha256,
                captureEpochMs = captureEpochMs,
                mtimeEpochMs = mtimeEpochMs
            )
        ).toRequestBody(JSON_MEDIA_TYPE)

        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/commit")
            .post(body)
            .build()
        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("sessions/commit failed (${resp.code}): $raw")
            json.decodeFromString(SessionCommitResponse.serializer(), raw)
        }
    }

    fun abortSession(
        client: OkHttpClient,
        baseUrl: String,
        sessionId: String,
        reason: String? = null
    ): SessionAbortResponse {
        val body = json.encodeToString(SessionAbortRequest(reason = reason)).toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v1/sessions/$sessionId/abort")
            .post(body)
            .build()
        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("sessions/abort failed (${resp.code}): $raw")
            json.decodeFromString(SessionAbortResponse.serializer(), raw)
        }
    }

    fun signalFailover(
        client: OkHttpClient,
        baseUrl: String,
        sessionId: String,
        targetTransport: ActiveTransport,
        usbPort: Int,
        reason: String? = null
    ): FailoverSignalResponse {
        val body = json.encodeToString(
            FailoverSignalRequest(
                sessionId = sessionId,
                targetTransport = targetTransport.name,
                usbPort = usbPort,
                reason = reason
            )
        ).toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v1/failover/signal")
            .post(body)
            .build()
        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("failover/signal failed (${resp.code}): $raw")
            json.decodeFromString(FailoverSignalResponse.serializer(), raw)
        }
    }

    fun isEndpointHealthy(client: OkHttpClient, baseUrl: String): Boolean {
        return try {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/v1/health")
                .get()
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Throwable) {
            false
        }
    }

    fun classifyForUpload(file: File): ZstdDecision = zstdClassifier.classifyFile(file)

    fun computeUncompressedSha256(file: File): String = fingerprintEngine.computeFullSha256(file)

    companion object {
        const val CHUNK_SIZE_BYTES = 4 * 1024 * 1024 // 4 MiB
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
    }
}

/**
 * Coordinates mid-transfer Wi-Fi <-> USB ADB failover preserving exact `committedOffset`:
 * - Prefers USB ADB (`https://127.0.0.1:<usbPort>`) whenever reachable.
 * - On Wi-Fi: probes USB reachability between chunks; if USB becomes available, queries
 *   `/api/v1/sessions/{id}/status` over USB and seamlessly upgrades without resetting progress.
 * - On USB IOException: falls back to Wi-Fi LAN, queries `/api/v1/sessions/{id}/status`,
 *   and resumes from `committedOffset`.
 */
class TransportFailoverController(
    private val chunkedSyncClient: ChunkedSyncClient,
    val stateFlow: SyncEngineStateFlow,
    private val chunkSizeBytes: Int = ChunkedSyncClient.CHUNK_SIZE_BYTES
) {
    @Volatile
    private var paused: Boolean = false

    @Volatile
    private var cancelled: Boolean = false

    fun pause() {
        paused = true
        stateFlow.update { it.copy(isPaused = true) }
    }

    fun resume() {
        paused = false
        stateFlow.update { it.copy(isPaused = false) }
    }

    fun cancel() {
        cancelled = true
        paused = false
        stateFlow.update { it.copy(isRunning = false, isPaused = false) }
    }

    fun resetControlFlags() {
        paused = false
        cancelled = false
    }

    suspend fun uploadFileWithFailover(
        client: OkHttpClient,
        wifiEndpoint: TransportEndpoint,
        usbEndpoint: TransportEndpoint?,
        sourceFile: File,
        relativeDestinationPath: String,
        captureEpochMs: Long,
        conflictPolicy: ConflictPolicy = ConflictPolicy.SKIP_IDENTICAL,
        zstdLevel: Int = 3,
        sessionId: String = UUID.randomUUID().toString()
    ): Result<ChunkedUploadResult> = withContext(Dispatchers.IO) {
        try {
            val safePath = PathConfinement.sanitizeRelativePath(relativeDestinationPath)
            val totalBytes = sourceFile.length()
            val expectedSha256 = chunkedSyncClient.computeUncompressedSha256(sourceFile)
            val zstdDecision = chunkedSyncClient.classifyForUpload(sourceFile)

            var activeEndpoint = if (usbEndpoint != null && chunkedSyncClient.isEndpointHealthy(client, usbEndpoint.baseUrl)) {
                usbEndpoint
            } else {
                wifiEndpoint
            }
            var failoverCount = 0

            stateFlow.update {
                it.copy(
                    isRunning = true,
                    activeTransport = activeEndpoint.transport,
                    currentFileName = sourceFile.name,
                    currentRelativePath = safePath,
                    currentFileCommittedOffset = 0L,
                    currentFileTotalBytes = totalBytes,
                    activeZstdDecision = zstdDecision,
                    lastError = null
                )
            }

            val initResp = chunkedSyncClient.initSession(
                client = client,
                baseUrl = activeEndpoint.baseUrl,
                request = SessionInitRequest(
                    sessionId = sessionId,
                    relativePath = safePath,
                    totalBytes = totalBytes,
                    compression = zstdDecision.mode.name,
                    expectedSha256 = expectedSha256,
                    captureEpochMs = captureEpochMs,
                    mtimeEpochMs = sourceFile.lastModified().takeIf { it > 0L } ?: captureEpochMs,
                    conflictPolicy = conflictPolicy.name,
                    transport = activeEndpoint.transport.name
                )
            )

            var committedOffset = initResp.committedOffset
            var wireBytesAccum = 0L
            val startedMs = System.currentTimeMillis()
            val chunkBuffer = ByteArray(chunkSizeBytes)

            RandomAccessFile(sourceFile, "r").use { raf ->
                while (committedOffset < totalBytes) {
                    if (cancelled) {
                        runCatching {
                            chunkedSyncClient.abortSession(client, activeEndpoint.baseUrl, sessionId, "user_cancelled")
                        }
                        throw CancellationException("Transfer cancelled by user")
                    }
                    while (paused && !cancelled) {
                        Thread.sleep(150L)
                    }

                    // Opportunistic Wi-Fi -> USB auto-upgrade between chunks
                    if (activeEndpoint.transport == ActiveTransport.WIFI &&
                        usbEndpoint != null &&
                        chunkedSyncClient.isEndpointHealthy(client, usbEndpoint.baseUrl)
                    ) {
                        val upgradedOffset = performHandoff(
                            client = client,
                            from = activeEndpoint,
                            to = usbEndpoint,
                            sessionId = sessionId,
                            fallbackOffset = committedOffset,
                            bannerMessage = "Upgraded mid-file to USB (ADB) at ${committedOffset / (1024 * 1024)} MB"
                        )
                        if (upgradedOffset != null) {
                            activeEndpoint = usbEndpoint
                            committedOffset = upgradedOffset
                            failoverCount++
                        }
                    }

                    raf.seek(committedOffset)
                    val toRead = minOf(chunkSizeBytes.toLong(), totalBytes - committedOffset).toInt()
                    val actualRead = readFully(raf, chunkBuffer, toRead)
                    if (actualRead <= 0) break
                    val chunkBytes = if (actualRead == chunkBuffer.size) chunkBuffer else chunkBuffer.copyOf(actualRead)

                    try {
                        val chunkResp = chunkedSyncClient.uploadChunk(
                            client = client,
                            baseUrl = activeEndpoint.baseUrl,
                            sessionId = sessionId,
                            offset = committedOffset,
                            rawChunk = chunkBytes,
                            compressionMode = zstdDecision.mode,
                            zstdLevel = zstdLevel,
                            transport = activeEndpoint.transport
                        )
                        committedOffset = chunkResp.committedOffset
                        wireBytesAccum += chunkResp.wireBytes

                        val elapsedSec = ((System.currentTimeMillis() - startedMs) / 1000.0).coerceAtLeast(0.1)
                        val speedBps = (committedOffset / elapsedSec).toLong()
                        val remaining = (totalBytes - committedOffset).coerceAtLeast(0L)
                        val eta = if (speedBps > 0L) remaining / speedBps else 0L

                        stateFlow.update {
                            it.copy(
                                activeTransport = activeEndpoint.transport,
                                isFailoverInProgress = false,
                                failoverCount = it.failoverCount,
                                currentFileCommittedOffset = committedOffset,
                                totalRawBytesTransferred = it.totalRawBytesTransferred + actualRead,
                                totalWireBytesTransferred = it.totalWireBytesTransferred + chunkResp.wireBytes,
                                currentSpeedBytesPerSec = speedBps,
                                etaSeconds = eta
                            )
                        }
                    } catch (ioe: IOException) {
                        // Graceful USB -> Wi-Fi fallback (or Wi-Fi -> USB if USB is alive)
                        val alternate = if (activeEndpoint.transport == ActiveTransport.USB_ADB) {
                            wifiEndpoint
                        } else {
                            usbEndpoint
                        }
                        if (alternate != null && chunkedSyncClient.isEndpointHealthy(client, alternate.baseUrl)) {
                            val recoveredOffset = performHandoff(
                                client = client,
                                from = activeEndpoint,
                                to = alternate,
                                sessionId = sessionId,
                                fallbackOffset = committedOffset,
                                bannerMessage = "Seamless failover ${activeEndpoint.transport.name} → ${alternate.transport.name}"
                            )
                            if (recoveredOffset != null) {
                                activeEndpoint = alternate
                                committedOffset = recoveredOffset
                                failoverCount++
                                continue
                            }
                        }
                        throw ioe
                    }
                }
            }

            val commitResp = chunkedSyncClient.commitSession(
                client = client,
                baseUrl = activeEndpoint.baseUrl,
                sessionId = sessionId,
                expectedSha256 = expectedSha256,
                captureEpochMs = captureEpochMs,
                mtimeEpochMs = sourceFile.lastModified().takeIf { it > 0L } ?: captureEpochMs
            )

            stateFlow.update {
                it.copy(
                    filesCompleted = it.filesCompleted + 1,
                    currentFileCommittedOffset = totalBytes,
                    failoverBannerMessage = null,
                    isFailoverInProgress = false
                )
            }

            Result.success(
                ChunkedUploadResult(
                    sessionId = sessionId,
                    resolvedPath = commitResp.resolvedPath,
                    rawBytes = commitResp.rawBytes,
                    wireBytes = if (commitResp.wireBytes > 0L) commitResp.wireBytes else wireBytesAccum,
                    verified = commitResp.verified,
                    finalTransport = activeEndpoint.transport,
                    failoverCount = failoverCount
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            stateFlow.update { it.copy(lastError = t.message, isFailoverInProgress = false) }
            Result.failure(t)
        }
    }

    private fun performHandoff(
        client: OkHttpClient,
        from: TransportEndpoint,
        to: TransportEndpoint,
        sessionId: String,
        fallbackOffset: Long,
        bannerMessage: String
    ): Long? {
        stateFlow.update {
            it.copy(
                isFailoverInProgress = true,
                failoverBannerMessage = bannerMessage
            )
        }
        return try {
            val usbPort = if (to.transport == ActiveTransport.USB_ADB) {
                to.baseUrl.substringAfterLast(':').toIntOrNull() ?: HubDiscoveryManager.DEFAULT_USB_PORT
            } else {
                HubDiscoveryManager.DEFAULT_USB_PORT
            }
            val reason = when {
                from.transport == ActiveTransport.WIFI && to.transport == ActiveTransport.USB_ADB -> "USB_ATTACHED"
                from.transport == ActiveTransport.USB_ADB && to.transport == ActiveTransport.WIFI -> "USB_DETACHED"
                else -> "MANUAL"
            }
            runCatching {
                chunkedSyncClient.signalFailover(
                    client = client,
                    baseUrl = to.baseUrl,
                    sessionId = sessionId,
                    targetTransport = to.transport,
                    usbPort = usbPort,
                    reason = reason
                )
            }
            val status = chunkedSyncClient.queryStatus(client, to.baseUrl, sessionId)
            stateFlow.update {
                it.copy(
                    activeTransport = to.transport,
                    isFailoverInProgress = false,
                    failoverCount = it.failoverCount + 1,
                    failoverBannerMessage = bannerMessage
                )
            }
            status.committedOffset.coerceAtLeast(0L)
        } catch (_: Throwable) {
            stateFlow.update { it.copy(isFailoverInProgress = false) }
            fallbackOffset.takeIf { chunkedSyncClient.isEndpointHealthy(client, to.baseUrl) }
        }
    }

    private fun readFully(raf: RandomAccessFile, buf: ByteArray, length: Int): Int {
        var offset = 0
        while (offset < length) {
            val read = raf.read(buf, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        return offset
    }
}

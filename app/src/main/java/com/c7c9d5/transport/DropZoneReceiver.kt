package com.c7c9d5.transport

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.c7c9d5.data.entity.IncomingDropEntity
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.data.model.DropDeliveryStatus
import com.c7c9d5.data.repository.C7C9D5Repository
import com.c7c9d5.engine.FastFingerprintEngine
import com.c7c9d5.engine.NativeZstdCodec
import com.c7c9d5.engine.PathConfinement
import com.c7c9d5.engine.TimestampEngine
import com.c7c9d5.engine.TurboModeProvider
import com.c7c9d5.engine.ZstdCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Polls PC Hub `/api/v1/drops/pending`, downloads each drop atomically into
 * `/sdcard/Download/c7c9d5Drop/` via `.tmp` staging, verifies uncompressed SHA-256,
 * restores original timestamps, triggers MediaStore scan, acknowledges `/api/v1/drops/{id}/ack`,
 * and posts a "Drop Received" notification with Open / Install APK / Open Folder actions.
 */
class DropZoneReceiver(
    private val context: Context?,
    private val repository: C7C9D5Repository,
    private val tlsClientFactory: PinnedTlsClientFactory,
    private val fingerprintEngine: FastFingerprintEngine,
    private val timestampEngine: TimestampEngine,
    private val turboModeProvider: TurboModeProvider? = null,
    private val zstdCodec: ZstdCodec = NativeZstdCodec(),
    private val dropRootDir: File = defaultDropDirectory()
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun pollAndReceiveDrops(
        hub: PairedHubEntity,
        baseUrlOverride: String? = null,
        clientOverride: OkHttpClient? = null
    ): Result<List<IncomingDropEntity>> = withContext(Dispatchers.IO) {
        try {
            val token = repository.getHubBearerToken(hub)
                ?: return@withContext Result.failure(IllegalStateException("Missing bearer token for hub ${hub.hubId}"))
            val client = clientOverride ?: tlsClientFactory.createClient(hub.certSha256Fingerprint, token)
            val baseUrl = (baseUrlOverride ?: "https://${hub.lanHost}:${hub.lanPort}").trimEnd('/')

            val pendingReq = Request.Builder()
                .url("$baseUrl/api/v1/drops/pending")
                .get()
                .build()

            val pendingResp = client.newCall(pendingReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IOException("drops/pending failed (${resp.code}): $raw"))
                }
                json.decodeFromString(PendingDropsResponse.serializer(), raw)
            }

            val delivered = mutableListOf<IncomingDropEntity>()
            for (drop in pendingResp.drops) {
                val existing = repository.getIncomingDrop(drop.dropId)
                if (existing?.deliveryStatus == DropDeliveryStatus.DELIVERED) {
                    continue
                }
                val itemResult = downloadAndVerifyDrop(client, baseUrl, hub.hubId, drop)
                itemResult.getOrNull()?.let { delivered += it }
            }
            Result.success(delivered)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    internal suspend fun downloadAndVerifyDrop(
        client: OkHttpClient,
        baseUrl: String,
        hubId: String,
        drop: DropItemDto
    ): Result<IncomingDropEntity> = withContext(Dispatchers.IO) {
        var stagingTmp: File? = null
        try {
            dropRootDir.mkdirs()

            val downloadReq = Request.Builder()
                .url("$baseUrl/api/v1/drops/${drop.dropId}/download")
                .get()
                .build()

            var expectedSha = drop.sha256
            var mtimeMs = drop.mtimeEpochMs
            var mime = drop.mimeType
            var rawFilename = drop.filename
            var finalBytes: ByteArray

            client.newCall(downloadReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("drops/download failed (${resp.code})")
                }
                resp.header(ProtocolHeaders.DROP_SHA256)?.takeIf { it.isNotBlank() }?.let { expectedSha = it }
                resp.header(ProtocolHeaders.DROP_MTIME_MS)?.toLongOrNull()?.let { mtimeMs = it }
                resp.header(ProtocolHeaders.DROP_MIME)?.takeIf { it.isNotBlank() }?.let { mime = it }
                resp.header(ProtocolHeaders.DROP_FILENAME)?.takeIf { it.isNotBlank() }?.let { rawFilename = it }

                val bodyBytes = resp.body?.bytes() ?: throw IOException("Empty drop body")
                val contentEncoding = resp.header("Content-Encoding")?.lowercase(Locale.US)
                finalBytes = if (contentEncoding == "zstd" && drop.sizeBytes > 0L) {
                    zstdCodec.decompress(bodyBytes, drop.sizeBytes.toInt())
                } else {
                    bodyBytes
                }
            }

            // Strictly sanitize Quick Drop filename to a single basename (no '/', '\', '..', or null bytes)
            val safeBaseName = sanitizeDropBasename(rawFilename)
            val targetFile = PathConfinement.resolveConfinedFile(dropRootDir, safeBaseName)

            // Non-destructive collision avoidance: never overwrite an existing user file
            val finalFile = if (targetFile.exists()) {
                val base = targetFile.nameWithoutExtension
                val ext = targetFile.extension
                val uniqueName = if (ext.isEmpty()) "${base}_${drop.dropId.take(6)}" else "${base}_${drop.dropId.take(6)}.$ext"
                PathConfinement.resolveConfinedFile(dropRootDir, uniqueName)
            } else {
                targetFile
            }

            stagingTmp = File(dropRootDir, ".${finalFile.name}.${drop.dropId.take(8)}.tmp")
            stagingTmp.outputStream().use { out ->
                out.write(finalBytes)
                out.flush()
            }

            val actualSha = fingerprintEngine.computeFullSha256(stagingTmp!!)
            if (expectedSha.isNotBlank() && !actualSha.equals(expectedSha, ignoreCase = true)) {
                stagingTmp.delete() // internal .tmp staging cleanup only
                throw IOException("Drop SHA-256 verification failed: expected=$expectedSha actual=$actualSha")
            }

            if (!stagingTmp.renameTo(finalFile)) {
                stagingTmp.delete() // internal .tmp staging cleanup only
                throw IOException("Atomic rename failed for drop ${finalFile.name}")
            }

            timestampEngine.restoreTimestamp(finalFile, mtimeMs, context, turboModeProvider)

            val isApk = finalFile.extension.equals("apk", ignoreCase = true) ||
                mime.equals("application/vnd.android.package-archive", ignoreCase = true)

            val entity = IncomingDropEntity(
                dropId = drop.dropId,
                hubId = hubId,
                filename = finalFile.name,
                savedLocalPath = finalFile.absolutePath,
                mimeType = mime,
                sizeBytes = finalFile.length(),
                originalMtimeEpochMs = mtimeMs,
                verifiedSha256 = actualSha,
                deliveryStatus = DropDeliveryStatus.DELIVERED,
                isApk = isApk,
                receivedEpochMs = System.currentTimeMillis()
            )
            repository.recordIncomingDrop(entity)

            // Acknowledge delivery to PC Hub
            val ackBody = json.encodeToString(
                DropAckRequest(
                    status = "DELIVERED",
                    savedPath = finalFile.absolutePath,
                    verifiedSha256 = actualSha
                )
            ).toRequestBody(JSON_MEDIA_TYPE)
            val ackReq = Request.Builder()
                .url("$baseUrl/api/v1/drops/${drop.dropId}/ack")
                .post(ackBody)
                .build()
            runCatching { client.newCall(ackReq).execute().close() }

            postDropReceivedNotification(entity, finalFile)
            Result.success(entity)
        } catch (t: Throwable) {
            stagingTmp?.let { if (it.exists()) it.delete() } // internal .tmp staging cleanup only
            Result.failure(t)
        }
    }

    fun buildOpenDropIntent(drop: IncomingDropEntity): Intent? {
        val ctx = context ?: return null
        val file = File(drop.savedLocalPath)
        if (!file.exists()) return null
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, drop.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildInstallApkIntent(drop: IncomingDropEntity): Intent? {
        val ctx = context ?: return null
        val file = File(drop.savedLocalPath)
        if (!file.exists()) return null
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildOpenDropFolderIntent(): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(android.net.Uri.fromFile(dropRootDir), "resource/folder")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun postDropReceivedNotification(drop: IncomingDropEntity, file: File) {
        val ctx = context ?: return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                DROP_CHANNEL_ID,
                "Quick Drop Deliveries",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when files are pushed from PC Hub to this phone"
            }
            nm.createNotificationChannel(channel)
        }

        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openIntent = buildOpenDropIntent(drop)
        val openPending = openIntent?.let {
            PendingIntent.getActivity(ctx, drop.dropId.hashCode(), it, flags)
        }

        val builder = NotificationCompat.Builder(ctx, DROP_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Drop Received: ${file.name}")
            .setContentText("Saved to Download/c7c9d5Drop (SHA-256 verified)")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (openPending != null) {
            builder.setContentIntent(openPending)
            builder.addAction(0, "Open", openPending)
        }

        if (drop.isApk) {
            buildInstallApkIntent(drop)?.let { installIntent ->
                val pi = PendingIntent.getActivity(ctx, drop.dropId.hashCode() + 1, installIntent, flags)
                builder.addAction(0, "Install APK", pi)
            }
        }

        val folderPi = PendingIntent.getActivity(ctx, drop.dropId.hashCode() + 2, buildOpenDropFolderIntent(), flags)
        builder.addAction(0, "Open Folder", folderPi)

        try {
            nm.notify(drop.dropId.hashCode(), builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not yet granted on Android 13+
        }
    }

    companion object {
        const val DROP_CHANNEL_ID = "c7c9d5_quick_drop"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Enforces strict basename-only sanitization for Quick Drop filenames per PROTOCOL.md:
         * rejects null bytes, directory separators ('/', '\'), and '.' / '..' traversal segments.
         */
        fun sanitizeDropBasename(rawFilename: String): String {
            require(rawFilename.isNotBlank()) { "Drop filename must not be blank" }
            require('\u0000' !in rawFilename) { "Null byte in drop filename is forbidden" }
            require('/' !in rawFilename && '\\' !in rawFilename) {
                "Nested path separators are forbidden in Quick Drop filename: $rawFilename"
            }
            val trimmed = rawFilename.trim()
            require(trimmed.isNotEmpty() && trimmed != "." && trimmed != ".." && ".." !in trimmed) {
                "Invalid Quick Drop basename: $rawFilename"
            }
            return trimmed
        }

        fun defaultDropDirectory(): File {
            val downloads = try {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            } catch (_: Throwable) {
                File("/sdcard/Download")
            }
            return File(downloads, "c7c9d5Drop")
        }
    }
}

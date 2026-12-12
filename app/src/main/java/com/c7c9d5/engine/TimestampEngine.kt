package com.c7c9d5.engine

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class TimestampTier(val priority: Int) {
    TIER_1_EXIF(1),
    TIER_2_VIDEO_CONTAINER(2),
    TIER_3_MTP_METADATA(3),
    TIER_4_FILENAME_REGEX(4),
    TIER_5_FILESYSTEM(5)
}

data class ResolvedTimestamp(
    val captureEpochMs: Long,
    val tier: TimestampTier,
    val rawSourceValue: String
)

/**
 * Deterministic 5-tier timestamp extraction engine:
 *  Tier 1: EXIF DateTimeOriginal / DateTimeDigitized / DateTime + OffsetTimeOriginal
 *  Tier 2: Video container metadata (MP4/MOV creation_time UTC -> local normalized)
 *  Tier 3: MTP object capture/modification date (when importing from MTP cameras)
 *  Tier 4: Filename regex (IMG_20240519_143022, VID-20240519-WA0001, PXL_20240519_143022123, Screenshot_2024-05-19-14-30-22, etc.)
 *  Tier 5: Filesystem lastModified fallback
 */
class TimestampEngine(
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    fun resolve(
        file: File,
        mtpCaptureEpochMs: Long? = null,
        exifOverride: Map<String, String?>? = null,
        videoCreationTimeRaw: String? = null
    ): ResolvedTimestamp {
        // Tier 1: EXIF
        extractFromExif(file, exifOverride)?.let { return it }

        // Tier 2: Video Container
        extractFromVideoContainer(file, videoCreationTimeRaw)?.let { return it }

        // Tier 3: MTP Metadata
        if (mtpCaptureEpochMs != null && mtpCaptureEpochMs > MIN_VALID_EPOCH_MS) {
            return ResolvedTimestamp(
                captureEpochMs = mtpCaptureEpochMs,
                tier = TimestampTier.TIER_3_MTP_METADATA,
                rawSourceValue = mtpCaptureEpochMs.toString()
            )
        }

        // Tier 4: Filename Regex
        extractFromFilename(file.name)?.let { return it }

        // Tier 5: Filesystem lastModified
        val fsMs = file.lastModified().takeIf { it > MIN_VALID_EPOCH_MS } ?: System.currentTimeMillis()
        return ResolvedTimestamp(
            captureEpochMs = fsMs,
            tier = TimestampTier.TIER_5_FILESYSTEM,
            rawSourceValue = fsMs.toString()
        )
    }

    internal fun extractFromExif(
        file: File,
        exifOverride: Map<String, String?>? = null
    ): ResolvedTimestamp? {
        val rawDate: String?
        val rawOffset: String?

        if (exifOverride != null) {
            rawDate = exifOverride[ExifInterface.TAG_DATETIME_ORIGINAL]
                ?: exifOverride[ExifInterface.TAG_DATETIME_DIGITIZED]
                ?: exifOverride[ExifInterface.TAG_DATETIME]
            rawOffset = exifOverride[ExifInterface.TAG_OFFSET_TIME_ORIGINAL]
                ?: exifOverride[ExifInterface.TAG_OFFSET_TIME_DIGITIZED]
                ?: exifOverride[ExifInterface.TAG_OFFSET_TIME]
        } else {
            val ext = file.extension.lowercase(Locale.US)
            if (ext !in EXIF_EXTENSIONS || !file.exists() || !file.canRead()) return null
            val exif = try {
                ExifInterface(file.absolutePath)
            } catch (_: Throwable) {
                return null
            }
            rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            rawOffset = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED)
                ?: exif.getAttribute(ExifInterface.TAG_OFFSET_TIME)
        }

        val cleaned = rawDate?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("0000") } ?: return null
        val epochMs = parseExifDateTime(cleaned, rawOffset?.trim()) ?: return null
        return ResolvedTimestamp(
            captureEpochMs = epochMs,
            tier = TimestampTier.TIER_1_EXIF,
            rawSourceValue = if (rawOffset.isNullOrBlank()) cleaned else "$cleaned $rawOffset"
        )
    }

    internal fun extractFromVideoContainer(
        file: File,
        videoCreationTimeRaw: String? = null
    ): ResolvedTimestamp? {
        val raw = videoCreationTimeRaw ?: run {
            val ext = file.extension.lowercase(Locale.US)
            if (ext !in VIDEO_EXTENSIONS || !file.exists() || !file.canRead()) return null
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
            } catch (_: Throwable) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Throwable) {
                }
            }
        }

        val cleaned = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val epochMs = parseVideoContainerDate(cleaned) ?: return null
        return ResolvedTimestamp(
            captureEpochMs = epochMs,
            tier = TimestampTier.TIER_2_VIDEO_CONTAINER,
            rawSourceValue = cleaned
        )
    }

    fun extractFromFilename(filename: String): ResolvedTimestamp? {
        // Pattern A: Full date + time (e.g. IMG_20240519_143022, PXL_20240519_143022123, Screenshot_2024-05-19-14-30-22)
        DATETIME_REGEX.find(filename)?.let { match ->
            val y = match.groupValues[1].toIntOrNull() ?: return@let
            val m = match.groupValues[2].toIntOrNull() ?: return@let
            val d = match.groupValues[3].toIntOrNull() ?: return@let
            val hh = match.groupValues[4].toIntOrNull() ?: return@let
            val mm = match.groupValues[5].toIntOrNull() ?: return@let
            val ss = match.groupValues[6].toIntOrNull() ?: return@let
            if (isValidDate(y, m, d) && hh in 0..23 && mm in 0..59 && ss in 0..59) {
                val isUtcPixel = filename.startsWith("PXL_", ignoreCase = true)
                val zone = if (isUtcPixel) ZoneOffset.UTC else zoneId
                val epochMs = LocalDateTime.of(y, m, d, hh, mm, ss).atZone(zone).toInstant().toEpochMilli()
                return ResolvedTimestamp(
                    captureEpochMs = epochMs,
                    tier = TimestampTier.TIER_4_FILENAME_REGEX,
                    rawSourceValue = match.value
                )
            }
        }

        // Pattern B: Date only (e.g. IMG-20240519-WA0001.jpg, 2024-05-19_scan.pdf)
        DATE_ONLY_REGEX.find(filename)?.let { match ->
            val y = match.groupValues[1].toIntOrNull() ?: return@let
            val m = match.groupValues[2].toIntOrNull() ?: return@let
            val d = match.groupValues[3].toIntOrNull() ?: return@let
            if (isValidDate(y, m, d)) {
                val epochMs = LocalDateTime.of(y, m, d, 12, 0, 0).atZone(zoneId).toInstant().toEpochMilli()
                return ResolvedTimestamp(
                    captureEpochMs = epochMs,
                    tier = TimestampTier.TIER_4_FILENAME_REGEX,
                    rawSourceValue = match.value
                )
            }
        }

        return null
    }

    /**
     * Restores exact capture/mtime timestamp onto a destination file using:
     * 1) Java `setLastModified`
     * 2) Optional Turbo Mode POSIX `touch -d` when `setLastModified` is restricted by Android FUSE
     * 3) `MediaScannerConnection.scanFile` so Gallery/MediaStore indexes the restored date.
     */
    fun restoreTimestamp(
        file: File,
        epochMs: Long,
        context: Context? = null,
        turboModeProvider: TurboModeProvider? = null
    ): Boolean {
        if (!file.exists() || epochMs <= 0L) return false
        var restored = file.setLastModified(epochMs)
        if (!restored && turboModeProvider != null && turboModeProvider.currentState().isTurboActive) {
            restored = turboModeProvider.touchDestinationTimestamp(file, epochMs)
        }
        if (context != null) {
            try {
                MediaScannerConnection.scanFile(
                    context.applicationContext,
                    arrayOf(file.absolutePath),
                    null,
                    null
                )
            } catch (_: Throwable) {
            }
        }
        return restored
    }

    private fun parseExifDateTime(dateStr: String, offsetStr: String?): Long? {
        return try {
            val ldt = LocalDateTime.parse(dateStr, EXIF_FORMATTER)
            if (!offsetStr.isNullOrBlank()) {
                val offset = ZoneOffset.of(offsetStr)
                ldt.toInstant(offset).toEpochMilli()
            } else {
                ldt.atZone(zoneId).toInstant().toEpochMilli()
            }
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseVideoContainerDate(raw: String): Long? {
        // ISO-8601 with Z or offset (e.g. "2024-05-19T14:30:22.000Z" or "2024-05-19T14:30:22+02:00")
        try {
            return Instant.parse(raw).toEpochMilli()
        } catch (_: Throwable) {
        }
        try {
            return OffsetDateTime.parse(raw).toInstant().toEpochMilli()
        } catch (_: Throwable) {
        }
        // Android MediaMetadataRetriever compact UTC format: "20240519T143022.000Z" or "20240519T143022Z"
        val normalized = raw.replace(Regex("\\.\\d+Z$"), "Z")
        try {
            val ldt = LocalDateTime.parse(normalized.removeSuffix("Z"), COMPACT_VIDEO_FORMATTER)
            return ldt.toInstant(ZoneOffset.UTC).toEpochMilli()
        } catch (_: Throwable) {
        }
        return null
    }

    private fun isValidDate(year: Int, month: Int, day: Int): Boolean {
        if (year !in 1990..2100 || month !in 1..12 || day !in 1..31) return false
        return try {
            LocalDateTime.of(year, month, day, 0, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        private const val MIN_VALID_EPOCH_MS = 631_152_000_000L // 1990-01-01T00:00:00Z
        private val EXIF_FORMATTER = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.US)
        private val COMPACT_VIDEO_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.US)

        private val DATETIME_REGEX = Regex(
            """(?<!\d)((?:19|20)\d{2})[-_]?([01]\d)[-_]?([0-3]\d)[-_T ]?([0-2]\d)[-:_]?([0-5]\d)[-:_]?([0-5]\d)(?!\d)"""
        )
        private val DATE_ONLY_REGEX = Regex(
            """(?<!\d)((?:19|20)\d{2})[-_]?([01]\d)[-_]?([0-3]\d)(?!\d)"""
        )

        private val EXIF_EXTENSIONS = setOf(
            "jpg", "jpeg", "dng", "heic", "heif", "webp", "png", "tif", "tiff",
            "cr2", "cr3", "nef", "arw", "orf", "rw2", "raf"
        )
        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mov", "m4v", "3gp", "mkv", "webm", "avi"
        )
    }
}

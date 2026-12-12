package com.c7c9d5.engine

import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.model.SortingTemplate
import com.c7c9d5.data.repository.C7C9D5Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

data class CandidateFile(
    val sourceFile: File,
    val relativeSourcePath: String,
    val fileName: String = sourceFile.name,
    val sizeBytes: Long = sourceFile.length(),
    val captureEpochMs: Long,
    val deviceLabel: String = "Android"
)

data class DryRunItem(
    val sourcePath: String,
    val resolvedDestinationPath: String,
    val sizeBytes: Long,
    val captureEpochMs: Long,
    val zstdDecision: ZstdDecision,
    val fastFingerprint: String
)

data class DryRunPreviewState(
    val profileId: Long = 0L,
    val profileName: String = "",
    val isScanning: Boolean = false,
    val filesToCopy: Int = 0,
    val totalBytesToCopy: Long = 0L,
    val duplicatesSkipped: Int = 0,
    val duplicateBytesSaved: Long = 0L,
    val ignoredCount: Int = 0,
    val sampleItems: List<DryRunItem> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Strict path confinement helper: canonicalizes relative paths and rejects `..`,
 * absolute paths, drive prefixes, and null bytes.
 */
object PathConfinement {
    fun sanitizeRelativePath(rawPath: String): String {
        require(rawPath.isNotBlank()) { "Relative path must not be blank" }
        require('\u0000' !in rawPath) { "Null byte in path is forbidden" }

        val normalized = rawPath.replace('\\', '/')
        require(!normalized.startsWith("/")) { "Absolute path escape rejected: $rawPath" }
        require(!Regex("^[A-Za-z]:").containsMatchIn(normalized)) {
            "Drive-prefixed path escape rejected: $rawPath"
        }

        val segments = normalized.split('/').filter { it.isNotEmpty() }
        require(segments.isNotEmpty()) { "Empty path after normalization: $rawPath" }
        for (segment in segments) {
            require(segment != "." && segment != "..") {
                "Path traversal segment '$segment' rejected in: $rawPath"
            }
        }
        return segments.joinToString("/")
    }

    fun resolveConfinedFile(rootDir: File, relativePath: String): File {
        val safeRelative = sanitizeRelativePath(relativePath)
        val canonicalRoot = rootDir.canonicalFile
        val candidate = File(canonicalRoot, safeRelative).canonicalFile
        val rootPath = canonicalRoot.path.trimEnd(File.separatorChar) + File.separatorChar
        if (candidate.path != canonicalRoot.path && !candidate.path.startsWith(rootPath)) {
            throw SecurityException("Confined path escape detected: $relativePath -> ${candidate.path}")
        }
        return candidate
    }
}

class SortingAndIgnoreEngine(
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    fun shouldIgnore(
        relativePath: String,
        fileName: String,
        sizeBytes: Long,
        captureEpochMs: Long,
        profile: SyncProfileEntity,
        directoryHasNomedia: Boolean = false
    ): Boolean {
        val normalized = relativePath.replace('\\', '/')
        val segments = normalized.split('/').filter { it.isNotEmpty() }

        if (profile.ignoreThumbnails) {
            if (segments.any { it.equals(".thumbnails", ignoreCase = true) || it.equals("thumbnails", ignoreCase = true) }) {
                return true
            }
        }

        if (profile.ignoreHiddenAndNomedia) {
            if (directoryHasNomedia) return true
            if (fileName.equals(".nomedia", ignoreCase = true)) return true
            if (segments.any { it.startsWith(".") }) return true
        }

        if (profile.ignoreTrashed) {
            if (fileName.startsWith(".trashed", ignoreCase = true) ||
                fileName.startsWith(".pending-", ignoreCase = true) ||
                segments.any { it.equals(".Trash", ignoreCase = true) || it.equals(".trashed", ignoreCase = true) }
            ) {
                return true
            }
        }

        if (profile.minFileSizeBytes > 0L && sizeBytes < profile.minFileSizeBytes) {
            return true
        }

        val cutoff = profile.syncFromEpochMs
        if (cutoff != null && captureEpochMs < cutoff) {
            return true
        }

        for (glob in profile.ignoreGlobs()) {
            if (matchesGlob(glob, fileName) || matchesGlob(glob, normalized)) {
                return true
            }
        }

        return false
    }

    fun resolveDestinationPath(
        fileName: String,
        captureEpochMs: Long,
        template: SortingTemplate,
        deviceLabel: String = "Android"
    ): String {
        val safeFileName = sanitizeFileName(fileName)
        val dt = Instant.ofEpochMilli(captureEpochMs).atZone(zoneId)
        val year = "%04d".format(Locale.US, dt.year)
        val month = "%02d".format(Locale.US, dt.monthValue)
        val day = "%02d".format(Locale.US, dt.dayOfMonth)
        val safeDevice = sanitizeSegment(deviceLabel.ifBlank { "Android" })

        val rawRelative = when (template) {
            SortingTemplate.YYYY_MM -> "$year/$month/$safeFileName"
            SortingTemplate.YYYY_MM_DD -> "$year/$month/$day/$safeFileName"
            SortingTemplate.DEVICE_YYYY_MM -> "$safeDevice/$year/$month/$safeFileName"
            SortingTemplate.FILE_TYPE -> "${classifyFileTypeFolder(safeFileName)}/$year/$month/$safeFileName"
            SortingTemplate.FLAT -> safeFileName
        }
        return PathConfinement.sanitizeRelativePath(rawRelative)
    }

    internal fun matchesGlob(glob: String, target: String): Boolean {
        val regex = buildString {
            append('^')
            for (ch in glob) {
                when (ch) {
                    '*' -> append(".*")
                    '?' -> append('.')
                    '.', '+', '(', ')', '[', ']', '{', '}', '^', '$', '|', '\\' -> {
                        append('\\')
                        append(ch)
                    }
                    else -> append(ch)
                }
            }
            append('$')
        }
        return Regex(regex, RegexOption.IGNORE_CASE).matches(target)
    }

    private fun classifyFileTypeFolder(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "jpg", "jpeg", "heic", "heif", "webp", "png", "gif" -> "Photos"
            "dng", "raw", "cr2", "cr3", "nef", "arw", "orf", "rw2", "raf" -> "RAW"
            "mp4", "mov", "mkv", "m4v", "3gp", "webm", "avi" -> "Videos"
            "mp3", "aac", "m4a", "flac", "wav", "ogg", "opus" -> "Audio"
            "pdf", "docx", "xlsx", "pptx", "txt", "md", "csv" -> "Documents"
            else -> "Other"
        }
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.replace('\\', '_').replace('/', '_').replace("\u0000", "").trim()
        require(cleaned.isNotEmpty() && cleaned != "." && cleaned != "..") {
            "Invalid filename: $name"
        }
        return cleaned
    }

    private fun sanitizeSegment(segment: String): String =
        segment.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_').ifEmpty { "Device" }
}

/**
 * Non-writing Dry Run Planner: scans profile sources, applies ignore rules, computes fast
 * fingerprints against the Room multi-destination index, and emits a DryRunPreviewState
 * without writing or mutating a single byte.
 */
class DryRunPlanner(
    private val repository: C7C9D5Repository,
    private val timestampEngine: TimestampEngine,
    private val fingerprintEngine: FastFingerprintEngine,
    private val sortingAndIgnoreEngine: SortingAndIgnoreEngine,
    private val zstdClassifier: AdaptiveZstdClassifier
) {
    suspend fun plan(
        profile: SyncProfileEntity,
        deviceLabel: String = android.os.Build.MODEL ?: "Android",
        maxSamples: Int = 50
    ): DryRunPreviewState = withContext(Dispatchers.IO) {
        try {
            val knownFingerprints = repository.getKnownFingerprints(profile.destinationId)
            var filesToCopy = 0
            var totalBytesToCopy = 0L
            var duplicatesSkipped = 0
            var duplicateBytesSaved = 0L
            var ignoredCount = 0
            val samples = mutableListOf<DryRunItem>()

            for (sourcePath in profile.sourceList()) {
                val root = File(sourcePath)
                if (!root.exists() || !root.canRead()) continue

                val files = if (root.isFile) {
                    listOf(root)
                } else {
                    root.walkTopDown().filter { it.isFile }.toList()
                }

                for (file in files) {
                    val rel = if (root.isDirectory) {
                        file.relativeTo(root).path.replace('\\', '/')
                    } else {
                        file.name
                    }
                    val hasNomedia = file.parentFile?.let { File(it, ".nomedia").exists() } == true
                    val resolvedTs = timestampEngine.resolve(file)
                    val size = file.length()

                    if (sortingAndIgnoreEngine.shouldIgnore(
                            relativePath = rel,
                            fileName = file.name,
                            sizeBytes = size,
                            captureEpochMs = resolvedTs.captureEpochMs,
                            profile = profile,
                            directoryHasNomedia = hasNomedia
                        )
                    ) {
                        ignoredCount++
                        continue
                    }

                    val fp = fingerprintEngine.computeFastFingerprint(file)
                    if (fp in knownFingerprints) {
                        duplicatesSkipped++
                        duplicateBytesSaved += size
                        continue
                    }

                    val destPath = sortingAndIgnoreEngine.resolveDestinationPath(
                        fileName = file.name,
                        captureEpochMs = resolvedTs.captureEpochMs,
                        template = profile.sortingTemplate,
                        deviceLabel = deviceLabel
                    )
                    val zstdDecision = zstdClassifier.classifyFile(file)

                    filesToCopy++
                    totalBytesToCopy += size
                    if (samples.size < maxSamples) {
                        samples += DryRunItem(
                            sourcePath = file.absolutePath,
                            resolvedDestinationPath = destPath,
                            sizeBytes = size,
                            captureEpochMs = resolvedTs.captureEpochMs,
                            zstdDecision = zstdDecision,
                            fastFingerprint = fp
                        )
                    }
                }
            }

            DryRunPreviewState(
                profileId = profile.id,
                profileName = profile.name,
                isScanning = false,
                filesToCopy = filesToCopy,
                totalBytesToCopy = totalBytesToCopy,
                duplicatesSkipped = duplicatesSkipped,
                duplicateBytesSaved = duplicateBytesSaved,
                ignoredCount = ignoredCount,
                sampleItems = samples
            )
        } catch (t: Throwable) {
            DryRunPreviewState(
                profileId = profile.id,
                profileName = profile.name,
                isScanning = false,
                errorMessage = t.message ?: "Dry run failed"
            )
        }
    }
}

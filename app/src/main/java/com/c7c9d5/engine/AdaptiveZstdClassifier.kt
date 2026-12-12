package com.c7c9d5.engine

import com.c7c9d5.data.model.CompressionMode
import com.github.luben.zstd.Zstd
import java.io.File
import java.util.Locale
import kotlin.math.ln

enum class ZstdDecision(val mode: CompressionMode, val badgeLabel: String) {
    BYPASS(CompressionMode.RAW, "Bypass"),
    ZSTD_L3(CompressionMode.ZSTD, "Zstd L3")
}

interface ZstdCodec {
    fun compress(raw: ByteArray, level: Int = 3): ByteArray
    fun decompress(compressed: ByteArray, originalSize: Int): ByteArray
}

class NativeZstdCodec : ZstdCodec {
    override fun compress(raw: ByteArray, level: Int): ByteArray = Zstd.compress(raw, level)
    override fun decompress(compressed: ByteArray, originalSize: Int): ByteArray =
        Zstd.decompress(compressed, originalSize)
}

/**
 * Adaptive Zstd Classifier:
 * - Already-compressed media/archives bypass Zstd with zero CPU overhead.
 * - RAW photos, uncompressed bitmaps, and documents/text stream through Zstd Level 3.
 * - Unknown extensions undergo fast Shannon entropy sampling on the first 16KB
 *   (entropy < 7.2 bits/byte => compressible => ZSTD_L3; >= 7.2 => BYPASS).
 */
class AdaptiveZstdClassifier(
    private val entropyThreshold: Double = 7.2
) {
    fun classify(filename: String, mimeType: String? = null, sampleBytes: ByteArray? = null): ZstdDecision {
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext in BYPASS_EXTENSIONS) return ZstdDecision.BYPASS
        if (ext in COMPRESS_EXTENSIONS) return ZstdDecision.ZSTD_L3

        val mime = mimeType?.lowercase(Locale.US).orEmpty()
        if (mime.startsWith("image/jpeg") ||
            mime.startsWith("image/heic") ||
            mime.startsWith("image/heif") ||
            mime.startsWith("image/webp") ||
            mime.startsWith("video/") ||
            mime.startsWith("audio/mpeg") ||
            mime.startsWith("audio/aac") ||
            mime == "application/zip" ||
            mime == "application/vnd.android.package-archive"
        ) {
            return ZstdDecision.BYPASS
        }
        if (mime.startsWith("text/") ||
            mime == "application/json" ||
            mime == "application/xml" ||
            mime == "application/pdf" ||
            mime.startsWith("image/x-adobe-dng") ||
            mime == "image/tiff" ||
            mime == "image/bmp"
        ) {
            return ZstdDecision.ZSTD_L3
        }

        if (sampleBytes != null && sampleBytes.isNotEmpty()) {
            val entropy = shannonEntropy(sampleBytes)
            return if (entropy < entropyThreshold) ZstdDecision.ZSTD_L3 else ZstdDecision.BYPASS
        }

        return ZstdDecision.BYPASS
    }

    fun classifyFile(file: File, mimeType: String? = null): ZstdDecision {
        val ext = file.extension.lowercase(Locale.US)
        if (ext in BYPASS_EXTENSIONS) return ZstdDecision.BYPASS
        if (ext in COMPRESS_EXTENSIONS) return ZstdDecision.ZSTD_L3

        val sample = if (file.exists() && file.canRead() && file.length() > 0L) {
            val size = minOf(file.length(), ENTROPY_SAMPLE_BYTES.toLong()).toInt()
            ByteArray(size).also { buf ->
                file.inputStream().use { it.read(buf) }
            }
        } else {
            null
        }
        return classify(file.name, mimeType, sample)
    }

    internal fun shannonEntropy(bytes: ByteArray): Double {
        if (bytes.isEmpty()) return 0.0
        val counts = IntArray(256)
        for (b in bytes) {
            counts[b.toInt() and 0xFF]++
        }
        val total = bytes.size.toDouble()
        var entropy = 0.0
        for (c in counts) {
            if (c > 0) {
                val p = c / total
                entropy -= p * (ln(p) / LN_2)
            }
        }
        return entropy
    }

    companion object {
        private const val ENTROPY_SAMPLE_BYTES = 16 * 1024
        private val LN_2 = ln(2.0)

        val BYPASS_EXTENSIONS = setOf(
            "jpg", "jpeg", "heic", "heif", "webp", "avif", "jxl",
            "mp4", "mov", "mkv", "m4v", "webm", "3gp",
            "zip", "7z", "rar", "gz", "bz2", "xz", "zst", "apk", "aab", "xapk",
            "mp3", "aac", "m4a", "ogg", "opus", "flac"
        )

        val COMPRESS_EXTENSIONS = setOf(
            "dng", "raw", "cr2", "cr3", "nef", "arw", "orf", "rw2", "raf",
            "tif", "tiff", "bmp", "psd", "svg",
            "pdf", "docx", "xlsx", "pptx", "doc", "xls", "ppt", "odt", "ods",
            "txt", "md", "json", "xml", "yaml", "yml", "csv", "log", "sql",
            "kt", "java", "go", "ts", "tsx", "js", "py", "c", "cpp", "h", "html", "css",
            "wav", "pcm"
        )
    }
}

package com.c7c9d5.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class AdaptiveZstdClassifierTest {

    private val classifier = AdaptiveZstdClassifier()

    @Test
    fun alreadyCompressedMediaAndArchivesBypassZstd() {
        val bypassFiles = listOf(
            "photo.jpg", "shot.HEIC", "sticker.webp", "clip.mp4", "cinema.mov",
            "movie.mkv", "archive.zip", "app.apk", "song.mp3", "voice.aac"
        )
        for (name in bypassFiles) {
            assertEquals("Expected BYPASS for $name", ZstdDecision.BYPASS, classifier.classify(name))
        }
    }

    @Test
    fun rawImagesAndDocumentsUseZstdLevel3() {
        val compressFiles = listOf(
            "IMG_001.dng", "DSC_001.raw", "scan.tiff", "bitmap.bmp",
            "contract.pdf", "report.docx", "budget.xlsx", "notes.txt", "config.json"
        )
        for (name in compressFiles) {
            assertEquals("Expected ZSTD_L3 for $name", ZstdDecision.ZSTD_L3, classifier.classify(name))
        }
    }

    @Test
    fun unknownExtensionUsesShannonEntropySampling() {
        // Low-entropy repetitive payload -> ZSTD_L3
        val lowEntropy = ByteArray(4096) { (it % 4).toByte() }
        assertEquals(ZstdDecision.ZSTD_L3, classifier.classify("custom.dat", sampleBytes = lowEntropy))

        // High-entropy pseudo-random payload -> BYPASS
        val highEntropy = Random(42).nextBytes(4096)
        assertEquals(ZstdDecision.BYPASS, classifier.classify("encrypted.dat", sampleBytes = highEntropy))
    }
}

package com.c7c9d5.engine

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

class TimestampEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = TimestampEngine(zoneId = ZoneOffset.UTC)

    @Test
    fun tier1ExifTakesPriorityOverAllOtherTiers() {
        val file = tempFolder.newFile("IMG_20200101_000000.jpg")
        val exifMap = mapOf(
            ExifInterface.TAG_DATETIME_ORIGINAL to "2024:05:19 14:30:22",
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL to "+02:00"
        )
        val resolved = engine.resolve(
            file = file,
            mtpCaptureEpochMs = 1_600_000_000_000L,
            exifOverride = exifMap,
            videoCreationTimeRaw = "2022-01-01T00:00:00Z"
        )
        assertEquals(TimestampTier.TIER_1_EXIF, resolved.tier)
        // 14:30:22 +02:00 == 12:30:22 UTC
        val expected = LocalDateTime.of(2024, 5, 19, 12, 30, 22).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(expected, resolved.captureEpochMs)
    }

    @Test
    fun tier2VideoContainerUtcNormalized() {
        val file = tempFolder.newFile("VID_20200101_000000.mp4")
        val resolved = engine.resolve(
            file = file,
            videoCreationTimeRaw = "20240519T143022.000Z"
        )
        assertEquals(TimestampTier.TIER_2_VIDEO_CONTAINER, resolved.tier)
        val expected = Instant.parse("2024-05-19T14:30:22Z").toEpochMilli()
        assertEquals(expected, resolved.captureEpochMs)
    }

    @Test
    fun tier3MtpMetadataUsedWhenNoExifOrVideo() {
        val file = tempFolder.newFile("DSC00123.arw")
        val mtpTs = Instant.parse("2024-03-10T09:15:00Z").toEpochMilli()
        val resolved = engine.resolve(file = file, mtpCaptureEpochMs = mtpTs)
        assertEquals(TimestampTier.TIER_3_MTP_METADATA, resolved.tier)
        assertEquals(mtpTs, resolved.captureEpochMs)
    }

    @Test
    fun tier4FilenameRegexParsesStandardAndPixelAndWhatsapp() {
        val pixel = engine.extractFromFilename("PXL_20240519_143022123.jpg")
        assertNotNull(pixel)
        assertEquals(TimestampTier.TIER_4_FILENAME_REGEX, pixel!!.tier)
        assertEquals(Instant.parse("2024-05-19T14:30:22Z").toEpochMilli(), pixel.captureEpochMs)

        val whatsapp = engine.extractFromFilename("IMG-20240519-WA0001.jpg")
        assertNotNull(whatsapp)
        assertEquals(TimestampTier.TIER_4_FILENAME_REGEX, whatsapp!!.tier)
        assertEquals(Instant.parse("2024-05-19T12:00:00Z").toEpochMilli(), whatsapp.captureEpochMs)
    }

    @Test
    fun tier5FilesystemFallbackWhenNothingElseMatches() {
        val file = tempFolder.newFile("random_notes.bin")
        val fsTime = Instant.parse("2024-06-01T08:00:00Z").toEpochMilli()
        file.setLastModified(fsTime)
        val resolved = engine.resolve(file = file)
        assertEquals(TimestampTier.TIER_5_FILESYSTEM, resolved.tier)
        assertEquals(fsTime, resolved.captureEpochMs)
    }
}

package com.c7c9d5.engine

import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.model.DestinationType
import com.c7c9d5.data.model.SortingTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

class SortingAndIgnoreEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = SortingAndIgnoreEngine(zoneId = ZoneOffset.UTC)

    private val baseProfile = SyncProfileEntity(
        id = 1L,
        name = "Camera Backup",
        sourceUrisCsv = "/sdcard/DCIM/Camera",
        destinationType = DestinationType.PC_HUB,
        destinationId = "hub-01",
        ignoreHiddenAndNomedia = true,
        ignoreTrashed = true,
        ignoreThumbnails = true,
        minFileSizeBytes = 1024L,
        ignoreGlobsCsv = "*.tmp, *_draft.*",
        syncFromEpochMs = Instant.parse("2024-01-01T00:00:00Z").toEpochMilli()
    )

    @Test
    fun sortingTemplatesResolveExpectedPaths() {
        val ts = Instant.parse("2024-05-19T14:30:22Z").toEpochMilli()
        assertEquals("2024/05/IMG_001.jpg", engine.resolveDestinationPath("IMG_001.jpg", ts, SortingTemplate.YYYY_MM))
        assertEquals("2024/05/19/IMG_001.jpg", engine.resolveDestinationPath("IMG_001.jpg", ts, SortingTemplate.YYYY_MM_DD))
        assertEquals("Pixel_9/2024/05/IMG_001.jpg", engine.resolveDestinationPath("IMG_001.jpg", ts, SortingTemplate.DEVICE_YYYY_MM, "Pixel 9"))
        assertEquals("RAW/2024/05/DSC_01.dng", engine.resolveDestinationPath("DSC_01.dng", ts, SortingTemplate.FILE_TYPE))
        assertEquals("IMG_001.jpg", engine.resolveDestinationPath("IMG_001.jpg", ts, SortingTemplate.FLAT))
    }

    @Test
    fun ignoreRulesFilterThumbnailsTrashedNomediaSizeGlobsAndCutoff() {
        val validTs = Instant.parse("2024-05-19T00:00:00Z").toEpochMilli()
        val oldTs = Instant.parse("2023-12-31T23:59:59Z").toEpochMilli()

        assertTrue(engine.shouldIgnore(".thumbnails/thumb.jpg", "thumb.jpg", 5000L, validTs, baseProfile))
        assertTrue(engine.shouldIgnore("DCIM/.trashed-1234-IMG.jpg", ".trashed-1234-IMG.jpg", 5000L, validTs, baseProfile))
        assertTrue(engine.shouldIgnore("DCIM/photo.jpg", "photo.jpg", 5000L, validTs, baseProfile, directoryHasNomedia = true))
        assertTrue(engine.shouldIgnore("DCIM/tiny.jpg", "tiny.jpg", 512L, validTs, baseProfile))
        assertTrue(engine.shouldIgnore("DCIM/edit_draft.dng", "edit_draft.dng", 5000L, validTs, baseProfile))
        assertTrue(engine.shouldIgnore("DCIM/old.jpg", "old.jpg", 5000L, oldTs, baseProfile))

        assertFalse(engine.shouldIgnore("DCIM/IMG_20240519.jpg", "IMG_20240519.jpg", 4096L, validTs, baseProfile))
    }

    @Test(expected = IllegalArgumentException::class)
    fun pathConfinementRejectsParentTraversal() {
        PathConfinement.sanitizeRelativePath("../../etc/passwd")
    }

    @Test(expected = IllegalArgumentException::class)
    fun pathConfinementRejectsAbsoluteUnixPath() {
        PathConfinement.sanitizeRelativePath("/etc/shadow")
    }

    @Test(expected = IllegalArgumentException::class)
    fun pathConfinementRejectsWindowsDrivePrefix() {
        PathConfinement.sanitizeRelativePath("C:\\Windows\\System32\\cmd.exe")
    }

    @Test
    fun pathConfinementAllowsSafeRelativePathInsideRoot() {
        val root = tempFolder.newFolder("drop_root")
        val resolved = PathConfinement.resolveConfinedFile(root, "2024/05/photo.jpg")
        assertTrue(resolved.canonicalPath.startsWith(root.canonicalPath + File.separator))
    }
}

package com.c7c9d5.engine

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

data class UsbOtgVolume(
    val uuid: String,
    val displayName: String,
    val isMounted: Boolean,
    val treeUri: Uri? = null
)

data class OtgCopyResult(
    val destinationRelativePath: String,
    val rawBytes: Long,
    val verifiedSha256: String
)

/**
 * Strictly non-destructive USB OTG backup engine using Storage Access Framework (SAF)
 * and Android StorageVolume UUID identification. Never deletes or moves source files.
 */
class UsbOtgEngine(
    private val context: Context,
    private val fingerprintEngine: FastFingerprintEngine
) {
    fun listRemovableVolumes(): List<UsbOtgVolume> {
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: return emptyList()
        return storageManager.storageVolumes
            .filter { it.isRemovable && !it.isPrimary }
            .map { vol ->
                UsbOtgVolume(
                    uuid = vol.uuid ?: vol.getDescription(context),
                    displayName = vol.getDescription(context),
                    isMounted = vol.state == android.os.Environment.MEDIA_MOUNTED
                )
            }
    }

    /**
     * Copies a single source file into the SAF tree root under `relativeDestinationPath`,
     * creating parent directories as needed and verifying uncompressed SHA-256 on readback.
     */
    suspend fun copyFileNonDestructive(
        sourceFile: File,
        otgTreeUri: Uri,
        relativeDestinationPath: String,
        mimeType: String = "application/octet-stream"
    ): Result<OtgCopyResult> = withContext(Dispatchers.IO) {
        try {
            val safePath = PathConfinement.sanitizeRelativePath(relativeDestinationPath)
            val rootDoc = DocumentFile.fromTreeUri(context, otgTreeUri)
                ?: return@withContext Result.failure(IOException("Unable to open USB OTG tree URI"))

            val segments = safePath.split('/')
            val fileName = segments.last()
            var currentDir = rootDoc

            for (dirName in segments.dropLast(1)) {
                currentDir = currentDir.findFile(dirName)?.takeIf { it.isDirectory }
                    ?: currentDir.createDirectory(dirName)
                    ?: return@withContext Result.failure(IOException("Failed to create OTG directory: $dirName"))
            }

            // Non-destructive: if a file with the same name exists, keep it intact and return existing or auto-rename
            val targetName = if (currentDir.findFile(fileName) != null) {
                val base = fileName.substringBeforeLast('.', fileName)
                val ext = fileName.substringAfterLast('.', "")
                val suffix = System.currentTimeMillis()
                if (ext.isEmpty()) "${base}_$suffix" else "${base}_$suffix.$ext"
            } else {
                fileName
            }

            val destDoc = currentDir.createFile(mimeType, targetName)
                ?: return@withContext Result.failure(IOException("Failed to create OTG file: $targetName"))

            val md = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L

            sourceFile.inputStream().buffered(BUFFER_SIZE).use { input ->
                context.contentResolver.openOutputStream(destDoc.uri, "w")?.buffered(BUFFER_SIZE)?.use { output ->
                    val buf = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        md.update(buf, 0, read)
                        totalBytes += read
                    }
                    output.flush()
                } ?: return@withContext Result.failure(IOException("Failed to open OTG output stream"))
            }

            val expectedSha = md.digest().joinToString("") { "%02x".format(it) }
            val verifySha = context.contentResolver.openInputStream(destDoc.uri)?.use { readback ->
                fingerprintEngine.computeFullSha256(readback)
            } ?: return@withContext Result.failure(IOException("Failed to verify OTG written file"))

            if (!expectedSha.equals(verifySha, ignoreCase = true)) {
                return@withContext Result.failure(IOException("SHA-256 mismatch on OTG copy: expected=$expectedSha actual=$verifySha"))
            }

            Result.success(
                OtgCopyResult(
                    destinationRelativePath = safePath,
                    rawBytes = totalBytes,
                    verifiedSha256 = verifySha
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    companion object {
        private const val BUFFER_SIZE = 128 * 1024
    }
}

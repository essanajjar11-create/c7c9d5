package com.c7c9d5.engine

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.mtp.MtpDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class MtpCameraDevice(
    val deviceName: String,
    val manufacturer: String,
    val productName: String,
    val serialNumber: String
)

data class MtpMediaObject(
    val objectHandle: Int,
    val fileName: String,
    val sizeBytes: Long,
    val dateCreatedEpochMs: Long,
    val dateModifiedEpochMs: Long
)

/**
 * Direct `android.mtp.MtpDevice` camera importer.
 * Strictly read-only on the connected camera: never invokes `deleteObject`.
 * Imports into staging `.tmp` files and atomically renames after timestamp restoration.
 */
class UsbMtpEngine(
    private val context: Context,
    private val timestampEngine: TimestampEngine
) {
    fun listAttachedMtpDevices(): List<MtpCameraDevice> {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return emptyList()
        return usbManager.deviceList.values.map { device ->
            MtpCameraDevice(
                deviceName = device.deviceName,
                manufacturer = device.manufacturerName ?: "USB",
                productName = device.productName ?: "MTP Camera",
                serialNumber = try {
                    device.serialNumber ?: device.deviceName
                } catch (_: SecurityException) {
                    device.deviceName
                }
            )
        }
    }

    suspend fun scanObjects(usbDevice: UsbDevice): Result<List<MtpMediaObject>> = withContext(Dispatchers.IO) {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return@withContext Result.failure(IllegalStateException("UsbManager unavailable"))
        if (!usbManager.hasPermission(usbDevice)) {
            return@withContext Result.failure(SecurityException("USB permission not granted for ${usbDevice.deviceName}"))
        }
        val connection = usbManager.openDevice(usbDevice)
            ?: return@withContext Result.failure(IOException("Could not open USB device ${usbDevice.deviceName}"))

        val mtp = MtpDevice(usbDevice)
        try {
            if (!mtp.open(connection)) {
                return@withContext Result.failure(IOException("Failed to open MTP session"))
            }
            val objects = mutableListOf<MtpMediaObject>()
            val storageIds = mtp.storageIds ?: intArrayOf()
            for (storageId in storageIds) {
                val handles = mtp.getObjectHandles(storageId, 0, 0) ?: continue
                for (handle in handles) {
                    val info = mtp.getObjectInfo(handle) ?: continue
                    if (info.compressedSizeLong <= 0L) continue
                    objects += MtpMediaObject(
                        objectHandle = handle,
                        fileName = info.name ?: "MTP_$handle.bin",
                        sizeBytes = info.compressedSizeLong,
                        dateCreatedEpochMs = info.dateCreated,
                        dateModifiedEpochMs = info.dateModified
                    )
                }
            }
            Result.success(objects)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            try {
                mtp.close()
            } catch (_: Throwable) {
            }
        }
    }

    suspend fun importObjectNonDestructive(
        usbDevice: UsbDevice,
        mediaObject: MtpMediaObject,
        destinationRoot: File,
        relativeDestinationPath: String
    ): Result<File> = withContext(Dispatchers.IO) {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return@withContext Result.failure(IllegalStateException("UsbManager unavailable"))
        val connection = usbManager.openDevice(usbDevice)
            ?: return@withContext Result.failure(IOException("Unable to open USB device"))

        val mtp = MtpDevice(usbDevice)
        try {
            if (!mtp.open(connection)) {
                return@withContext Result.failure(IOException("Failed to open MTP session"))
            }
            val targetFile = PathConfinement.resolveConfinedFile(destinationRoot, relativeDestinationPath)
            targetFile.parentFile?.mkdirs()

            val stagingTmp = File(targetFile.parentFile, ".${targetFile.name}.c7c9d5.tmp")
            val imported = mtp.importFile(mediaObject.objectHandle, stagingTmp.absolutePath)
            if (!imported) {
                stagingTmp.delete() // internal .tmp staging cleanup only
                return@withContext Result.failure(IOException("MTP import failed for ${mediaObject.fileName}"))
            }

            if (!stagingTmp.renameTo(targetFile)) {
                stagingTmp.delete() // internal .tmp staging cleanup only
                return@withContext Result.failure(IOException("Atomic rename failed for ${targetFile.name}"))
            }

            val resolvedTs = timestampEngine.resolve(
                file = targetFile,
                mtpCaptureEpochMs = mediaObject.dateCreatedEpochMs.takeIf { it > 0L } ?: mediaObject.dateModifiedEpochMs
            )
            timestampEngine.restoreTimestamp(targetFile, resolvedTs.captureEpochMs, context)

            Result.success(targetFile)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            try {
                mtp.close()
            } catch (_: Throwable) {
            }
        }
    }
}

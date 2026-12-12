package com.c7c9d5.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import java.io.File

/**
 * Helper for launching safe Android intents for Incoming Drops (Open, Install APK, Open Folder)
 * and sharing exported CSV/JSON reports via FileProvider.
 */
object DropIntentHelper {
    private fun authority(context: Context): String = "${context.packageName}.fileprovider"

    fun openFile(context: Context, localPath: String, mimeType: String): Boolean {
        val file = File(localPath)
        if (!file.exists()) return false
        return runCatching {
            val uri: Uri = FileProvider.getUriForFile(context, authority(context), file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun installApk(context: Context, localPath: String): Boolean {
        val file = File(localPath)
        if (!file.exists()) return false
        return runCatching {
            val uri: Uri = FileProvider.getUriForFile(context, authority(context), file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openDropFolder(context: Context): Boolean {
        return runCatching {
            val dropDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "c7c9d5Drop",
            )
            if (!dropDir.exists()) dropDir.mkdirs()
            val intent = Intent(Intent.ACTION_VIEW).apply {
                val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary:Download%2Fc7c9d5Drop")
                setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse {
            runCatching {
                val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(fallback, "Open c7c9d5Drop").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
    }

    fun shareExportFile(context: Context, file: File, mimeType: String): Boolean {
        if (!file.exists()) return false
        return runCatching {
            val uri: Uri = FileProvider.getUriForFile(context, authority(context), file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}

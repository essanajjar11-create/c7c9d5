package com.c7c9d5.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.c7c9d5.data.entity.SyncedFileRecordEntity
import com.c7c9d5.data.entity.TransferLogEntity
import com.c7c9d5.data.repository.StorageAnalyticsSummary
import com.c7c9d5.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MonthlyMediaBreakdown(
    val monthLabel: String,
    val photoCount: Int,
    val videoCount: Int,
    val otherCount: Int,
    val totalBytes: Long,
)

data class ReportsUiState(
    val transferLogs: List<TransferLogEntity> = emptyList(),
    val analytics: StorageAnalyticsSummary = StorageAnalyticsSummary(),
    val monthlyBreakdown: List<MonthlyMediaBreakdown> = emptyList(),
    val failoverLogs: List<TransferLogEntity> = emptyList(),
    val exportMessage: String? = null,
    val lastExportedFile: File? = null,
    val lastExportMime: String = "text/csv",
)

class ReportsViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val exportMessageFlow = MutableStateFlow<String?>(null)
    private val exportedFileFlow = MutableStateFlow<Pair<File, String>?>(null)

    val uiState: StateFlow<ReportsUiState> = combine(
        container.repository.observeRecentTransferLogs(limit = 100),
        container.repository.observeAnalyticsSummary(),
        container.repository.observeRecentSyncedFiles(limit = 500),
        exportMessageFlow,
        exportedFileFlow,
    ) { logs, analytics, syncedFiles, msg, exported ->
        ReportsUiState(
            transferLogs = logs,
            analytics = analytics,
            monthlyBreakdown = computeMonthlyBreakdown(syncedFiles),
            failoverLogs = logs.filter { it.failoverCount > 0 },
            exportMessage = msg,
            lastExportedFile = exported?.first,
            lastExportMime = exported?.second ?: "text/csv",
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReportsUiState(),
    )

    fun exportCsv(context: Context, onReady: (File, String) -> Unit) {
        viewModelScope.launch {
            val csv = container.repository.exportTransferLogsCsv()
            val file = writeReportFile(context, "c7c9d5_transfers_${timestampTag()}.csv", csv)
            exportedFileFlow.value = file to "text/csv"
            exportMessageFlow.value = "Exported CSV report (${file.name})"
            onReady(file, "text/csv")
        }
    }

    fun exportJson(context: Context, onReady: (File, String) -> Unit) {
        viewModelScope.launch {
            val json = container.repository.exportTransferLogsJson()
            val file = writeReportFile(context, "c7c9d5_transfers_${timestampTag()}.json", json)
            exportedFileFlow.value = file to "application/json"
            exportMessageFlow.value = "Exported JSON report (${file.name})"
            onReady(file, "application/json")
        }
    }

    fun clearExportMessage() {
        exportMessageFlow.value = null
    }

    private suspend fun writeReportFile(context: Context, name: String, content: String): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val out = File(dir, name)
            out.writeText(content)
            out
        }

    private fun timestampTag(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun computeMonthlyBreakdown(files: List<SyncedFileRecordEntity>): List<MonthlyMediaBreakdown> {
        if (files.isEmpty()) return emptyList()
        val sdf = SimpleDateFormat("yyyy-MM", Locale.US)
        val photoExts = setOf("jpg", "jpeg", "heic", "heif", "webp", "png", "dng", "raw", "cr2", "cr3", "nef", "arw")
        val videoExts = setOf("mp4", "mov", "mkv", "m4v", "3gp", "webm", "avi")

        return files
            .groupBy { sdf.format(Date(it.captureEpochMs)) }
            .entries
            .sortedByDescending { it.key }
            .take(6)
            .map { (month, items) ->
                var photos = 0
                var videos = 0
                var other = 0
                var bytes = 0L
                for (item in items) {
                    val ext = item.relativePath.substringAfterLast('.', "").lowercase(Locale.US)
                    when (ext) {
                        in photoExts -> photos++
                        in videoExts -> videos++
                        else -> other++
                    }
                    bytes += item.fileSizeBytes
                }
                MonthlyMediaBreakdown(
                    monthLabel = month,
                    photoCount = photos,
                    videoCount = videos,
                    otherCount = other,
                    totalBytes = bytes,
                )
            }
    }
}

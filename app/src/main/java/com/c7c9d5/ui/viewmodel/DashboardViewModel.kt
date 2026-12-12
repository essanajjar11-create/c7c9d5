package com.c7c9d5.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.c7c9d5.data.entity.IncomingDropEntity
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.repository.StorageAnalyticsSummary
import com.c7c9d5.di.AppContainer
import com.c7c9d5.engine.OemBatteryGuardStatus
import com.c7c9d5.engine.OemSkin
import com.c7c9d5.engine.TurboModeState
import com.c7c9d5.service.SyncForegroundService
import com.c7c9d5.transport.SyncEngineUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val syncState: SyncEngineUiState = SyncEngineUiState(),
    val profiles: List<SyncProfileEntity> = emptyList(),
    val pairedHubs: List<PairedHubEntity> = emptyList(),
    val incomingDrops: List<IncomingDropEntity> = emptyList(),
    val analytics: StorageAnalyticsSummary = StorageAnalyticsSummary(),
    val turboState: TurboModeState = TurboModeState(),
    val guardStatus: OemBatteryGuardStatus = OemBatteryGuardStatus(
        oemSkin = OemSkin.STOCK,
        hasAllFilesAccess = true,
        isBatteryOptimizationIgnored = true,
        actions = emptyList(),
    ),
    val isPollingDrops: Boolean = false,
    val statusBanner: String? = null,
)

class DashboardViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val guardFlow = MutableStateFlow(container.oemBatteryGuard.inspect())
    private val pollingDropsFlow = MutableStateFlow(false)
    private val statusBannerFlow = MutableStateFlow<String?>(null)

    private val coreDataFlow = combine(
        container.syncEngineStateFlow.state,
        container.repository.observeProfiles(),
        container.repository.observePairedHubs(),
        container.repository.observeRecentIncomingDrops(limit = 20),
        container.repository.observeAnalyticsSummary(),
    ) { sync, profiles, hubs, drops, analytics ->
        CoreDashboardTuple(sync, profiles, hubs, drops, analytics)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        coreDataFlow,
        container.turboModeProvider.state,
        guardFlow,
        pollingDropsFlow,
        statusBannerFlow,
    ) { core, turbo, guard, polling, banner ->
        DashboardUiState(
            syncState = core.sync,
            profiles = core.profiles,
            pairedHubs = core.hubs,
            incomingDrops = core.drops,
            analytics = core.analytics,
            turboState = turbo,
            guardStatus = guard,
            isPollingDrops = polling,
            statusBanner = banner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardUiState(
            turboState = container.turboModeProvider.currentState(),
            guardStatus = guardFlow.value,
        ),
    )

    init {
        refreshSystemChecks()
    }

    fun refreshSystemChecks() {
        viewModelScope.launch {
            guardFlow.value = container.oemBatteryGuard.inspect()
            container.turboModeProvider.probe()
        }
    }

    fun startSync(context: Context, profileId: Long = -1L) {
        SyncForegroundService.startSync(context, profileId)
    }

    fun pauseSync() {
        container.failoverController.pause()
    }

    fun resumeSync() {
        container.failoverController.resume()
    }

    fun cancelSync() {
        container.failoverController.cancel()
    }

    fun pollIncomingDrops() {
        viewModelScope.launch {
            val hubs = container.repository.getAllPairedHubs()
            if (hubs.isEmpty()) {
                statusBannerFlow.value = "Pair a PC Hub first to receive Quick Drops."
                return@launch
            }
            pollingDropsFlow.value = true
            var receivedCount = 0
            var lastFailure: String? = null
            for (hub in hubs) {
                val res = container.dropZoneReceiver.pollAndReceiveDrops(hub)
                res.onSuccess { list -> receivedCount += list.size }
                    .onFailure { err -> lastFailure = err.message }
            }
            pollingDropsFlow.value = false
            statusBannerFlow.value = when {
                receivedCount > 0 -> "Received $receivedCount verified drop(s) into Download/c7c9d5Drop."
                lastFailure != null -> "Drop check note: $lastFailure"
                else -> "No pending Quick Drops on paired PC Hubs."
            }
        }
    }

    fun clearBanner() {
        statusBannerFlow.value = null
    }

    private data class CoreDashboardTuple(
        val sync: SyncEngineUiState,
        val profiles: List<SyncProfileEntity>,
        val hubs: List<PairedHubEntity>,
        val drops: List<IncomingDropEntity>,
        val analytics: StorageAnalyticsSummary,
    )
}

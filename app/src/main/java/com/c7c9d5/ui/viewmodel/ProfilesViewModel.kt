package com.c7c9d5.ui.viewmodel

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.model.SortingTemplate
import com.c7c9d5.di.AppContainer
import com.c7c9d5.engine.DryRunPreviewState
import com.c7c9d5.service.SyncForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfilesUiState(
    val profiles: List<SyncProfileEntity> = emptyList(),
    val pairedHubs: List<PairedHubEntity> = emptyList(),
    val dryRunPreview: DryRunPreviewState? = null,
    val message: String? = null,
)

class ProfilesViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val dryRunFlow = MutableStateFlow<DryRunPreviewState?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProfilesUiState> = combine(
        container.repository.observeProfiles(),
        container.repository.observePairedHubs(),
        dryRunFlow,
        messageFlow,
    ) { profiles, hubs, dryRun, msg ->
        ProfilesUiState(
            profiles = profiles,
            pairedHubs = hubs,
            dryRunPreview = dryRun,
            message = msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProfilesUiState(),
    )

    fun saveProfile(profile: SyncProfileEntity) {
        viewModelScope.launch {
            container.repository.saveProfile(profile)
            container.syncWorkScheduler.schedulePeriodicSync(
                requireUnmetered = profile.requireUnmetered,
                requireCharging = profile.requireCharging,
            )
            messageFlow.value = "Saved profile \"${profile.name}\""
        }
    }

    fun removeProfile(profile: SyncProfileEntity) {
        viewModelScope.launch {
            container.repository.removeProfileConfiguration(profile.id)
            messageFlow.value = "Removed profile config \"${profile.name}\" (user files untouched)"
        }
    }

    fun runDryRun(profile: SyncProfileEntity) {
        viewModelScope.launch {
            dryRunFlow.value = DryRunPreviewState(
                profileId = profile.id,
                profileName = profile.name,
                isScanning = true,
            )
            val result = container.dryRunPlanner.plan(profile)
            dryRunFlow.value = result
        }
    }

    fun clearDryRun() {
        dryRunFlow.value = null
    }

    fun startProfileSync(context: Context, profileId: Long) {
        SyncForegroundService.startSync(context, profileId)
    }

    fun previewSortedPath(template: SortingTemplate, sampleFileName: String = "IMG_20260615_142210.jpg"): String {
        return runCatching {
            container.sortingAndIgnoreEngine.resolveDestinationPath(
                fileName = sampleFileName,
                captureEpochMs = System.currentTimeMillis(),
                template = template,
                deviceLabel = Build.MODEL ?: "Android",
            )
        }.getOrDefault(sampleFileName)
    }

    fun clearMessage() {
        messageFlow.value = null
    }
}

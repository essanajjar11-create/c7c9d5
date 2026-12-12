package com.c7c9d5.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.di.AppContainer
import com.c7c9d5.transport.DiscoveredHub
import com.c7c9d5.transport.HubDiscoveryManager
import com.c7c9d5.transport.PairingQrPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PairingUiState(
    val discoveredHubs: List<DiscoveredHub> = emptyList(),
    val isDiscovering: Boolean = false,
    val pairedHubs: List<PairedHubEntity> = emptyList(),
    val parsedPayload: PairingQrPayload? = null,
    val isClaiming: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
)

class PairingViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val parsedPayloadFlow = MutableStateFlow<PairingQrPayload?>(null)
    private val claimingFlow = MutableStateFlow(false)
    private val errorFlow = MutableStateFlow<String?>(null)
    private val successFlow = MutableStateFlow<String?>(null)

    private val coreFlow = combine(
        container.hubDiscoveryManager.discoveredHubs,
        container.hubDiscoveryManager.isDiscovering,
        container.repository.observePairedHubs(),
    ) { discovered, discovering, paired ->
        Triple(discovered, discovering, paired)
    }

    val uiState: StateFlow<PairingUiState> = combine(
        coreFlow,
        parsedPayloadFlow,
        claimingFlow,
        errorFlow,
        successFlow,
    ) { core, parsed, claiming, err, success ->
        PairingUiState(
            discoveredHubs = core.first,
            isDiscovering = core.second,
            pairedHubs = core.third,
            parsedPayload = parsed,
            isClaiming = claiming,
            errorMessage = err,
            successMessage = success,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PairingUiState(),
    )

    fun startDiscovery() {
        errorFlow.value = null
        container.hubDiscoveryManager.startDiscovery()
    }

    fun stopDiscovery() {
        container.hubDiscoveryManager.stopDiscovery()
    }

    fun parsePairingUri(rawUri: String) {
        errorFlow.value = null
        successFlow.value = null
        val result = HubDiscoveryManager.parsePairingUri(rawUri)
        result.onSuccess { payload ->
            parsedPayloadFlow.value = payload
        }.onFailure { err ->
            parsedPayloadFlow.value = null
            errorFlow.value = err.message ?: "Invalid pairing URI"
        }
    }

    fun claimParsedPairing() {
        val payload = parsedPayloadFlow.value ?: return
        viewModelScope.launch {
            claimingFlow.value = true
            errorFlow.value = null
            successFlow.value = null
            val res = container.hubDiscoveryManager.claimPairing(payload)
            claimingFlow.value = false
            res.onSuccess { entity ->
                parsedPayloadFlow.value = null
                successFlow.value = "Paired with ${entity.displayName} (TLS pinned)"
            }.onFailure { err ->
                errorFlow.value = err.message ?: "Pairing failed"
            }
        }
    }

    fun unpairHub(hubId: String) {
        viewModelScope.launch {
            container.repository.unpairHub(hubId)
            successFlow.value = "Hub unpaired and local token removed"
        }
    }

    fun clearMessages() {
        errorFlow.value = null
        successFlow.value = null
    }

    override fun onCleared() {
        container.hubDiscoveryManager.stopDiscovery()
        super.onCleared()
    }
}

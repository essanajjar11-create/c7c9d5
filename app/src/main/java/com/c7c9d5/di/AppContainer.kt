package com.c7c9d5.di

import android.content.Context
import com.c7c9d5.data.db.C7C9D5Database
import com.c7c9d5.data.repository.C7C9D5Repository
import com.c7c9d5.data.security.EncryptedTokenStore
import com.c7c9d5.data.security.TokenStore
import com.c7c9d5.engine.AdaptiveZstdClassifier
import com.c7c9d5.engine.DryRunPlanner
import com.c7c9d5.engine.FastFingerprintEngine
import com.c7c9d5.engine.OemBatteryGuard
import com.c7c9d5.engine.SortingAndIgnoreEngine
import com.c7c9d5.engine.TimestampEngine
import com.c7c9d5.engine.TurboModeProvider
import com.c7c9d5.engine.UsbMtpEngine
import com.c7c9d5.engine.UsbOtgEngine
import com.c7c9d5.service.MediaStoreObserver
import com.c7c9d5.service.SyncOrchestrator
import com.c7c9d5.service.SyncWorkScheduler
import com.c7c9d5.transport.ChunkedSyncClient
import com.c7c9d5.transport.DropZoneReceiver
import com.c7c9d5.transport.HubDiscoveryManager
import com.c7c9d5.transport.PinnedTlsClientFactory
import com.c7c9d5.transport.SyncEngineStateFlow
import com.c7c9d5.transport.TransportFailoverController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Implemented by C7C9D5Application so services, workers, and Compose ViewModels
 * access the single manual DI AppContainer cleanly without Hilt annotation friction.
 */
interface AppContainerProvider {
    val container: AppContainer
}

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: C7C9D5Database by lazy { C7C9D5Database.create(appContext) }
    val tokenStore: TokenStore by lazy { EncryptedTokenStore(appContext) }
    val repository: C7C9D5Repository by lazy { C7C9D5Repository(database, tokenStore) }

    val timestampEngine: TimestampEngine by lazy { TimestampEngine() }
    val fingerprintEngine: FastFingerprintEngine by lazy { FastFingerprintEngine() }
    val sortingAndIgnoreEngine: SortingAndIgnoreEngine by lazy { SortingAndIgnoreEngine() }
    val adaptiveZstdClassifier: AdaptiveZstdClassifier by lazy { AdaptiveZstdClassifier() }
    val turboModeProvider: TurboModeProvider by lazy { TurboModeProvider(appContext) }
    val oemBatteryGuard: OemBatteryGuard by lazy { OemBatteryGuard(appContext) }
    val usbOtgEngine: UsbOtgEngine by lazy { UsbOtgEngine(appContext, fingerprintEngine) }
    val usbMtpEngine: UsbMtpEngine by lazy { UsbMtpEngine(appContext, timestampEngine) }

    val dryRunPlanner: DryRunPlanner by lazy {
        DryRunPlanner(
            repository = repository,
            timestampEngine = timestampEngine,
            fingerprintEngine = fingerprintEngine,
            sortingAndIgnoreEngine = sortingAndIgnoreEngine,
            zstdClassifier = adaptiveZstdClassifier
        )
    }

    val tlsClientFactory: PinnedTlsClientFactory by lazy { PinnedTlsClientFactory() }
    val hubDiscoveryManager: HubDiscoveryManager by lazy {
        HubDiscoveryManager(appContext, repository, tlsClientFactory)
    }

    val syncEngineStateFlow: SyncEngineStateFlow by lazy { SyncEngineStateFlow() }
    val chunkedSyncClient: ChunkedSyncClient by lazy {
        ChunkedSyncClient(adaptiveZstdClassifier, fingerprintEngine)
    }
    val failoverController: TransportFailoverController by lazy {
        TransportFailoverController(chunkedSyncClient, syncEngineStateFlow)
    }

    val dropZoneReceiver: DropZoneReceiver by lazy {
        DropZoneReceiver(
            context = appContext,
            repository = repository,
            tlsClientFactory = tlsClientFactory,
            fingerprintEngine = fingerprintEngine,
            timestampEngine = timestampEngine,
            turboModeProvider = turboModeProvider
        )
    }

    val syncWorkScheduler: SyncWorkScheduler by lazy { SyncWorkScheduler(appContext) }

    val syncOrchestrator: SyncOrchestrator by lazy {
        SyncOrchestrator(
            context = appContext,
            repository = repository,
            timestampEngine = timestampEngine,
            fingerprintEngine = fingerprintEngine,
            sortingAndIgnoreEngine = sortingAndIgnoreEngine,
            dryRunPlanner = dryRunPlanner,
            tlsClientFactory = tlsClientFactory,
            failoverController = failoverController,
            usbOtgEngine = usbOtgEngine,
            dropZoneReceiver = dropZoneReceiver,
            stateFlow = syncEngineStateFlow
        )
    }

    val mediaStoreObserver: MediaStoreObserver by lazy {
        MediaStoreObserver(
            context = appContext,
            scope = applicationScope,
            onMediaChanged = { syncWorkScheduler.enqueueImmediateIncrementalSync() }
        )
    }
}

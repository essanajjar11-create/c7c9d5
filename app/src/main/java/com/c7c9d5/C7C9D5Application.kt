package com.c7c9d5

import android.app.Application
import com.c7c9d5.di.AppContainer
import com.c7c9d5.di.AppContainerProvider

class C7C9D5Application : Application(), AppContainerProvider {

    override val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        runCatching {
            container.mediaStoreObserver.register()
            container.syncWorkScheduler.schedulePeriodicSync()
        }
    }
}

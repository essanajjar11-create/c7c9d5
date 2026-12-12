package com.c7c9d5.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.di.AppContainerProvider
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? AppContainerProvider)?.container
            ?: return Result.failure()

        val profiles = container.repository.getEnabledProfiles()
        var anyFailed = false
        for (profile in profiles) {
            if (!SyncWorkScheduler.isNetworkConstraintSatisfied(applicationContext, profile)) {
                continue
            }
            val result = container.syncOrchestrator.runProfileSync(profile)
            if (result.isFailure) {
                anyFailed = true
            }
        }
        return if (anyFailed) Result.retry() else Result.success()
    }
}

/**
 * Schedules periodic and incremental WorkManager sync jobs respecting per-profile
 * unmetered Wi-Fi, charging, and optional SSID allowlist constraints.
 */
class SyncWorkScheduler(private val context: Context) {

    fun schedulePeriodicSync(
        intervalMinutes: Long = 30L,
        requireUnmetered: Boolean = true,
        requireCharging: Boolean = false
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (requireUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(requireCharging)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<SyncWorker>(
            intervalMinutes.coerceAtLeast(15L),
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun enqueueImmediateIncrementalSync(requireUnmetered: Boolean = true) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (requireUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            INCREMENTAL_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelScheduledSync() {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(PERIODIC_WORK_NAME)
        wm.cancelUniqueWork(INCREMENTAL_WORK_NAME)
    }

    companion object {
        const val PERIODIC_WORK_NAME = "c7c9d5_periodic_sync"
        const val INCREMENTAL_WORK_NAME = "c7c9d5_incremental_sync"

        fun isNetworkConstraintSatisfied(context: Context, profile: SyncProfileEntity): Boolean {
            if (!profile.wifiOnly && profile.allowedSsid.isNullOrBlank()) return true

            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false

            if (profile.wifiOnly && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return false
            }
            if (profile.requireUnmetered && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                return false
            }

            val expectedSsid = profile.allowedSsid?.trim()?.takeIf { it.isNotEmpty() }
            if (expectedSsid != null) {
                @Suppress("DEPRECATION")
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val currentSsid = wm?.connectionInfo?.ssid?.trim('"')
                if (currentSsid != null && currentSsid != "<unknown ssid>" &&
                    !currentSsid.equals(expectedSsid, ignoreCase = true)
                ) {
                    return false
                }
            }
            return true
        }
    }
}

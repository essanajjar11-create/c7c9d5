package com.c7c9d5.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.c7c9d5.di.AppContainerProvider
import com.c7c9d5.transport.SyncEngineUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * ForegroundService (`dataSync|connectedDevice`) displaying live transfer progress,
 * active transport badge (`USB_ADB` / `WIFI` / `USB_OTG` / `USB_MTP`), Adaptive Zstd badge,
 * speed/ETA, and Pause / Resume / Cancel actions.
 */
class SyncForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeSyncJob: Job? = null
    private var notificationJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as? AppContainerProvider)?.container
            ?: run {
                stopSelf()
                return START_NOT_STICKY
            }

        when (intent?.action) {
            ACTION_PAUSE -> {
                container.failoverController.pause()
                return START_STICKY
            }
            ACTION_RESUME -> {
                container.failoverController.resume()
                return START_STICKY
            }
            ACTION_CANCEL -> {
                container.failoverController.cancel()
                activeSyncJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_SYNC -> {
                val profileId = intent.getLongExtra(EXTRA_PROFILE_ID, -1L)
                ensureChannel()
                startForegroundCompat(buildNotification(container.syncEngineStateFlow.state.value))

                notificationJob?.cancel()
                notificationJob = serviceScope.launch {
                    container.syncEngineStateFlow.state.collectLatest { uiState ->
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(NOTIFICATION_ID, buildNotification(uiState))
                    }
                }

                activeSyncJob?.cancel()
                activeSyncJob = serviceScope.launch {
                    if (profileId > 0L) {
                        container.syncOrchestrator.runProfileSync(profileId)
                    } else {
                        for (profile in container.repository.getEnabledProfiles()) {
                            container.syncOrchestrator.runProfileSync(profile)
                        }
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        notificationJob?.cancel()
        activeSyncJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "c7c9d5 Active Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live transfer progress, active transport, and failover telemetry"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(state: SyncEngineUiState): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pauseOrResumeIntent = Intent(this, SyncForegroundService::class.java).apply {
            action = if (state.isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val pauseOrResumePi = PendingIntent.getService(this, 101, pauseOrResumeIntent, flags)

        val cancelIntent = Intent(this, SyncForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPi = PendingIntent.getService(this, 102, cancelIntent, flags)

        val speedMbps = state.currentSpeedBytesPerSec / (1024.0 * 1024.0)
        val title = if (state.activeProfileName.isNotBlank()) {
            "c7c9d5 • ${state.activeProfileName} [${state.activeTransport.name}]"
        } else {
            "c7c9d5 Sync [${state.activeTransport.name}]"
        }
        val text = buildString {
            if (state.isPaused) {
                append("Paused • ")
            } else if (state.failoverBannerMessage != null) {
                append("${state.failoverBannerMessage} • ")
            }
            append("${state.filesCompleted}/${state.totalFiles} files")
            if (state.currentFileName.isNotBlank()) {
                append(" • ${state.currentFileName}")
            }
            append(" • ${"%.1f".format(speedMbps)} MB/s • ${state.activeZstdDecision.badgeLabel}")
        }

        val maxProgress = 100
        val currentProgress = (state.currentFileProgress * 100f).toInt().coerceIn(0, 100)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(maxProgress, currentProgress, state.totalFiles == 0)
            .addAction(0, if (state.isPaused) "Resume" else "Pause", pauseOrResumePi)
            .addAction(0, "Cancel", cancelPi)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "c7c9d5_active_sync"
        const val NOTIFICATION_ID = 7001
        const val ACTION_START_SYNC = "com.c7c9d5.action.START_SYNC"
        const val ACTION_PAUSE = "com.c7c9d5.action.PAUSE_SYNC"
        const val ACTION_RESUME = "com.c7c9d5.action.RESUME_SYNC"
        const val ACTION_CANCEL = "com.c7c9d5.action.CANCEL_SYNC"
        const val EXTRA_PROFILE_ID = "extra_profile_id"

        fun startSync(context: Context, profileId: Long = -1L) {
            val intent = Intent(context, SyncForegroundService::class.java).apply {
                action = ACTION_START_SYNC
                putExtra(EXTRA_PROFILE_ID, profileId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

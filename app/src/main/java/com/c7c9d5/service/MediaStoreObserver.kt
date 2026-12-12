package com.c7c9d5.service

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Watches Android MediaStore (Images & Video) for newly captured media and debounces
 * incremental non-destructive sync triggers via SyncWorkScheduler.
 */
class MediaStoreObserver(
    private val context: Context,
    private val scope: CoroutineScope,
    private val debounceMs: Long = 8_000L,
    private val onMediaChanged: () -> Unit
) {
    private var debounceJob: Job? = null
    private var registered = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(debounceMs)
                onMediaChanged()
            }
        }
    }

    fun register() {
        if (registered) return
        val cr = context.contentResolver
        cr.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        cr.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        registered = true
    }

    fun unregister() {
        if (!registered) return
        debounceJob?.cancel()
        context.contentResolver.unregisterContentObserver(observer)
        registered = false
    }
}

/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.metrolist.android.App
import com.metrolist.android.BuildConfig
import com.metrolist.android.MainActivity
import com.metrolist.android.R
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_access_allow
import com.metrolist.shared.generated.resources.wakan_access_channel
import com.metrolist.shared.generated.resources.wakan_access_refuse
import com.metrolist.shared.generated.resources.wakan_access_request
import com.metrolist.shared.wakan.access.WakanAccess
import com.metrolist.shared.wakan.access.WakanAccessAdmin
import com.metrolist.shared.wakan.access.WakanAccessDecision
import com.metrolist.shared.wakan.access.WakanAccessDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import java.util.concurrent.TimeUnit

private const val CHANNEL_ID = "wakan_access"
private const val WORK_NAME = "wakan-access-requests"
private const val NOTIFICATION_TAG = "wakan-access"
private const val ACTION_ALLOW = "com.ionfinity.wakan.action.ACCESS_ALLOW"
private const val ACTION_REFUSE = "com.ionfinity.wakan.action.ACCESS_REFUSE"
private const val EXTRA_DEVICE = "device"

object WakanAccessAndroid {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun start(
        app: App,
        onChange: (open: Boolean) -> Unit,
    ) {
        WakanAccess.start(
            // Never part of a backup: an authorization is for one device.
            dir = app.noBackupFilesDir,
            inbox = app.getExternalFilesDir(null),
            device = deviceName(app),
            kind = if (app.isAndroidTv()) "Télé" else "Android",
            version = BuildConfig.VERSION_NAME,
            scope = scope,
            onChange = onChange,
        )
        val admin = WakanAccess.admin ?: return
        val request =
            PeriodicWorkRequestBuilder<WakanAccessWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        // Decided anywhere, a request leaves the notifications: a late tap must not undo the decision.
        scope.launch {
            admin.devices.collect { devices ->
                val manager = NotificationManagerCompat.from(app)
                devices
                    .filter { it.decision != WakanAccessDecision.PENDING }
                    .forEach { manager.cancel(NOTIFICATION_TAG, it.id.hashCode()) }
            }
        }
        scope.launch {
            ProcessLifecycleOwner
                .get()
                .lifecycle.currentStateFlow
                .map { it.isAtLeast(Lifecycle.State.RESUMED) }
                .distinctUntilChanged()
                .collectLatest { inFront ->
                    while (true) {
                        runCatching { checkRequests(app, admin) }
                        delay(if (inFront) 15_000L else 5 * 60_000L)
                    }
                }
        }
    }
}

/** Reads the requests, and notifies them when nobody looks at the app, which asks by itself otherwise. */
private suspend fun checkRequests(
    context: Context,
    admin: WakanAccessAdmin,
) {
    withContext(Dispatchers.IO) { admin.check() }
    val inFront = withContext(Dispatchers.Main) { ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
    if (inFront) return
    admin.devices.value
        .filter { it.decision == WakanAccessDecision.PENDING && !it.notified }
        .forEach { device -> if (notifyRequest(context, device)) admin.markNotified(device.id) }
}

private suspend fun notifyRequest(
    context: Context,
    device: WakanAccessDevice,
): Boolean {
    val manager = NotificationManagerCompat.from(context)
    manager.createNotificationChannel(
        NotificationChannelCompat
            .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(getString(Res.string.wakan_access_channel))
            .build(),
    )
    if (!manager.areNotificationsEnabled()) return false

    fun answer(action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            device.id.hashCode(),
            Intent(context, WakanAccessReceiver::class.java).setAction(action).putExtra(EXTRA_DEVICE, device.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    val open =
        PendingIntent.getActivity(
            context,
            device.id.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    val notification =
        NotificationCompat
            .Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(Res.string.wakan_access_request, device.name))
            .setContentText("${device.device} · ${device.kind}")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, getString(Res.string.wakan_access_allow), answer(ACTION_ALLOW))
            .addAction(0, getString(Res.string.wakan_access_refuse), answer(ACTION_REFUSE))
            .build()
    return try {
        manager.notify(NOTIFICATION_TAG, device.id.hashCode(), notification)
        true
    } catch (_: SecurityException) {
        false
    }
}

/** Looks for requests while Wakan is closed on the administrator's phone. */
class WakanAccessWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        (applicationContext as App).startup.await()
        val admin = WakanAccess.admin ?: return Result.success()
        return runCatching { checkRequests(applicationContext, admin) }
            .fold({ Result.success() }, { Result.retry() })
    }
}

/** "Allow" and "Refuse", straight from the notification. */
class WakanAccessReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val id = intent.getStringExtra(EXTRA_DEVICE) ?: return
        val allowed =
            when (intent.action) {
                ACTION_ALLOW -> true
                ACTION_REFUSE -> false
                else -> return
            }
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_TAG, id.hashCode())
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                (context.applicationContext as App).startup.await()
                WakanAccess.admin?.decide(id, allowed)
            } finally {
                pending.finish()
            }
        }
    }
}

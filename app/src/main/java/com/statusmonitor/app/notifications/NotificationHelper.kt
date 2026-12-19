package com.statusmonitor.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.Manifest
import com.statusmonitor.app.R
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.data.repository.ProbeOutcome

/** Creates channels and posts status-change notifications. */
object NotificationHelper {

    const val CHANNEL_STATUS = "status_changes"
    const val CHANNEL_WORKER = "background_monitoring"
    const val WORKER_NOTIF_ID = 1001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val status = NotificationChannel(
            CHANNEL_STATUS,
            context.getString(R.string.notif_channel_status),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = context.getString(R.string.notif_channel_status_desc) }

        val worker = NotificationChannel(
            CHANNEL_WORKER,
            context.getString(R.string.notif_channel_worker),
            NotificationManager.IMPORTANCE_MIN,
        ).apply { description = context.getString(R.string.notif_channel_worker_desc) }

        manager.createNotificationChannel(status)
        manager.createNotificationChannel(worker)
    }

    fun notifyStatusChange(context: Context, outcome: ProbeOutcome) {
        if (!outcome.changed) return
        if (!hasPermission(context)) return

        val title = context.getString(R.string.app_name)
        val text = when (outcome.current) {
            ServiceStatus.ONLINE -> context.getString(R.string.notif_went_online, outcome.service.name)
            ServiceStatus.OFFLINE -> context.getString(R.string.notif_went_offline, outcome.service.name)
            ServiceStatus.UNKNOWN -> return
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context)
            .notify(outcome.service.id.toInt() + 2000, notification)
    }

    private fun hasPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }
}

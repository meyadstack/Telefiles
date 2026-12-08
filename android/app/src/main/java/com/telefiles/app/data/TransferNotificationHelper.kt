package com.telefiles.app.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.telefiles.app.MainActivity
import java.util.concurrent.ConcurrentHashMap

object TransferNotificationHelper {
    private const val CHANNEL_PROGRESS = "telefiles_transfers_progress"
    private const val CHANNEL_COMPLETE = "telefiles_transfers_done"

    // Ongoing foreground progress IDs
    const val NOTIF_FOREGROUND_ID = 2001
    const val NOTIF_UPLOAD_ID = 2001
    const val NOTIF_DOWNLOAD_ID = 2002
    const val NOTIF_AUTO_UPLOAD_ID = 2003
    const val NOTIF_UPDATE_ID = 2004

    // Separate completion IDs so stopping the foreground service never removes the completion notice
    const val NOTIF_UPLOAD_DONE_ID = 2011
    const val NOTIF_DOWNLOAD_DONE_ID = 2012
    const val NOTIF_AUTO_UPLOAD_DONE_ID = 2013

    private val lastPostedMs = ConcurrentHashMap<Int, Long>()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS,
            "Uploads & Downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows live progress while uploading or downloading files in the background."
            setShowBadge(false)
        }

        val completeChannel = NotificationChannel(
            CHANNEL_COMPLETE,
            "Transfer Completed",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifies when file uploads or downloads finish."
        }

        manager.createNotificationChannel(progressChannel)
        manager.createNotificationChannel(completeChannel)
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return false
            }
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Always returns a valid [Notification] suitable for `Service.startForeground()` or WorkManager `ForegroundInfo`,
     * regardless of whether `POST_NOTIFICATIONS` has been granted.
     */
    fun buildProgressNotification(
        context: Context,
        title: String,
        subtitle: String,
        progress: Float,
        isUpload: Boolean,
        cancelPendingIntent: PendingIntent? = null,
    ): Notification {
        ensureChannels(context)
        val pct = (progress * 100f).toInt().coerceIn(0, 100)
        val icon = if (isUpload) android.R.drawable.stat_sys_upload else android.R.drawable.stat_sys_download

        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(if (pct > 0) "$subtitle ($pct%)" else subtitle)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(100, pct, pct == 0)
            .setContentIntent(openAppIntent(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (cancelPendingIntent != null) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                cancelPendingIntent,
            )
        }
        return builder.build()
    }

    fun showProgress(
        context: Context,
        notificationId: Int,
        title: String,
        subtitle: String,
        progress: Float,
        isUpload: Boolean,
        force: Boolean = false,
        cancelPendingIntent: PendingIntent? = null,
    ) {
        ensureChannels(context)
        if (!canNotify(context)) return

        val now = SystemClock.elapsedRealtime()
        val prev = lastPostedMs[notificationId] ?: 0L
        if (!force && now - prev < 350L) return
        lastPostedMs[notificationId] = now

        val notif = buildProgressNotification(
            context = context,
            title = title,
            subtitle = subtitle,
            progress = progress,
            isUpload = isUpload,
            cancelPendingIntent = cancelPendingIntent,
        )
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notif)
        }
    }

    fun showComplete(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        isUpload: Boolean,
        isError: Boolean = false,
    ) {
        ensureChannels(context)
        lastPostedMs.remove(notificationId)
        if (!canNotify(context)) return

        val icon = when {
            isError -> android.R.drawable.stat_notify_error
            isUpload -> android.R.drawable.stat_sys_upload_done
            else -> android.R.drawable.stat_sys_download_done
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setOngoing(false)
            .setProgress(0, 0, false)
            .setContentIntent(openAppIntent(context))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    fun cancel(context: Context, notificationId: Int) {
        lastPostedMs.remove(notificationId)
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }
    }
}

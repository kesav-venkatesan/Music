package com.applemusicoffline.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.applemusicoffline.app.R

/**
 * Live top-bar Android notification progress tracker for background OneDrive & Telegram uploads.
 * Never blocks the UI — users can keep playing songs & browsing while files upload!
 */
object CloudUploadNotifier {

    private const val CHANNEL_PROGRESS_ID = "cloud_upload_progress"
    private const val CHANNEL_DONE_ID = "cloud_upload_done"
    private const val CHANNEL_ERROR_ID = "cloud_transfer_errors"
    private val errorNotifSeq = java.util.concurrent.atomic.AtomicInteger(50_000)

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_PROGRESS_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PROGRESS_ID,
                    "Cloud Upload Progress",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows live upload progress for OneDrive & Telegram"
                    setShowBadge(false)
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_DONE_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_DONE_ID,
                    "Cloud Upload Finished",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Notifies when a cloud song upload succeeds"
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_ERROR_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ERROR_ID,
                    "Transfer & Bot Errors",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Displays full error details for Telegram bot, upload, or download failures"
                }
            )
        }
    }

    fun showProgress(context: Context, notifId: Int, title: String, destination: String, percent: Int) {
        runCatching {
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val clamped = percent.coerceIn(0, 100)
            val notif = NotificationCompat.Builder(context, CHANNEL_PROGRESS_ID)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle("Uploading to $destination ($clamped%)")
                .setContentText(title)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(100, clamped, clamped == 0)
                .build()
            nm.notify(notifId, notif)
        }
    }

    fun showComplete(context: Context, notifId: Int, title: String, destination: String, success: Boolean, message: String) {
        runCatching {
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(notifId)
            if (success) {
                val notif = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentTitle("Uploaded to $destination")
                    .setContentText("\"$title\" is now ready to stream.")
                    .setStyle(NotificationCompat.BigTextStyle().bigText("\"$title\" is now ready to stream."))
                    .setAutoCancel(true)
                    .build()
                nm.notify(notifId + 10_000, notif)
            } else {
                val fullText = if (title.isNotBlank()) "$title — $message" else message
                val notif = NotificationCompat.Builder(context, CHANNEL_ERROR_ID)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("$destination Failed")
                    .setContentText(fullText)
                    .setStyle(NotificationCompat.BigTextStyle().setBigContentTitle("$destination Failed · $title").bigText(message))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .build()
                nm.notify(notifId + 10_000, notif)
            }
        }
    }

    fun showError(context: Context, title: String, heading: String, fullMessage: String) {
        runCatching {
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val summary = if (title.isNotBlank()) "$title — $fullMessage" else fullMessage
            val notif = NotificationCompat.Builder(context, CHANNEL_ERROR_ID)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(heading)
                .setContentText(summary)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .setBigContentTitle(if (title.isNotBlank()) "$heading · $title" else heading)
                        .bigText(fullMessage)
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify(errorNotifSeq.getAndIncrement(), notif)
        }
    }
}

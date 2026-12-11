package com.gr4nt.aurabrowser.download

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gr4nt.aurabrowser.MainActivity
import com.gr4nt.aurabrowser.R
import com.gr4nt.aurabrowser.download.core.Sizes
import java.util.concurrent.ConcurrentHashMap

/** Download notifications: progress with speed and time left, and done / failed. */
class DownloadNotifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)
    private val lastUpdate = ConcurrentHashMap<Long, Long>()

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, "Downloads in progress", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                },
            )
            nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun allowed(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun post(id: Int, n: Notification) {
        if (allowed()) runCatching { manager.notify(id, n) }
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(id: Long, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, (id * 8 + action.hashCode() % 8).toInt(),
        Intent(context, DownloadActionReceiver::class.java).setAction(action).putExtra(DownloadActionReceiver.EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun base(channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_download)
        .setContentIntent(openApp())
        .setGroup(GROUP)

    fun starting(e: DownloadEntity?): Notification =
        base(CHANNEL_PROGRESS)
            .setContentTitle(e?.fileName ?: "Download")
            .setContentText("Starting…")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    fun progress(e: DownloadEntity, downloaded: Long, total: Long, speed: Double, etaSeconds: Long?) {
        val now = System.currentTimeMillis()
        val last = lastUpdate[e.id] ?: 0L
        if (now - last < 900) return
        lastUpdate[e.id] = now
        val text = buildString {
            append(Sizes.bytes(downloaded))
            if (total > 0) append(" of ").append(Sizes.bytes(total))
            if (speed >= 1) append(" · ").append(Sizes.speed(speed))
            Sizes.eta(etaSeconds).takeIf { it.isNotEmpty() }?.let { append(" · ").append(it) }
        }
        val pct = if (total > 0) ((downloaded * 100) / total).toInt() else 0
        val n = base(CHANNEL_PROGRESS)
            .setContentTitle(e.fileName)
            .setContentText(text)
            .setProgress(100, pct, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(0, "Pause", action(e.id, DownloadActionReceiver.ACTION_PAUSE))
            .addAction(0, "Cancel", action(e.id, DownloadActionReceiver.ACTION_CANCEL))
            .build()
        post(notificationId(e.id), n)
    }

    fun waiting(e: DownloadEntity, reason: String) {
        lastUpdate.remove(e.id)
        post(
            notificationId(e.id),
            base(CHANNEL_PROGRESS)
                .setContentTitle(e.fileName)
                .setContentText(reason)
                .setOnlyAlertOnce(true)
                .addAction(0, "Pause", action(e.id, DownloadActionReceiver.ACTION_PAUSE))
                .build(),
        )
    }

    fun paused(e: DownloadEntity) {
        lastUpdate.remove(e.id)
        val text = if (e.totalBytes > 0) "Paused · ${Sizes.bytes(e.downloadedBytes)} of ${Sizes.bytes(e.totalBytes)}" else "Paused"
        post(
            notificationId(e.id),
            base(CHANNEL_PROGRESS)
                .setContentTitle(e.fileName)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .addAction(0, "Resume", action(e.id, DownloadActionReceiver.ACTION_RESUME))
                .addAction(0, "Cancel", action(e.id, DownloadActionReceiver.ACTION_CANCEL))
                .build(),
        )
    }

    fun completed(e: DownloadEntity, uri: Uri?) {
        lastUpdate.remove(e.id)
        val open = uri?.let {
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(it, e.mimeType ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            PendingIntent.getActivity(context, e.id.toInt(), view, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        post(
            notificationId(e.id),
            base(CHANNEL_DONE)
                .setContentTitle(e.fileName)
                .setContentText("Download complete · ${Sizes.bytes(e.totalBytes.coerceAtLeast(e.downloadedBytes))}")
                .setContentIntent(open ?: openApp())
                .setAutoCancel(true)
                .build(),
        )
    }

    fun failed(e: DownloadEntity) {
        lastUpdate.remove(e.id)
        post(
            notificationId(e.id),
            base(CHANNEL_DONE)
                .setContentTitle(e.fileName)
                .setContentText(e.error ?: "Download failed")
                .setAutoCancel(true)
                .addAction(0, "Retry", action(e.id, DownloadActionReceiver.ACTION_RETRY))
                .build(),
        )
    }

    fun cancel(id: Long) {
        lastUpdate.remove(id)
        manager.cancel(notificationId(id))
    }

    fun summary(count: Int): Notification =
        base(CHANNEL_PROGRESS)
            .setContentTitle("Aura Browser")
            .setContentText(if (count <= 1) "Downloading" else "Downloading $count files")
            .setGroupSummary(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    fun updateSummary(count: Int) = post(SUMMARY_ID, summary(count))

    companion object {
        const val CHANNEL_PROGRESS = "downloads_progress"
        const val CHANNEL_DONE = "downloads_done"
        const val GROUP = "aura_downloads"
        const val SUMMARY_ID = 9_000

        fun notificationId(id: Long): Int = 10_000 + (id % 1_000_000).toInt()
    }
}

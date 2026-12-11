package com.gr4nt.aurabrowser.download

import android.annotation.SuppressLint
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PersistableBundle
import androidx.core.app.ServiceCompat
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/** JobScheduler helpers. Each download has one job id. */
object DownloadJobs {
    private const val BASE = 40_000
    private const val EXTRA_ID = "download_id"

    fun jobId(id: Long): Int = BASE + (id % 1_000_000).toInt()

    fun idOf(params: JobParameters): Long = params.extras.getLong(EXTRA_ID, -1)

    private fun scheduler(context: Context) = context.getSystemService(JobScheduler::class.java)

    fun isPending(context: Context, id: Long): Boolean = scheduler(context).getPendingJob(jobId(id)) != null

    fun cancel(context: Context, id: Long) = scheduler(context).cancel(jobId(id))

    private fun builder(context: Context, e: DownloadEntity): JobInfo.Builder {
        val extras = PersistableBundle().apply { putLong(EXTRA_ID, e.id) }
        val b = JobInfo.Builder(jobId(e.id), ComponentName(context, DownloadJobService::class.java))
            .setExtras(extras)
            .setRequiredNetworkType(if (e.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val remaining = if (e.totalBytes > 0) (e.totalBytes - e.downloadedBytes).coerceAtLeast(0) else JobInfo.NETWORK_BYTES_UNKNOWN.toLong()
            b.setEstimatedNetworkBytes(remaining, 0)
        }
        return b
    }

    /** Android 14+: a user-initiated data transfer job. False if the system won't take one now. */
    @SuppressLint("MissingPermission")
    fun scheduleUserInitiated(context: Context, e: DownloadEntity): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        return runCatching {
            scheduler(context).schedule(builder(context, e).setUserInitiated(true).build()) == JobScheduler.RESULT_SUCCESS
        }.getOrDefault(false)
    }

    /** A regular job: for scheduled downloads, waiting for Wi-Fi, or when nothing else is allowed. */
    @SuppressLint("MissingPermission")
    fun scheduleRegular(context: Context, e: DownloadEntity, delayMs: Long): Boolean = runCatching {
        val b = builder(context, e).setPersisted(true)
        if (delayMs > 0) b.setMinimumLatency(delayMs)
        scheduler(context).schedule(b.build()) == JobScheduler.RESULT_SUCCESS
    }.getOrDefault(false)
}

/** Runs downloads as jobs (user-initiated on Android 14+, regular for scheduled ones). */
@AndroidEntryPoint
class DownloadJobService : JobService() {
    @Inject lateinit var downloads: AuraDownloads

    override fun onStartJob(params: JobParameters): Boolean {
        val id = DownloadJobs.idOf(params)
        if (id < 0) return false
        if (Build.VERSION.SDK_INT >= 34 && params.isUserInitiatedJob) {
            setNotification(params, DownloadNotifier.notificationId(id), downloads.notificationFor(id), JOB_END_NOTIFICATION_POLICY_DETACH)
        }
        downloads.onJobStarted(id, this, params)
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val id = DownloadJobs.idOf(params)
        if (id >= 0) downloads.onJobStopped(id)
        return true
    }
}

/** Foreground service that keeps downloads running on Android 8–13. */
@AndroidEntryPoint
class DownloadService : Service() {
    @Inject lateinit var downloads: AuraDownloads
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, DownloadNotifier.SUMMARY_ID, downloads.notifier.summary(downloads.serviceCount.value), type)
        downloads.serviceRunning = true
        if (watcher == null) {
            watcher = scope.launch {
                var idleSince = 0L
                downloads.serviceCount.collect { n ->
                    if (n > 0) {
                        idleSince = 0
                        downloads.notifier.updateSummary(n)
                    } else {
                        idleSince = System.currentTimeMillis()
                        // Linger briefly so the next queued download can start without a new service start.
                        delay(3_000)
                        if (downloads.serviceCount.value == 0 && idleSince > 0) {
                            downloads.serviceRunning = false
                            ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 limits dataSync services; jobs take over for anything still queued.
        downloads.serviceRunning = false
        stopSelf()
    }

    override fun onDestroy() {
        downloads.serviceRunning = false
        scope.cancel()
        super.onDestroy()
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DownloadsEntryPoint {
    fun downloads(): AuraDownloads
}

/** Pause / Resume / Cancel / Retry buttons in download notifications. */
class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val downloads = EntryPointAccessors.fromApplication(context.applicationContext, DownloadsEntryPoint::class.java).downloads()
        val id = intent.getLongExtra(EXTRA_ID, -1)
        if (id < 0) return
        when (intent.action) {
            ACTION_PAUSE -> downloads.pause(id)
            ACTION_RESUME -> downloads.resume(id)
            ACTION_CANCEL -> downloads.remove(id, keepFile = false)
            ACTION_RETRY -> downloads.retry(id)
        }
    }

    companion object {
        const val EXTRA_ID = "download_id"
        const val ACTION_PAUSE = "com.gr4nt.aurabrowser.download.PAUSE"
        const val ACTION_RESUME = "com.gr4nt.aurabrowser.download.RESUME"
        const val ACTION_CANCEL = "com.gr4nt.aurabrowser.download.CANCEL"
        const val ACTION_RETRY = "com.gr4nt.aurabrowser.download.RETRY"
    }
}

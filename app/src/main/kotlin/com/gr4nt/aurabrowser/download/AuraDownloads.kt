package com.gr4nt.aurabrowser.download

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.ContextCompat
import com.gr4nt.aurabrowser.data.settings.AuraSettings
import com.gr4nt.aurabrowser.data.settings.SettingsRepository
import com.gr4nt.aurabrowser.download.core.DownloadState
import com.gr4nt.aurabrowser.download.core.FileNames
import com.gr4nt.aurabrowser.download.core.HttpRequest
import com.gr4nt.aurabrowser.download.core.HttpResponse
import com.gr4nt.aurabrowser.download.core.RateLimiter
import com.gr4nt.aurabrowser.download.core.SegmentedDownloader
import com.gr4nt.aurabrowser.download.core.SpeedMeter
import com.gr4nt.aurabrowser.engine.Engine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** A download the user or a page asked for. Null fields fall back to settings or server values. */
data class NewDownload(
    val url: String,
    val fileName: String? = null,
    val mimeType: String? = null,
    val contentDisposition: String? = null,
    val referer: String? = null,
    val userAgent: String? = null,
    val private: Boolean = false,
    val connections: Int? = null,
    val wifiOnly: Boolean? = null,
    val notBefore: Long = 0,
    val expectedSha256: String? = null,
)

data class LiveProgress(val downloaded: Long, val total: Long, val bytesPerSecond: Double, val etaSeconds: Long?)

/**
 * Aura's download manager: queue, multi-connection transfers, pause/resume across restarts,
 * Wi-Fi-only and scheduled downloads, speed limit and checksums.
 *
 * Transfers run in this process. What keeps the process alive is a user-initiated data transfer
 * job on Android 14+, a foreground service on older versions, and a regular job for scheduled or
 * waiting downloads (if that job is stopped, the download pauses and resumes when it runs again).
 */
@Singleton
class AuraDownloads @Inject constructor(
    @ApplicationContext private val context: Context,
    db: DownloadDatabase,
    private val engine: Engine,
    settingsRepo: SettingsRepository,
) {
    private val dao = db.downloads()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val progressWriter = Dispatchers.IO.limitedParallelism(1)
    private val pumpMutex = Mutex()
    val storage = DownloadStorage(context)
    val notifier = DownloadNotifier(context)
    private val limiter = RateLimiter()
    @Volatile private var settings = AuraSettings()

    val downloads: StateFlow<List<DownloadEntity>> = dao.observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _live = MutableStateFlow<Map<Long, LiveProgress>>(emptyMap())
    val live: StateFlow<Map<Long, LiveProgress>> = _live.asStateFlow()

    /** Downloads kept alive by [DownloadService]; the service stops when this reaches 0. */
    private val _serviceCount = MutableStateFlow(0)
    val serviceCount: StateFlow<Int> = _serviceCount.asStateFlow()
    @Volatile var serviceRunning = false

    private enum class Host { Service, Job }

    private class Running(val job: Job, val host: Host) {
        @Volatile var stopAs: DownloadStatus = DownloadStatus.Paused
    }

    private val running = ConcurrentHashMap<Long, Running>()
    /** Android 14+: jobs scheduled but not started yet. */
    private val starting = ConcurrentHashMap.newKeySet<Long>()
    private val jobParams = ConcurrentHashMap<Long, Pair<JobService, JobParameters>>()
    /** Responses the browser already opened, used as the first connection. */
    private val handedOver = ConcurrentHashMap<Long, HttpResponse>()

    init {
        scope.launch {
            dao.requeueInterrupted()
            settingsRepo.settings.collect { s ->
                settings = s
                limiter.bytesPerSecond = s.downloadSpeedLimitKb * 1024L
                kick()
            }
        }
        val cm = context.getSystemService(ConnectivityManager::class.java)
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = kick()
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) pauseWifiOnly()
                    kick()
                }
            })
        }
    }

    // ---- Public API ---------------------------------------------------------------------------

    suspend fun add(request: NewDownload, opened: HttpResponse? = null): DownloadEntity {
        val s = settings
        val name = request.fileName?.takeIf { it.isNotBlank() }?.let { FileNames.sanitize(it) }
            ?: FileNames.choose(request.url, request.contentDisposition, request.mimeType)
        val entity = DownloadEntity(
            url = request.url,
            fileName = name,
            nameFromUser = !request.fileName.isNullOrBlank(),
            mimeType = request.mimeType?.substringBefore(';')?.trim(),
            category = FileNames.category(name, request.mimeType).name,
            connections = (request.connections ?: s.downloadConnections).coerceIn(1, 32),
            referer = request.referer,
            userAgent = request.userAgent,
            privateSession = request.private,
            wifiOnly = request.wifiOnly ?: s.downloadWifiOnly,
            notBefore = request.notBefore,
            expectedSha256 = request.expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotBlank() },
        )
        val id = dao.insert(entity)
        if (opened != null) handedOver[id] = opened
        kick()
        return entity.copy(id = id)
    }

    fun pause(id: Long) {
        scope.launch {
            val r = running[id]
            if (r != null) {
                r.stopAs = DownloadStatus.Paused
                r.job.cancel()
            } else {
                DownloadJobs.cancel(context, id)
                starting -= id
                dao.setStatus(id, DownloadStatus.Paused)
                dropHandedOver(id)
                dao.get(id)?.let { notifier.paused(it) }
            }
        }
    }

    fun resume(id: Long) {
        scope.launch {
            val e = dao.get(id) ?: return@launch
            if (e.status == DownloadStatus.Paused || e.status == DownloadStatus.Failed || e.status == DownloadStatus.Waiting) {
                dao.update(e.copy(status = DownloadStatus.Queued, error = null, notBefore = if (e.status == DownloadStatus.Waiting) 0 else e.notBefore))
                kick()
            }
        }
    }

    /** Starts a failed download again; from scratch if the file was wrong or deleted. */
    fun retry(id: Long) {
        scope.launch {
            val e = dao.get(id) ?: return@launch
            val fresh = e.error == CHECKSUM_MISMATCH || (e.segments.isNotBlank() && !storage.exists(e))
            if (fresh) {
                storage.delete(e)
                dao.update(
                    e.copy(
                        status = DownloadStatus.Queued, error = null, segments = "", downloadedBytes = 0, contentUri = null,
                        filePath = null, etag = null, lastModified = null, sha256 = null, completedAt = null,
                    ),
                )
            } else {
                dao.update(e.copy(status = DownloadStatus.Queued, error = null))
            }
            kick()
        }
    }

    /** Removes the download from the list; deletes the file unless it finished and [keepFile] is set. */
    fun remove(id: Long, keepFile: Boolean) {
        scope.launch {
            running[id]?.let { r ->
                r.stopAs = DownloadStatus.Paused
                r.job.cancel()
                r.job.join()
            }
            DownloadJobs.cancel(context, id)
            starting -= id
            dropHandedOver(id)
            val e = dao.get(id) ?: return@launch
            if (!keepFile || e.status != DownloadStatus.Completed) storage.delete(e)
            dao.delete(id)
            notifier.cancel(id)
        }
    }

    fun clearFinished() {
        scope.launch {
            downloads.value.filter { it.status == DownloadStatus.Completed || it.status == DownloadStatus.Failed }.forEach { notifier.cancel(it.id) }
            dao.clearFinished()
        }
    }

    /** Checks the file against [expected] (hex SHA-256). Returns true if it matches. */
    suspend fun verify(id: Long, expected: String): Boolean = withContext(Dispatchers.IO) {
        val e = dao.get(id) ?: return@withContext false
        val actual = e.sha256 ?: storage.sha256(e).also { dao.update(e.copy(sha256 = it)) }
        actual.equals(expected.trim(), ignoreCase = true)
    }

    suspend fun knownUrls(): Set<String> = dao.allUrls().toSet()

    // ---- Job host (called by DownloadJobService) ------------------------------------------------

    fun notificationFor(id: Long) = notifier.starting(downloads.value.firstOrNull { it.id == id })

    fun onJobStarted(id: Long, service: JobService, params: JobParameters) {
        jobParams[id] = service to params
        starting -= id
        scope.launch {
            val e = dao.get(id)
            if (e == null || e.status == DownloadStatus.Paused || e.status == DownloadStatus.Completed || e.status == DownloadStatus.Failed) {
                finishJob(id)
                return@launch
            }
            if (running.containsKey(id)) return@launch
            start(e, Host.Job)
        }
    }

    /** The system stopped the job (network lost, time limit): pause now, resume when it runs again. */
    fun onJobStopped(id: Long) {
        jobParams.remove(id)
        running[id]?.let { r ->
            r.stopAs = DownloadStatus.Waiting
            r.job.cancel()
        }
    }

    // ---- Queue --------------------------------------------------------------------------------

    fun kick() {
        scope.launch { pump() }
    }

    private suspend fun pump() = pumpMutex.withLock {
        val now = System.currentTimeMillis()
        val unmetered = isUnmetered()
        val online = isOnline()
        for (e in dao.pending()) {
            if (running.containsKey(e.id)) continue
            val busy = running.size + starting.count { sid -> downloads.value.firstOrNull { it.id == sid }?.status != DownloadStatus.Waiting }
            if (busy >= settings.maxParallelDownloads && e.id !in starting) break
            if (e.notBefore > now) {
                if (!DownloadJobs.isPending(context, e.id)) DownloadJobs.scheduleRegular(context, e, e.notBefore - now)
                if (e.status != DownloadStatus.Waiting) dao.setStatus(e.id, DownloadStatus.Waiting)
                continue
            }
            if (Build.VERSION.SDK_INT >= 34) {
                if (e.id in starting || DownloadJobs.isPending(context, e.id)) continue
                if (!DownloadJobs.scheduleUserInitiated(context, e)) DownloadJobs.scheduleRegular(context, e, 0)
                starting += e.id
                if (e.wifiOnly && !unmetered || !online) dao.setStatus(e.id, DownloadStatus.Waiting)
                continue
            }
            if (e.wifiOnly && !unmetered || !online) {
                if (!DownloadJobs.isPending(context, e.id)) DownloadJobs.scheduleRegular(context, e, 0)
                if (e.status != DownloadStatus.Waiting) {
                    dao.setStatus(e.id, DownloadStatus.Waiting)
                    notifier.waiting(e, if (e.wifiOnly && online) "Waiting for Wi-Fi" else "Waiting for a connection")
                }
                continue
            }
            if (ensureService()) {
                DownloadJobs.cancel(context, e.id)
                start(e, Host.Service)
            } else if (!DownloadJobs.isPending(context, e.id)) {
                DownloadJobs.scheduleRegular(context, e, 0)
            }
        }
    }

    private fun ensureService(): Boolean {
        if (serviceRunning) return true
        return try {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            serviceRunning = true
            true
        } catch (_: Exception) {
            // Not allowed from the background on Android 12+; a job will run it instead.
            false
        }
    }

    private fun start(e: DownloadEntity, host: Host) {
        if (running.containsKey(e.id)) return
        val job = scope.launch(start = CoroutineStart.LAZY) { execute(e.id) }
        running[e.id] = Running(job, host)
        if (host == Host.Service) _serviceCount.update { it + 1 }
        job.invokeOnCompletion {
            running.remove(e.id)
            _live.update { it - e.id }
            if (host == Host.Service) _serviceCount.update { (it - 1).coerceAtLeast(0) }
            finishJob(e.id)
            kick()
        }
        job.start()
    }

    private fun finishJob(id: Long) {
        jobParams.remove(id)?.let { (service, params) -> runCatching { service.jobFinished(params, false) } }
    }

    private fun pauseWifiOnly() {
        running.forEach { (id, r) ->
            if (downloads.value.firstOrNull { it.id == id }?.wifiOnly == true) {
                r.stopAs = DownloadStatus.Queued
                r.job.cancel()
            }
        }
    }

    private fun dropHandedOver(id: Long) {
        handedOver.remove(id)?.close()
    }

    // ---- One transfer -------------------------------------------------------------------------

    private suspend fun execute(id: Long) {
        var e = dao.get(id) ?: return
        dao.setStatus(id, DownloadStatus.Running)
        val headers = buildMap {
            e.referer?.let { put("Referer", it) }
            e.userAgent?.let { put("User-Agent", it) }
        }
        val transport = if (e.url.startsWith("ftp:", ignoreCase = true)) FtpTransport() else engine.transport
        val downloader = SegmentedDownloader(transport, limiter, SegmentedDownloader.Config(connections = e.connections))
        var first = handedOver.remove(id)
        var sink: ChannelSink? = null
        val meter = SpeedMeter()
        try {
            val state: DownloadState
            if (e.segments.isBlank() || (e.contentUri == null && e.filePath == null)) {
                val probe = if (first != null) downloader.probeFrom(first) else downloader.probe(HttpRequest(e.url, headers, e.privateSession))
                first = probe.response
                val mime = probe.contentType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() } ?: e.mimeType
                val name = if (e.nameFromUser) e.fileName else FileNames.choose(probe.finalUrl, probe.contentDisposition, mime)
                val category = FileNames.category(name, mime)
                val target = if (e.contentUri == null && e.filePath == null) storage.create(name, mime, category) else Target(e.fileName, e.contentUri, e.filePath)
                state = downloader.initialState(probe, e.connections)
                e = e.copy(
                    finalUrl = probe.finalUrl, fileName = target.fileName, mimeType = mime, category = category.name,
                    totalBytes = state.totalBytes, downloadedBytes = 0, etag = probe.etag, lastModified = probe.lastModified,
                    rangesSupported = probe.rangesSupported, segments = state.encodeSegments(), contentUri = target.contentUri,
                    filePath = target.filePath, status = DownloadStatus.Running, error = null,
                )
                dao.update(e)
            } else {
                first?.close()
                first = null
                if (!storage.exists(e)) throw IOException("The partly downloaded file was deleted")
                state = DownloadState(e.finalUrl ?: e.url, e.totalBytes, e.etag, e.lastModified, e.rangesSupported, DownloadState.decodeSegments(e.segments))
            }
            notifier.progress(e, state.downloadedBytes, state.totalBytes, 0.0, null)
            sink = storage.open(e)
            val request = HttpRequest(e.finalUrl ?: e.url, headers, e.privateSession)
            val current = e
            val done = downloader.run(request, state, sink, first, e.connections) { snap -> checkpoint(current, snap, meter) }
            first = null
            sink.close()
            sink = null

            val latest = dao.get(id) ?: return
            storage.publish(latest)
            val hash = runCatching { storage.sha256(latest) }.getOrNull()
            val mismatch = latest.expectedSha256 != null && hash != null && !hash.equals(latest.expectedSha256, ignoreCase = true)
            val finished = latest.copy(
                status = if (mismatch) DownloadStatus.Failed else DownloadStatus.Completed,
                error = if (mismatch) CHECKSUM_MISMATCH else null,
                downloadedBytes = done.downloadedBytes,
                totalBytes = done.totalBytes,
                segments = done.encodeSegments(),
                completedAt = System.currentTimeMillis(),
                sha256 = hash,
            )
            dao.update(finished)
            if (mismatch) notifier.failed(finished) else notifier.completed(finished, storage.shareUri(finished))
        } catch (c: CancellationException) {
            val stopAs = running[id]?.stopAs ?: DownloadStatus.Paused
            withContext(NonCancellable) {
                dao.setStatus(id, stopAs)
                dao.get(id)?.let { if (stopAs == DownloadStatus.Paused) notifier.paused(it) else notifier.waiting(it, "Waiting to continue") }
            }
            throw c
        } catch (t: Exception) {
            val message = t.message?.takeIf { it.isNotBlank() } ?: "Download failed"
            dao.setStatus(id, DownloadStatus.Failed, message)
            dao.get(id)?.let { notifier.failed(it) }
        } finally {
            first?.close()
            sink?.close()
        }
    }

    private fun checkpoint(e: DownloadEntity, snap: DownloadState, meter: SpeedMeter) {
        val speed = meter.update(snap.downloadedBytes)
        val eta = SpeedMeter.eta(snap.downloadedBytes, snap.totalBytes, speed)
        _live.update { it + (e.id to LiveProgress(snap.downloadedBytes, snap.totalBytes, speed, eta)) }
        scope.launch(progressWriter) { dao.saveProgress(e.id, snap.downloadedBytes, snap.totalBytes, snap.encodeSegments()) }
        notifier.progress(e, snap.downloadedBytes, snap.totalBytes, speed, eta)
    }

    // ---- Network ------------------------------------------------------------------------------

    private fun caps(): NetworkCapabilities? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork ?: return null)
    }

    private fun isOnline() = caps()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    private fun isUnmetered() = caps()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true

    companion object {
        const val CHECKSUM_MISMATCH = "The file's SHA-256 doesn't match"
    }
}

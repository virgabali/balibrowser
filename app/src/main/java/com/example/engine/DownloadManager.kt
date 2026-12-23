package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import com.example.data.BrowserRepository
import com.example.data.DownloadEntity
import com.example.model.DownloadSpeedInfo
import com.example.model.DownloadStatus
import com.example.model.ThreadSlice
import com.example.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val DEFAULT_DOWNLOAD_UA =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

class MultiThreadDownloadManager(
    context: Context,
    private val repository: BrowserRepository
) {
    private val appContext = context.applicationContext
    private val internalDownloadsDir = File(appContext.filesDir, "downloads").apply { mkdirs() }
    private val tempDir = File(internalDownloadsDir, ".parts").apply { mkdirs() }
    private val notifier = DownloadNotificationHelper(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Custom Dispatcher allowing up to 20 concurrent requests per host (OkHttp default is only 5!)
    private val dispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 20
    }

    private val client = OkHttpClient.Builder()
        .addInterceptor(GeckoFetchInterceptor)
        .dispatcher(dispatcher)
        .connectionPool(ConnectionPool(10, 2, TimeUnit.MINUTES))
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    @Volatile
    var maxConcurrentDownloads: Int = 2
        private set

    private val queueLock = Any()
    private val waitingQueue = java.util.concurrent.ConcurrentLinkedQueue<Long>()

    fun trimIdleResources() {
        runCatching { client.connectionPool.evictAll() }
    }

    fun updateMaxConcurrentDownloads(limit: Int) {
        maxConcurrentDownloads = limit.coerceIn(1, 8)
        pumpQueue()
    }

    private fun pumpQueue() {
        scope.launch {
            while (true) {
                val nextId = synchronized(queueLock) {
                    if (activeJobs.size >= maxConcurrentDownloads) {
                        null
                    } else {
                        waitingQueue.poll()
                    }
                } ?: break
                val entity = repository.getDownloadById(nextId)
                if (entity != null && entity.status == DownloadStatus.QUEUED.name && activeJobs[nextId]?.isActive != true) {
                    startOrResumeInternal(nextId, refererCache[nextId])
                }
            }
        }
    }

    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val pauseFlags = ConcurrentHashMap<Long, AtomicBoolean>()
    private val activeCalls = ConcurrentHashMap<Long, CopyOnWriteArraySet<Call>>()
    private val refererCache = ConcurrentHashMap<Long, String>()

    private val _speedMap = MutableStateFlow<Map<Long, DownloadSpeedInfo>>(emptyMap())
    val speedMap: StateFlow<Map<Long, DownloadSpeedInfo>> = _speedMap.asStateFlow()

    init {
        recoverStaleDownloads()
    }

    /**
     * Converts any orphaned DOWNLOADING / QUEUED / MERGING rows left over from a previous
     * app process restart into PAUSED so the user can cleanly tap Resume.
     */
    private fun recoverStaleDownloads() {
        scope.launch {
            runCatching {
                val all = repository.downloads.first()
                all.forEach { entity ->
                    if (!activeJobs.containsKey(entity.id) &&
                        (entity.status == DownloadStatus.DOWNLOADING.name ||
                            entity.status == DownloadStatus.QUEUED.name ||
                            entity.status == DownloadStatus.MERGING.name)
                    ) {
                        repository.updateDownload(entity.copy(status = DownloadStatus.PAUSED.name))
                    }
                }
            }
        }
    }

    private fun registerCall(downloadId: Long, call: Call) {
        activeCalls.getOrPut(downloadId) { CopyOnWriteArraySet() }.add(call)
    }

    private fun unregisterCall(downloadId: Long, call: Call) {
        activeCalls[downloadId]?.remove(call)
    }

    private fun cancelActiveCalls(downloadId: Long) {
        activeCalls[downloadId]?.forEach { call ->
            runCatching { call.cancel() }
        }
    }

    fun getDownloadsFolder(): File {
        if (PermissionHelper.hasAllFilesAccess(appContext)) {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "BaliBrowser"
            )
            if (isDirectoryWritable(publicDir)) {
                return publicDir
            }
        }
        return internalDownloadsDir.apply { mkdirs() }
    }

    private fun isDirectoryWritable(dir: File): Boolean {
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return false
            val probe = File(dir, ".write_test_${System.currentTimeMillis()}")
            probe.writeBytes(byteArrayOf(1))
            val ok = probe.exists()
            probe.delete()
            ok
        }.getOrDefault(false)
    }

    fun getDownloadsFolderLabel(): String {
        return if (PermissionHelper.hasAllFilesAccess(appContext)) {
            "Download/BaliBrowser"
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Download (MediaStore)"
        } else {
            "Internal Aplikasi (izinkan Semua File untuk Download/)"
        }
    }

    fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("data:", ignoreCase = true) -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> null
        }
    }

    fun enqueueDownload(
        url: String,
        suggestedFileName: String? = null,
        mimeType: String? = null,
        threadCount: Int = 8,
        referer: String? = null
    ): Boolean {
        val safeUrl = normalizeUrl(url) ?: return false
        val clampedThreads = threadCount.coerceIn(1, 16)
        val cleanReferer = referer?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }

        if (safeUrl.startsWith("data:", ignoreCase = true)) {
            return enqueueDataUri(safeUrl, suggestedFileName, mimeType)
        }

        val guessedName = sanitizeFileName(
            suggestedFileName?.takeIf { it.isNotBlank() }
                ?: URLUtil.guessFileName(safeUrl, null, mimeType)
        )
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
            ?: MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(guessedName.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

        scope.launch {
            val targetDir = getDownloadsFolder()
            val destFile = resolveUniqueFile(targetDir, guessedName)
            val entity = DownloadEntity(
                fileName = destFile.name,
                url = safeUrl,
                localPath = destFile.absolutePath,
                mimeType = resolvedMime,
                status = DownloadStatus.QUEUED.name,
                threadCount = clampedThreads
            )
            val id = repository.insertDownload(entity)
            if (cleanReferer != null) refererCache[id] = cleanReferer
            notifier.showProgress(id, destFile.name, 0L, -1L, clampedThreads, null)
            startOrResume(id, cleanReferer)
        }
        return true
    }

    fun saveBytesDirectly(
        bytes: ByteArray,
        suggestedFileName: String,
        mimeType: String = "application/octet-stream"
    ) {
        scope.launch {
            val cleanName = sanitizeFileName(suggestedFileName)
            val targetDir = getDownloadsFolder()
            val dest = resolveUniqueFile(targetDir, cleanName)
            val savedFile = runCatching {
                dest.parentFile?.mkdirs()
                dest.writeBytes(bytes)
                scanMediaFile(dest, mimeType)
                dest
            }.getOrElse {
                val fallback = resolveUniqueFile(internalDownloadsDir, cleanName)
                fallback.writeBytes(bytes)
                fallback
            }
            val entity = DownloadEntity(
                fileName = savedFile.name,
                url = "blob://local/${savedFile.name}",
                localPath = savedFile.absolutePath,
                mimeType = mimeType,
                totalBytes = savedFile.length(),
                downloadedBytes = savedFile.length(),
                status = DownloadStatus.COMPLETED.name,
                threadCount = 1
            )
            val id = repository.insertDownload(entity)
            notifier.showCompleted(id, savedFile.name, savedFile.length(), getFolderLabelForPath(savedFile.absolutePath))
        }
    }

    private fun enqueueDataUri(dataUri: String, suggestedName: String?, mimeType: String?): Boolean {
        val commaIdx = dataUri.indexOf(',')
        if (commaIdx <= 5) return false
        val header = dataUri.substring(5, commaIdx)
        val payload = dataUri.substring(commaIdx + 1)
        val isBase64 = header.contains(";base64", ignoreCase = true)
        val detectedMime = header.substringBefore(';').ifBlank { mimeType ?: "application/octet-stream" }
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(detectedMime) ?: "bin"
        val fname = suggestedName?.takeIf { it.isNotBlank() } ?: "file_${System.currentTimeMillis()}.$ext"
        val bytes = runCatching {
            if (isBase64) Base64.decode(payload, Base64.DEFAULT)
            else URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
        }.getOrNull() ?: return false
        saveBytesDirectly(bytes, fname, detectedMime)
        return true
    }

    fun startOrResume(downloadId: Long, referer: String? = null) {
        val cleanReferer = referer?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        } ?: refererCache[downloadId]
        if (cleanReferer != null) refererCache[downloadId] = cleanReferer

        val shouldQueue = synchronized(queueLock) {
            if (activeJobs[downloadId]?.isActive == true) return
            if (activeJobs.size >= maxConcurrentDownloads) {
                if (!waitingQueue.contains(downloadId)) waitingQueue.offer(downloadId)
                true
            } else {
                waitingQueue.remove(downloadId)
                false
            }
        }
        if (shouldQueue) {
            scope.launch {
                val latest = repository.getDownloadById(downloadId) ?: return@launch
                if (latest.status != DownloadStatus.DOWNLOADING.name && latest.status != DownloadStatus.COMPLETED.name) {
                    repository.updateDownload(latest.copy(status = DownloadStatus.QUEUED.name, errorMessage = null))
                }
            }
            return
        }
        startOrResumeInternal(downloadId, cleanReferer)
    }

    private fun startOrResumeInternal(downloadId: Long, referer: String? = null) {
        if (activeJobs[downloadId]?.isActive == true) return
        val cleanReferer = referer?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        } ?: refererCache[downloadId]
        if (cleanReferer != null) refererCache[downloadId] = cleanReferer
        val paused = AtomicBoolean(false)
        pauseFlags[downloadId] = paused
        activeCalls[downloadId] = CopyOnWriteArraySet()

        val job = scope.launch {
            val initial = repository.getDownloadById(downloadId) ?: return@launch
            try {
                // Dedicated multi-threaded HLS (.m3u8) & DASH (.mpd) fragmented stream downloaders!
                val cleanUrl = VideoGrabberEngine.stripRepFragment(initial.url)
                val isDash = cleanUrl.contains(".mpd", ignoreCase = true) ||
                    initial.mimeType.contains("dash+xml", ignoreCase = true)
                if (isDash) {
                    downloadDashStream(downloadId, initial, paused, cleanReferer)
                    return@launch
                }
                val isHls = cleanUrl.contains(".m3u8", ignoreCase = true) ||
                    initial.mimeType.contains("mpegurl", ignoreCase = true)
                if (isHls) {
                    downloadHlsStream(downloadId, initial, paused, cleanReferer)
                    return@launch
                }
                var totalBytes = initial.totalBytes
                var supportsRange = initial.supportsRange
                var slices = decodeSlices(initial.threadsJson)
                var resolvedName = initial.fileName
                var targetUrl = initial.url

                val cookies = runCatching { CookieManager.getInstance().getCookie(initial.url) }.getOrNull()

                if (slices.isEmpty() || totalBytes <= 0L) {
                    val probe = probeServer(initial.url, cookies, cleanReferer, downloadId)
                    if (paused.get()) {
                        markPaused(downloadId)
                        return@launch
                    }
                    if (!probe.finalUrl.isNullOrBlank()) targetUrl = probe.finalUrl
                    totalBytes = probe.contentLength
                    supportsRange = probe.supportsRange && totalBytes > 128 * 1024L
                    if (!probe.suggestedName.isNullOrBlank()) {
                        resolvedName = sanitizeFileName(probe.suggestedName)
                    }
                    if (probe.errorCode in 400..599) {
                        throw IllegalStateException("Server menolak unduhan (HTTP ${probe.errorCode})")
                    }

                    val effectiveThreads = if (supportsRange) initial.threadCount.coerceIn(1, 16) else 1
                    slices = if (supportsRange) {
                        buildSlices(totalBytes, effectiveThreads)
                    } else {
                        listOf(ThreadSlice(0, 0L, (totalBytes - 1).coerceAtLeast(0L), 0L))
                    }
                    val targetFile = if (resolvedName != initial.fileName) {
                        resolveUniqueFile(File(initial.localPath).parentFile ?: getDownloadsFolder(), resolvedName)
                    } else File(initial.localPath)

                    if (paused.get()) {
                        markPaused(downloadId)
                        return@launch
                    }

                    repository.updateDownload(
                        initial.copy(
                            fileName = targetFile.name,
                            localPath = targetFile.absolutePath,
                            totalBytes = totalBytes,
                            supportsRange = supportsRange,
                            status = DownloadStatus.DOWNLOADING.name,
                            threadsJson = encodeSlices(slices),
                            errorMessage = null
                        )
                    )
                } else {
                    if (paused.get()) {
                        markPaused(downloadId)
                        return@launch
                    }
                    repository.updateDownload(
                        initial.copy(
                            status = DownloadStatus.DOWNLOADING.name,
                            errorMessage = null
                        )
                    )
                }

                val currentMeta = repository.getDownloadById(downloadId) ?: initial

                // Sync slice byte counts with actual part files on disk
                val liveSlices = slices.map { slice ->
                    val partFile = getPartFile(downloadId, slice.index)
                    val actual = if (partFile.exists()) partFile.length() else 0L
                    val capped = if (supportsRange && slice.endByte >= slice.startByte) {
                        actual.coerceAtMost(slice.totalBytes)
                    } else actual
                    slice.copy(downloadedBytes = capped)
                }.toMutableList()

                val progressTrackerJob = launch {
                    var lastBytes = synchronized(liveSlices) { liveSlices.sumOf { it.downloadedBytes } }
                    var lastTime = System.currentTimeMillis()
                    while (isActive && !paused.get()) {
                        delay(500L)
                        if (paused.get()) break
                        val now = System.currentTimeMillis()
                        val snapshot = synchronized(liveSlices) { liveSlices.toList() }
                        val currentBytes = snapshot.sumOf { it.downloadedBytes }
                        val elapsedMs = (now - lastTime).coerceAtLeast(1L)
                        val bps = ((currentBytes - lastBytes).coerceAtLeast(0L) * 1000L) / elapsedMs
                        val activeCount = snapshot.count { !it.isDone || !supportsRange }
                        val eta = if (totalBytes > 0 && bps > 0) (totalBytes - currentBytes).coerceAtLeast(0L) / bps else -1L

                        val speed = DownloadSpeedInfo(bps, activeCount.coerceAtLeast(1), eta)
                        _speedMap.value = _speedMap.value + (downloadId to speed)
                        notifier.showProgress(
                            downloadId = downloadId,
                            fileName = currentMeta.fileName,
                            downloadedBytes = currentBytes,
                            totalBytes = totalBytes,
                            threadCount = snapshot.size,
                            speedInfo = speed
                        )
                        val latestEntity = repository.getDownloadById(downloadId)
                        // Guard: never overwrite PAUSED status set concurrently by pause()
                        if (latestEntity != null && !paused.get() && latestEntity.status == DownloadStatus.DOWNLOADING.name) {
                            repository.updateDownload(
                                latestEntity.copy(
                                    downloadedBytes = currentBytes,
                                    threadsJson = encodeSlices(snapshot)
                                )
                            )
                        }
                        lastBytes = currentBytes
                        lastTime = now
                    }
                }

                var mergedSliceCount = liveSlices.size
                try {
                    if (supportsRange && liveSlices.size > 1) {
                        try {
                            coroutineScope {
                                liveSlices.indices.map { idx ->
                                    async(Dispatchers.IO) {
                                        downloadRangeSliceWithRetry(
                                            downloadId, targetUrl, idx, liveSlices, paused, cookies, cleanReferer
                                        )
                                    }
                                }.awaitAll()
                            }
                        } catch (rangeError: Exception) {
                            if (paused.get()) throw rangeError
                            // Automatic single-stream fallback when parallel range requests are blocked by server
                            for (i in liveSlices.indices) getPartFile(downloadId, i).delete()
                            synchronized(liveSlices) {
                                liveSlices.clear()
                                liveSlices.add(ThreadSlice(0, 0L, (totalBytes - 1).coerceAtLeast(0L), 0L))
                            }
                            mergedSliceCount = 1
                            downloadSingleStreamWithRetry(downloadId, targetUrl, liveSlices, paused, cookies, cleanReferer)
                        }
                    } else {
                        mergedSliceCount = 1
                        downloadSingleStreamWithRetry(downloadId, targetUrl, liveSlices, paused, cookies, cleanReferer)
                    }
                } finally {
                    progressTrackerJob.cancel()
                }

                val finalSnapshot = synchronized(liveSlices) { liveSlices.toList() }
                val finalDownloaded = finalSnapshot.sumOf { it.downloadedBytes }

                if (paused.get()) {
                    val latest = repository.getDownloadById(downloadId)
                    if (latest != null) {
                        repository.updateDownload(
                            latest.copy(
                                downloadedBytes = finalDownloaded,
                                threadsJson = encodeSlices(finalSnapshot),
                                status = DownloadStatus.PAUSED.name
                            )
                        )
                        notifier.showPaused(downloadId, latest.fileName, finalDownloaded, latest.totalBytes)
                    }
                    return@launch
                }

                // Verify we actually received bytes before marking as completed
                val totalPartBytes = (0 until mergedSliceCount).sumOf { i ->
                    val f = getPartFile(downloadId, i)
                    if (f.exists()) f.length() else 0L
                }
                if (totalPartBytes <= 0L) {
                    throw IllegalStateException("File yang diterima kosong (0 byte). Periksa URL atau koneksi.")
                }

                // Merge chunks sequentially
                val beforeMerge = repository.getDownloadById(downloadId)
                if (beforeMerge != null) {
                    repository.updateDownload(
                        beforeMerge.copy(
                            status = DownloadStatus.MERGING.name,
                            downloadedBytes = totalPartBytes,
                            threadsJson = encodeSlices(finalSnapshot)
                        )
                    )
                    notifier.showMerging(downloadId, beforeMerge.fileName, mergedSliceCount)
                }

                val intendedOutput = File(currentMeta.localPath)
                val finalOutput = mergePartFilesWithFallback(
                    downloadId = downloadId,
                    count = mergedSliceCount,
                    intendedTarget = intendedOutput,
                    fileName = currentMeta.fileName,
                    mimeType = currentMeta.mimeType
                )

                val doneEntity = repository.getDownloadById(downloadId)
                if (doneEntity != null) {
                    val sizeOnDisk = finalOutput.length()
                    repository.updateDownload(
                        doneEntity.copy(
                            localPath = finalOutput.absolutePath,
                            totalBytes = if (sizeOnDisk > 0) sizeOnDisk else doneEntity.totalBytes,
                            downloadedBytes = sizeOnDisk,
                            status = DownloadStatus.COMPLETED.name,
                            threadsJson = encodeSlices(finalSnapshot.map { it.copy(downloadedBytes = it.totalBytes) }),
                            errorMessage = null
                        )
                    )
                    notifier.showCompleted(downloadId, doneEntity.fileName, sizeOnDisk, getFolderLabelForPath(finalOutput.absolutePath))
                }
            } catch (e: Exception) {
                if (paused.get()) {
                    markPaused(downloadId)
                } else {
                    val latest = repository.getDownloadById(downloadId)
                    if (latest != null) {
                        val reason = when (e) {
                            is java.net.UnknownHostException -> "Domain tidak ditemukan. Periksa koneksi internet."
                            is java.net.SocketTimeoutException -> "Koneksi timeout. Ketuk Lanjutkan untuk mencoba lagi."
                            is javax.net.ssl.SSLException -> "Koneksi SSL/HTTPS bermasalah."
                            else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Gagal mengunduh file"
                        }
                        repository.updateDownload(
                            latest.copy(
                                status = DownloadStatus.FAILED.name,
                                errorMessage = reason
                            )
                        )
                        notifier.showFailed(downloadId, latest.fileName, reason)
                    }
                }
            } finally {
                activeJobs.remove(downloadId)
                pauseFlags.remove(downloadId)
                activeCalls.remove(downloadId)
                refererCache.remove(downloadId)
                _speedMap.value = _speedMap.value - downloadId
                pumpQueue()
                if (activeJobs.isEmpty()) DownloadService.update(appContext, false)
            }
        }
        activeJobs[downloadId] = job
        DownloadService.update(appContext, true)
    }

    private suspend fun markPaused(downloadId: Long) {
        val latest = repository.getDownloadById(downloadId) ?: return
        repository.updateDownload(latest.copy(status = DownloadStatus.PAUSED.name))
        notifier.showPaused(downloadId, latest.fileName, latest.downloadedBytes, latest.totalBytes)
    }

    fun pause(downloadId: Long) {
        synchronized(queueLock) { waitingQueue.remove(downloadId) }
        pauseFlags[downloadId]?.set(true)
        cancelActiveCalls(downloadId)
        scope.launch {
            val latest = repository.getDownloadById(downloadId) ?: return@launch
            if (latest.status == DownloadStatus.DOWNLOADING.name || latest.status == DownloadStatus.QUEUED.name) {
                repository.updateDownload(latest.copy(status = DownloadStatus.PAUSED.name))
                notifier.showPaused(downloadId, latest.fileName, latest.downloadedBytes, latest.totalBytes)
            }
            pumpQueue()
        }
    }

    fun delete(downloadId: Long, deleteFile: Boolean = true) {
        synchronized(queueLock) { waitingQueue.remove(downloadId) }
        pauseFlags[downloadId]?.set(true)
        cancelActiveCalls(downloadId)
        activeJobs[downloadId]?.cancel()
        activeJobs.remove(downloadId)
        activeCalls.remove(downloadId)
        notifier.cancel(downloadId)
        scope.launch {
            val entity = repository.getDownloadById(downloadId)
            if (entity != null) {
                val slices = decodeSlices(entity.threadsJson)
                for (i in 0 until maxOf(slices.size, entity.threadCount, 16)) {
                    getPartFile(downloadId, i).delete()
                }
                runCatching { File(tempDir, "hls_$downloadId").deleteRecursively() }
                runCatching { File(tempDir, "dash_$downloadId").deleteRecursively() }
                refererCache.remove(downloadId)
                if (deleteFile) {
                    runCatching { File(entity.localPath).delete() }
                }
            }
            repository.deleteDownload(downloadId)
            pumpQueue()
        }
    }

    private data class ProbeResult(
        val contentLength: Long,
        val supportsRange: Boolean,
        val suggestedName: String? = null,
        val finalUrl: String? = null,
        val errorCode: Int? = null
    )

    private fun Request.Builder.applyBrowserHeaders(
        url: String,
        cookies: String?,
        referer: String?,
        includeOrigin: Boolean = true
    ): Request.Builder {
        header("User-Agent", VideoGrabberEngine.userAgent.ifBlank { DEFAULT_DOWNLOAD_UA })
        header("Accept", "*/*")
        header("Accept-Encoding", "identity")
        if (!cookies.isNullOrBlank()) header("Cookie", cookies)
        val validReferer = referer?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        val effectiveRef = validReferer ?: runCatching {
            val uri = android.net.Uri.parse(url)
            if (!uri.scheme.isNullOrBlank() && !uri.host.isNullOrBlank()) "${uri.scheme}://${uri.host}/" else null
        }.getOrNull()
        if (effectiveRef != null) {
            header("Referer", effectiveRef)
            if (includeOrigin) {
                runCatching {
                    val ru = android.net.Uri.parse(effectiveRef)
                    if (!ru.scheme.isNullOrBlank() && !ru.host.isNullOrBlank()) {
                        header("Origin", "${ru.scheme}://${ru.host}")
                    }
                }
            }
        }
        return this
    }

    private suspend fun downloadHlsStream(
        downloadId: Long,
        initial: DownloadEntity,
        paused: AtomicBoolean,
        referer: String?
    ) {
        val cleanMasterUrl = VideoGrabberEngine.stripRepFragment(initial.url)
        val cookies = runCatching { CookieManager.getInstance().getCookie(cleanMasterUrl) }.getOrNull()
        repository.updateDownload(initial.copy(status = DownloadStatus.DOWNLOADING.name, errorMessage = null))

        // Follow master -> highest video variant + optional separate audio rendition
        var playlistUrl = cleanMasterUrl
        var separateAudioPlaylistUrl: String? = null
        var playlistText = fetchText(playlistUrl, cookies, referer, downloadId)
            ?: throw IllegalStateException("Gagal memuat playlist HLS (.m3u8)")

        var safety = 0
        while (playlistText.contains("#EXT-X-STREAM-INF") && safety < 3) {
            safety++
            val (bestVideo, bestAudio) = VideoGrabberEngine.pickBestHlsMasterVariant(playlistUrl, playlistText)
            if (bestVideo == null) break
            playlistUrl = bestVideo
            if (bestAudio != null && separateAudioPlaylistUrl == null) {
                separateAudioPlaylistUrl = bestAudio
            }
            playlistText = fetchText(playlistUrl, cookies, referer, downloadId)
                ?: throw IllegalStateException("Gagal memuat varian resolusi HLS")
        }

        val parsedVideo = VideoGrabberEngine.parseHlsMediaPlaylist(playlistUrl, playlistText)
        if (parsedVideo.hasUnsupportedDrm) {
            throw IllegalStateException("Stream HLS ini dilindungi DRM sehingga tidak dapat diunduh langsung.")
        }
        if (parsedVideo.segments.isEmpty()) {
            throw IllegalStateException("Playlist HLS tidak berisi segmen video.")
        }

        // Optional separate audio rendition (common on modern HLSv7+ streams)
        val parsedAudio = separateAudioPlaylistUrl?.let { audioUrl ->
            val audioText = fetchText(audioUrl, cookies, referer, downloadId)
            if (!audioText.isNullOrBlank()) {
                val p = VideoGrabberEngine.parseHlsMediaPlaylist(audioUrl, audioText)
                if (!p.hasUnsupportedDrm && p.segments.isNotEmpty()) p else null
            } else null
        }

        val segDir = File(tempDir, "hls_$downloadId").apply { mkdirs() }
        val videoDir = File(segDir, "v").apply { mkdirs() }
        val audioDir = if (parsedAudio != null) File(segDir, "a").apply { mkdirs() } else null
        val threads = initial.threadCount.coerceIn(1, 16)
        val keyCache = ConcurrentHashMap<String, ByteArray>()

        val videoCount = parsedVideo.segments.size + (if (parsedVideo.initMapUrl != null) 1 else 0)
        val audioCount = if (parsedAudio != null) parsedAudio.segments.size + (if (parsedAudio.initMapUrl != null) 1 else 0) else 0
        val totalSegCount = videoCount + audioCount
        val completedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val totalBytesDownloaded = java.util.concurrent.atomic.AtomicLong(0L)

        val progressJob = launchStreamProgressTracker(
            downloadId = downloadId,
            fileName = initial.fileName,
            totalSegCount = totalSegCount,
            threads = threads,
            paused = paused,
            completedCount = completedCount,
            totalBytesDownloaded = totalBytesDownloaded
        )

        try {
            downloadHlsTrackSegments(
                downloadId = downloadId,
                parsed = parsedVideo,
                outDir = videoDir,
                threads = threads,
                paused = paused,
                cookies = cookies,
                referer = referer,
                keyCache = keyCache,
                completedCount = completedCount,
                totalBytesDownloaded = totalBytesDownloaded
            )
            if (parsedAudio != null && audioDir != null && !paused.get()) {
                downloadHlsTrackSegments(
                    downloadId = downloadId,
                    parsed = parsedAudio,
                    outDir = audioDir,
                    threads = maxOf(1, threads / 2),
                    paused = paused,
                    cookies = cookies,
                    referer = referer,
                    keyCache = keyCache,
                    completedCount = completedCount,
                    totalBytesDownloaded = totalBytesDownloaded
                )
            }
        } finally {
            progressJob.cancel()
        }

        if (paused.get()) {
            markPaused(downloadId)
            return
        }

        val targetName = initial.fileName.let {
            if (it.endsWith(".m3u8", true) || it.endsWith(".mpd", true)) it.substringBeforeLast('.') + ".mp4" else it
        }
        val intended = File(File(initial.localPath).parentFile ?: getDownloadsFolder(), targetName)
        val latestBefore = repository.getDownloadById(downloadId) ?: initial
        repository.updateDownload(latestBefore.copy(status = DownloadStatus.MERGING.name, fileName = intended.name))
        notifier.showMerging(downloadId, intended.name, totalSegCount)

        val mergedFile = runCatching {
            intended.parentFile?.mkdirs()
            val rawVideo = File(segDir, "video_raw.mp4")
            mergeSequentialSegments(videoDir, videoCount, rawVideo)
            if (parsedAudio != null && audioDir != null) {
                val rawAudio = File(segDir, "audio_raw.m4a")
                mergeSequentialSegments(audioDir, audioCount, rawAudio)
                muxVideoAndAudioToMp4(rawVideo, rawAudio, intended)
            } else {
                remuxToMp4(rawVideo, intended)
            }
            scanMediaFile(intended, "video/mp4")
            intended
        }.getOrElse {
            val fallback = resolveUniqueFile(internalDownloadsDir, targetName)
            val rawVideo = File(segDir, "video_raw.mp4")
            if (!rawVideo.exists() || rawVideo.length() == 0L) {
                mergeSequentialSegments(videoDir, videoCount, rawVideo)
            }
            if (parsedAudio != null && audioDir != null) {
                val rawAudio = File(segDir, "audio_raw.m4a")
                if (!rawAudio.exists() || rawAudio.length() == 0L) {
                    mergeSequentialSegments(audioDir, audioCount, rawAudio)
                }
                muxVideoAndAudioToMp4(rawVideo, rawAudio, fallback)
            } else {
                remuxToMp4(rawVideo, fallback)
            }
            fallback
        }
        runCatching { segDir.deleteRecursively() }

        val finalSize = mergedFile.length()
        if (finalSize <= 0L) throw IllegalStateException("Hasil penggabungan HLS kosong.")

        val doneEntity = repository.getDownloadById(downloadId) ?: initial
        repository.updateDownload(
            doneEntity.copy(
                fileName = mergedFile.name,
                localPath = mergedFile.absolutePath,
                mimeType = "video/mp4",
                totalBytes = finalSize,
                downloadedBytes = finalSize,
                status = DownloadStatus.COMPLETED.name,
                errorMessage = null
            )
        )
        notifier.showCompleted(downloadId, mergedFile.name, finalSize, getFolderLabelForPath(mergedFile.absolutePath))
    }

    private suspend fun downloadHlsTrackSegments(
        downloadId: Long,
        parsed: VideoGrabberEngine.HlsParsedPlaylist,
        outDir: File,
        threads: Int,
        paused: AtomicBoolean,
        cookies: String?,
        referer: String?,
        keyCache: ConcurrentHashMap<String, ByteArray>,
        completedCount: java.util.concurrent.atomic.AtomicInteger,
        totalBytesDownloaded: java.util.concurrent.atomic.AtomicLong
    ) {
        val items = buildList<Triple<Int, String, VideoGrabberEngine.HlsSegment?>> {
            var idx = 0
            if (parsed.initMapUrl != null) {
                add(Triple(idx++, parsed.initMapUrl, null))
            }
            parsed.segments.forEach { seg ->
                add(Triple(idx++, seg.url, seg))
            }
        }
        val sem = kotlinx.coroutines.sync.Semaphore(threads)
        coroutineScope {
            items.map { (idx, segUrl, segMeta) ->
                async(Dispatchers.IO) {
                    sem.acquire()
                    try {
                        if (paused.get()) return@async
                        val segFile = File(outDir, "seg_%05d.bin".format(idx))
                        if (segFile.exists() && segFile.length() > 0L) {
                            totalBytesDownloaded.addAndGet(segFile.length())
                            completedCount.incrementAndGet()
                            return@async
                        }
                        var rawBytes = downloadBytesWithRetry(downloadId, segUrl, paused, cookies, referer)
                            ?: return@async
                        val keySpec = segMeta?.key
                        if (keySpec != null && keySpec.method == "AES-128") {
                            val keyBytes = keyCache[keySpec.keyUrl] ?: downloadBytesWithRetry(
                                downloadId, keySpec.keyUrl, paused, cookies, referer
                            )?.also { keyCache[keySpec.keyUrl] = it }
                            if (keyBytes != null && keyBytes.size == 16) {
                                rawBytes = decryptAes128Segment(rawBytes, keyBytes, keySpec.ivHex, segMeta.mediaSequence)
                            } else return@async // tanpa kunci, jangan simpan data terenkripsi
                        }
                        segFile.writeBytes(rawBytes)
                        totalBytesDownloaded.addAndGet(rawBytes.size.toLong())
                        completedCount.incrementAndGet()
                    } finally {
                        sem.release()
                    }
                }
            }.awaitAll()
        }
        // Jangan gabungkan video yang bolong; "lanjutkan" hanya mengunduh yang kurang
        val got = outDir.listFiles()?.count { it.name.startsWith("seg_") && it.length() > 0L } ?: 0
        if (!paused.get() && got < items.size) throw java.io.IOException("${items.size - got} segmen gagal diunduh")
    }

    private fun decryptAes128Segment(
        data: ByteArray,
        key: ByteArray,
        ivHex: String?,
        mediaSequence: Long
    ): ByteArray {
        val ivBytes = ByteArray(16)
        if (!ivHex.isNullOrBlank()) {
            val padded = ivHex.padStart(32, '0').takeLast(32)
            for (i in 0 until 16) {
                ivBytes[i] = padded.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } else {
            var seq = mediaSequence
            for (i in 15 downTo 8) {
                ivBytes[i] = (seq and 0xFF).toByte()
                seq = seq shr 8
            }
        }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ivBytes))
        return cipher.doFinal(data)
    }

    private suspend fun downloadDashStream(
        downloadId: Long,
        initial: DownloadEntity,
        paused: AtomicBoolean,
        referer: String?
    ) {
        val manifestUrl = VideoGrabberEngine.stripRepFragment(initial.url)
        val desiredRepId = VideoGrabberEngine.extractRepId(initial.url)
        val cookies = runCatching { CookieManager.getInstance().getCookie(manifestUrl) }.getOrNull()
        repository.updateDownload(initial.copy(status = DownloadStatus.DOWNLOADING.name, errorMessage = null))

        val xmlText = fetchText(manifestUrl, cookies, referer, downloadId)
            ?: throw IllegalStateException("Gagal memuat manifest DASH (.mpd)")

        val manifest = VideoGrabberEngine.parseDashMpd(manifestUrl, xmlText)
        if (manifest.hasDrm) {
            throw IllegalStateException("Stream DASH ini dilindungi DRM sehingga tidak dapat diunduh langsung.")
        }
        val videoTrack = manifest.videoTracks.firstOrNull { desiredRepId != null && it.id == desiredRepId }
            ?: manifest.videoTracks.maxByOrNull { it.height * 100_000L + it.bandwidth }
            ?: throw IllegalStateException("Manifest DASH tidak memiliki track video yang dapat diunduh.")

        // Prefer AAC/mp4a audio track so Android MediaMuxer creates a universally playable MP4
        val audioTrack = manifest.audioTracks
            .sortedWith(
                compareByDescending<VideoGrabberEngine.DashTrack> {
                    it.codecs.contains("mp4a") || it.mimeType.contains("mp4")
                }.thenByDescending { it.bandwidth }
            )
            .firstOrNull()

        val videoUrls = videoTrack.allUrls
        val audioUrls = audioTrack?.allUrls.orEmpty()
        val totalSegCount = videoUrls.size + audioUrls.size
        if (totalSegCount == 0) {
            throw IllegalStateException("Track DASH tidak berisi segmen media.")
        }

        val dashDir = File(tempDir, "dash_$downloadId").apply { mkdirs() }
        val videoDir = File(dashDir, "v").apply { mkdirs() }
        val audioDir = if (audioUrls.isNotEmpty()) File(dashDir, "a").apply { mkdirs() } else null
        val threads = initial.threadCount.coerceIn(1, 16)
        val completedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val totalBytesDownloaded = java.util.concurrent.atomic.AtomicLong(0L)

        val progressJob = launchStreamProgressTracker(
            downloadId = downloadId,
            fileName = initial.fileName,
            totalSegCount = totalSegCount,
            threads = threads,
            paused = paused,
            completedCount = completedCount,
            totalBytesDownloaded = totalBytesDownloaded
        )

        try {
            downloadSegmentUrlList(downloadId, videoUrls, videoDir, threads, paused, cookies, referer, completedCount, totalBytesDownloaded)
            if (audioUrls.isNotEmpty() && audioDir != null && !paused.get()) {
                downloadSegmentUrlList(downloadId, audioUrls, audioDir, maxOf(1, threads / 2), paused, cookies, referer, completedCount, totalBytesDownloaded)
            }
        } finally {
            progressJob.cancel()
        }

        if (paused.get()) {
            markPaused(downloadId)
            return
        }

        val targetName = initial.fileName.let {
            if (it.endsWith(".mpd", true) || it.endsWith(".m3u8", true)) it.substringBeforeLast('.') + ".mp4" else it
        }
        val intended = File(File(initial.localPath).parentFile ?: getDownloadsFolder(), targetName)
        val latestBefore = repository.getDownloadById(downloadId) ?: initial
        repository.updateDownload(latestBefore.copy(status = DownloadStatus.MERGING.name, fileName = intended.name))
        notifier.showMerging(downloadId, intended.name, totalSegCount)

        val mergedFile = runCatching {
            intended.parentFile?.mkdirs()
            val rawVideo = File(dashDir, "video_raw.mp4")
            mergeSequentialSegments(videoDir, videoUrls.size, rawVideo)
            if (audioUrls.isNotEmpty() && audioDir != null) {
                val rawAudio = File(dashDir, "audio_raw.m4a")
                mergeSequentialSegments(audioDir, audioUrls.size, rawAudio)
                muxVideoAndAudioToMp4(rawVideo, rawAudio, intended)
            } else {
                rawVideo.copyTo(intended, overwrite = true)
            }
            scanMediaFile(intended, "video/mp4")
            intended
        }.getOrElse {
            val fallback = resolveUniqueFile(internalDownloadsDir, targetName)
            val rawVideo = File(dashDir, "video_raw.mp4")
            if (!rawVideo.exists() || rawVideo.length() == 0L) {
                mergeSequentialSegments(videoDir, videoUrls.size, rawVideo)
            }
            if (audioUrls.isNotEmpty() && audioDir != null) {
                val rawAudio = File(dashDir, "audio_raw.m4a")
                if (!rawAudio.exists() || rawAudio.length() == 0L) {
                    mergeSequentialSegments(audioDir, audioUrls.size, rawAudio)
                }
                muxVideoAndAudioToMp4(rawVideo, rawAudio, fallback)
            } else {
                rawVideo.copyTo(fallback, overwrite = true)
            }
            fallback
        }
        runCatching { dashDir.deleteRecursively() }

        val finalSize = mergedFile.length()
        if (finalSize <= 0L) throw IllegalStateException("Hasil penggabungan DASH kosong.")

        val doneEntity = repository.getDownloadById(downloadId) ?: initial
        repository.updateDownload(
            doneEntity.copy(
                fileName = mergedFile.name,
                localPath = mergedFile.absolutePath,
                mimeType = "video/mp4",
                totalBytes = finalSize,
                downloadedBytes = finalSize,
                status = DownloadStatus.COMPLETED.name,
                errorMessage = null
            )
        )
        notifier.showCompleted(downloadId, mergedFile.name, finalSize, getFolderLabelForPath(mergedFile.absolutePath))
    }

    private fun launchStreamProgressTracker(
        downloadId: Long,
        fileName: String,
        totalSegCount: Int,
        threads: Int,
        paused: AtomicBoolean,
        completedCount: java.util.concurrent.atomic.AtomicInteger,
        totalBytesDownloaded: java.util.concurrent.atomic.AtomicLong
    ): Job = scope.launch {
        var lastBytes = 0L
        var lastTime = System.currentTimeMillis()
        while (isActive && !paused.get()) {
            delay(500L)
            if (paused.get()) break
            val done = completedCount.get()
            val curBytes = totalBytesDownloaded.get()
            val now = System.currentTimeMillis()
            val bps = ((curBytes - lastBytes).coerceAtLeast(0L) * 1000L) / (now - lastTime).coerceAtLeast(1L)
            val estTotal = if (done > 0) (curBytes * totalSegCount) / done else -1L
            val speed = DownloadSpeedInfo(bps, threads, if (bps > 0 && estTotal > curBytes) (estTotal - curBytes) / bps else -1L)
            _speedMap.value = _speedMap.value + (downloadId to speed)
            notifier.showProgress(downloadId, fileName, curBytes, estTotal, threads, speed)
            val latest = repository.getDownloadById(downloadId)
            if (latest != null && !paused.get() && latest.status == DownloadStatus.DOWNLOADING.name) {
                repository.updateDownload(latest.copy(downloadedBytes = curBytes, totalBytes = estTotal))
            }
            lastBytes = curBytes
            lastTime = now
        }
    }

    private suspend fun downloadSegmentUrlList(
        downloadId: Long,
        urls: List<String>,
        outDir: File,
        threads: Int,
        paused: AtomicBoolean,
        cookies: String?,
        referer: String?,
        completedCount: java.util.concurrent.atomic.AtomicInteger,
        totalBytesDownloaded: java.util.concurrent.atomic.AtomicLong
    ) {
        val sem = kotlinx.coroutines.sync.Semaphore(threads)
        coroutineScope {
            urls.mapIndexed { idx, segUrl ->
                async(Dispatchers.IO) {
                    sem.acquire()
                    try {
                        if (paused.get()) return@async
                        val segFile = File(outDir, "seg_%05d.bin".format(idx))
                        if (segFile.exists() && segFile.length() > 0L) {
                            totalBytesDownloaded.addAndGet(segFile.length())
                            completedCount.incrementAndGet()
                            return@async
                        }
                        val bytes = downloadBytesWithRetry(downloadId, segUrl, paused, cookies, referer) ?: return@async
                        segFile.writeBytes(bytes)
                        totalBytesDownloaded.addAndGet(bytes.size.toLong())
                        completedCount.incrementAndGet()
                    } finally {
                        sem.release()
                    }
                }
            }.awaitAll()
        }
        // Jangan gabungkan video yang bolong; "lanjutkan" hanya mengunduh yang kurang
        val got = outDir.listFiles()?.count { it.name.startsWith("seg_") && it.length() > 0L } ?: 0
        if (!paused.get() && got < urls.size) throw java.io.IOException("${urls.size - got} segmen gagal diunduh")
    }

    private suspend fun downloadBytesWithRetry(
        downloadId: Long,
        url: String,
        paused: AtomicBoolean,
        cookies: String?,
        referer: String?
    ): ByteArray? {
        var lastErr: Exception? = null
        for (attempt in 1..3) {
            if (paused.get()) return null
            try {
                val req = Request.Builder()
                    .url(url)
                    .applyBrowserHeaders(url, cookies, referer, includeOrigin = attempt == 1)
                    .build()
                val call = client.newCall(req)
                registerCall(downloadId, call)
                try {
                    call.execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("Segmen HTTP ${resp.code}")
                        return resp.body?.bytes() ?: throw IllegalStateException("Segmen kosong")
                    }
                } finally {
                    unregisterCall(downloadId, call)
                }
            } catch (e: Exception) {
                lastErr = e
                delay(300L * attempt)
            }
        }
        if (!paused.get()) throw lastErr ?: IllegalStateException("Gagal mengunduh segmen media")
        return null
    }

    private fun mergeSequentialSegments(segDir: File, count: Int, target: File) {
        FileOutputStream(target, false).use { out ->
            val buf = ByteArray(64 * 1024)
            for (i in 0 until count) {
                val f = File(segDir, "seg_%05d.bin".format(i))
                if (!f.exists()) continue
                FileInputStream(f).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                    }
                }
            }
            out.flush()
        }
    }

    /** Kemas ulang gabungan segmen (TS/fMP4) menjadi MP4 berindeks agar bisa digeser. */
    private fun remuxToMp4(input: File, output: File) {
        val ok = runCatching {
            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            try {
                extractor.setDataSource(input.absolutePath)
                val out = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                muxer = out
                val tracks = HashMap<Int, Int>()
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                        tracks[i] = out.addTrack(format)
                        extractor.selectTrack(i)
                    }
                }
                if (tracks.isEmpty()) error("Tidak ada track")
                out.start()
                val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
                val info = MediaCodec.BufferInfo()
                var offset = 0L
                var first = true
                val last = HashMap<Int, Long>()
                var newest = 0L
                while (true) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    val track = extractor.sampleTrackIndex
                    val raw = extractor.sampleTime
                    if (first) { offset = -raw; first = false }
                    // Lompatan waktu antar segmen (discontinuity) dirapatkan kembali
                    val prev = last[track]
                    if (prev != null && kotlin.math.abs(raw + offset - prev) > 10_000_000L) {
                        offset = newest + 33_000L - raw
                    }
                    val time = (raw + offset).coerceAtLeast(0L)
                    last[track] = time
                    newest = maxOf(newest, time)
                    val key = (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                    info.set(0, size, time, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    out.writeSampleData(tracks.getValue(track), buffer, info)
                    extractor.advance()
                }
                out.stop()
                true
            } finally {
                runCatching { muxer?.release() }
                runCatching { extractor.release() }
            }
        }.getOrDefault(false)
        if (!ok) input.copyTo(output, overwrite = true)
    }

    /**
     * Losslessly muxes separate video + audio MP4/fMP4 tracks into a single playable MP4
     * using Android's native MediaExtractor + MediaMuxer (zero external dependencies).
     * Falls back cleanly to copying the video track if audio cannot be muxed into MP4.
     */
    private fun muxVideoAndAudioToMp4(videoFile: File, audioFile: File, outputFile: File) {
        val muxSucceeded = runCatching {
            val vExtractor = MediaExtractor()
            val aExtractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            try {
                vExtractor.setDataSource(videoFile.absolutePath)
                aExtractor.setDataSource(audioFile.absolutePath)

                var vTrackIdx = -1
                var vFormat: MediaFormat? = null
                for (i in 0 until vExtractor.trackCount) {
                    val fmt = vExtractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/")) {
                        vTrackIdx = i
                        vFormat = fmt
                        break
                    }
                }

                var aTrackIdx = -1
                var aFormat: MediaFormat? = null
                for (i in 0 until aExtractor.trackCount) {
                    val fmt = aExtractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        aTrackIdx = i
                        aFormat = fmt
                        break
                    }
                }

                if (vTrackIdx < 0 || vFormat == null) error("Video track tidak ditemukan")

                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outVideoTrack = muxer.addTrack(vFormat)
                val outAudioTrack = if (aTrackIdx >= 0 && aFormat != null) {
                    runCatching { muxer.addTrack(aFormat) }.getOrDefault(-1)
                } else -1
                muxer.start()

                val buffer = ByteBuffer.allocate(1024 * 1024)
                val info = MediaCodec.BufferInfo()

                vExtractor.selectTrack(vTrackIdx)
                while (true) {
                    val size = vExtractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = vExtractor.sampleTime
                    info.flags = if ((vExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    muxer.writeSampleData(outVideoTrack, buffer, info)
                    vExtractor.advance()
                }

                if (outAudioTrack >= 0 && aTrackIdx >= 0) {
                    aExtractor.selectTrack(aTrackIdx)
                    while (true) {
                        val size = aExtractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = aExtractor.sampleTime
                        info.flags = if ((aExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else 0
                        muxer.writeSampleData(outAudioTrack, buffer, info)
                        aExtractor.advance()
                    }
                }
                true
            } finally {
                runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
                runCatching { vExtractor.release() }
                runCatching { aExtractor.release() }
            }
        }.getOrDefault(false)

        if (!muxSucceeded || !outputFile.exists() || outputFile.length() == 0L) {
            videoFile.copyTo(outputFile, overwrite = true)
        }
    }

    private fun fetchText(url: String, cookies: String?, referer: String?, downloadId: Long): String? {
        for (includeOrigin in listOf(true, false)) {
            val text = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .applyBrowserHeaders(url, cookies, referer, includeOrigin = includeOrigin)
                    .build()
                val call = client.newCall(req)
                registerCall(downloadId, call)
                try {
                    call.execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string() else null
                    }
                } finally {
                    unregisterCall(downloadId, call)
                }
            }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun extractFileNameFromDisposition(url: String, disposition: String?, contentType: String?): String? {
        if (disposition.isNullOrBlank()) return null
        // Support RFC 5987 filename*=UTF-8''...
        val rfcMatch = Regex("filename\\*\\s*=\\s*(?:UTF-8''|utf-8'')?([^;]+)", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)?.trim()?.trim('"')
        if (!rfcMatch.isNullOrBlank()) {
            val decoded = runCatching { URLDecoder.decode(rfcMatch, "UTF-8") }.getOrDefault(rfcMatch)
            if (decoded.isNotBlank()) return decoded
        }
        return URLUtil.guessFileName(url, disposition, contentType).takeIf { it.isNotBlank() }
    }

    private fun probeServer(url: String, cookies: String?, referer: String?, downloadId: Long): ProbeResult {
        // Primary probe: lightweight Range bytes=0-0 GET (reliable even when servers block HEAD)
        val rangeProbe = runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-0")
                .applyBrowserHeaders(url, cookies, referer)
                .build()
            val call = client.newCall(req)
            registerCall(downloadId, call)
            try {
                call.execute().use { resp ->
                    val finalUrl = resp.request.url.toString()
                    val name = extractFileNameFromDisposition(finalUrl, resp.header("Content-Disposition"), resp.header("Content-Type"))
                    when {
                        resp.code == 206 -> {
                            val cr = resp.header("Content-Range") ?: ""
                            val total = cr.substringAfter("/", "").trim().toLongOrNull() ?: -1L
                            ProbeResult(total, total > 0L, name, finalUrl)
                        }
                        resp.isSuccessful -> {
                            val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                            val acceptRanges = resp.header("Accept-Ranges")?.lowercase() ?: ""
                            ProbeResult(len, len > 0L && acceptRanges.contains("bytes"), name, finalUrl)
                        }
                        resp.code in 400..599 && resp.code != 405 && resp.code != 416 -> {
                            ProbeResult(-1L, false, name, finalUrl, errorCode = resp.code)
                        }
                        else -> null
                    }
                }
            } finally {
                unregisterCall(downloadId, call)
            }
        }.getOrNull()

        if (rangeProbe != null) return rangeProbe

        // Secondary fallback: HEAD request
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .head()
                .applyBrowserHeaders(url, cookies, referer)
                .build()
            val call = client.newCall(req)
            registerCall(downloadId, call)
            try {
                call.execute().use { resp ->
                    val finalUrl = resp.request.url.toString()
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptRanges = resp.header("Accept-Ranges")?.lowercase() ?: ""
                    val name = extractFileNameFromDisposition(finalUrl, resp.header("Content-Disposition"), resp.header("Content-Type"))
                    val err = if (resp.code in 400..599 && resp.code != 405) resp.code else null
                    ProbeResult(len, len > 0L && acceptRanges.contains("bytes"), name, finalUrl, errorCode = err)
                }
            } finally {
                unregisterCall(downloadId, call)
            }
        }.getOrDefault(ProbeResult(-1L, false, null))
    }

    private fun buildSlices(totalBytes: Long, threads: Int): List<ThreadSlice> {
        val count = threads.coerceIn(1, 16)
        val chunkSize = totalBytes / count
        return (0 until count).map { i ->
            val start = i * chunkSize
            val end = if (i == count - 1) totalBytes - 1 else (start + chunkSize - 1)
            ThreadSlice(index = i, startByte = start, endByte = end, downloadedBytes = 0L)
        }
    }

    private suspend fun downloadRangeSliceWithRetry(
        downloadId: Long,
        url: String,
        idx: Int,
        slices: MutableList<ThreadSlice>,
        paused: AtomicBoolean,
        cookies: String?,
        referer: String?
    ) {
        var lastError: Exception? = null
        for (attempt in 1..3) {
            if (paused.get()) return
            try {
                downloadRangeSlice(downloadId, url, idx, slices, paused, cookies, referer)
                return
            } catch (e: Exception) {
                lastError = e
                if (paused.get()) return
                val msg = e.message ?: ""
                // Do not waste retries on explicit server refusal of range requests
                if (msg.contains("HTTP 403") || msg.contains("HTTP 404") || msg.contains("HTTP 405") || msg.contains("HTTP 501")) {
                    throw e
                }
                delay(400L * attempt)
            }
        }
        throw lastError ?: IllegalStateException("Thread ${idx + 1} gagal setelah 3 percobaan")
    }

    private fun downloadRangeSlice(
        downloadId: Long,
        url: String,
        idx: Int,
        slices: MutableList<ThreadSlice>,
        paused: AtomicBoolean,
        cookies: String?,
        referer: String?
    ) {
        val slice = synchronized(slices) { slices[idx] }
        val partFile = getPartFile(downloadId, slice.index)
        val existing = if (partFile.exists()) partFile.length() else 0L
        val resumeStart = slice.startByte + existing
        if (resumeStart > slice.endByte) {
            synchronized(slices) { slices[idx] = slice.copy(downloadedBytes = slice.totalBytes) }
            return
        }

        val req = Request.Builder()
            .url(url)
            .header("Range", "bytes=$resumeStart-${slice.endByte}")
            .applyBrowserHeaders(url, cookies, referer)
            .build()

        val call = client.newCall(req)
        registerCall(downloadId, call)
        try {
            call.execute().use { response ->
                if (response.code == 416 && existing >= slice.totalBytes) {
                    synchronized(slices) { slices[idx] = slice.copy(downloadedBytes = slice.totalBytes) }
                    return
                }
                if (response.code != 206 && !(response.isSuccessful && existing == 0L)) {
                    throw IllegalStateException("HTTP ${response.code} pada thread ${idx + 1}")
                }
                val body = response.body ?: throw IllegalStateException("Respons kosong pada thread ${idx + 1}")
                val append = response.code == 206 && existing > 0L
                var written = if (append) existing else 0L
                val expectedTotal = slice.totalBytes

                FileOutputStream(partFile, append).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(32 * 1024)
                        while (!paused.get()) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            val remaining = expectedTotal - written
                            if (response.code == 200 && remaining <= 0L) break
                            val toWrite = if (remaining in 1..read.toLong()) remaining.toInt() else read
                            out.write(buffer, 0, toWrite)
                            written += toWrite
                            synchronized(slices) {
                                slices[idx] = slices[idx].copy(downloadedBytes = written)
                            }
                            if (written >= expectedTotal) break
                        }
                        out.flush()
                    }
                }
                if (!paused.get() && written < expectedTotal) {
                    throw IllegalStateException("Thread ${idx + 1} terputus (${written}/${expectedTotal} B)")
                }
            }
        } finally {
            unregisterCall(downloadId, call)
        }
    }

    private suspend fun downloadSingleStreamWithRetry(
        downloadId: Long,
        url: String,
        slices: MutableList<ThreadSlice>,
        paused: AtomicBoolean,
        cookies: String?,
        referer: String?
    ) {
        var lastError: Exception? = null
        for (attempt in 1..3) {
            if (paused.get()) return
            try {
                downloadSingleStream(downloadId, url, slices, paused, cookies, referer)
                return
            } catch (e: Exception) {
                lastError = e
                if (paused.get()) return
                delay(500L * attempt)
            }
        }
        throw lastError ?: IllegalStateException("Gagal mengunduh file setelah 3 percobaan")
    }

    private fun downloadSingleStream(
        downloadId: Long,
        url: String,
        slices: MutableList<ThreadSlice>,
        paused: AtomicBoolean,
        cookies: String?,
        referer: String?
    ) {
        val partFile = getPartFile(downloadId, 0)
        val existing = if (partFile.exists()) partFile.length() else 0L
        val reqBuilder = Request.Builder()
            .url(url)
            .applyBrowserHeaders(url, cookies, referer)
        if (existing > 0L) {
            reqBuilder.header("Range", "bytes=$existing-")
        }

        val call = client.newCall(reqBuilder.build())
        registerCall(downloadId, call)
        try {
            call.execute().use { response ->
                if (response.code == 416 && existing > 0L) {
                    synchronized(slices) {
                        slices[0] = slices[0].copy(endByte = existing - 1, downloadedBytes = existing)
                    }
                    return
                }
                if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                val body = response.body ?: throw IllegalStateException("Respons kosong")
                val append = response.code == 206 && existing > 0L
                var written = if (append) existing else 0L

                FileOutputStream(partFile, append).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(32 * 1024)
                        while (!paused.get()) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            written += read
                            synchronized(slices) {
                                slices[0] = slices[0].copy(
                                    endByte = maxOf(slices[0].endByte, written - 1),
                                    downloadedBytes = written
                                )
                            }
                        }
                        out.flush()
                    }
                }
            }
        } finally {
            unregisterCall(downloadId, call)
        }
    }

    private suspend fun mergePartFilesWithFallback(
        downloadId: Long,
        count: Int,
        intendedTarget: File,
        fileName: String,
        mimeType: String
    ): File = withContext(Dispatchers.IO) {
        val writeTarget = runCatching {
            intendedTarget.parentFile?.mkdirs()
            writeMerged(downloadId, count, intendedTarget)
            scanMediaFile(intendedTarget, mimeType)
            intendedTarget
        }.getOrElse {
            // Try MediaStore.Downloads copy on Android 10+ so user still sees the file in Files app
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    saveViaMediaStore(downloadId, count, fileName, mimeType)
                }
            }
            val fallback = resolveUniqueFile(internalDownloadsDir, fileName)
            fallback.parentFile?.mkdirs()
            writeMerged(downloadId, count, fallback)
            fallback
        }
        for (i in 0 until count) {
            getPartFile(downloadId, i).delete()
        }
        writeTarget
    }

    private fun saveViaMediaStore(downloadId: Long, count: Int, fileName: String, mimeType: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/BaliBrowser")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = appContext.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                val buf = ByteArray(64 * 1024)
                for (i in 0 until count) {
                    val part = getPartFile(downloadId, i)
                    if (!part.exists()) continue
                    FileInputStream(part).use { input ->
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            out.write(buf, 0, read)
                        }
                    }
                }
                out.flush()
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }.onFailure {
            runCatching { resolver.delete(uri, null, null) }
        }
    }

    private fun scanMediaFile(file: File, mimeType: String) {
        if (file.absolutePath.contains("/Download/")) {
            runCatching {
                MediaScannerConnection.scanFile(
                    appContext,
                    arrayOf(file.absolutePath),
                    arrayOf(mimeType.ifBlank { null }),
                    null
                )
            }
        }
    }

    private fun getFolderLabelForPath(path: String): String =
        if (path.contains("/Download/")) "Download/BaliBrowser" else "Folder Internal"

    private fun writeMerged(downloadId: Long, count: Int, target: File) {
        FileOutputStream(target, false).use { out ->
            val buf = ByteArray(64 * 1024)
            for (i in 0 until count) {
                val part = getPartFile(downloadId, i)
                if (!part.exists()) continue
                FileInputStream(part).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                    }
                }
            }
            out.flush()
        }
    }

    private fun getPartFile(downloadId: Long, sliceIdx: Int): File =
        File(tempDir, "${downloadId}.part_$sliceIdx")

    private fun sanitizeFileName(raw: String): String {
        val clean = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return clean.ifBlank { "unduhan_${System.currentTimeMillis()}" }
    }

    private fun resolveUniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    companion object {
        fun encodeSlices(slices: List<ThreadSlice>): String {
            val arr = JSONArray()
            slices.forEach { s ->
                arr.put(
                    JSONObject().apply {
                        put("i", s.index)
                        put("s", s.startByte)
                        put("e", s.endByte)
                        put("d", s.downloadedBytes)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeSlices(json: String): List<ThreadSlice> {
            return runCatching {
                val arr = JSONArray(json)
                (0 until arr.length()).map { idx ->
                    val o = arr.getJSONObject(idx)
                    ThreadSlice(
                        index = o.getInt("i"),
                        startByte = o.getLong("s"),
                        endByte = o.getLong("e"),
                        downloadedBytes = o.getLong("d")
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}

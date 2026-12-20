package com.example.data.offline

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import com.example.data.model.SocialMediaLinkHelper
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.model.YouTubeLinkParser
import com.example.data.network.YouTubeMetadataFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

enum class DownloadQuality(
    val label: String,
    val badge: String,
    val maxHeight: Int,
    val audioOnly: Boolean,
) {
    ULTRA_HD_4K("4K Ultra HD (2160p)", "4K 2160p", 2160, false),
    QHD_1440P("2K QHD (1440p)", "2K 1440p", 1440, false),
    FULL_HD_1080P("1080p Full HD", "1080p HD", 1080, false),
    HD_720P("720p HD Video", "720p HD", 720, false),
    SD_480P("480p Standard", "480p", 480, false),
    AUDIO_HD("HD Audio / Song", "HD Audio", 0, true),
}

@Immutable
data class DownloadedVideoItem(
    val videoId: String,
    val youtubeVideoId: String,
    val youtubeUrl: String,
    val title: String,
    val channelName: String,
    val channelId: String,
    val durationText: String,
    val qualityLabel: String,
    val sizeBytes: Long,
    val folderPath: String,
    val localThumbPath: String,
    val localVideoPath: String,
    val publicUriString: String = "",
    val storageLabel: String = "Device Storage",
    val downloadedAtMillis: Long,
    val hasLocalVideoFile: Boolean = (localVideoPath.isNotBlank() && sizeBytes > 1024L) ||
        (publicUriString.startsWith("content://") && sizeBytes > 1024L),
    val hasLocalThumbFile: Boolean = localThumbPath.isNotBlank(),
)

@Immutable
data class ActiveDownloadProgress(
    val videoId: String,
    val title: String,
    val qualityLabel: String,
    val progress: Float,
    val percent: Int = (progress * 100f).roundToInt().coerceIn(0, 100),
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val statusText: String = "Downloading...",
    val isCompleted: Boolean = false,
    val isAudioOnly: Boolean = false,
    val isFailed: Boolean = false,
    val errorMessage: String? = null,
    val isPaused: Boolean = false,
    val pausedByNetwork: Boolean = false,
    val youtubeUrl: String = "",
    val youtubeVideoId: String = "",
    val thumbnailUrl: String = "",
    val channelName: String = "",
    val durationText: String = "",
    val qualityOrdinal: Int = DownloadQuality.FULL_HD_1080P.ordinal,
)

@Immutable
data class ProbedQualityOption(
    val quality: DownloadQuality,
    val available: Boolean,
    val isNativeBest: Boolean = false,
    val estimatedBytes: Long = -1L,
    val resolutionText: String = "",
)

@Immutable
data class MediaDownloadProbeResult(
    val maxNativeHeight: Int = 0,
    val platformLabel: String = "Video",
    val options: List<ProbedQualityOption> = emptyList(),
    val recommendedQuality: DownloadQuality = DownloadQuality.FULL_HD_1080P,
    val isYouTubeSource: Boolean = true,
)

internal data class MediaStreamCandidate(
    val primaryUrl: String,
    val secondaryAudioUrl: String? = null,
    val primaryExpectedBytes: Long = -1L,
    val secondaryExpectedBytes: Long = -1L,
    val userAgent: String,
    val audioOnly: Boolean,
    val requiresAudioExtraction: Boolean = false,
    val isWebmAudio: Boolean = false,
    val isMp3Audio: Boolean = false,
    val isWebmVideo: Boolean = false,
    val actualHeight: Int = 0,
    val cookiesHeader: String? = null,
    val refererUrl: String? = null,
)

internal sealed interface StreamTransferOutcome {
    data class Success(val totalBytes: Long) : StreamTransferOutcome
    data class Paused(val downloadedBytes: Long, val byNetwork: Boolean) : StreamTransferOutcome
    data class Failure(
        val reason: String,
        val httpCode: Int? = null,
        val retryable: Boolean = false,
    ) : StreamTransferOutcome
}

internal data class ClientResolutionOutcome(
    val candidates: List<MediaStreamCandidate> = emptyList(),
    val restrictionMessage: String? = null,
)

private data class YouTubeClientProfile(
    val name: String,
    val clientIdHeader: String,
    val clientVersion: String,
    val userAgent: String,
    val payloadBuilder: (String) -> String,
)

class OfflineDownloadManager(context: Context) {
    private val appContext = context.applicationContext
    private val downloadsRoot = File(appContext.filesDir, "downloads")
    private val pendingDownloadsFile = File(appContext.filesDir, "pending_downloads.json")
    private val shortsPrecacheRoot = File(appContext.cacheDir, "shorts_precache")
    private val cleanupScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )

    private data class PendingDownloadTask(
        val video: VideoPost,
        val quality: DownloadQuality,
        val isPaused: Boolean,
        val pausedByNetwork: Boolean,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val progress: Float = 0.02f,
    )

    private val stateLock = Any()
    private val activeMap = LinkedHashMap<String, ActiveDownloadProgress>()
    private val pendingTasks = LinkedHashMap<String, PendingDownloadTask>()
    private val activeJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private val downloadRunSeq = AtomicLong(0L)
    private val activeRunIds = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val activeConnections = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CopyOnWriteArraySet<HttpURLConnection>>()
    private val userPausedIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val shortsPrecacheLock = Any()

    @Volatile
    private var shortsPrefetchJob: Job? = null

    @Volatile
    private var cachedVisitorData: String? = null

    @Volatile
    private var visitorDataFetchedAtMs: Long = 0L

    private val _downloadsFlow = MutableStateFlow<List<DownloadedVideoItem>>(emptyList())
    val downloadsFlow: StateFlow<List<DownloadedVideoItem>> = _downloadsFlow.asStateFlow()

    private val _activeDownloadsFlow = MutableStateFlow<List<ActiveDownloadProgress>>(emptyList())
    val activeDownloadsFlow: StateFlow<List<ActiveDownloadProgress>> = _activeDownloadsFlow.asStateFlow()

    private val _activeDownloadFlow = MutableStateFlow<ActiveDownloadProgress?>(null)
    val activeDownloadFlow: StateFlow<ActiveDownloadProgress?> = _activeDownloadFlow.asStateFlow()

    private val _isOnlineFlow = MutableStateFlow(false)
    val isOnlineFlow: StateFlow<Boolean> = _isOnlineFlow.asStateFlow()

    private val _hasDataConnectionFlow = MutableStateFlow(false)
    val hasDataConnectionFlow: StateFlow<Boolean> = _hasDataConnectionFlow.asStateFlow()

    private val _cachedShortPathsFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    val cachedShortPathsFlow: StateFlow<Map<String, String>> = _cachedShortPathsFlow.asStateFlow()

    private var registeredCallback: ConnectivityManager.NetworkCallback? = null
    private var registeredRequestCallback: ConnectivityManager.NetworkCallback? = null
    private val activeInternetNetworks = java.util.concurrent.ConcurrentHashMap.newKeySet<Network>()
    private val probeCache = java.util.concurrent.ConcurrentHashMap<String, Pair<MediaDownloadProbeResult, Long>>()

    @Volatile
    private var pendingOfflineJob: Job? = null

    @Volatile
    private var pendingResumeNetworkJob: Job? = null

    private fun registerConnection(videoId: String?, conn: HttpURLConnection) {
        if (videoId.isNullOrBlank()) return
        val set = activeConnections.getOrPut(videoId) { java.util.concurrent.CopyOnWriteArraySet() }
        set.add(conn)
    }

    private fun unregisterConnection(videoId: String?, conn: HttpURLConnection?) {
        if (videoId.isNullOrBlank() || conn == null) return
        activeConnections[videoId]?.remove(conn)
    }

    private fun disconnectActiveConnectionsAsync(videoId: String) {
        val conns = activeConnections.remove(videoId)?.toList().orEmpty()
        if (conns.isEmpty()) return
        cleanupScope.launch(Dispatchers.IO) {
            conns.forEach { conn ->
                runCatching { conn.disconnect() }
            }
        }
    }

    private fun publishOnlineState(onlineNow: Boolean, immediate: Boolean = false) {
        _hasDataConnectionFlow.value = hasAnyNetworkTransport()
        if (onlineNow) {
            pendingOfflineJob?.cancel()
            pendingOfflineJob = null
            val becameOnline = !_isOnlineFlow.value
            if (becameOnline) {
                _isOnlineFlow.value = true
            }
            resumeNetworkPausedDownloads()
        } else if (immediate) {
            pendingOfflineJob?.cancel()
            pendingOfflineJob = null
            pendingResumeNetworkJob?.cancel()
            pendingResumeNetworkJob = null
            if (_isOnlineFlow.value) {
                _isOnlineFlow.value = false
            }
        } else if (_isOnlineFlow.value && pendingOfflineJob?.isActive != true) {
            // Brief 650ms debounce prevents transient flicker during Wi-Fi/Cellular handoffs,
            // then re-verifies real working internet before marking offline.
            pendingOfflineJob = cleanupScope.launch {
                delay(650L)
                _hasDataConnectionFlow.value = hasAnyNetworkTransport()
                val stillOnline = evaluateRealInternetReachability(
                    hasNetworkCapability = isNetworkAvailable(requireValidated = false),
                    isValidated = isNetworkAvailable(requireValidated = true),
                    httpProbeSucceeded = if (isNetworkAvailable(requireValidated = false)) probeLiveInternet204() else false,
                )
                if (!stillOnline) {
                    _isOnlineFlow.value = false
                }
            }
        }
    }

    init {
        _hasDataConnectionFlow.value = hasAnyNetworkTransport()
        _isOnlineFlow.value = isNetworkAvailable(requireValidated = true)
        cleanupScope.launch {
            if (!downloadsRoot.exists()) downloadsRoot.mkdirs()
            if (!shortsPrecacheRoot.exists()) shortsPrecacheRoot.mkdirs()
            loadPendingDownloads()
            refreshDownloads()
            refreshShortsPrecache()
            verifyInternetReachableAsync(forceProbe = true)
            registerConnectivityCallbacks()
            if (_isOnlineFlow.value) {
                resumeNetworkPausedDownloads()
            }
        }
    }

    private fun registerConnectivityCallbacks() {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val defaultCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                activeInternetNetworks.add(network)
                val caps = cm.getNetworkCapabilities(network)
                val immediatelyValidated = caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    isNetworkUnsuspended(caps) &&
                    (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) || isRobolectricEnvironment())
                if (immediatelyValidated) {
                    publishOnlineState(true)
                } else {
                    _hasDataConnectionFlow.value = hasAnyNetworkTransport()
                }
                cleanupScope.launch { verifyInternetReachableAsync(forceProbe = true) }
            }

            override fun onLost(network: Network) {
                activeInternetNetworks.remove(network)
                publishOnlineState(isNetworkAvailable(requireValidated = true))
                cleanupScope.launch { verifyInternetReachableAsync(forceProbe = true) }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    isNetworkUnsuspended(caps)
                if (!hasInternet) {
                    activeInternetNetworks.remove(network)
                    publishOnlineState(isNetworkAvailable(requireValidated = true))
                    cleanupScope.launch { verifyInternetReachableAsync(forceProbe = true) }
                } else {
                    activeInternetNetworks.add(network)
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) || isRobolectricEnvironment()) {
                        publishOnlineState(true)
                    } else {
                        _hasDataConnectionFlow.value = hasAnyNetworkTransport()
                        cleanupScope.launch { verifyInternetReachableAsync(forceProbe = true) }
                    }
                }
            }
        }
        if (runCatching { cm.registerDefaultNetworkCallback(defaultCallback) }.isSuccess) {
            registeredCallback = defaultCallback
        }

        val requestCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                activeInternetNetworks.add(network)
                val caps = cm.getNetworkCapabilities(network)
                val immediatelyValidated = caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    isNetworkUnsuspended(caps) &&
                    (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) || isRobolectricEnvironment())
                if (immediatelyValidated) {
                    publishOnlineState(true)
                } else {
                    _hasDataConnectionFlow.value = hasAnyNetworkTransport()
                    cleanupScope.launch { verifyInternetReachableAsync(forceProbe = true) }
                }
            }

            override fun onLost(network: Network) {
                activeInternetNetworks.remove(network)
                if (activeInternetNetworks.isEmpty()) {
                    publishOnlineState(isNetworkAvailable(requireValidated = true))
                    cleanupScope.launch { verifyInternetReachableAsync(forceProbe = true) }
                }
            }
        }
        val request = android.net.NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        if (runCatching { cm.registerNetworkCallback(request, requestCallback) }.isSuccess) {
            registeredRequestCallback = requestCallback
        }
    }

    private fun isNetworkUnsuspended(caps: NetworkCapabilities): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        } else {
            true
        }
    }

    fun refreshNetworkState() {
        cleanupScope.launch {
            _hasDataConnectionFlow.value = hasAnyNetworkTransport()
            lastReachabilityProbeMs = 0L
            val quickHasNet = isNetworkAvailable(requireValidated = false)
            if (!quickHasNet) {
                publishOnlineState(false, immediate = true)
            } else {
                verifyInternetReachableAsync(forceProbe = true)
            }
        }
    }

    @Volatile
    private var lastReachabilityProbeMs: Long = 0L

    private fun isRobolectricEnvironment(): Boolean =
        Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    private fun probeLiveInternet204(): Boolean {
        if (isRobolectricEnvironment()) return true
        val probeUrls = listOf(
            "https://clients3.google.com/generate_204",
            "https://connectivitycheck.gstatic.com/generate_204",
            "https://cp.cloudflare.com/generate_204",
        )
        for (urlStr in probeUrls) {
            var definitiveBlocked = false
            val ok = runCatching {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 2_800
                    readTimeout = 2_800
                    requestMethod = "GET"
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-cache")
                }
                try {
                    conn.connect()
                    val code = conn.responseCode
                    if (code == 204 || code in 200..299) {
                        true
                    } else {
                        definitiveBlocked = code in 300..399
                        false
                    }
                } finally {
                    runCatching { conn.disconnect() }
                }
            }.getOrDefault(false)
            if (ok) return true
            if (definitiveBlocked) return false
        }
        return false
    }

    private fun verifyInternetReachableAsync(forceProbe: Boolean = false) {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            publishOnlineState(true)
            return
        }
        val network = cm.activeNetwork
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        if (network == null || caps == null) {
            val hasNetCap = isNetworkAvailable(requireValidated = false)
            if (activeInternetNetworks.isEmpty() && !hasNetCap) {
                publishOnlineState(false, immediate = true)
            } else {
                val validated = isNetworkAvailable(requireValidated = true)
                val probeOk = if (validated) true else if (hasNetCap) probeLiveInternet204() else false
                val reachable = evaluateRealInternetReachability(
                    hasNetworkCapability = hasNetCap,
                    isValidated = validated,
                    httpProbeSucceeded = probeOk,
                )
                publishOnlineState(reachable, immediate = !reachable)
            }
            return
        }
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) || !isNetworkUnsuspended(caps)) {
            val anyValid = activeInternetNetworks.any { net ->
                val netCaps = cm.getNetworkCapabilities(net)
                netCaps != null &&
                    netCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    isNetworkUnsuspended(netCaps)
            }
            val hasNetCap = anyValid || isNetworkAvailable(requireValidated = false)
            if (!hasNetCap) {
                publishOnlineState(false, immediate = true)
            } else {
                val validated = isNetworkAvailable(requireValidated = true)
                val probeOk = if (validated) true else probeLiveInternet204()
                val reachable = evaluateRealInternetReachability(
                    hasNetworkCapability = true,
                    isValidated = validated,
                    httpProbeSucceeded = probeOk,
                )
                publishOnlineState(reachable, immediate = !reachable)
            }
            return
        }
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) || isRobolectricEnvironment()) {
            if (!forceProbe || isRobolectricEnvironment()) {
                publishOnlineState(true)
                return
            }
            val now = System.currentTimeMillis()
            if (now - lastReachabilityProbeMs < 1_500L) {
                publishOnlineState(true)
                return
            }
            lastReachabilityProbeMs = now
            val probeOk = probeLiveInternet204()
            publishOnlineState(probeOk, immediate = !probeOk)
            return
        }
        // Network transport is active (e.g., SIM data / Wi-Fi) without OS NET_CAPABILITY_VALIDATED.
        // Only unlock online state if live HTTP 204 reachability succeeds (blocks no-pack SIM / captive portal).
        val now = System.currentTimeMillis()
        if (!forceProbe && now - lastReachabilityProbeMs < 1_500L) return
        lastReachabilityProbeMs = now
        val probeOk = probeLiveInternet204()
        publishOnlineState(probeOk, immediate = !probeOk)
    }

    fun shutdown() {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        registeredCallback?.let { cb ->
            registeredCallback = null
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        registeredRequestCallback?.let { cb ->
            registeredRequestCallback = null
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        activeInternetNetworks.clear()
    }

    fun getDownloadsFolderPath(): String = downloadsRoot.absolutePath

    fun activeRunningCount(): Int = synchronized(stateLock) {
        activeMap.values.count { !it.isCompleted && !it.isFailed && !it.isPaused }
    }

    private fun publishActiveFlowsLocked() {
        val list = activeMap.values.toList()
        _activeDownloadsFlow.value = list
        _activeDownloadFlow.value = list.firstOrNull { !it.isCompleted && !it.isFailed && !it.isPaused } ?: list.firstOrNull()
    }

    private fun savePendingDownloadsLocked() {
        runCatching {
            if (pendingTasks.isEmpty()) {
                if (pendingDownloadsFile.exists()) pendingDownloadsFile.delete()
                return@runCatching
            }
            val arr = org.json.JSONArray()
            pendingTasks.values.forEach { task ->
                val obj = JSONObject().apply {
                    put("videoId", task.video.id)
                    put("title", task.video.title)
                    put("channelName", task.video.channelName)
                    put("channelId", task.video.channelId)
                    put("youtubeUrl", task.video.youtubeUrl)
                    put("youtubeVideoId", task.video.youtubeVideoId)
                    put("thumbnailUrl", task.video.thumbnailUrl)
                    put("durationText", task.video.durationText)
                    put("videoType", task.video.videoType)
                    put("qualityOrdinal", task.quality.ordinal)
                    put("isPaused", task.isPaused)
                    put("pausedByNetwork", task.pausedByNetwork)
                    put("downloadedBytes", task.downloadedBytes)
                    put("totalBytes", task.totalBytes)
                    put("progress", task.progress.toDouble())
                }
                arr.put(obj)
            }
            pendingDownloadsFile.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    private fun loadPendingDownloads() {
        if (!pendingDownloadsFile.exists()) return
        runCatching {
            val raw = pendingDownloadsFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return@runCatching
            val arr = org.json.JSONArray(raw)
            synchronized(stateLock) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val videoId = obj.optString("videoId", "").trim()
                    if (videoId.isBlank()) continue
                    val qualityIdx = obj.optInt("qualityOrdinal", DownloadQuality.FULL_HD_1080P.ordinal)
                        .coerceIn(0, DownloadQuality.entries.lastIndex)
                    val quality = DownloadQuality.entries[qualityIdx]
                    val video = VideoPost(
                        id = videoId,
                        title = obj.optString("title", "Video Download"),
                        channelName = obj.optString("channelName", "Creator"),
                        channelId = obj.optString("channelId", ""),
                        youtubeUrl = obj.optString("youtubeUrl", ""),
                        youtubeVideoId = obj.optString("youtubeVideoId", ""),
                        thumbnailUrl = obj.optString("thumbnailUrl", ""),
                        durationText = obj.optString("durationText", ""),
                        videoType = obj.optString("videoType", VideoType.VIDEO.name),
                    )
                    val wasByNetwork = obj.optBoolean("pausedByNetwork", false)
                    val progress = obj.optDouble("progress", 0.02).toFloat().coerceIn(0.02f, 0.99f)
                    val downloadedBytes = obj.optLong("downloadedBytes", 0L).coerceAtLeast(0L)
                    val totalBytes = obj.optLong("totalBytes", 0L).coerceAtLeast(0L)
                    pendingTasks[videoId] = PendingDownloadTask(
                        video = video,
                        quality = quality,
                        isPaused = true,
                        pausedByNetwork = wasByNetwork,
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                        progress = progress,
                    )
                    if (!wasByNetwork) {
                        userPausedIds.add(videoId)
                    }
                    if (!activeMap.containsKey(videoId)) {
                        activeMap[videoId] = ActiveDownloadProgress(
                            videoId = videoId,
                            title = video.title.ifBlank { "Video Download" },
                            qualityLabel = quality.badge,
                            progress = progress,
                            percent = (progress * 100f).roundToInt().coerceIn(0, 99),
                            downloadedBytes = downloadedBytes,
                            totalBytes = totalBytes,
                            speedBytesPerSec = 0L,
                            statusText = if (wasByNetwork) "Paused • Waiting for internet" else "Paused",
                            isAudioOnly = quality.audioOnly,
                            isPaused = true,
                            pausedByNetwork = wasByNetwork,
                            youtubeUrl = video.youtubeUrl,
                            youtubeVideoId = video.youtubeVideoId,
                            thumbnailUrl = video.thumbnailUrl,
                            channelName = video.channelName,
                            durationText = video.durationText,
                            qualityOrdinal = quality.ordinal,
                        )
                    }
                }
                publishActiveFlowsLocked()
            }
        }
    }

    private fun updateSlot(entry: ActiveDownloadProgress, expectedRunId: Long? = null) {
        synchronized(stateLock) {
            if (expectedRunId != null && activeRunIds[entry.videoId] != expectedRunId) {
                return
            }
            val existing = activeMap[entry.videoId]
            if (expectedRunId != null && existing?.isPaused == true && !entry.isPaused && !entry.isCompleted) {
                return
            }
            val normalized = if (
                existing != null &&
                !existing.isFailed &&
                !existing.isCompleted &&
                !entry.isFailed &&
                !entry.isCompleted
            ) {
                entry.copy(
                    progress = maxOf(existing.progress, entry.progress),
                    percent = maxOf(existing.percent, entry.percent),
                    downloadedBytes = maxOf(existing.downloadedBytes, entry.downloadedBytes),
                    totalBytes = if (entry.totalBytes > 0L) entry.totalBytes else existing.totalBytes,
                    youtubeUrl = entry.youtubeUrl.ifBlank { existing.youtubeUrl },
                    youtubeVideoId = entry.youtubeVideoId.ifBlank { existing.youtubeVideoId },
                    thumbnailUrl = entry.thumbnailUrl.ifBlank { existing.thumbnailUrl },
                    channelName = entry.channelName.ifBlank { existing.channelName },
                    durationText = entry.durationText.ifBlank { existing.durationText },
                )
            } else {
                entry
            }
            activeMap[normalized.videoId] = normalized
            pendingTasks[normalized.videoId]?.let { existingTask ->
                pendingTasks[normalized.videoId] = existingTask.copy(
                    isPaused = normalized.isPaused,
                    pausedByNetwork = normalized.pausedByNetwork,
                    downloadedBytes = normalized.downloadedBytes,
                    totalBytes = normalized.totalBytes,
                    progress = normalized.progress,
                )
            }
            publishActiveFlowsLocked()
        }
    }

    private fun removeSlot(videoId: String) {
        synchronized(stateLock) {
            activeMap.remove(videoId)
            pendingTasks.remove(videoId)
            savePendingDownloadsLocked()
            publishActiveFlowsLocked()
        }
    }

    private fun removeSlotIfFailed(videoId: String) {
        synchronized(stateLock) {
            val existing = activeMap[videoId]
            if (existing != null && existing.isFailed && !existing.isPaused) {
                activeMap.remove(videoId)
                pendingTasks.remove(videoId)
                savePendingDownloadsLocked()
                publishActiveFlowsLocked()
            }
        }
    }

    fun startDownloadAsync(
        video: VideoPost,
        quality: DownloadQuality,
        onFinished: ((Result<DownloadedVideoItem>) -> Unit)? = null,
    ) {
        cleanupScope.launch {
            val result = downloadVideo(video, quality)
            onFinished?.invoke(result)
        }
    }

    fun pauseDownload(videoId: String) {
        if (videoId.isBlank()) return
        userPausedIds.add(videoId)
        activeRunIds.remove(videoId)
        synchronized(stateLock) {
            val cur = activeMap[videoId]
            val task = pendingTasks[videoId]
            if (cur != null && !cur.isCompleted) {
                activeMap[videoId] = cur.copy(
                    isPaused = true,
                    pausedByNetwork = false,
                    isFailed = false,
                    errorMessage = null,
                    speedBytesPerSec = 0L,
                    statusText = "Paused",
                )
            }
            if (task != null) {
                pendingTasks[videoId] = task.copy(isPaused = true, pausedByNetwork = false)
                savePendingDownloadsLocked()
            }
            publishActiveFlowsLocked()
        }
        activeJobs[videoId]?.cancel()
        disconnectActiveConnectionsAsync(videoId)
    }

    fun resumeDownload(videoId: String) {
        if (videoId.isBlank()) return
        userPausedIds.remove(videoId)
        val taskToResume = synchronized(stateLock) {
            val cur = activeMap[videoId]
            val task = pendingTasks[videoId] ?: cur?.let { slot ->
                val url = slot.youtubeUrl.ifBlank {
                    slot.youtubeVideoId.takeIf { YouTubeLinkParser.parse(it) != null }
                        ?.let { "https://www.youtube.com/watch?v=$it" }
                        .orEmpty()
                }
                if (url.isBlank() && slot.youtubeVideoId.isBlank()) {
                    null
                } else {
                    val q = DownloadQuality.entries.getOrElse(slot.qualityOrdinal) { DownloadQuality.FULL_HD_1080P }
                    PendingDownloadTask(
                        video = VideoPost(
                            id = videoId,
                            title = slot.title.ifBlank { "Video Download" },
                            channelName = slot.channelName.ifBlank { "Creator" },
                            youtubeUrl = url,
                            youtubeVideoId = slot.youtubeVideoId,
                            thumbnailUrl = slot.thumbnailUrl,
                            durationText = slot.durationText,
                            videoType = VideoType.VIDEO.name,
                        ),
                        quality = q,
                        isPaused = true,
                        pausedByNetwork = false,
                        downloadedBytes = slot.downloadedBytes,
                        totalBytes = slot.totalBytes,
                        progress = slot.progress.coerceIn(0.02f, 0.99f),
                    )
                }
            } ?: return@synchronized null

            if (cur != null && !cur.isCompleted && !cur.isPaused && !cur.isFailed && activeRunIds.containsKey(videoId)) {
                return@synchronized null
            }

            if (!hasWorkingInternet()) {
                pendingTasks[videoId] = task.copy(isPaused = true, pausedByNetwork = true)
                cur?.let {
                    activeMap[videoId] = it.copy(
                        isPaused = true,
                        pausedByNetwork = true,
                        isFailed = false,
                        speedBytesPerSec = 0L,
                        statusText = "Paused • Waiting for internet",
                    )
                }
                savePendingDownloadsLocked()
                publishActiveFlowsLocked()
                return@synchronized null
            }
            pendingTasks[videoId] = task.copy(isPaused = false, pausedByNetwork = false)
            cur?.let {
                activeMap[videoId] = it.copy(
                    isPaused = false,
                    pausedByNetwork = false,
                    isFailed = false,
                    errorMessage = null,
                    statusText = "Resuming...",
                )
            }
            savePendingDownloadsLocked()
            publishActiveFlowsLocked()
            task
        } ?: return

        cleanupScope.launch {
            downloadVideo(taskToResume.video, taskToResume.quality)
        }
    }

    fun pauseAllActive() {
        val ids = synchronized(stateLock) {
            activeMap.values
                .filter { !it.isCompleted && !it.isFailed && !it.isPaused }
                .map { it.videoId }
        }
        ids.forEach { pauseDownload(it) }
    }

    fun resumeAllPaused() {
        val ids = synchronized(stateLock) {
            val fromPending = pendingTasks.keys.toList()
            val fromFailedSlots = activeMap.values
                .filter { (it.isPaused || it.isFailed) && !it.isCompleted }
                .map { it.videoId }
            (fromPending + fromFailedSlots).distinct()
        }
        ids.forEach { resumeDownload(it) }
    }

    fun resumeNetworkPausedDownloads() {
        if (!hasWorkingInternet()) return
        val hasWaiting = synchronized(stateLock) {
            pendingTasks.entries.any { (id, task) ->
                (task.pausedByNetwork || activeMap[id]?.let { it.pausedByNetwork || it.isFailed } == true) &&
                    id !in userPausedIds &&
                    !activeRunIds.containsKey(id)
            }
        }
        if (!hasWaiting) return
        pendingResumeNetworkJob?.cancel()
        pendingResumeNetworkJob = cleanupScope.launch {
            // Brief settle delay so Android DNS/sockets are ready after network switch
            delay(if (isRobolectricEnvironment()) 20L else 480L)
            if (!hasWorkingInternet()) return@launch
            val toResume = synchronized(stateLock) {
                pendingTasks.entries
                    .filter { (id, task) ->
                        (task.pausedByNetwork || activeMap[id]?.let { it.pausedByNetwork || it.isFailed } == true) &&
                            id !in userPausedIds &&
                            !activeRunIds.containsKey(id)
                    }
                    .map { it.key }
            }
            toResume.forEach { id ->
                resumeDownload(id)
            }
        }
    }

    fun dismissSlot(videoId: String) {
        userPausedIds.remove(videoId)
        activeRunIds.remove(videoId)
        activeJobs.remove(videoId)?.cancel()
        disconnectActiveConnectionsAsync(videoId)
        val safeFolderId = videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        if (safeFolderId.isNotBlank()) {
            val dir = File(downloadsRoot, safeFolderId)
            if (dir.exists()) {
                val hasMeta = File(dir, "metadata.json").exists()
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && (f.name.endsWith(".part", ignoreCase = true) || f.name.endsWith(".sig", ignoreCase = true) || !hasMeta)) {
                        runCatching { f.delete() }
                    }
                }
                if (!hasMeta && dir.listFiles().isNullOrEmpty()) {
                    runCatching { dir.delete() }
                }
            }
        }
        removeSlot(videoId)
    }

    fun isDownloadJobActive(videoId: String): Boolean {
        if (videoId.isBlank()) return false
        return activeRunIds.containsKey(videoId) || activeJobs[videoId]?.isActive == true
    }

    fun refreshDownloads() {
        val activeIds = synchronized(stateLock) { activeMap.keys.toSet() }
        val rawItems = downloadsRoot.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val meta = readMetadataFile(File(dir, "metadata.json"), dir)
                if (meta == null && dir.name !in activeIds) {
                    runCatching { dir.deleteRecursively() }
                }
                meta
            }
            ?.sortedByDescending { it.downloadedAtMillis }
            .orEmpty()

        val seenKeys = HashSet<String>()
        val deduped = ArrayList<DownloadedVideoItem>(rawItems.size)
        for (item in rawItems) {
            val mediaKey = SocialMediaLinkHelper.canonicalMediaKey(
                item.youtubeUrl.ifBlank { item.youtubeVideoId.ifBlank { item.videoId } }
            ).ifBlank { item.videoId }
            if (seenKeys.add(mediaKey)) {
                deduped += item
            } else if (item.videoId !in activeIds) {
                runCatching { File(item.folderPath).deleteRecursively() }
            }
        }
        _downloadsFlow.value = deduped
    }

    fun getDownloadedItem(videoId: String): DownloadedVideoItem? {
        return _downloadsFlow.value.firstOrNull { it.videoId == videoId }
    }

    fun findExistingDownload(
        videoId: String = "",
        youtubeVideoId: String = "",
        youtubeUrl: String = "",
    ): DownloadedVideoItem? {
        val current = _downloadsFlow.value
        if (videoId.isNotBlank()) {
            current.firstOrNull { it.videoId == videoId }?.let { return it }
        }
        val targetKey = SocialMediaLinkHelper.canonicalMediaKey(
            youtubeUrl.ifBlank { youtubeVideoId }
        )
        return current.firstOrNull { item ->
            (youtubeVideoId.isNotBlank() && item.youtubeVideoId == youtubeVideoId) ||
                (targetKey.isNotBlank() &&
                    SocialMediaLinkHelper.canonicalMediaKey(item.youtubeUrl.ifBlank { item.youtubeVideoId }) == targetKey)
        }
    }

    data class PlayableAudioStream(
        val uri: String,
        val userAgent: String = MOBILE_WEB_UA,
        val cookiesHeader: String? = null,
        val refererUrl: String? = null,
        val isLocalFile: Boolean = false,
        val sourceLabel: String = "HD Audio",
    )

    suspend fun resolvePlayableAudioStream(video: VideoPost): PlayableAudioStream? =
        resolvePlayableAudioStreams(video, maxCandidates = 1).firstOrNull()

    suspend fun resolvePlayableAudioStreams(
        video: VideoPost,
        maxCandidates: Int = 3,
    ): List<PlayableAudioStream> = withContext(Dispatchers.IO) {
        val existing = findExistingDownload(
            videoId = video.id,
            youtubeVideoId = video.youtubeVideoId,
            youtubeUrl = video.youtubeUrl,
        )
        if (existing?.hasLocalVideoFile == true) {
            val localUri = when {
                existing.localVideoPath.isNotBlank() && File(existing.localVideoPath).exists() ->
                    Uri.fromFile(File(existing.localVideoPath)).toString()
                existing.publicUriString.startsWith("content://") -> existing.publicUriString
                else -> ""
            }
            if (localUri.isNotBlank()) {
                return@withContext listOf(
                    PlayableAudioStream(
                        uri = localUri,
                        isLocalFile = true,
                        sourceLabel = "Offline • ${existing.qualityLabel}",
                    )
                )
            }
        }

        if (!hasWorkingInternet()) return@withContext emptyList()

        val cap = maxCandidates.coerceIn(1, 8)
        val collected = ArrayList<PlayableAudioStream>(cap)
        val seenUris = HashSet<String>()

        fun addStream(candidate: MediaStreamCandidate, label: String): Boolean {
            if (candidate.primaryUrl.isBlank() || !seenUris.add(candidate.primaryUrl)) return false
            collected += PlayableAudioStream(
                uri = candidate.primaryUrl,
                userAgent = candidate.userAgent,
                cookiesHeader = candidate.cookiesHeader,
                refererUrl = candidate.refererUrl,
                isLocalFile = false,
                sourceLabel = label,
            )
            return collected.size >= cap
        }

        withTimeoutOrNull(22_000L) {
            val parsedYt = YouTubeLinkParser.parse(video.youtubeUrl)
            val resolvedYtId = parsedYt?.videoId
                ?: video.youtubeVideoId.takeIf { YouTubeLinkParser.parse(it) != null }.orEmpty()
            val seq = if (resolvedYtId.isNotBlank()) {
                streamCandidatesSequence(resolvedYtId, maxHeight = 720, audioOnly = true)
            } else {
                socialMediaCandidatesSequence(video.youtubeUrl, maxHeight = 720, audioOnly = true)
            }

            val muxedFallbackList = mutableListOf<MediaStreamCandidate>()
            var sourcesChecked = 0
            for (resolution in seq) {
                sourcesChecked++
                for (candidate in resolution.candidates) {
                    if (candidate.primaryUrl.isBlank()) continue
                    if (!candidate.requiresAudioExtraction) {
                        if (isCandidateUrlReachable(candidate)) {
                            val label = when {
                                candidate.isMp3Audio -> "MP3 Audio Stream"
                                candidate.isWebmAudio -> "Opus HD Audio"
                                else -> "HD Audio Stream"
                            }
                            if (addStream(candidate, label)) return@withTimeoutOrNull
                            if (collected.size >= 4) return@withTimeoutOrNull
                        }
                    } else if (muxedFallbackList.size < 4) {
                        muxedFallbackList += candidate
                    }
                }
                if (collected.size >= 2 && sourcesChecked >= 3) return@withTimeoutOrNull
            }

            // Only query muxed video streams when zero dedicated audio streams succeeded.
            if (collected.isEmpty() && muxedFallbackList.isEmpty()) {
                val videoSeq = if (resolvedYtId.isNotBlank()) {
                    streamCandidatesSequence(resolvedYtId, maxHeight = 480, audioOnly = false)
                } else {
                    socialMediaCandidatesSequence(video.youtubeUrl, maxHeight = 720, audioOnly = false)
                }
                for (resolution in videoSeq) {
                    for (candidate in resolution.candidates) {
                        if (candidate.primaryUrl.isBlank()) continue
                        if (candidate.secondaryAudioUrl.isNullOrBlank()) {
                            muxedFallbackList += candidate
                        }
                    }
                    if (muxedFallbackList.size >= 4) break
                }
            }

            for (candidate in muxedFallbackList) {
                if (isCandidateUrlReachable(candidate)) {
                    if (addStream(candidate, "Background Audio Stream")) return@withTimeoutOrNull
                    if (collected.size >= 2) return@withTimeoutOrNull
                }
            }
        }
        collected
    }

    fun findCachedShortPath(
        videoId: String = "",
        youtubeVideoId: String = "",
        youtubeUrl: String = "",
    ): String? {
        val currentMap = _cachedShortPathsFlow.value
        val keys = buildShortPrecacheLookupKeys(videoId, youtubeVideoId, youtubeUrl)
        for (key in keys) {
            val path = currentMap[key] ?: continue
            val file = File(path)
            if (file.exists() && file.length() > MIN_SHORT_PRECACHE_BYTES) {
                return path
            }
        }
        return null
    }

    fun refreshShortsPrecache() {
        synchronized(shortsPrecacheLock) {
            if (!shortsPrecacheRoot.exists()) {
                shortsPrecacheRoot.mkdirs()
            }
            val validFiles = shortsPrecacheRoot.listFiles()
                ?.filter {
                    it.isFile &&
                        (it.name.endsWith(".mp4", ignoreCase = true) || it.name.endsWith(".webm", ignoreCase = true)) &&
                        !it.name.endsWith(".part", ignoreCase = true) &&
                        it.length() > MIN_SHORT_PRECACHE_BYTES
                }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()

            val retained = validFiles.take(MAX_SHORTS_PRECACHE_DISK_CAP)
            validFiles.drop(MAX_SHORTS_PRECACHE_DISK_CAP).forEach { stale ->
                runCatching { stale.delete() }
            }

            val updatedMap = LinkedHashMap<String, String>(retained.size * 2)
            for (file in retained) {
                val baseName = file.nameWithoutExtension
                if (baseName.isNotBlank()) {
                    updatedMap[baseName] = file.absolutePath
                }
            }
            // Preserve existing alias mappings whose files survived eviction
            _cachedShortPathsFlow.value.forEach { (k, path) ->
                val f = File(path)
                if (f.exists() && f.length() > MIN_SHORT_PRECACHE_BYTES && k !in updatedMap) {
                    updatedMap[k] = path
                }
            }
            _cachedShortPathsFlow.value = updatedMap
        }
    }

    fun prefetchUpcomingShorts(orderedShorts: List<VideoPost>) {
        // Cloud-first policy: keep all source videos in the cloud rather than bulk-downloading
        // upcoming Shorts into device storage; manual downloads remain untouched.
        if (orderedShorts.isEmpty()) return
        return
    }

    @Suppress("UNUSED_PARAMETER")
    private fun unusedLegacyPrefetchTargetSlice(orderedShorts: List<VideoPost>) {
        val targets = orderedShorts.distinctBy { it.id }.take(MAX_SHORTS_PRECACHE)
        if (targets.isEmpty()) return

        shortsPrefetchJob?.cancel()
        shortsPrefetchJob = cleanupScope.launch {
            delay(180L)
            for (shortVideo in targets) {
                if (!isActive) break
                if (!hasWorkingInternet()) break
                if (findExistingDownload(
                        videoId = shortVideo.id,
                        youtubeVideoId = shortVideo.youtubeVideoId,
                        youtubeUrl = shortVideo.youtubeUrl,
                    )?.hasLocalVideoFile == true
                ) {
                    continue
                }
                val keys = buildShortPrecacheLookupKeys(
                    videoId = shortVideo.id,
                    youtubeVideoId = shortVideo.youtubeVideoId,
                    youtubeUrl = shortVideo.youtubeUrl,
                )
                val existingPath = findCachedShortPath(
                    videoId = shortVideo.id,
                    youtubeVideoId = shortVideo.youtubeVideoId,
                    youtubeUrl = shortVideo.youtubeUrl,
                )
                if (existingPath != null) {
                    registerCachedShortKeys(keys, existingPath)
                    continue
                }

                if (availableDiskBytes(shortsPrecacheRoot) in 1L until MIN_PRECACHE_FREE_DISK_BYTES) {
                    break
                }

                val primaryKey = keys.firstOrNull() ?: continue
                if (!shortsPrecacheRoot.exists()) shortsPrecacheRoot.mkdirs()
                val outFile = File(shortsPrecacheRoot, "$primaryKey.mp4")
                val tmpFile = File(shortsPrecacheRoot, "$primaryKey.mp4.part")

                val cachedOk = runCatching {
                    withTimeoutOrNull(18_000L) {
                        val parsedYt = YouTubeLinkParser.parse(shortVideo.youtubeUrl)
                        val resolvedYtId = parsedYt?.videoId
                            ?: shortVideo.youtubeVideoId.takeIf { YouTubeLinkParser.parse(it) != null }.orEmpty()
                        val seq = if (resolvedYtId.isNotBlank()) {
                            streamCandidatesSequence(resolvedYtId, maxHeight = 480, audioOnly = false)
                        } else if (SocialMediaLinkHelper.isValidHttpUrl(shortVideo.youtubeUrl)) {
                            socialMediaCandidatesSequence(shortVideo.youtubeUrl, maxHeight = 480, audioOnly = false)
                        } else {
                            emptySequence()
                        }

                        var downloaded = false
                        for (resolution in seq) {
                            for (candidate in resolution.candidates) {
                                if (candidate.primaryUrl.isBlank() ||
                                    candidate.audioOnly ||
                                    candidate.secondaryAudioUrl != null
                                ) {
                                    continue
                                }
                                if (candidate.primaryExpectedBytes > MAX_SHORT_PRECACHE_BYTES) {
                                    continue
                                }
                                if (tmpFile.exists()) tmpFile.delete()
                                val transfer = downloadStreamWithRangeResume(
                                    sourceUrl = candidate.primaryUrl,
                                    targetFile = tmpFile,
                                    userAgent = candidate.userAgent,
                                    expectedSizeHint = candidate.primaryExpectedBytes,
                                    chunkSizeBytes = 2L * 1024L * 1024L,
                                    cookiesHeader = candidate.cookiesHeader,
                                    refererUrl = candidate.refererUrl,
                                    onProgress = null,
                                )
                                if (transfer is StreamTransferOutcome.Success &&
                                    tmpFile.exists() &&
                                    tmpFile.length() in (MIN_SHORT_PRECACHE_BYTES + 1)..MAX_SHORT_PRECACHE_BYTES
                                ) {
                                    if (outFile.exists()) outFile.delete()
                                    if (tmpFile.renameTo(outFile) && outFile.exists()) {
                                        downloaded = true
                                        break
                                    }
                                }
                                tmpFile.delete()
                            }
                            if (downloaded) break
                        }
                        downloaded
                    } ?: false
                }.getOrDefault(false)

                if (cachedOk && outFile.exists() && outFile.length() > MIN_SHORT_PRECACHE_BYTES) {
                    outFile.setLastModified(System.currentTimeMillis())
                    registerCachedShortKeys(keys, outFile.absolutePath)
                    evictExcessShortsPrecacheLocked()
                } else {
                    runCatching { tmpFile.delete() }
                }
            }
        }
    }

    private fun registerCachedShortKeys(keys: List<String>, filePath: String) {
        synchronized(shortsPrecacheLock) {
            val next = LinkedHashMap(_cachedShortPathsFlow.value)
            for (k in keys) {
                if (k.isNotBlank()) next[k] = filePath
            }
            _cachedShortPathsFlow.value = next
        }
    }

    private fun evictExcessShortsPrecacheLocked() {
        synchronized(shortsPrecacheLock) {
            val files = shortsPrecacheRoot.listFiles()
                ?.filter {
                    it.isFile &&
                        !it.name.endsWith(".part", ignoreCase = true) &&
                        it.length() > MIN_SHORT_PRECACHE_BYTES
                }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            if (files.size <= MAX_SHORTS_PRECACHE_DISK_CAP) return
            val doomedPaths = files.drop(MAX_SHORTS_PRECACHE_DISK_CAP).map { file ->
                val p = file.absolutePath
                runCatching { file.delete() }
                p
            }.toSet()
            if (doomedPaths.isNotEmpty()) {
                val filtered = _cachedShortPathsFlow.value.filterValues { it !in doomedPaths }
                _cachedShortPathsFlow.value = filtered
            }
        }
    }

    suspend fun resolvePlayableVideoStream(
        videoId: String = "",
        youtubeVideoId: String = "",
        youtubeUrl: String = "",
        maxHeight: Int = 720,
    ): PlayableAudioStream? = withContext(Dispatchers.IO) {
        val existing = findExistingDownload(
            videoId = videoId,
            youtubeVideoId = youtubeVideoId,
            youtubeUrl = youtubeUrl,
        )
        if (existing?.hasLocalVideoFile == true) {
            val localUri = when {
                existing.localVideoPath.isNotBlank() && File(existing.localVideoPath).exists() ->
                    Uri.fromFile(File(existing.localVideoPath)).toString()
                existing.publicUriString.startsWith("content://") -> existing.publicUriString
                else -> ""
            }
            if (localUri.isNotBlank()) {
                return@withContext PlayableAudioStream(
                    uri = localUri,
                    isLocalFile = true,
                    sourceLabel = "Offline • ${existing.qualityLabel}",
                )
            }
        }

        val cachedShort = findCachedShortPath(
            videoId = videoId,
            youtubeVideoId = youtubeVideoId,
            youtubeUrl = youtubeUrl,
        )
        if (cachedShort != null) {
            return@withContext PlayableAudioStream(
                uri = Uri.fromFile(File(cachedShort)).toString(),
                isLocalFile = true,
                sourceLabel = "Cached HD",
            )
        }

        if (!hasWorkingInternet()) return@withContext null

        withTimeoutOrNull(10_000L) {
            val parsedYt = YouTubeLinkParser.parse(youtubeUrl)
            val resolvedYtId = parsedYt?.videoId
                ?: youtubeVideoId.takeIf { YouTubeLinkParser.parse(it) != null }.orEmpty()
            val seq = if (resolvedYtId.isNotBlank()) {
                streamCandidatesSequence(resolvedYtId, maxHeight = maxHeight, audioOnly = false)
            } else if (SocialMediaLinkHelper.isValidHttpUrl(youtubeUrl)) {
                socialMediaCandidatesSequence(youtubeUrl, maxHeight = maxHeight, audioOnly = false)
            } else {
                emptySequence()
            }
            for (resolution in seq) {
                for (candidate in resolution.candidates) {
                    if (candidate.primaryUrl.isBlank() ||
                        candidate.audioOnly ||
                        candidate.secondaryAudioUrl != null
                    ) {
                        continue
                    }
                    if (isCandidateUrlReachable(candidate)) {
                        val qLabel = if (candidate.actualHeight > 0) "${candidate.actualHeight}p In-App" else "In-App HD"
                        return@withTimeoutOrNull PlayableAudioStream(
                            uri = candidate.primaryUrl,
                            userAgent = candidate.userAgent,
                            cookiesHeader = candidate.cookiesHeader,
                            refererUrl = candidate.refererUrl,
                            isLocalFile = false,
                            sourceLabel = qLabel,
                        )
                    }
                }
            }
            null
        }
    }

    private fun isCandidateUrlReachable(candidate: MediaStreamCandidate): Boolean {
        fun probe(sendRange: Boolean, sendReferer: Boolean): Int {
            return runCatching {
                val conn = (URL(candidate.primaryUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 2_000
                    readTimeout = 2_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", candidate.userAgent)
                    setRequestProperty("Accept", "*/*")
                    if (sendRange) {
                        setRequestProperty("Range", "bytes=0-63")
                    }
                    if (!candidate.cookiesHeader.isNullOrBlank()) {
                        setRequestProperty("Cookie", candidate.cookiesHeader)
                    }
                    if (sendReferer && !candidate.refererUrl.isNullOrBlank()) {
                        setRequestProperty("Referer", candidate.refererUrl)
                    }
                }
                try {
                    val code = conn.responseCode
                    val ct = conn.contentType?.lowercase().orEmpty()
                    val looksHtml = ct.startsWith("text/") || ct.contains("json") || ct.contains("xml")
                    if (code !in listOf(200, 206) || looksHtml) return code
                    val head = ByteArray(64)
                    val read = conn.inputStream?.use { it.read(head) } ?: 0
                    if (looksLikeHtmlOrErrorPayload(head, read)) 422 else 200
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(-1)
        }
        val firstCode = probe(sendRange = true, sendReferer = true)
        if (firstCode == 200) return true
        if (firstCode in listOf(400, 403, 416)) {
            if (probe(sendRange = false, sendReferer = true) == 200) return true
            if (firstCode == 403 && !candidate.refererUrl.isNullOrBlank() &&
                probe(sendRange = false, sendReferer = false) == 200
            ) {
                return true
            }
        }
        return false
    }

    fun hasAnyNetworkTransport(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val activeCaps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        fun isTransportReady(caps: NetworkCapabilities?): Boolean {
            if (caps == null || !isNetworkUnsuspended(caps)) return false
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
        if (isTransportReady(activeCaps)) return true
        return activeInternetNetworks.any { net ->
            isTransportReady(cm.getNetworkCapabilities(net))
        }
    }

    fun hasWorkingInternet(): Boolean {
        if (isRobolectricEnvironment()) return isNetworkAvailable(requireValidated = false)
        if (!isNetworkAvailable(requireValidated = false)) return false
        if (_isOnlineFlow.value) return true
        if (isNetworkAvailable(requireValidated = true)) {
            _isOnlineFlow.value = true
            return true
        }
        // Fallback: if Android reports an active unsuspended internet transport (e.g., mobile data/VPN/emulator),
        // let downloads attempt real HTTP instead of dead-ending on a delayed VALIDATED flag.
        return isNetworkAvailable(requireValidated = false)
    }

    fun isNetworkAvailable(requireValidated: Boolean = false): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        if (caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            isNetworkUnsuspended(caps)
        ) {
            return if (requireValidated) {
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) || isRobolectricEnvironment()
            } else {
                true
            }
        }
        return activeInternetNetworks.any { net ->
            val netCaps = cm.getNetworkCapabilities(net)
            netCaps != null &&
                netCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                isNetworkUnsuspended(netCaps) &&
                (!requireValidated ||
                    netCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                    isRobolectricEnvironment())
        }
    }

    /**
     * Format inspection: queries available native resolutions & estimated sizes
     * for YouTube (1080p/720p/480p/Audio) and social media links (TikTok, Instagram, Facebook, Snapchat, Telegram).
     */
    suspend fun probeAvailableQualities(
        videoUrl: String,
        youtubeVideoId: String = "",
    ): MediaDownloadProbeResult = withContext(Dispatchers.IO) {
        val cleanUrl = SocialMediaLinkHelper.extractOrCleanUrl(videoUrl)
        val parsedYt = YouTubeLinkParser.parse(cleanUrl)
        val effectiveYtId = parsedYt?.videoId
            ?: youtubeVideoId.takeIf { YouTubeLinkParser.parse(it) != null }.orEmpty()
        val platformLabel = if (effectiveYtId.isNotBlank()) "YouTube" else SocialMediaLinkHelper.detectPlatformLabel(cleanUrl)
        val cacheKey = if (effectiveYtId.isNotBlank()) "yt:$effectiveYtId" else cleanUrl

        val now = System.currentTimeMillis()
        probeCache[cacheKey]?.let { (cached, ts) ->
            if (now - ts < 5 * 60 * 1000L) return@withContext cached
        }

        val result = withTimeoutOrNull(7500L) {
            if (effectiveYtId.isNotBlank()) {
                probeYouTubeQualities(effectiveYtId)
            } else if (SocialMediaLinkHelper.isTikTokUrl(cleanUrl)) {
                probeTikTokQualities(cleanUrl)
            } else {
                probeSocialMediaQualities(cleanUrl, platformLabel)
            }
        } ?: if (effectiveYtId.isNotBlank()) {
            buildDefaultProbeResult("YouTube", maxHeight = 1080)
        } else {
            buildSocialMp4ProbeResult(platformLabel, maxHeight = 1080)
        }

        probeCache[cacheKey] = result to System.currentTimeMillis()
        result
    }

    private fun probeSocialMediaQualities(
        cleanUrl: String,
        platformLabel: String,
    ): MediaDownloadProbeResult {
        val firstOutcome = runCatching {
            socialMediaCandidatesSequence(cleanUrl, maxHeight = 2160, audioOnly = false)
                .firstOrNull { it.candidates.isNotEmpty() }
        }.getOrNull()
        val bestCandidate = firstOutcome?.candidates?.firstOrNull()
        val detectedHeight = firstOutcome?.candidates
            ?.map { it.actualHeight }
            ?.filter { it > 0 }
            ?.maxOrNull()
            ?: 0
        val effectiveMax = if (detectedHeight > 0) detectedHeight else 1080
        var hdBytes = bestCandidate?.primaryExpectedBytes?.takeIf { it > 0L } ?: -1L
        if (hdBytes <= 0L && bestCandidate != null) {
            hdBytes = extractClenFromUrl(bestCandidate.primaryUrl)
        }
        return buildSocialMp4ProbeResult(
            platformLabel = platformLabel,
            maxHeight = effectiveMax,
            hdBytes = hdBytes,
        )
    }

    internal fun buildSocialMp4ProbeResult(
        platformLabel: String,
        maxHeight: Int,
        hdBytes: Long = -1L,
        stdBytes: Long = -1L,
        audioBytes: Long = -1L,
    ): MediaDownloadProbeResult = buildSocialMp4ProbeResultForPlatform(
        platformLabel = platformLabel,
        maxHeight = maxHeight,
        hdBytes = hdBytes,
        stdBytes = stdBytes,
        audioBytes = audioBytes,
    )

    internal fun buildDefaultProbeResult(
        platformLabel: String,
        maxHeight: Int,
        hdBytes: Long = -1L,
        stdBytes: Long = -1L,
        audioBytes: Long = -1L,
    ): MediaDownloadProbeResult = buildDefaultProbeResultForPlatform(
        platformLabel = platformLabel,
        maxHeight = maxHeight,
        hdBytes = hdBytes,
        stdBytes = stdBytes,
        audioBytes = audioBytes,
    )

    private fun probeYouTubeQualities(youtubeVideoId: String): MediaDownloadProbeResult {
        val visitorData = fetchVisitorData()
        val visitorJsonLine = visitorData?.let { "\"visitorData\": \"$it\"," }.orEmpty()
        val vrPayload = """
            {
              "videoId": "$youtubeVideoId",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "ANDROID_VR",
                  "clientVersion": "1.62.27",
                  "deviceMake": "Oculus",
                  "deviceModel": "Quest 3",
                  "osName": "Android",
                  "osVersion": "12L",
                  "androidSdkVersion": 32,
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
        """.trimIndent()
        val androidPayload = """
            {
              "videoId": "$youtubeVideoId",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "ANDROID",
                  "clientVersion": "20.10.38",
                  "androidSdkVersion": 34,
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
        """.trimIndent()
        val iosPayload = """
            {
              "videoId": "$youtubeVideoId",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "IOS",
                  "clientVersion": "20.10.4",
                  "deviceMake": "Apple",
                  "deviceModel": "iPhone16,2",
                  "osName": "iPhone",
                  "osVersion": "18.3.1.22D72",
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
        """.trimIndent()

        val json = fetchPlayerJson(
            YouTubeClientProfile("ANDROID_VR", "28", "1.62.27", ANDROID_VR_UA) { vrPayload },
            vrPayload,
            visitorData,
        )?.takeIf { it.optJSONObject("streamingData") != null }
            ?: fetchPlayerJson(
                YouTubeClientProfile("ANDROID", "3", "20.10.38", ANDROID_UA) { androidPayload },
                androidPayload,
                visitorData,
            )?.takeIf { it.optJSONObject("streamingData") != null }
            ?: fetchPlayerJson(
                YouTubeClientProfile("IOS", "5", "20.10.4", IOS_UA) { iosPayload },
                iosPayload,
                visitorData,
            )

        val streamingData = json?.optJSONObject("streamingData")
            ?: return buildDefaultProbeResult("YouTube", maxHeight = 1080)

        val videoDurationSec = json.optJSONObject("videoDetails")
            ?.optString("lengthSeconds", "")
            ?.toLongOrNull()
            ?.coerceAtLeast(1L) ?: 0L

        data class TrackInfo(val height: Int, val bytes: Long)
        val playableTracks = mutableListOf<TrackInfo>()
        val allTracks = mutableListOf<TrackInfo>()
        var bestAudioBytes = -1L

        fun estimateBytesFromFormat(fmt: JSONObject, url: String): Long {
            val exact = extractFormatContentLength(fmt, url)
            if (exact > 0L) return exact
            val bitrate = fmt.optLong("bitrate", fmt.optLong("averageBitrate", -1L))
            val durMs = fmt.optLong("approxDurationMs", videoDurationSec * 1000L)
            return if (bitrate > 0L && durMs > 0L) (bitrate * durMs) / 8000L else -1L
        }

        val audioCandidates = pickAudioCandidatesWithSize(streamingData)
        val hasM4aAudio = audioCandidates.any { !it.third }
        val hasWebmAudio = audioCandidates.any { it.third }
        if (audioCandidates.isNotEmpty()) {
            bestAudioBytes = audioCandidates.first().second
        }
        val muxedArr = streamingData.optJSONArray("formats")
        val adaptiveArr = streamingData.optJSONArray("adaptiveFormats")
        listOfNotNull(muxedArr, adaptiveArr).forEach { arr ->
            for (i in 0 until arr.length()) {
                val fmt = arr.optJSONObject(i) ?: continue
                val url = fmt.optString("url", "")
                if (url.isBlank()) continue
                val mime = fmt.optString("mimeType", "")
                val height = fmt.optInt("height", 0)
                val estBytes = estimateBytesFromFormat(fmt, url)
                if (mime.contains("audio/", true) && bestAudioBytes <= 0L && estBytes > 0L) {
                    bestAudioBytes = estBytes
                } else if (height > 0 && mime.contains("video/", true)) {
                    val isMuxed = arr === muxedArr && mime.contains("video/mp4", true)
                    val isMp4 = mime.contains("video/mp4", true)
                    val isWebm = mime.contains("video/webm", true)
                    val isAv1 = mime.contains("av01", true)
                    val isVp9 = mime.contains("vp09", true) || mime.contains("vp9", true)
                    val isMuxableOnDevice = isMuxed ||
                        (isMp4 && !isAv1 && !isVp9 && hasM4aAudio) ||
                        (isWebm && !isAv1 && hasWebmAudio)
                    val totalEst = when {
                        estBytes <= 0L -> -1L
                        isMuxed -> estBytes
                        bestAudioBytes > 0L -> estBytes + bestAudioBytes
                        else -> estBytes
                    }
                    val info = TrackInfo(height = height, bytes = totalEst)
                    allTracks += info
                    if (isMuxableOnDevice) {
                        playableTracks += info
                    }
                }
            }
        }

        val tracks = playableTracks.ifEmpty { allTracks }
        val maxNativeHeight = (tracks.maxOfOrNull { it.height } ?: 1080).coerceIn(480, 2160)
        val bestTierCap = when {
            maxNativeHeight >= 2000 -> 2160
            maxNativeHeight >= 1400 -> 1440
            maxNativeHeight >= 1000 -> 1080
            maxNativeHeight >= 700 -> 720
            else -> 480
        }

        val options = DownloadQuality.entries.map { q ->
            if (q.audioOnly) {
                ProbedQualityOption(
                    quality = q,
                    available = true,
                    isNativeBest = false,
                    estimatedBytes = bestAudioBytes,
                    resolutionText = "M4A / MP3",
                )
            } else {
                val matchedTrack = tracks
                    .filter { it.height <= q.maxHeight }
                    .maxByOrNull { it.height }
                val available = matchedTrack != null && (q.maxHeight <= bestTierCap)
                ProbedQualityOption(
                    quality = q,
                    available = available,
                    isNativeBest = q.maxHeight == bestTierCap,
                    estimatedBytes = if (available) matchedTrack.bytes else -1L,
                    resolutionText = if (available) {
                        "${matchedTrack.height}p"
                    } else {
                        "Max ${maxNativeHeight}p"
                    },
                )
            }
        }

        val recommended = when {
            bestTierCap >= 2160 -> DownloadQuality.ULTRA_HD_4K
            bestTierCap >= 1440 -> DownloadQuality.QHD_1440P
            bestTierCap >= 1080 -> DownloadQuality.FULL_HD_1080P
            bestTierCap >= 720 -> DownloadQuality.HD_720P
            else -> DownloadQuality.SD_480P
        }
        return MediaDownloadProbeResult(
            maxNativeHeight = maxNativeHeight,
            platformLabel = "YouTube",
            options = options,
            recommendedQuality = recommended,
        )
    }

    private fun probeTikTokQualities(cleanUrl: String): MediaDownloadProbeResult {
        val directCached = YouTubeMetadataFetcher.getCachedTikWm(cleanUrl)
        val payload = if (directCached != null) {
            directCached
        } else {
            val resolved = YouTubeMetadataFetcher.resolveRedirectWithCookies(cleanUrl)
            val targetUrl = resolved?.finalUrl?.takeIf { it.isNotBlank() } ?: cleanUrl
            val videoId = extractTikTokVideoIdFromUrl(targetUrl) ?: extractTikTokVideoIdFromUrl(cleanUrl)
            YouTubeMetadataFetcher.getCachedTikWm(targetUrl)
                ?: YouTubeMetadataFetcher.resolveTikWmWithCache(targetUrl, cleanUrl)
                ?: videoId?.let { id ->
                    YouTubeMetadataFetcher.resolveTikWmWithCache("https://www.tiktok.com/@tiktok/video/$id", targetUrl)
                }
        }
        if (payload != null) {
            val shortSide = minOf(payload.width, payload.height)
            val inferredHeight = when {
                shortSide >= 2000 -> 2160
                shortSide >= 1400 -> 1440
                shortSide >= 1000 || payload.hdPlayUrl != null -> 1080
                else -> 720
            }
            val audioEst = if (payload.durationSeconds > 0L) payload.durationSeconds * 24_000L else -1L
            return buildSocialMp4ProbeResult(
                platformLabel = "TikTok",
                maxHeight = inferredHeight,
                hdBytes = payload.hdSizeBytes.takeIf { it > 0L } ?: payload.stdSizeBytes,
                stdBytes = payload.stdSizeBytes,
                audioBytes = audioEst,
            )
        }
        return buildSocialMp4ProbeResult("TikTok", maxHeight = 1080)
    }

    suspend fun downloadVideo(
        video: VideoPost,
        quality: DownloadQuality,
    ): Result<DownloadedVideoItem> = withContext(Dispatchers.IO) {
        var isResumeSameQuality = false
        var myRunId = 0L
        var priorJobToJoin: Job? = null
        val reservationError: String? = synchronized(stateLock) {
            val existing = activeMap[video.id]
            val existingTask = pendingTasks[video.id]
            isResumeSameQuality = existingTask != null && existingTask.quality == quality
            val existingRunActive = activeRunIds.containsKey(video.id)
            val runningCount = activeMap.values.count { !it.isCompleted && !it.isFailed && !it.isPaused }
            when {
                (existingRunActive && activeJobs[video.id]?.isActive == true) ||
                    (existing != null && !existing.isCompleted && !existing.isFailed && !existing.isPaused && activeJobs[video.id]?.isActive == true) ->
                    "This item is already downloading."
                runningCount >= MAX_CONCURRENT_DOWNLOADS ->
                    "Up to $MAX_CONCURRENT_DOWNLOADS songs/videos can download together. Wait for 1 to finish."
                else -> {
                    val netReady = hasWorkingInternet()
                    userPausedIds.remove(video.id)
                    priorJobToJoin = activeJobs[video.id]
                    val nextSeq = downloadRunSeq.incrementAndGet()
                    myRunId = nextSeq
                    activeRunIds[video.id] = nextSeq
                    val preservedProgress = if (isResumeSameQuality) {
                        (existing?.progress ?: existingTask?.progress ?: 0.02f).coerceIn(0.02f, 0.99f)
                    } else {
                        0.02f
                    }
                    val preservedBytes = if (isResumeSameQuality) {
                        existing?.downloadedBytes ?: existingTask?.downloadedBytes ?: 0L
                    } else {
                        0L
                    }
                    val preservedTotal = if (isResumeSameQuality) {
                        existing?.totalBytes ?: existingTask?.totalBytes ?: 0L
                    } else {
                        0L
                    }
                    pendingTasks[video.id] = PendingDownloadTask(
                        video = video,
                        quality = quality,
                        isPaused = !netReady,
                        pausedByNetwork = !netReady,
                        downloadedBytes = preservedBytes,
                        totalBytes = preservedTotal,
                        progress = preservedProgress,
                    )
                    activeMap[video.id] = ActiveDownloadProgress(
                        videoId = video.id,
                        title = video.title.ifBlank { existing?.title ?: "Video Download" },
                        qualityLabel = quality.badge,
                        progress = preservedProgress,
                        percent = (preservedProgress * 100f).roundToInt().coerceIn(2, 99),
                        downloadedBytes = preservedBytes,
                        totalBytes = preservedTotal,
                        statusText = if (netReady) "Connecting..." else "Paused • Waiting for internet",
                        isAudioOnly = quality.audioOnly,
                        isPaused = !netReady,
                        pausedByNetwork = !netReady,
                        youtubeUrl = video.youtubeUrl,
                        youtubeVideoId = video.youtubeVideoId,
                        thumbnailUrl = video.thumbnailUrl,
                        channelName = video.channelName,
                        durationText = video.durationText,
                        qualityOrdinal = quality.ordinal,
                    )
                    savePendingDownloadsLocked()
                    publishActiveFlowsLocked()
                    if (netReady) {
                        null
                    } else {
                        activeRunIds.remove(video.id, nextSeq)
                        "WAITING_FOR_INTERNET"
                    }
                }
            }
        }
        if (reservationError == "WAITING_FOR_INTERNET") {
            return@withContext Result.failure(IllegalStateException("Paused • Waiting for internet. Will resume automatically."))
        }
        if (reservationError != null) {
            return@withContext Result.failure(IllegalStateException(reservationError))
        }

        priorJobToJoin?.let { prev ->
            withTimeoutOrNull(750L) { prev.join() }
        }
        if (activeRunIds[video.id] != myRunId || video.id in userPausedIds) {
            return@withContext Result.failure(IllegalStateException("Paused"))
        }

        val currentJob = kotlin.coroutines.coroutineContext[Job]
        if (currentJob != null) {
            activeJobs[video.id] = currentJob
        }

        val parsedYt = YouTubeLinkParser.parse(video.youtubeUrl)
        val resolvedYtId = parsedYt?.videoId
            ?: video.youtubeVideoId.takeIf { YouTubeLinkParser.parse(it) != null }.orEmpty()
        val cleanInputUrl = SocialMediaLinkHelper.extractOrCleanUrl(video.youtubeUrl)
        if (resolvedYtId.isBlank() && !SocialMediaLinkHelper.isValidHttpUrl(cleanInputUrl)) {
            if (currentJob != null) activeJobs.remove(video.id, currentJob)
            activeRunIds.remove(video.id, myRunId)
            removeSlot(video.id)
            return@withContext Result.failure(
                IllegalStateException("Please enter a valid video link (YouTube, TikTok, Instagram, Facebook, etc.).")
            )
        }
        val effectiveMediaId = resolvedYtId.ifBlank {
            video.youtubeVideoId.takeIf { it.isNotBlank() } ?: SocialMediaLinkHelper.buildSafeMediaId(cleanInputUrl)
        }

        val existingDuplicate = findExistingDownload(
            videoId = video.id,
            youtubeVideoId = effectiveMediaId,
            youtubeUrl = video.youtubeUrl,
        )
        val previousPublicUri = existingDuplicate?.publicUriString.orEmpty()
        val effectiveItemId = existingDuplicate?.videoId?.takeIf { it.isNotBlank() } ?: video.id

        val safeFolderId = effectiveItemId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.ifBlank {
            effectiveMediaId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        }
        if (!downloadsRoot.exists()) downloadsRoot.mkdirs()
        val videoFolder = File(downloadsRoot, safeFolderId).apply {
            if (!exists()) mkdirs()
        }

        var succeeded = false
        var terminalFailureReason: String? = null
        var pausedOutcome: StreamTransferOutcome.Paused? = null
        val shouldPauseCheck: () -> Boolean = {
            activeRunIds[video.id] != myRunId || video.id in userPausedIds || !hasWorkingInternet()
        }
        val isNetReadyCheck: () -> Boolean = { hasWorkingInternet() }

        return@withContext try {
            // Preserve .part files when resuming same quality so HTTP Range picks up cleanly
            videoFolder.listFiles()?.forEach { old ->
                if (old.isFile && old.name != "thumb.jpg" && old.name != "metadata.json") {
                    val keepPart = isResumeSameQuality && (
                        old.name.endsWith(".part", ignoreCase = true) ||
                            old.name.endsWith(".part.sig", ignoreCase = true)
                        )
                    if (!keepPart) {
                        old.delete()
                    }
                }
            }
            val thumbFile = File(videoFolder, "thumb.jpg")
            var activeMediaFile = File(videoFolder, if (quality.audioOnly) "audio.m4a" else "video.mp4")
            var exportedAudioWebm = false
            var exportedAudioMp3 = false
            var exportedVideoWebm = false
            var resolvedActualHeight = 0

            var effectiveTitle = video.title.ifBlank { "Video Download" }
            var effectiveChannelName = video.channelName
            var effectiveDurationText = video.durationText
            var effectiveThumbUrl = video.thumbnailUrl
            val needsMetaEnrichment = video.title.isBlank() ||
                video.title.endsWith(" Video", ignoreCase = true) ||
                video.thumbnailUrl.isBlank()

            var lastFailureMessage: String? = null
            var lastRestrictionMessage: String? = null

            val downloadedMediaSuccess = coroutineScope {
                val metaJob = async {
                    if (needsMetaEnrichment) {
                        withTimeoutOrNull(3000L) {
                            YouTubeMetadataFetcher.fetchDownloadMetadata(
                                urlOrText = video.youtubeUrl,
                                fallbackType = if (video.parsedType == VideoType.SHORT) VideoType.SHORT else VideoType.VIDEO,
                            )
                        }?.also { meta ->
                            if (meta.title.isNotBlank()) effectiveTitle = meta.title
                            if (meta.authorName.isNotBlank()) effectiveChannelName = meta.authorName
                            if (meta.durationText.isNotBlank()) effectiveDurationText = meta.durationText
                            if (meta.thumbnailUrl.isNotBlank()) effectiveThumbUrl = meta.thumbnailUrl
                        }
                    } else null
                }
                val thumbJob = async {
                    val thumbUrlToFetch = if (effectiveThumbUrl.isBlank()) {
                        metaJob.await()?.thumbnailUrl.orEmpty()
                    } else {
                        effectiveThumbUrl
                    }
                    if (thumbUrlToFetch.isNotBlank() && !thumbUrlToFetch.endsWith("/favicon.ico") && !thumbFile.exists()) {
                        downloadStreamWithRangeResume(
                            sourceUrl = thumbUrlToFetch,
                            targetFile = thumbFile,
                            userAgent = MOBILE_WEB_UA,
                            expectedSizeHint = -1L,
                            onProgress = null,
                        )
                    }
                }

                var mediaOk = false
                if (shouldPauseCheck()) {
                    pausedOutcome = StreamTransferOutcome.Paused(0L, byNetwork = !isNetReadyCheck())
                }
                val candidateStream = if (pausedOutcome == null) {
                    if (resolvedYtId.isNotBlank()) {
                        streamCandidatesSequence(resolvedYtId, quality.maxHeight, quality.audioOnly)
                    } else {
                        socialMediaCandidatesSequence(video.youtubeUrl, quality.maxHeight, quality.audioOnly)
                    }
                } else {
                    emptySequence()
                }
                for (resolution in candidateStream) {
                    if (pausedOutcome != null || shouldPauseCheck()) {
                        if (pausedOutcome == null) {
                            pausedOutcome = StreamTransferOutcome.Paused(0L, byNetwork = !isNetReadyCheck())
                        }
                        break
                    }
                    if (resolution.restrictionMessage != null) {
                        lastRestrictionMessage = resolution.restrictionMessage
                    }
                    for (candidate in resolution.candidates) {
                        if (shouldPauseCheck()) {
                            pausedOutcome = StreamTransferOutcome.Paused(0L, byNetwork = !isNetReadyCheck())
                            break
                        }
                        val candidateExt = when {
                            candidate.audioOnly && candidate.isMp3Audio -> "mp3"
                            candidate.audioOnly && candidate.isWebmAudio -> "webm"
                            candidate.audioOnly -> "m4a"
                            candidate.isWebmVideo -> "webm"
                            else -> "mp4"
                        }
                        val candidateFileName = if (candidate.audioOnly) "audio.$candidateExt" else "video.$candidateExt"
                        val candidateTargetFile = File(videoFolder, candidateFileName)
                        if (candidate.secondaryAudioUrl != null && !candidate.audioOnly) {
                            val trackExt = if (candidate.isWebmVideo) "webm" else "mp4"
                            val audioTrackExt = if (candidate.isWebmVideo) "webm" else "m4a"
                            val vPart = File(videoFolder, "video_track.$trackExt.part")
                            val aPart = File(videoFolder, "audio_track.$audioTrackExt.part")
                            val muxTmp = File(videoFolder, "muxed.$trackExt.part")

                            val vBytes = AtomicLong(if (vPart.exists()) vPart.length() else 0L)
                            val vTotal = AtomicLong(candidate.primaryExpectedBytes.coerceAtLeast(0L))
                            val vSpeed = AtomicLong(0L)
                            val aBytes = AtomicLong(if (aPart.exists()) aPart.length() else 0L)
                            val aTotal = AtomicLong(candidate.secondaryExpectedBytes.coerceAtLeast(0L))
                            val aSpeed = AtomicLong(0L)

                            fun emitCombinedProgress() {
                                val combinedTotal = vTotal.get() + aTotal.get()
                                val combinedLoaded = vBytes.get() + aBytes.get()
                                val frac = if (combinedTotal > 0L) {
                                    (0.06f + (combinedLoaded.toFloat() / combinedTotal.toFloat()) * 0.86f).coerceIn(0.06f, 0.92f)
                                } else {
                                    estimateUnknownProgress(combinedLoaded)
                                }
                                updateSlot(
                                    ActiveDownloadProgress(
                                        videoId = video.id,
                                        title = effectiveTitle,
                                        qualityLabel = quality.badge,
                                        progress = frac,
                                        percent = (frac * 100f).roundToInt().coerceIn(6, 92),
                                        downloadedBytes = combinedLoaded,
                                        totalBytes = combinedTotal,
                                        speedBytesPerSec = vSpeed.get() + aSpeed.get(),
                                        statusText = "Downloading HD streams...",
                                        isAudioOnly = false,
                                        youtubeUrl = video.youtubeUrl,
                                        youtubeVideoId = effectiveMediaId,
                                        thumbnailUrl = effectiveThumbUrl,
                                        channelName = effectiveChannelName,
                                        durationText = effectiveDurationText,
                                        qualityOrdinal = quality.ordinal,
                                    ),
                                    expectedRunId = myRunId,
                                )
                            }

                            val videoJob = async {
                                downloadStreamWithRangeResume(
                                    sourceUrl = candidate.primaryUrl,
                                    targetFile = vPart,
                                    userAgent = candidate.userAgent,
                                    expectedSizeHint = candidate.primaryExpectedBytes,
                                    cookiesHeader = candidate.cookiesHeader,
                                    refererUrl = candidate.refererUrl,
                                    shouldPause = shouldPauseCheck,
                                    isNetworkReady = isNetReadyCheck,
                                    videoId = video.id,
                                ) { loaded, total, speed ->
                                    vBytes.set(loaded)
                                    if (total > 0L) vTotal.set(total)
                                    vSpeed.set(speed)
                                    emitCombinedProgress()
                                }
                            }
                            val audioJob = async {
                                downloadStreamWithRangeResume(
                                    sourceUrl = candidate.secondaryAudioUrl,
                                    targetFile = aPart,
                                    userAgent = candidate.userAgent,
                                    expectedSizeHint = candidate.secondaryExpectedBytes,
                                    cookiesHeader = candidate.cookiesHeader,
                                    refererUrl = candidate.refererUrl,
                                    shouldPause = shouldPauseCheck,
                                    isNetworkReady = isNetReadyCheck,
                                    videoId = video.id,
                                ) { loaded, total, speed ->
                                    aBytes.set(loaded)
                                    if (total > 0L) aTotal.set(total)
                                    aSpeed.set(speed)
                                    emitCombinedProgress()
                                }
                            }
                            val videoOutcome = videoJob.await()
                            val audioOutcome = audioJob.await()

                            if (videoOutcome is StreamTransferOutcome.Paused || audioOutcome is StreamTransferOutcome.Paused) {
                                pausedOutcome = (videoOutcome as? StreamTransferOutcome.Paused)
                                    ?: (audioOutcome as? StreamTransferOutcome.Paused)
                                    ?: StreamTransferOutcome.Paused(vPart.length() + aPart.length(), byNetwork = !isNetReadyCheck())
                                break
                            }

                            if (videoOutcome is StreamTransferOutcome.Success &&
                                audioOutcome is StreamTransferOutcome.Success &&
                                vPart.length() > 4096L &&
                                aPart.length() > 2048L
                            ) {
                                updateSlot(
                                    ActiveDownloadProgress(
                                        videoId = video.id,
                                        title = effectiveTitle,
                                        qualityLabel = quality.badge,
                                        progress = 0.94f,
                                        percent = 94,
                                        downloadedBytes = vPart.length() + aPart.length(),
                                        totalBytes = vPart.length() + aPart.length(),
                                        speedBytesPerSec = 0L,
                                        statusText = "Finalizing HD audio & video...",
                                        isAudioOnly = false,
                                        youtubeUrl = video.youtubeUrl,
                                        youtubeVideoId = effectiveMediaId,
                                        thumbnailUrl = effectiveThumbUrl,
                                        channelName = effectiveChannelName,
                                        durationText = effectiveDurationText,
                                        qualityOrdinal = quality.ordinal,
                                    ),
                                    expectedRunId = myRunId,
                                )
                                val muxResult = muxVideoAndAudio(vPart, aPart, muxTmp, isWebmContainer = candidate.isWebmVideo)
                                if (muxResult.isSuccess) {
                                    if (candidateTargetFile.exists()) candidateTargetFile.delete()
                                    mediaOk = muxTmp.renameTo(candidateTargetFile) && candidateTargetFile.length() > 4096L
                                    if (mediaOk) {
                                        activeMediaFile = candidateTargetFile
                                        exportedAudioWebm = false
                                        exportedAudioMp3 = false
                                        exportedVideoWebm = candidate.isWebmVideo
                                        resolvedActualHeight = candidate.actualHeight
                                    } else {
                                        lastFailureMessage = "Could not finalize HD video file on disk."
                                    }
                                } else {
                                    lastFailureMessage = muxResult.exceptionOrNull()?.localizedMessage
                                        ?: "HD muxing failed for this codec."
                                }
                            } else {
                                lastFailureMessage = (videoOutcome as? StreamTransferOutcome.Failure)?.reason
                                    ?: (audioOutcome as? StreamTransferOutcome.Failure)?.reason
                                    ?: lastFailureMessage
                            }
                            vPart.delete()
                            aPart.delete()
                            muxTmp.delete()
                            if (mediaOk) break
                        } else if (candidate.requiresAudioExtraction && candidate.audioOnly) {
                            val muxedTmp = File(videoFolder, "audio_src.mp4.part")
                            val outcome = downloadStreamWithRangeResume(
                                sourceUrl = candidate.primaryUrl,
                                targetFile = muxedTmp,
                                userAgent = candidate.userAgent,
                                expectedSizeHint = candidate.primaryExpectedBytes,
                                cookiesHeader = candidate.cookiesHeader,
                                refererUrl = candidate.refererUrl,
                                shouldPause = shouldPauseCheck,
                                isNetworkReady = isNetReadyCheck,
                                videoId = video.id,
                            ) { loaded, total, speed ->
                                val effectiveTotal = if (total > 0L) total else candidate.primaryExpectedBytes
                                val frac = if (effectiveTotal > 0L) {
                                    (0.05f + (loaded.toFloat() / effectiveTotal.toFloat()) * 0.87f).coerceIn(0.05f, 0.92f)
                                } else {
                                    estimateUnknownProgress(loaded)
                                }
                                updateSlot(
                                    ActiveDownloadProgress(
                                        videoId = video.id,
                                        title = effectiveTitle,
                                        qualityLabel = quality.badge,
                                        progress = frac,
                                        percent = (frac * 100f).roundToInt().coerceIn(5, 92),
                                        downloadedBytes = loaded,
                                        totalBytes = effectiveTotal.coerceAtLeast(0L),
                                        speedBytesPerSec = speed,
                                        statusText = "Downloading HD Song...",
                                        isAudioOnly = true,
                                        youtubeUrl = video.youtubeUrl,
                                        youtubeVideoId = effectiveMediaId,
                                        thumbnailUrl = effectiveThumbUrl,
                                        channelName = effectiveChannelName,
                                        durationText = effectiveDurationText,
                                        qualityOrdinal = quality.ordinal,
                                    ),
                                    expectedRunId = myRunId,
                                )
                            }
                            if (outcome is StreamTransferOutcome.Paused) {
                                pausedOutcome = outcome
                                break
                            }
                            if (outcome is StreamTransferOutcome.Success && muxedTmp.length() > 4096L) {
                                val audioOutTmp = File(videoFolder, "audio_only.m4a.part")
                                val extractRes = extractAudioTrackToM4a(muxedTmp, audioOutTmp)
                                if (extractRes.isSuccess && audioOutTmp.length() > 2048L) {
                                    if (candidateTargetFile.exists()) candidateTargetFile.delete()
                                    mediaOk = audioOutTmp.renameTo(candidateTargetFile) && candidateTargetFile.length() > 2048L
                                    if (mediaOk) {
                                        activeMediaFile = candidateTargetFile
                                        exportedAudioWebm = false
                                        exportedAudioMp3 = false
                                    }
                                } else {
                                    lastFailureMessage = extractRes.exceptionOrNull()?.localizedMessage
                                        ?: "Could not extract audio track."
                                }
                                audioOutTmp.delete()
                            } else if (outcome is StreamTransferOutcome.Failure) {
                                lastFailureMessage = outcome.reason
                            }
                            muxedTmp.delete()
                            if (mediaOk) break
                        } else {
                            val tmpFile = File(videoFolder, "$candidateFileName.part")
                            val outcome = downloadStreamWithRangeResume(
                                sourceUrl = candidate.primaryUrl,
                                targetFile = tmpFile,
                                userAgent = candidate.userAgent,
                                expectedSizeHint = candidate.primaryExpectedBytes,
                                cookiesHeader = candidate.cookiesHeader,
                                refererUrl = candidate.refererUrl,
                                shouldPause = shouldPauseCheck,
                                isNetworkReady = isNetReadyCheck,
                                videoId = video.id,
                            ) { loaded, total, speed ->
                                val effectiveTotal = if (total > 0L) total else candidate.primaryExpectedBytes
                                val frac = if (effectiveTotal > 0L) {
                                    (0.05f + (loaded.toFloat() / effectiveTotal.toFloat()) * 0.91f).coerceIn(0.05f, 0.96f)
                                } else {
                                    estimateUnknownProgress(loaded)
                                }
                                updateSlot(
                                    ActiveDownloadProgress(
                                        videoId = video.id,
                                        title = effectiveTitle,
                                        qualityLabel = quality.badge,
                                        progress = frac,
                                        percent = (frac * 100f).roundToInt().coerceIn(5, 96),
                                        downloadedBytes = loaded,
                                        totalBytes = effectiveTotal.coerceAtLeast(0L),
                                        speedBytesPerSec = speed,
                                        statusText = if (quality.audioOnly) "Downloading HD Song..." else "Downloading...",
                                        isAudioOnly = quality.audioOnly,
                                        youtubeUrl = video.youtubeUrl,
                                        youtubeVideoId = effectiveMediaId,
                                        thumbnailUrl = effectiveThumbUrl,
                                        channelName = effectiveChannelName,
                                        durationText = effectiveDurationText,
                                        qualityOrdinal = quality.ordinal,
                                    ),
                                    expectedRunId = myRunId,
                                )
                            }
                            if (outcome is StreamTransferOutcome.Paused) {
                                pausedOutcome = outcome
                                break
                            }
                            if (outcome is StreamTransferOutcome.Success && tmpFile.exists() && tmpFile.length() > 2048L) {
                                if (candidateTargetFile.exists()) candidateTargetFile.delete()
                                mediaOk = tmpFile.renameTo(candidateTargetFile) && candidateTargetFile.length() > 2048L
                                if (mediaOk) {
                                    activeMediaFile = candidateTargetFile
                                    exportedAudioWebm = candidate.isWebmAudio
                                    exportedAudioMp3 = candidate.isMp3Audio
                                    exportedVideoWebm = candidate.isWebmVideo
                                    resolvedActualHeight = candidate.actualHeight
                                } else {
                                    lastFailureMessage = "Could not move downloaded file into place."
                                }
                            } else {
                                if (outcome is StreamTransferOutcome.Failure) {
                                    lastFailureMessage = outcome.reason
                                }
                                tmpFile.delete()
                                File(videoFolder, "${tmpFile.name}.sig").delete()
                            }
                            if (mediaOk) break
                        }
                    }
                    if (mediaOk || pausedOutcome != null) break
                }
                thumbJob.await()
                metaJob.await()
                mediaOk
            }

            if (pausedOutcome != null || shouldPauseCheck()) {
                val msg = if (video.id in userPausedIds) {
                    "Paused"
                } else {
                    "Paused • Waiting for internet"
                }
                terminalFailureReason = msg
                return@withContext Result.failure(IllegalStateException(msg))
            }

            if (!downloadedMediaSuccess || !activeMediaFile.exists() || activeMediaFile.length() <= 2048L) {
                val errMsg = lastRestrictionMessage
                    ?: lastFailureMessage
                    ?: "Could not download this video stream. Try 1080p/720p HD or HD Audio."
                terminalFailureReason = errMsg
                return@withContext Result.failure(IllegalStateException(errMsg))
            }

            val honestQualityBadge = resolveHonestQualityBadge(quality, resolvedActualHeight)
            val exportedFileSize = activeMediaFile.length()
            updateSlot(
                ActiveDownloadProgress(
                    videoId = video.id,
                    title = effectiveTitle,
                    qualityLabel = honestQualityBadge,
                    progress = 0.98f,
                    percent = 98,
                    downloadedBytes = exportedFileSize,
                    totalBytes = exportedFileSize,
                    speedBytesPerSec = 0L,
                    statusText = "Saving to Storage...",
                    isAudioOnly = quality.audioOnly,
                    youtubeUrl = video.youtubeUrl,
                    youtubeVideoId = effectiveMediaId,
                    thumbnailUrl = effectiveThumbUrl,
                    channelName = effectiveChannelName,
                    durationText = effectiveDurationText,
                    qualityOrdinal = quality.ordinal,
                ),
                expectedRunId = myRunId,
            )

            val (publicUri, storageLabel, storedLocalPath) = saveToPublicStorage(
                sourceFile = activeMediaFile,
                rawTitle = effectiveTitle,
                audioOnly = quality.audioOnly,
                isWebmAudio = exportedAudioWebm,
                isMp3Audio = exportedAudioMp3,
                isWebmVideo = exportedVideoWebm,
                previousPublicUri = previousPublicUri,
            )

            // Clean any remaining temp/part or obsolete media files inside videoFolder
            videoFolder.listFiles()?.forEach { leftover ->
                if (leftover.isFile &&
                    leftover.name != "thumb.jpg" &&
                    leftover.name != "metadata.json" &&
                    leftover.absolutePath != storedLocalPath
                ) {
                    leftover.delete()
                }
            }

            val totalBytes = exportedFileSize + (if (thumbFile.exists()) thumbFile.length() else 0L)

            val validThumbPath = if (thumbFile.exists()) thumbFile.absolutePath else ""
            val validLocalVideo = storedLocalPath.isNotBlank() &&
                File(storedLocalPath).let { it.exists() && it.length() > 1024L }
            val hasVideoReady = validLocalVideo || (publicUri.startsWith("content://") && totalBytes > 1024L)

            val item = DownloadedVideoItem(
                videoId = effectiveItemId,
                youtubeVideoId = effectiveMediaId,
                youtubeUrl = video.youtubeUrl,
                title = effectiveTitle,
                channelName = effectiveChannelName,
                channelId = video.channelId,
                durationText = effectiveDurationText,
                qualityLabel = honestQualityBadge,
                sizeBytes = totalBytes,
                folderPath = videoFolder.absolutePath,
                localThumbPath = validThumbPath,
                localVideoPath = storedLocalPath,
                publicUriString = publicUri,
                storageLabel = storageLabel,
                downloadedAtMillis = System.currentTimeMillis(),
                hasLocalVideoFile = hasVideoReady,
                hasLocalThumbFile = validThumbPath.isNotBlank(),
            )

            writeMetadataFile(File(videoFolder, "metadata.json"), item)
            refreshDownloads()

            succeeded = true
            updateSlot(
                ActiveDownloadProgress(
                    videoId = video.id,
                    title = effectiveTitle,
                    qualityLabel = honestQualityBadge,
                    progress = 1.0f,
                    percent = 100,
                    downloadedBytes = exportedFileSize,
                    totalBytes = exportedFileSize,
                    speedBytesPerSec = 0L,
                    statusText = "100% Complete • $storageLabel",
                    isCompleted = true,
                    isAudioOnly = quality.audioOnly,
                    youtubeUrl = video.youtubeUrl,
                    youtubeVideoId = effectiveMediaId,
                    thumbnailUrl = effectiveThumbUrl,
                    channelName = effectiveChannelName,
                    durationText = effectiveDurationText,
                    qualityOrdinal = quality.ordinal,
                ),
                expectedRunId = myRunId,
            )
            cleanupScope.launch {
                delay(2400L)
                removeSlot(video.id)
            }

            Result.success(item)
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (video.id in userPausedIds || !hasWorkingInternet()) {
                val pausedMsg = if (video.id in userPausedIds) "Paused" else "Paused • Waiting for internet"
                terminalFailureReason = pausedMsg
                Result.failure(IllegalStateException(pausedMsg))
            } else {
                throw e
            }
        } catch (e: Exception) {
            terminalFailureReason = e.localizedMessage ?: "Download failed."
            Result.failure(e)
        } finally {
            if (currentJob != null) {
                activeJobs.remove(video.id, currentJob)
            } else {
                activeJobs.remove(video.id)
            }
            val stillCurrentRun = activeRunIds.remove(video.id, myRunId)
            if (!stillCurrentRun) {
                // Superseded by pauseDownload, resumeDownload, or dismissSlot: preserve active state cleanly.
            } else if (succeeded) {
                synchronized(stateLock) {
                    userPausedIds.remove(video.id)
                    pendingTasks.remove(video.id)
                    savePendingDownloadsLocked()
                }
            } else if (pausedOutcome != null || video.id in userPausedIds || !hasWorkingInternet()) {
                val pausedByUser = video.id in userPausedIds
                val pausedByNet = !pausedByUser
                synchronized(stateLock) {
                    val prev = activeMap[video.id]
                    if (prev != null && !prev.isCompleted) {
                        val updated = prev.copy(
                            isPaused = true,
                            pausedByNetwork = pausedByNet,
                            isFailed = false,
                            errorMessage = null,
                            speedBytesPerSec = 0L,
                            statusText = if (pausedByUser) "Paused" else "Paused • Waiting for internet",
                        )
                        activeMap[video.id] = updated
                        pendingTasks[video.id]?.let { existingTask ->
                            pendingTasks[video.id] = existingTask.copy(
                                isPaused = true,
                                pausedByNetwork = pausedByNet,
                                downloadedBytes = updated.downloadedBytes,
                                totalBytes = updated.totalBytes,
                                progress = updated.progress,
                            )
                        }
                        savePendingDownloadsLocked()
                        publishActiveFlowsLocked()
                    }
                }
            } else {
                val errMsg = terminalFailureReason ?: "Download failed. Tap Play to retry."
                val prev = synchronized(stateLock) {
                    val existingSlot = activeMap[video.id]
                    pendingTasks[video.id]?.let { existingTask ->
                        pendingTasks[video.id] = existingTask.copy(isPaused = true, pausedByNetwork = false)
                    }
                    savePendingDownloadsLocked()
                    existingSlot
                }
                updateSlot(
                    ActiveDownloadProgress(
                        videoId = video.id,
                        title = effectiveTitleFallback(prev?.title, video.title),
                        qualityLabel = quality.badge,
                        progress = (prev?.progress ?: 0.05f).coerceAtLeast(0.05f),
                        percent = (prev?.percent ?: 5).coerceAtLeast(5),
                        downloadedBytes = prev?.downloadedBytes ?: 0L,
                        totalBytes = prev?.totalBytes ?: 0L,
                        speedBytesPerSec = 0L,
                        statusText = errMsg,
                        isCompleted = false,
                        isAudioOnly = quality.audioOnly,
                        isFailed = true,
                        errorMessage = errMsg,
                        youtubeUrl = prev?.youtubeUrl.orEmpty().ifBlank { video.youtubeUrl },
                        youtubeVideoId = prev?.youtubeVideoId.orEmpty().ifBlank { effectiveMediaId },
                        thumbnailUrl = prev?.thumbnailUrl.orEmpty().ifBlank { video.thumbnailUrl },
                        channelName = prev?.channelName.orEmpty().ifBlank { video.channelName },
                        durationText = prev?.durationText.orEmpty().ifBlank { video.durationText },
                        qualityOrdinal = quality.ordinal,
                    )
                )
            }
        }
    }

    suspend fun downloadDirectCapturedMedia(
        streamUrl: String,
        title: String,
        sourcePageUrl: String = "",
        audioOnly: Boolean = false,
        cookiesHeader: String? = null,
        userAgent: String? = null,
        refererUrl: String? = null,
    ): Result<DownloadedVideoItem> = withContext(Dispatchers.IO) {
        if (!hasWorkingInternet()) {
            return@withContext Result.failure(IllegalStateException("No working internet connection for downloading."))
        }
        val cleanStreamUrl = streamUrl.trim()
        if (!cleanStreamUrl.startsWith("http", ignoreCase = true)) {
            return@withContext Result.failure(IllegalStateException("Invalid media stream URL captured."))
        }

        val canonicalOrigin = sourcePageUrl.trim().takeIf { SocialMediaLinkHelper.isValidHttpUrl(it) }
            ?: cleanStreamUrl
        val resolvedYt = YouTubeLinkParser.parse(canonicalOrigin)
        val platform = SocialMediaLinkHelper.detectPlatformLabel(canonicalOrigin)
        val safeMediaId = resolvedYt?.videoId
            ?: SocialMediaLinkHelper.buildSafeMediaId(canonicalOrigin)
        val existingDup = findExistingDownload(
            videoId = safeMediaId,
            youtubeVideoId = safeMediaId,
            youtubeUrl = canonicalOrigin,
        )
        val effectiveItemId = existingDup?.videoId?.takeIf { it.isNotBlank() }
            ?: "web_${safeMediaId}"
        val previousPublicUri = existingDup?.publicUriString.orEmpty()

        val reservationError: String? = synchronized(stateLock) {
            val existing = activeMap[effectiveItemId]
            when {
                existing != null && !existing.isCompleted && !existing.isFailed -> "This item is already downloading."
                activeMap.values.count { !it.isCompleted && !it.isFailed } >= MAX_CONCURRENT_DOWNLOADS ->
                    "Up to $MAX_CONCURRENT_DOWNLOADS songs/videos can download together. Wait for 1 to finish."
                else -> {
                    activeMap[effectiveItemId] = ActiveDownloadProgress(
                        videoId = effectiveItemId,
                        title = title.ifBlank { "$platform Video" },
                        qualityLabel = if (audioOnly) "HD Audio" else "Web MP4",
                        progress = 0.04f,
                        percent = 4,
                        statusText = "Downloading from Website Setup...",
                        isAudioOnly = audioOnly,
                    )
                    val list = activeMap.values.toList()
                    _activeDownloadsFlow.value = list
                    _activeDownloadFlow.value = list.firstOrNull { !it.isCompleted && !it.isFailed } ?: list.firstOrNull()
                    null
                }
            }
        }
        if (reservationError != null) {
            return@withContext Result.failure(IllegalStateException(reservationError))
        }

        val safeFolderId = effectiveItemId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.ifBlank { "web_dl" }
        if (!downloadsRoot.exists()) downloadsRoot.mkdirs()
        val videoFolder = File(downloadsRoot, safeFolderId).apply { if (!exists()) mkdirs() }
        val lowerPath = cleanStreamUrl.substringBefore('?').substringBefore('#').lowercase()
        val isMp3 = audioOnly && lowerPath.endsWith(".mp3")
        val isWebmAudio = audioOnly && lowerPath.endsWith(".webm")
        val isWebmVideo = !audioOnly && lowerPath.endsWith(".webm")
        val ext = when {
            isMp3 -> "mp3"
            isWebmAudio -> "webm"
            audioOnly -> "m4a"
            isWebmVideo -> "webm"
            else -> "mp4"
        }
        val targetFile = File(videoFolder, if (audioOnly) "audio.$ext" else "video.$ext")
        val partFile = File(videoFolder, "${targetFile.name}.part")
        val thumbFile = File(videoFolder, "thumb.jpg")
        var succeeded = false
        var terminalFailureReason: String? = null

        return@withContext try {
            videoFolder.listFiles()?.forEach { old ->
                if (old.isFile && old.name != "thumb.jpg" && old.name != "metadata.json") {
                    old.delete()
                }
            }

            var effectiveTitle = title.trim().ifBlank { "$platform Video" }
            var effectiveChannelName = "$platform Creator"
            var effectiveDurationText = ""
            var effectiveThumbUrl = resolvedYt?.thumbnailUrl.orEmpty()

            if (sourcePageUrl.isNotBlank()) {
                withTimeoutOrNull(2500L) {
                    YouTubeMetadataFetcher.fetchDownloadMetadata(sourcePageUrl, VideoType.VIDEO)
                }?.let { meta ->
                    if (meta.title.isNotBlank() && effectiveTitle == "$platform Video") {
                        effectiveTitle = meta.title
                    }
                    if (meta.authorName.isNotBlank()) effectiveChannelName = meta.authorName
                    if (meta.durationText.isNotBlank()) effectiveDurationText = meta.durationText
                    if (meta.thumbnailUrl.isNotBlank()) effectiveThumbUrl = meta.thumbnailUrl
                }
            }
            if (effectiveThumbUrl.startsWith("http")) {
                runCatching {
                    downloadStreamWithRangeResume(
                        sourceUrl = effectiveThumbUrl,
                        targetFile = thumbFile,
                        userAgent = MOBILE_WEB_UA,
                        expectedSizeHint = -1L,
                        onProgress = null,
                    )
                }
            }

            val transfer = downloadStreamWithRangeResume(
                sourceUrl = cleanStreamUrl,
                targetFile = partFile,
                userAgent = userAgent?.takeIf { it.isNotBlank() } ?: DESKTOP_CHROME_UA,
                expectedSizeHint = -1L,
                cookiesHeader = cookiesHeader?.takeIf { it.isNotBlank() },
                refererUrl = refererUrl?.takeIf { it.isNotBlank() }
                    ?: originForUrl(sourcePageUrl).takeIf { it.isNotBlank() }?.let { "$it/" }
                    ?: originForUrl(cleanStreamUrl).takeIf { it.isNotBlank() }?.let { "$it/" },
            ) { loaded, total, speed ->
                val frac = if (total > 0L) {
                    (0.05f + (loaded.toFloat() / total.toFloat()) * 0.91f).coerceIn(0.05f, 0.96f)
                } else {
                    estimateUnknownProgress(loaded)
                }
                updateSlot(
                    ActiveDownloadProgress(
                        videoId = effectiveItemId,
                        title = effectiveTitle,
                        qualityLabel = if (audioOnly) "HD Audio" else "Web MP4",
                        progress = frac,
                        percent = (frac * 100f).roundToInt().coerceIn(5, 96),
                        downloadedBytes = loaded,
                        totalBytes = total.coerceAtLeast(0L),
                        speedBytesPerSec = speed,
                        statusText = "Downloading via Website Setup...",
                        isAudioOnly = audioOnly,
                    )
                )
            }

            if (transfer !is StreamTransferOutcome.Success || !partFile.exists() || partFile.length() <= 2048L) {
                val reason = (transfer as? StreamTransferOutcome.Failure)?.reason
                    ?: "Website download failed or empty stream."
                terminalFailureReason = reason
                partFile.delete()
                return@withContext Result.failure(IllegalStateException(reason))
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile) || targetFile.length() <= 2048L) {
                terminalFailureReason = "Could not save captured media file."
                partFile.delete()
                return@withContext Result.failure(IllegalStateException(terminalFailureReason))
            }

            val exportedFileSize = targetFile.length()
            val (publicUri, storageLabel, storedLocalPath) = saveToPublicStorage(
                sourceFile = targetFile,
                rawTitle = effectiveTitle,
                audioOnly = audioOnly,
                isWebmAudio = isWebmAudio,
                isMp3Audio = isMp3,
                isWebmVideo = isWebmVideo,
                previousPublicUri = previousPublicUri,
            )

            val totalBytes = exportedFileSize + (if (thumbFile.exists()) thumbFile.length() else 0L)
            val validThumbPath = if (thumbFile.exists()) thumbFile.absolutePath else ""
            val validLocalVideo = storedLocalPath.isNotBlank() &&
                File(storedLocalPath).let { it.exists() && it.length() > 1024L }
            val hasVideoReady = validLocalVideo || (publicUri.startsWith("content://") && totalBytes > 1024L)

            if (effectiveDurationText.isBlank() && targetFile.exists()) {
                val ms = runCatching {
                    val mmr = android.media.MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(targetFile.absolutePath)
                        mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    } finally {
                        runCatching { mmr.release() }
                    }
                }.getOrDefault(0L)
                if (ms >= 1000L) {
                    val totalSecs = ms / 1000L
                    val hrs = totalSecs / 3600L
                    val mins = (totalSecs % 3600L) / 60L
                    val secs = totalSecs % 60L
                    effectiveDurationText = if (hrs > 0L) {
                        String.format(java.util.Locale.US, "%d:%02d:%02d", hrs, mins, secs)
                    } else {
                        String.format(java.util.Locale.US, "%d:%02d", mins, secs)
                    }
                }
            }

            val item = DownloadedVideoItem(
                videoId = effectiveItemId,
                youtubeVideoId = safeMediaId,
                youtubeUrl = canonicalOrigin,
                title = effectiveTitle,
                channelName = effectiveChannelName,
                channelId = "",
                durationText = effectiveDurationText,
                qualityLabel = if (audioOnly) "HD Audio" else "Web MP4",
                sizeBytes = totalBytes,
                folderPath = videoFolder.absolutePath,
                localThumbPath = validThumbPath,
                localVideoPath = storedLocalPath,
                publicUriString = publicUri,
                storageLabel = storageLabel,
                downloadedAtMillis = System.currentTimeMillis(),
                hasLocalVideoFile = hasVideoReady,
                hasLocalThumbFile = validThumbPath.isNotBlank(),
            )

            writeMetadataFile(File(videoFolder, "metadata.json"), item)
            refreshDownloads()
            succeeded = true
            updateSlot(
                ActiveDownloadProgress(
                    videoId = effectiveItemId,
                    title = effectiveTitle,
                    qualityLabel = item.qualityLabel,
                    progress = 1.0f,
                    percent = 100,
                    downloadedBytes = exportedFileSize,
                    totalBytes = exportedFileSize,
                    speedBytesPerSec = 0L,
                    statusText = "100% Complete • $storageLabel",
                    isCompleted = true,
                    isAudioOnly = audioOnly,
                )
            )
            cleanupScope.launch {
                delay(2400L)
                removeSlot(effectiveItemId)
            }
            Result.success(item)
        } catch (e: Exception) {
            terminalFailureReason = e.localizedMessage ?: "Download failed."
            Result.failure(e)
        } finally {
            if (!succeeded) {
                val errMsg = terminalFailureReason ?: "Download failed. Tap to dismiss."
                updateSlot(
                    ActiveDownloadProgress(
                        videoId = effectiveItemId,
                        title = title.ifBlank { "Website Download" },
                        qualityLabel = if (audioOnly) "HD Audio" else "Web MP4",
                        progress = 0.05f,
                        percent = 5,
                        statusText = errMsg,
                        isCompleted = false,
                        isAudioOnly = audioOnly,
                        isFailed = true,
                        errorMessage = errMsg,
                    )
                )
                cleanupScope.launch {
                    delay(6_000L)
                    removeSlotIfFailed(effectiveItemId)
                }
            }
        }
    }

    private fun effectiveTitleFallback(prevTitle: String?, rawTitle: String): String {
        return prevTitle?.takeIf { it.isNotBlank() } ?: rawTitle.ifBlank { "Video Download" }
    }

    fun removeDownload(videoId: String) {
        val item = getDownloadedItem(videoId)
        if (item != null) {
            if (item.publicUriString.startsWith("content://")) {
                runCatching {
                    appContext.contentResolver.delete(item.publicUriString.toUri(), null, null)
                }
            }
            if (item.localVideoPath.isNotBlank()) {
                runCatching { File(item.localVideoPath).delete() }
            }
        }
        val dir = if (item != null) {
            File(item.folderPath)
        } else {
            val safeId = videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
            File(downloadsRoot, safeId)
        }
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        refreshDownloads()
    }

    /**
     * Streams media directly into public MediaStore storage (Android 10+) or external app folder (pre-Q)
     * using a fixed 64KB buffer, removing duplicate private temp copy once verified to avoid 2x disk usage.
     */
    private fun saveToPublicStorage(
        sourceFile: File,
        rawTitle: String,
        audioOnly: Boolean,
        isWebmAudio: Boolean = false,
        isMp3Audio: Boolean = false,
        isWebmVideo: Boolean = false,
        previousPublicUri: String = "",
    ): Triple<String, String, String> {
        val safeName = rawTitle
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
            .take(54)
            .ifBlank { "StreamTube_Media" }
        val ext = when {
            audioOnly && isMp3Audio -> "mp3"
            audioOnly && isWebmAudio -> "webm"
            audioOnly -> "m4a"
            isWebmVideo -> "webm"
            else -> "mp4"
        }
        val mime = when {
            audioOnly && isMp3Audio -> "audio/mpeg"
            audioOnly && isWebmAudio -> "audio/webm"
            audioOnly -> "audio/mp4"
            isWebmVideo -> "video/webm"
            else -> "video/mp4"
        }
        val displayName = "$safeName.$ext"

        if (previousPublicUri.startsWith("content://")) {
            runCatching { appContext.contentResolver.delete(previousPublicUri.toUri(), null, null) }
        } else if (previousPublicUri.isNotBlank()) {
            runCatching { File(previousPublicUri).delete() }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val subFolder = if (audioOnly) {
                "${Environment.DIRECTORY_MUSIC}/StreamTube"
            } else {
                "${Environment.DIRECTORY_MOVIES}/StreamTube"
            }
            val collectionUri = if (audioOnly) {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            val savedUri = exportStreamToMediaStore(
                sourceFile = sourceFile,
                collectionUri = collectionUri,
                displayName = displayName,
                mime = mime,
                relativePath = subFolder,
            )
            if (savedUri != null) {
                sourceFile.delete()
                return Triple(savedUri.toString(), if (audioOnly) "Music/StreamTube" else "Movies/StreamTube", "")
            }

            val downloadsUri = exportStreamToMediaStore(
                sourceFile = sourceFile,
                collectionUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                displayName = displayName,
                mime = mime,
                relativePath = "${Environment.DIRECTORY_DOWNLOADS}/StreamTube",
            )
            if (downloadsUri != null) {
                sourceFile.delete()
                return Triple(downloadsUri.toString(), "Downloads/StreamTube", "")
            }
        }

        // Pre-Q / fallback external app downloads directory (zero broad storage permissions needed)
        val extDir = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "StreamTube").apply {
            if (!exists()) mkdirs()
        }
        val destFile = File(extDir, displayName)
        if (destFile.exists()) destFile.delete()
        val moved = runCatching {
            sourceFile.inputStream().use { input ->
                FileOutputStream(destFile).use { output ->
                    copyStreamBuffered(input, output)
                }
            }
            destFile.exists() && destFile.length() > 1024L
        }.getOrDefault(false)

        if (moved) {
            sourceFile.delete()
            return Triple(destFile.absolutePath, "Downloads/StreamTube", destFile.absolutePath)
        }
        return Triple(sourceFile.absolutePath, "Downloads/StreamTube", sourceFile.absolutePath)
    }

    private fun exportStreamToMediaStore(
        sourceFile: File,
        collectionUri: Uri,
        displayName: String,
        mime: String,
        relativePath: String,
    ): Uri? {
        val resolver = appContext.contentResolver
        return runCatching {
            // Remove existing entry owned by StreamTube with the same name & folder to avoid (1), (2) duplicates
            runCatching {
                val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                resolver.delete(collectionUri, selection, arrayOf(displayName, "$relativePath%"))
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collectionUri, values) ?: return@runCatching null
            val wroteOk = resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> copyStreamBuffered(input, out) }
                true
            } ?: false
            if (!wroteOk) {
                runCatching { resolver.delete(uri, null, null) }
                return@runCatching null
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        }.getOrNull()
    }

    private fun copyStreamBuffered(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    private fun muxVideoAndAudio(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        isWebmContainer: Boolean = false,
    ): Result<Unit> {
        var muxer: MediaMuxer? = null
        var muxStarted = false
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        return try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val format = videoExtractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoFormat = format
                    break
                }
            }

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val format = audioExtractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }

            if (videoTrackIndex < 0 || audioTrackIndex < 0 || videoFormat == null || audioFormat == null) {
                return Result.failure(IllegalStateException("Missing audio or video track for HD muxing."))
            }

            videoExtractor.selectTrack(videoTrackIndex)
            audioExtractor.selectTrack(audioTrackIndex)

            if (outputFile.exists()) outputFile.delete()
            outputFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val outputFmt = if (isWebmContainer) {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
            } else {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }
            muxer = MediaMuxer(outputFile.absolutePath, outputFmt)
            val muxVideoTrack = muxer.addTrack(videoFormat)
            val muxAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()
            muxStarted = true

            val maxInput = maxOf(
                if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0,
                if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0,
                2 * 1024 * 1024,
            ).coerceAtMost(8 * 1024 * 1024)
            var buffer = ByteBuffer.allocate(maxInput)
            val bufferInfo = MediaCodec.BufferInfo()

            var lastVideoPts = -1L
            while (true) {
                val flags = videoExtractor.sampleFlags
                val sampleSize = try {
                    buffer.clear()
                    videoExtractor.readSampleData(buffer, 0)
                } catch (e: IllegalArgumentException) {
                    if (buffer.capacity() < 16 * 1024 * 1024) {
                        buffer = ByteBuffer.allocate((buffer.capacity() * 2).coerceAtMost(16 * 1024 * 1024))
                        buffer.clear()
                        videoExtractor.readSampleData(buffer, 0)
                    } else {
                        throw e
                    }
                }
                if (sampleSize < 0) break
                if ((flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    videoExtractor.advance()
                    continue
                }
                val rawPts = videoExtractor.sampleTime
                if (rawPts < 0L) {
                    videoExtractor.advance()
                    continue
                }
                val pts = if (rawPts <= lastVideoPts) lastVideoPts + 1L else rawPts
                lastVideoPts = pts
                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = pts
                bufferInfo.flags = mapExtractorFlagsToCodecFlags(flags)
                muxer.writeSampleData(muxVideoTrack, buffer, bufferInfo)
                videoExtractor.advance()
            }

            var lastAudioPts = -1L
            while (true) {
                val flags = audioExtractor.sampleFlags
                val sampleSize = try {
                    buffer.clear()
                    audioExtractor.readSampleData(buffer, 0)
                } catch (e: IllegalArgumentException) {
                    if (buffer.capacity() < 16 * 1024 * 1024) {
                        buffer = ByteBuffer.allocate((buffer.capacity() * 2).coerceAtMost(16 * 1024 * 1024))
                        buffer.clear()
                        audioExtractor.readSampleData(buffer, 0)
                    } else {
                        throw e
                    }
                }
                if (sampleSize < 0) break
                if ((flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    audioExtractor.advance()
                    continue
                }
                val rawPts = audioExtractor.sampleTime
                if (rawPts < 0L) {
                    audioExtractor.advance()
                    continue
                }
                val pts = if (rawPts <= lastAudioPts) lastAudioPts + 1L else rawPts
                lastAudioPts = pts
                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = pts
                bufferInfo.flags = mapExtractorFlagsToCodecFlags(flags)
                muxer.writeSampleData(muxAudioTrack, buffer, bufferInfo)
                audioExtractor.advance()
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("HD muxing error: ${e.localizedMessage ?: "codec mismatch"}", e))
        } finally {
            if (muxStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun extractAudioTrackToM4a(sourceVideoFile: File, outputAudioFile: File): Result<Unit> {
        var muxer: MediaMuxer? = null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(sourceVideoFile.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) {
                return Result.failure(IllegalStateException("No audio track found in stream."))
            }
            extractor.selectTrack(audioTrackIndex)
            if (outputAudioFile.exists()) outputAudioFile.delete()
            muxer = MediaMuxer(outputAudioFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrack = muxer.addTrack(audioFormat)
            muxer.start()

            var buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var lastPts = -1L
            while (true) {
                val flags = extractor.sampleFlags
                val sampleSize = try {
                    buffer.clear()
                    extractor.readSampleData(buffer, 0)
                } catch (e: IllegalArgumentException) {
                    if (buffer.capacity() < 8 * 1024 * 1024) {
                        buffer = ByteBuffer.allocate((buffer.capacity() * 2).coerceAtMost(8 * 1024 * 1024))
                        buffer.clear()
                        extractor.readSampleData(buffer, 0)
                    } else {
                        throw e
                    }
                }
                if (sampleSize < 0) break
                if ((flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    extractor.advance()
                    continue
                }
                val rawPts = extractor.sampleTime
                if (rawPts < 0L) {
                    extractor.advance()
                    continue
                }
                val pts = if (rawPts <= lastPts) lastPts + 1L else rawPts
                lastPts = pts
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = pts
                info.flags = mapExtractorFlagsToCodecFlags(flags)
                muxer.writeSampleData(muxTrack, buffer, info)
                extractor.advance()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun mapExtractorFlagsToCodecFlags(sampleFlags: Int): Int {
        var codecFlags = 0
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            (sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0
        ) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return codecFlags
    }

    private fun fetchVisitorData(): String? {
        val now = System.currentTimeMillis()
        cachedVisitorData?.takeIf { now - visitorDataFetchedAtMs < 15 * 60 * 1000L }?.let { return it }
        val fetched = runCatching {
            val url = URL("https://www.youtube.com/sw.js_data")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = PLAYER_JSON_READ_TIMEOUT_MS
                setRequestProperty("User-Agent", MOBILE_WEB_UA)
                setRequestProperty("Accept", "application/json, text/plain, */*")
            }
            try {
                val headerVisitor = conn.getHeaderField("X-Goog-Visitor-Id")?.takeIf { it.isNotBlank() }
                if (headerVisitor != null) return@runCatching headerVisitor
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    Regex("\"(Cg[A-Za-z0-9_\\-%=]{12,80})\"").find(body)?.groupValues?.getOrNull(1)
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
        if (!fetched.isNullOrBlank()) {
            cachedVisitorData = fetched
            visitorDataFetchedAtMs = now
        }
        return fetched
    }

    private fun streamCandidatesSequence(
        youtubeVideoId: String,
        maxHeight: Int,
        audioOnly: Boolean,
    ): Sequence<ClientResolutionOutcome> = sequence {
        val seenUrls = HashSet<String>()
        val visitorData = fetchVisitorData()
        val visitorJsonLine = visitorData?.let { "\"visitorData\": \"$it\"," }.orEmpty()

        val vrProfile = YouTubeClientProfile(
            name = "ANDROID_VR",
            clientIdHeader = "28",
            clientVersion = "1.62.27",
            userAgent = ANDROID_VR_UA,
        ) { id ->
            """
            {
              "videoId": "$id",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "ANDROID_VR",
                  "clientVersion": "1.62.27",
                  "deviceMake": "Oculus",
                  "deviceModel": "Quest 3",
                  "osName": "Android",
                  "osVersion": "12L",
                  "androidSdkVersion": 32,
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
            """.trimIndent()
        }

        val androidMusicProfile = YouTubeClientProfile(
            name = "ANDROID_MUSIC",
            clientIdHeader = "21",
            clientVersion = "7.29.52",
            userAgent = ANDROID_MUSIC_UA,
        ) { id ->
            """
            {
              "videoId": "$id",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "ANDROID_MUSIC",
                  "clientVersion": "7.29.52",
                  "androidSdkVersion": 34,
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
            """.trimIndent()
        }

        val iosProfile = YouTubeClientProfile(
            name = "IOS",
            clientIdHeader = "5",
            clientVersion = "20.10.4",
            userAgent = IOS_UA,
        ) { id ->
            """
            {
              "videoId": "$id",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "IOS",
                  "clientVersion": "20.10.4",
                  "deviceMake": "Apple",
                  "deviceModel": "iPhone16,2",
                  "osName": "iPhone",
                  "osVersion": "18.3.1.22D72",
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
            """.trimIndent()
        }

        val androidProfile = YouTubeClientProfile(
            name = "ANDROID",
            clientIdHeader = "3",
            clientVersion = "20.10.38",
            userAgent = ANDROID_UA,
        ) { id ->
            """
            {
              "videoId": "$id",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "ANDROID",
                  "clientVersion": "20.10.38",
                  "androidSdkVersion": 34,
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
            """.trimIndent()
        }

        val tvHtml5Profile = YouTubeClientProfile(
            name = "TVHTML5",
            clientIdHeader = "7",
            clientVersion = "7.20250312.16.00",
            userAgent = TV_EMBED_UA,
        ) { id ->
            """
            {
              "videoId": "$id",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "TVHTML5",
                  "clientVersion": "7.20250312.16.00",
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
            """.trimIndent()
        }

        val tvEmbeddedProfile = YouTubeClientProfile(
            name = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientIdHeader = "85",
            clientVersion = "2.0",
            userAgent = TV_EMBED_UA,
        ) { id ->
            """
            {
              "videoId": "$id",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                  "clientVersion": "2.0",
                  "hl": "en",
                  "gl": "US"
                },
                "thirdParty": {
                  "embedUrl": "https://www.youtube.com/"
                }
              }
            }
            """.trimIndent()
        }

        val mwebProfile = YouTubeClientProfile(
            name = "MWEB",
            clientIdHeader = "2",
            clientVersion = "2.20250312.01.00",
            userAgent = MOBILE_WEB_UA,
        ) { id ->
            """
            {
              "videoId": "$id",
              "racyCheckOk": true,
              "contentCheckOk": true,
              "context": {
                "client": {
                  $visitorJsonLine
                  "clientName": "MWEB",
                  "clientVersion": "2.20250312.01.00",
                  "hl": "en",
                  "gl": "US"
                }
              }
            }
            """.trimIndent()
        }

        val clients = if (audioOnly) {
            listOf(vrProfile, iosProfile, androidMusicProfile, androidProfile, mwebProfile, tvHtml5Profile, tvEmbeddedProfile)
        } else {
            listOf(vrProfile, androidProfile, iosProfile, mwebProfile, tvHtml5Profile, tvEmbeddedProfile)
        }

        for (profile in clients) {
            val json = fetchPlayerJson(profile, profile.payloadBuilder(youtubeVideoId), visitorData) ?: continue
            val resolution = resolveClientCandidates(json, maxHeight, audioOnly, profile.userAgent)
            val fresh = resolution.candidates.filter {
                seenUrls.add("${it.primaryUrl}|${it.secondaryAudioUrl}|${it.requiresAudioExtraction}|${it.isWebmAudio}")
            }
            if (fresh.isNotEmpty() || resolution.restrictionMessage != null) {
                yield(ClientResolutionOutcome(candidates = fresh, restrictionMessage = resolution.restrictionMessage))
            }
        }

        val htmlOutcome = runCatching {
            val watchUrl = URL("https://www.youtube.com/watch?v=$youtubeVideoId")
            val conn = (watchUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = PLAYER_JSON_READ_TIMEOUT_MS
                setRequestProperty("User-Agent", MOBILE_WEB_UA)
            }
            val html = try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
            val marker = "ytInitialPlayerResponse = "
            val start = html?.indexOf(marker) ?: -1
            if (html != null && start >= 0) {
                val jsonStart = html.indexOf('{', start)
                val endMarker = html.indexOf(";</script>", jsonStart)
                if (jsonStart >= 0 && endMarker > jsonStart) {
                    val jsonObj = JSONObject(html.substring(jsonStart, endMarker))
                    resolveClientCandidates(jsonObj, maxHeight, audioOnly, MOBILE_WEB_UA)
                } else {
                    null
                }
            } else {
                null
            }
        }.getOrNull()
        if (htmlOutcome != null) {
            val fresh = htmlOutcome.candidates.filter {
                seenUrls.add("${it.primaryUrl}|${it.secondaryAudioUrl}|${it.requiresAudioExtraction}|${it.isWebmAudio}")
            }
            if (fresh.isNotEmpty() || htmlOutcome.restrictionMessage != null) {
                yield(ClientResolutionOutcome(candidates = fresh, restrictionMessage = htmlOutcome.restrictionMessage))
            }
        }

        // Third-party open Piped / Invidious public fallbacks if direct InnerTube is geo/403 blocked
        val mirrorOutcome = fetchYouTubeMirrorFallback(youtubeVideoId, maxHeight, audioOnly)
        if (mirrorOutcome != null) {
            val fresh = mirrorOutcome.candidates.filter {
                seenUrls.add("${it.primaryUrl}|${it.secondaryAudioUrl}|${it.requiresAudioExtraction}|${it.isWebmAudio}")
            }
            if (fresh.isNotEmpty()) {
                yield(ClientResolutionOutcome(candidates = fresh))
            }
        }
    }

    private fun fetchYouTubeMirrorFallback(
        youtubeVideoId: String,
        maxHeight: Int,
        audioOnly: Boolean,
    ): ClientResolutionOutcome? {
        val pipedInstances = listOf(
            "https://pipedapi.kavin.rocks",
            "https://api.piped.private.coffee",
        )
        for (base in pipedInstances) {
            val raw = fetchJsonText(
                urlString = "$base/streams/$youtubeVideoId",
                userAgent = DESKTOP_CHROME_UA,
                connectTimeoutOverrideMs = 3_500,
                readTimeoutOverrideMs = 4_500,
            ) ?: continue
            val parsed = Companion.parsePipedStreamsJson(raw, maxHeight, audioOnly, DESKTOP_CHROME_UA)
            if (parsed.candidates.isNotEmpty()) return parsed
        }
        val invidiousInstances = listOf(
            "https://inv.nadeko.net",
            "https://invidious.nerdvpn.de",
        )
        for (base in invidiousInstances) {
            val raw = fetchJsonText(
                urlString = "$base/api/v1/videos/$youtubeVideoId",
                userAgent = DESKTOP_CHROME_UA,
                connectTimeoutOverrideMs = 3_500,
                readTimeoutOverrideMs = 4_500,
            ) ?: continue
            val parsed = Companion.parseInvidiousVideoJson(raw, maxHeight, audioOnly, DESKTOP_CHROME_UA)
            if (parsed.candidates.isNotEmpty()) return parsed
        }
        return null
    }

    private data class HtmlFetchResult(
        val body: String,
        val cookiesHeader: String,
        val finalUrl: String,
    )

    private fun fetchHtmlWithCookies(
        urlString: String,
        userAgent: String,
        initialCookies: String? = null,
        referer: String? = null,
        maxBytes: Int = 2_500_000,
    ): HtmlFetchResult? {
        return runCatching {
            val cookieJar = LinkedHashMap<String, String>()
            if (!initialCookies.isNullOrBlank()) {
                initialCookies.split(';').forEach { pair ->
                    val eq = pair.indexOf('=')
                    if (eq > 0) {
                        cookieJar[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
                    }
                }
            }
            var current = urlString
            repeat(6) {
                val origin = originForUrl(current)
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = PLAYER_JSON_READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", userAgent)
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                    if (isBrowserUserAgent(userAgent)) {
                        setRequestProperty("Sec-Fetch-Dest", "document")
                        setRequestProperty("Sec-Fetch-Mode", "navigate")
                        setRequestProperty("Sec-Fetch-Site", "none")
                        setRequestProperty("Upgrade-Insecure-Requests", "1")
                    }
                    val ref = referer ?: if (origin.isNotBlank()) "$origin/" else ""
                    if (ref.isNotBlank()) setRequestProperty("Referer", ref)
                    if (cookieJar.isNotEmpty()) {
                        setRequestProperty("Cookie", cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" })
                    }
                }
                try {
                    conn.headerFields?.forEach { (key, values) ->
                        if (key.equals("Set-Cookie", ignoreCase = true)) {
                            values.forEach { rawCookie ->
                                val nv = rawCookie.substringBefore(';').trim()
                                val eq = nv.indexOf('=')
                                if (eq > 0) {
                                    cookieJar[nv.substring(0, eq).trim()] = nv.substring(eq + 1).trim()
                                }
                            }
                        }
                    }
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location")?.trim()
                        if (!loc.isNullOrBlank()) {
                            val lowerLoc = loc.lowercase()
                            val isHttpTarget = lowerLoc.startsWith("https://") ||
                                lowerLoc.startsWith("http://") ||
                                loc.startsWith("/") ||
                                !loc.contains("://")
                            if (!isHttpTarget) {
                                val mergedCookies = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" }
                                return@runCatching HtmlFetchResult(body = "", cookiesHeader = mergedCookies, finalUrl = current)
                            }
                            current = if (lowerLoc.startsWith("http")) loc else URL(URL(current), loc).toString()
                            current = YouTubeMetadataFetcher.unwrapLoginNextUrl(current)
                        } else {
                            return@runCatching null
                        }
                    } else if (code in 200..299) {
                        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                            val buffer = CharArray(8192)
                            val sb = StringBuilder()
                            while (sb.length < maxBytes) {
                                val read = reader.read(buffer)
                                if (read <= 0) break
                                sb.append(buffer, 0, read)
                            }
                            sb.toString()
                        }
                        val mergedCookies = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" }
                        return@runCatching HtmlFetchResult(body = body, cookiesHeader = mergedCookies, finalUrl = current)
                    } else {
                        return@runCatching null
                    }
                } finally {
                    conn.disconnect()
                }
            }
            null
        }.getOrNull()
    }

    private fun fetchJsonText(
        urlString: String,
        method: String = "GET",
        formBody: String? = null,
        referer: String? = null,
        origin: String? = null,
        userAgent: String = DESKTOP_CHROME_UA,
        extraHeaders: Map<String, String> = emptyMap(),
        cookiesHeader: String? = null,
        contentType: String = "application/x-www-form-urlencoded; charset=UTF-8",
        connectTimeoutOverrideMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutOverrideMs: Int = PLAYER_JSON_READ_TIMEOUT_MS,
    ): String? {
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = connectTimeoutOverrideMs
                readTimeout = readTimeoutOverrideMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty(
                    "Accept",
                    if (contentType.startsWith("application/json", ignoreCase = true)) {
                        "application/json"
                    } else {
                        "application/json, text/plain, */*"
                    }
                )
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                if (!referer.isNullOrBlank()) setRequestProperty("Referer", referer)
                if (!origin.isNullOrBlank()) setRequestProperty("Origin", origin)
                if (!cookiesHeader.isNullOrBlank()) setRequestProperty("Cookie", cookiesHeader)
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
                if (method == "POST" && formBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", contentType)
                }
            }
            try {
                if (method == "POST" && formBody != null) {
                    conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
                }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun socialMediaCandidatesSequence(
        sourceUrl: String,
        maxHeight: Int,
        audioOnly: Boolean,
    ): Sequence<ClientResolutionOutcome> = sequence {
        val seenUrls = HashSet<String>()
        var lastDetectedRestriction: String? = null
        val cleanInput = SocialMediaLinkHelper.extractOrCleanUrl(sourceUrl)
        if (!SocialMediaLinkHelper.isValidHttpUrl(cleanInput) && YouTubeLinkParser.parse(cleanInput) == null) {
            return@sequence
        }

        fun emitOutcome(outcome: ClientResolutionOutcome?): ClientResolutionOutcome? {
            if (outcome == null) return null
            if (!outcome.restrictionMessage.isNullOrBlank()) {
                lastDetectedRestriction = outcome.restrictionMessage
            }
            val fresh = outcome.candidates.filter {
                seenUrls.add("${it.primaryUrl}|${it.secondaryAudioUrl}|${it.requiresAudioExtraction}|${it.isMp3Audio}")
            }
            return if (fresh.isNotEmpty() || outcome.restrictionMessage != null) {
                ClientResolutionOutcome(candidates = fresh, restrictionMessage = outcome.restrictionMessage)
            } else {
                null
            }
        }

        if (SocialMediaLinkHelper.isDirectMediaUrl(cleanInput)) {
            val isMp3 = cleanInput.substringBefore('?').endsWith(".mp3", ignoreCase = true)
            val isWebm = cleanInput.substringBefore('?').endsWith(".webm", ignoreCase = true)
            emitOutcome(
                ClientResolutionOutcome(
                    candidates = listOf(
                        MediaStreamCandidate(
                            primaryUrl = cleanInput,
                            userAgent = MOBILE_WEB_UA,
                            audioOnly = audioOnly,
                            requiresAudioExtraction = audioOnly && !isMp3 && !isWebm && !cleanInput.substringBefore('?').endsWith(".m4a", ignoreCase = true),
                            isWebmAudio = isWebm,
                            isMp3Audio = isMp3,
                        )
                    )
                )
            )?.let { yield(it) }
            return@sequence
        }

        val resolvedRedirect = YouTubeMetadataFetcher.resolveRedirectWithCookies(cleanInput)
        val targetUrl = YouTubeMetadataFetcher.unwrapLoginNextUrl(resolvedRedirect?.finalUrl ?: cleanInput)
        var activeCookies = resolvedRedirect?.cookiesHeader.orEmpty()

        val ytReparsed = YouTubeLinkParser.parse(targetUrl)
        if (ytReparsed != null) {
            yieldAll(streamCandidatesSequence(ytReparsed.videoId, maxHeight, audioOnly))
            return@sequence
        }

        if (SocialMediaLinkHelper.isDirectMediaUrl(targetUrl)) {
            val isMp3 = targetUrl.substringBefore('?').endsWith(".mp3", ignoreCase = true)
            emitOutcome(
                ClientResolutionOutcome(
                    candidates = listOf(
                        MediaStreamCandidate(
                            primaryUrl = targetUrl,
                            userAgent = MOBILE_WEB_UA,
                            audioOnly = audioOnly,
                            requiresAudioExtraction = audioOnly && !isMp3 && !targetUrl.substringBefore('?').endsWith(".m4a", ignoreCase = true),
                            isMp3Audio = isMp3,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                        )
                    )
                )
            )?.let { yield(it) }
            return@sequence
        }

        // 1. TikTok multi-engine resolvers (TikWM + TikTok Feed API + HTML/Embed v2 + LoveTik + TikMate)
        if (SocialMediaLinkHelper.isTikTokUrl(targetUrl) || SocialMediaLinkHelper.isTikTokUrl(cleanInput)) {
            val cachedOrFetchedTikWm = YouTubeMetadataFetcher.resolveTikWmWithCache(
                targetUrl = targetUrl,
                fallbackCleanUrl = cleanInput,
                bypassMissCache = true,
            )
            if (cachedOrFetchedTikWm != null) {
                emitOutcome(
                    parseSocialApiCandidates(
                        jsonText = cachedOrFetchedTikWm.rawJson,
                        maxHeight = maxHeight,
                        audioOnly = audioOnly,
                        userAgent = DESKTOP_CHROME_UA,
                    )
                )?.let { out ->
                    if (out.candidates.isNotEmpty()) yield(out)
                }
            }

            var tiktokVideoId = extractTikTokVideoIdFromUrl(targetUrl)
                ?: extractTikTokVideoIdFromUrl(cleanInput)

            if (tiktokVideoId == null && seenUrls.isEmpty()) {
                val encodedUrl = java.net.URLEncoder.encode(targetUrl, "UTF-8")
                val oembedJson = fetchJsonText(
                    urlString = "https://www.tiktok.com/oembed?url=$encodedUrl",
                    referer = "https://www.tiktok.com/",
                    userAgent = DESKTOP_CHROME_UA,
                    connectTimeoutOverrideMs = 3_500,
                    readTimeoutOverrideMs = 4_000,
                )
                if (oembedJson != null) {
                    tiktokVideoId = extractTikTokVideoIdFromOembed(oembedJson)
                }
            }

            if (tiktokVideoId != null && seenUrls.isEmpty()) {
                val canonicalTt = "https://www.tiktok.com/@tiktok/video/$tiktokVideoId"
                if (!canonicalTt.equals(targetUrl, ignoreCase = true)) {
                    val canonicalTikWm = YouTubeMetadataFetcher.resolveTikWmWithCache(
                        targetUrl = canonicalTt,
                        fallbackCleanUrl = targetUrl,
                        bypassMissCache = true,
                    )
                    if (canonicalTikWm != null) {
                        emitOutcome(
                            parseSocialApiCandidates(
                                jsonText = canonicalTikWm.rawJson,
                                maxHeight = maxHeight,
                                audioOnly = audioOnly,
                                userAgent = DESKTOP_CHROME_UA,
                            )
                        )?.let { out ->
                            if (out.candidates.isNotEmpty()) yield(out)
                        }
                    }
                }
            }

            if (tiktokVideoId != null && seenUrls.isEmpty()) {
                val feedEndpoints = listOf(
                    "https://api16-normal-c-useast1a.tiktokv.com/aweme/v1/feed/?aweme_id=$tiktokVideoId",
                    "https://api16-normal-c-useast1a.tiktokv.com/aweme/v1/multi/aweme/detail/?aweme_ids=%5B$tiktokVideoId%5D",
                )
                for (feedUrl in feedEndpoints) {
                    val feedJson = fetchJsonText(
                        urlString = feedUrl,
                        userAgent = TIKTOK_ANDROID_APP_UA,
                        connectTimeoutOverrideMs = 3_500,
                        readTimeoutOverrideMs = 4_500,
                    ) ?: continue
                    emitOutcome(
                        parseTikTokFeedApiCandidates(
                            jsonText = feedJson,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = TIKTOK_ANDROID_APP_UA,
                            targetAwemeId = tiktokVideoId,
                        )
                    )?.let { out ->
                        if (out.candidates.isNotEmpty()) yield(out)
                    }
                    if (seenUrls.isNotEmpty()) break
                }
            }

            // TikTok direct HTML + Embed v2 with cookie forwarding & bitrateInfo extraction
            if (seenUrls.isEmpty()) {
                val tiktokHtml = fetchHtmlWithCookies(
                    urlString = targetUrl,
                    userAgent = DESKTOP_CHROME_UA,
                    initialCookies = activeCookies,
                    referer = "https://www.tiktok.com/",
                ) ?: fetchHtmlWithCookies(
                    urlString = targetUrl,
                    userAgent = MOBILE_WEB_UA,
                    initialCookies = activeCookies,
                    referer = "https://www.tiktok.com/",
                )
                if (tiktokHtml != null) {
                    if (tiktokHtml.cookiesHeader.isNotBlank()) activeCookies = tiktokHtml.cookiesHeader
                    val bodyLower = tiktokHtml.body.lowercase()
                    if (bodyLower.contains("/photo/") && !bodyLower.contains("bitrateinfo")) {
                        lastDetectedRestriction = lastDetectedRestriction
                            ?: "This TikTok link is a photo slideshow (no video stream). Try HD Audio instead."
                    } else if (bodyLower.contains("captcha") || bodyLower.contains("verify to continue")) {
                        lastDetectedRestriction = lastDetectedRestriction
                            ?: "TikTok blocked this request with security verification. Please try again shortly."
                    } else if (bodyLower.contains("this post isn't available") || bodyLower.contains("video is private")) {
                        lastDetectedRestriction = "This TikTok video is private or has been removed."
                    }
                    if (tiktokVideoId == null) {
                        tiktokVideoId = extractTikTokVideoIdFromUrl(tiktokHtml.finalUrl)
                            ?: Regex(""""id"\s*:\s*"(\d{15,24})"""").find(tiktokHtml.body)?.groupValues?.get(1)
                    }
                    emitOutcome(
                        parseSocialHtmlCandidates(
                            html = tiktokHtml.body,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = DESKTOP_CHROME_UA,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                            refererUrl = "https://www.tiktok.com/",
                        )
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                }
            }

            if (tiktokVideoId != null && seenUrls.isEmpty()) {
                val embedHtml = fetchHtmlWithCookies(
                    urlString = "https://www.tiktok.com/embed/v2/$tiktokVideoId",
                    userAgent = DESKTOP_CHROME_UA,
                    initialCookies = activeCookies,
                    referer = "https://www.tiktok.com/",
                )
                if (embedHtml != null) {
                    val cookies = embedHtml.cookiesHeader.ifBlank { activeCookies }.takeIf { it.isNotBlank() }
                    emitOutcome(
                        parseSocialHtmlCandidates(
                            html = embedHtml.body,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = DESKTOP_CHROME_UA,
                            cookiesHeader = cookies,
                            refererUrl = "https://www.tiktok.com/",
                        )
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                }
            }

            // Secondary JSON fallbacks only if TikWM + direct TikTok did not yield playable streams
            if (seenUrls.isEmpty()) {
                val fallbackSourceUrl = if (tiktokVideoId != null && (targetUrl.contains("vt.tiktok", true) || targetUrl.contains("vm.tiktok", true))) {
                    "https://www.tiktok.com/@tiktok/video/$tiktokVideoId"
                } else {
                    targetUrl
                }
                val encodedForFallback = java.net.URLEncoder.encode(fallbackSourceUrl, "UTF-8")

                val loveTikJson = fetchJsonText(
                    urlString = "https://lovetik.com/api/ajax/search",
                    method = "POST",
                    formBody = "query=$encodedForFallback",
                    referer = "https://lovetik.com/",
                    origin = "https://lovetik.com",
                    userAgent = DESKTOP_CHROME_UA,
                    connectTimeoutOverrideMs = 4_000,
                    readTimeoutOverrideMs = 4_500,
                )
                if (loveTikJson != null) {
                    emitOutcome(
                        parseLoveTikCandidates(loveTikJson, maxHeight, audioOnly, DESKTOP_CHROME_UA)
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                }

                if (seenUrls.isEmpty()) {
                    val tikMateJson = fetchJsonText(
                        urlString = "https://api.tikmate.app/api/lookup",
                        method = "POST",
                        formBody = "url=$encodedForFallback",
                        referer = "https://tikmate.app/",
                        origin = "https://tikmate.app",
                        userAgent = DESKTOP_CHROME_UA,
                        connectTimeoutOverrideMs = 4_000,
                        readTimeoutOverrideMs = 4_500,
                    )
                    if (tikMateJson != null) {
                        emitOutcome(
                            parseTikMateCandidates(tikMateJson, maxHeight, audioOnly, DESKTOP_CHROME_UA)
                        )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                    }
                }
            }
        }

        // 2. X / Twitter resolver (Syndication API + FxTwitter fallback)
        if (SocialMediaLinkHelper.isTwitterXUrl(targetUrl) || SocialMediaLinkHelper.isTwitterXUrl(cleanInput)) {
            val tweetId = Regex("""/status/(\d{10,24})""").find(targetUrl)?.groupValues?.get(1)
                ?: Regex("""/status/(\d{10,24})""").find(cleanInput)?.groupValues?.get(1)
            if (tweetId != null) {
                val syndication = fetchJsonText("https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&token=1")
                syndication?.let {
                    emitOutcome(parseTwitterSyndicationCandidates(it, maxHeight, audioOnly, DESKTOP_CHROME_UA))?.let { out ->
                        if (out.candidates.isNotEmpty()) yield(out)
                    }
                }
                if (seenUrls.isEmpty()) {
                    val fxJson = fetchJsonText("https://api.fxtwitter.com/status/$tweetId")
                    fxJson?.let {
                        emitOutcome(parseFxTwitterCandidates(it, maxHeight, audioOnly, DESKTOP_CHROME_UA))?.let { out ->
                            if (out.candidates.isNotEmpty()) yield(out)
                        }
                    }
                }
            }
        }

        // 3. Reddit resolver (<url>.json -> secure_media.reddit_video + paired DASH audio)
        if (SocialMediaLinkHelper.isRedditUrl(targetUrl) || SocialMediaLinkHelper.isRedditUrl(cleanInput)) {
            val basePostUrl = targetUrl.substringBefore('?').trimEnd('/')
            val redditJson = fetchJsonText("$basePostUrl.json?raw_json=1")
            redditJson?.let {
                emitOutcome(parseRedditJsonCandidates(it, maxHeight, audioOnly, DESKTOP_CHROME_UA))?.let { out ->
                    if (out.candidates.isNotEmpty()) yield(out)
                }
            }
        }

        // 4. Vimeo player config resolver
        if (SocialMediaLinkHelper.isVimeoUrl(targetUrl)) {
            val vimeoId = Regex("""vimeo\.com/(?:video/|channels/[^/]+/|groups/[^/]+/videos/)?(\d{5,15})""")
                .find(targetUrl)?.groupValues?.get(1)
            if (vimeoId != null) {
                val configJson = fetchJsonText(
                    urlString = "https://player.vimeo.com/video/$vimeoId/config",
                    referer = "https://vimeo.com/",
                )
                configJson?.let {
                    emitOutcome(parseVimeoConfigCandidates(it, maxHeight, audioOnly, DESKTOP_CHROME_UA))?.let { out ->
                        if (out.candidates.isNotEmpty()) yield(out)
                    }
                }
            }
        }

        // 5. Dailymotion metadata resolver
        if (SocialMediaLinkHelper.isDailymotionUrl(targetUrl)) {
            val dmId = Regex("""(?:dailymotion\.com/video/|dai\.ly/)([a-zA-Z0-9]+)""")
                .find(targetUrl)?.groupValues?.get(1)
            if (dmId != null) {
                val dmJson = fetchJsonText(
                    urlString = "https://www.dailymotion.com/player/metadata/video/$dmId",
                    referer = "https://www.dailymotion.com/",
                )
                dmJson?.let {
                    emitOutcome(parseDailymotionMetadataCandidates(it, maxHeight, audioOnly, DESKTOP_CHROME_UA))?.let { out ->
                        if (out.candidates.isNotEmpty()) yield(out)
                    }
                }
            }
        }

        // 6. Instagram multi-engine resolver (/share canonical + embed + ?__a=1 + GraphQL + SaveIG)
        if (SocialMediaLinkHelper.isInstagramUrl(targetUrl) || SocialMediaLinkHelper.isInstagramUrl(cleanInput)) {
            val igRegex = Regex("""instagram\.com/(?:share/)?(reel|reels|p|tv)/([a-zA-Z0-9_\-]+)""", RegexOption.IGNORE_CASE)
            var igMatch = igRegex.find(targetUrl) ?: igRegex.find(cleanInput)
            var resolvedIgPageUrl = targetUrl
            var igLsdToken: String? = null

            fun inspectIgHtmlRestrictions(html: String) {
                val lower = html.lowercase()
                when {
                    lower.contains("login_and_signup_page") || lower.contains("/accounts/login/") || lower.contains("\"require_login\":true") ->
                        lastDetectedRestriction = lastDetectedRestriction
                            ?: "Instagram requires login for this post (private or age-restricted account)."
                    lower.contains("sorry, this page isn't available") ->
                        lastDetectedRestriction = "This Instagram post was deleted or is private."
                    (lower.contains("\"__typename\":\"graphimage\"") || lower.contains("property=\"og:type\" content=\"instapp:photo\"")) &&
                        !lower.contains("video_url") && !lower.contains("video_versions") ->
                        lastDetectedRestriction = lastDetectedRestriction
                            ?: "This Instagram link is a photo post with no video stream."
                }
            }

            // Resolve Instagram /share/<token> or short URLs via HTML canonical discovery
            if (igMatch == null) {
                for (ua in listOf(DESKTOP_CHROME_UA, MOBILE_WEB_UA)) {
                    val page = fetchHtmlWithCookies(
                        urlString = targetUrl,
                        userAgent = ua,
                        initialCookies = activeCookies,
                        referer = "https://www.instagram.com/",
                    ) ?: continue
                    if (page.cookiesHeader.isNotBlank()) activeCookies = page.cookiesHeader
                    inspectIgHtmlRestrictions(page.body)
                    igLsdToken = igLsdToken
                        ?: Regex("""\["LSD",\[\],\{"token":"([^"]+)"\}]""").find(page.body)?.groupValues?.get(1)
                    emitOutcome(
                        parseSocialHtmlCandidates(
                            html = page.body,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = ua,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                            refererUrl = "https://www.instagram.com/",
                        )
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                    igMatch = igRegex.find(page.finalUrl) ?: igRegex.find(page.body)
                    if (igMatch != null) {
                        val k = if (igMatch.groupValues[1].equals("reels", true)) "reel" else igMatch.groupValues[1].lowercase()
                        resolvedIgPageUrl = "https://www.instagram.com/$k/${igMatch.groupValues[2]}/"
                        break
                    }
                    if (seenUrls.isNotEmpty()) break
                }
            }

            if (igMatch != null && seenUrls.isEmpty()) {
                val kind = if (igMatch.groupValues[1].equals("reels", true)) "reel" else igMatch.groupValues[1].lowercase()
                val shortcode = igMatch.groupValues[2]
                val scriptJsonRegex = Regex(
                    """<script[^>]+type=["']application/json["'][^>]*>(.*?)</script>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
                )

                // Fast public embed + canonical page check first (captures cookies & LSD token cleanly)
                val igPages = listOf(
                    "https://www.instagram.com/$kind/$shortcode/embed/captioned/",
                    "https://www.instagram.com/$kind/$shortcode/",
                    "https://www.instagram.com/$kind/$shortcode/embed/",
                )
                for (igPageUrl in igPages) {
                    if (seenUrls.isNotEmpty()) break
                    val page = fetchHtmlWithCookies(
                        urlString = igPageUrl,
                        userAgent = DESKTOP_CHROME_UA,
                        initialCookies = activeCookies,
                        referer = "https://www.instagram.com/",
                    ) ?: fetchHtmlWithCookies(
                        urlString = igPageUrl,
                        userAgent = MOBILE_WEB_UA,
                        initialCookies = activeCookies,
                        referer = "https://www.instagram.com/",
                    ) ?: continue
                    if (page.cookiesHeader.isNotBlank()) activeCookies = page.cookiesHeader
                    inspectIgHtmlRestrictions(page.body)
                    igLsdToken = igLsdToken
                        ?: Regex("""\["LSD",\[\],\{"token":"([^"]+)"\}]""").find(page.body)?.groupValues?.get(1)
                    for (sm in scriptJsonRegex.findAll(page.body)) {
                        val block = sm.groupValues[1].trim()
                        if (block.contains("video_versions", true) || block.contains("video_url", true) || block.contains("video_dash_manifest", true)) {
                            emitOutcome(
                                parseInstagramJsonCandidates(
                                    jsonText = block,
                                    maxHeight = maxHeight,
                                    audioOnly = audioOnly,
                                    userAgent = DESKTOP_CHROME_UA,
                                    cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                                )
                            )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                        }
                    }
                    if (seenUrls.isEmpty()) {
                        emitOutcome(
                            parseSocialHtmlCandidates(
                                html = page.body,
                                maxHeight = maxHeight,
                                audioOnly = audioOnly,
                                userAgent = DESKTOP_CHROME_UA,
                                cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                                refererUrl = "https://www.instagram.com/",
                            )
                        )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                    }
                }

                val igHeaders = buildMap {
                    put("X-IG-App-ID", "936619743392459")
                    put("X-Requested-With", "XMLHttpRequest")
                    val csrf = Regex("""csrftoken=([^;\s]+)""").find(activeCookies)?.groupValues?.get(1)
                    if (!csrf.isNullOrBlank()) put("X-CSRFToken", csrf)
                }

                if (seenUrls.isEmpty()) {
                    val apiJson = fetchJsonText(
                        urlString = "https://www.instagram.com/$kind/$shortcode/?__a=1&__d=dis",
                        referer = "https://www.instagram.com/",
                        origin = "https://www.instagram.com",
                        userAgent = MOBILE_WEB_UA,
                        extraHeaders = igHeaders,
                        cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                        connectTimeoutOverrideMs = 3_500,
                        readTimeoutOverrideMs = 4_500,
                    )
                    if (apiJson != null) {
                        emitOutcome(
                            parseInstagramJsonCandidates(
                                jsonText = apiJson,
                                maxHeight = maxHeight,
                                audioOnly = audioOnly,
                                userAgent = MOBILE_WEB_UA,
                                cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                            )
                        )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                    }
                }

                if (seenUrls.isEmpty()) {
                    val gqlVariables = java.net.URLEncoder.encode("""{"shortcode":"$shortcode"}""", "UTF-8")
                    val effectiveLsd = igLsdToken?.takeIf { it.isNotBlank() } ?: "AVqbxe3J_YA"
                    for (docId in listOf("8845758582119845", "10015901848480474")) {
                        val gqlJson = fetchJsonText(
                            urlString = "https://www.instagram.com/graphql/query",
                            method = "POST",
                            formBody = "variables=$gqlVariables&doc_id=$docId",
                            referer = "https://www.instagram.com/",
                            origin = "https://www.instagram.com",
                            userAgent = DESKTOP_CHROME_UA,
                            extraHeaders = igHeaders + ("X-FB-LSD" to effectiveLsd),
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                            connectTimeoutOverrideMs = 3_500,
                            readTimeoutOverrideMs = 4_500,
                        )
                        if (gqlJson != null) {
                            emitOutcome(
                                parseInstagramJsonCandidates(
                                    jsonText = gqlJson,
                                    maxHeight = maxHeight,
                                    audioOnly = audioOnly,
                                    userAgent = DESKTOP_CHROME_UA,
                                    cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                                )
                            )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                        }
                        if (seenUrls.isNotEmpty()) break
                    }
                }
            }

            if (seenUrls.isEmpty()) {
                val encodedIg = java.net.URLEncoder.encode(resolvedIgPageUrl, "UTF-8")
                val saveIgResp = fetchJsonText(
                    urlString = "https://saveig.app/api/ajaxSearch",
                    method = "POST",
                    formBody = "q=$encodedIg&t=media&lang=en",
                    referer = "https://saveig.app/en",
                    origin = "https://saveig.app",
                    userAgent = DESKTOP_CHROME_UA,
                    extraHeaders = mapOf("X-Requested-With" to "XMLHttpRequest"),
                    connectTimeoutOverrideMs = 4_000,
                    readTimeoutOverrideMs = 4_500,
                )
                if (saveIgResp != null) {
                    emitOutcome(
                        parseHtmlAnchorLinks(
                            htmlOrJsonText = saveIgResp,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = DESKTOP_CHROME_UA,
                            refererUrl = "https://www.instagram.com/",
                        )
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                }
            }
        }

        // 6b. SnackVideo & Kwai multi-engine resolver (HTML/script JSON + /rest/o/w/photo/info + /rest/n/photo/info)
        if (SocialMediaLinkHelper.isSnackVideoUrl(targetUrl) || SocialMediaLinkHelper.isSnackVideoUrl(cleanInput)) {
            var photoId = extractSnackVideoPhotoId(targetUrl) ?: extractSnackVideoPhotoId(cleanInput)
            val snackPages = buildList {
                add(targetUrl)
                if (!cleanInput.equals(targetUrl, ignoreCase = true)) add(cleanInput)
                if (photoId != null) {
                    add("https://www.snackvideo.com/fw/photo/$photoId")
                    add("https://m.snackvideo.com/fw/photo/$photoId")
                }
            }.distinct()

            for (pageUrl in snackPages) {
                for (ua in listOf(MOBILE_WEB_UA, DESKTOP_CHROME_UA)) {
                    val fetched = fetchHtmlWithCookies(
                        urlString = pageUrl,
                        userAgent = ua,
                        initialCookies = activeCookies,
                        referer = "https://www.snackvideo.com/",
                    ) ?: continue
                    if (fetched.cookiesHeader.isNotBlank()) activeCookies = fetched.cookiesHeader
                    if (photoId == null) {
                        photoId = extractSnackVideoPhotoId(fetched.finalUrl)
                            ?: Regex("""["']photoId["']\s*:\s*["']?(\d{6,24})["']?""").find(fetched.body)?.groupValues?.get(1)
                    }
                    emitOutcome(
                        parseSocialHtmlCandidates(
                            html = fetched.body,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = ua,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                            refererUrl = "https://www.snackvideo.com/",
                        )
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                    emitOutcome(
                        parseSnackVideoJsonCandidates(
                            jsonOrHtmlText = fetched.body,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = ua,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                        )
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                }
            }

            if (photoId != null) {
                val infoGet = fetchJsonText(
                    urlString = "https://www.snackvideo.com/rest/o/w/photo/info?photoId=$photoId",
                    referer = "https://www.snackvideo.com/fw/photo/$photoId",
                    origin = "https://www.snackvideo.com",
                    userAgent = MOBILE_WEB_UA,
                    cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                )
                if (infoGet != null) {
                    emitOutcome(
                        parseSnackVideoJsonCandidates(
                            jsonOrHtmlText = infoGet,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = MOBILE_WEB_UA,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                        )
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                }

                val infoPost = fetchJsonText(
                    urlString = "https://m.snackvideo.com/rest/n/photo/info",
                    method = "POST",
                    formBody = "photoId=$photoId",
                    referer = "https://m.snackvideo.com/fw/photo/$photoId",
                    origin = "https://m.snackvideo.com",
                    userAgent = MOBILE_WEB_UA,
                    cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                )
                if (infoPost != null) {
                    emitOutcome(
                        parseSnackVideoJsonCandidates(
                            jsonOrHtmlText = infoPost,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = MOBILE_WEB_UA,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                        )
                    )?.let { if (it.candidates.isNotEmpty()) yield(it) }
                }
            }
        }

        // 7. Facebook multi-engine resolver (plugins/video.php + mbasic.facebook.com + watch HTML + GetMyFB + FDown fallback)
        if (SocialMediaLinkHelper.isFacebookUrl(targetUrl) || SocialMediaLinkHelper.isFacebookUrl(cleanInput)) {
            val canonicalFbTarget = YouTubeMetadataFetcher.unwrapLoginNextUrl(targetUrl)
            val resolvedCanonicalList = mutableListOf(canonicalFbTarget)
            if ("/share/" in canonicalFbTarget.lowercase() || "/share/" in cleanInput.lowercase()) {
                val shareFetch = fetchHtmlWithCookies(
                    urlString = canonicalFbTarget,
                    userAgent = MOBILE_WEB_UA,
                    initialCookies = activeCookies,
                    referer = "https://www.facebook.com/",
                )
                if (shareFetch != null) {
                    if (shareFetch.cookiesHeader.isNotBlank()) activeCookies = shareFetch.cookiesHeader
                    emitOutcome(
                        parseSocialHtmlCandidates(
                            html = shareFetch.body,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = MOBILE_WEB_UA,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                            refererUrl = "https://www.facebook.com/",
                        )
                    )?.let { out ->
                        if (out.candidates.isNotEmpty()) yield(out)
                    }
                    val canonicalTag = Regex("""<link[^>]+rel=["']canonical["'][^>]+href=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(shareFetch.body)?.groupValues?.get(1)
                        ?: Regex("""<meta[^>]+property=["']og:url["'][^>]+content=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
                            .find(shareFetch.body)?.groupValues?.get(1)
                    if (!canonicalTag.isNullOrBlank()) {
                        resolvedCanonicalList.add(0, YouTubeMetadataFetcher.unwrapLoginNextUrl(canonicalTag))
                    }
                    if (!YouTubeMetadataFetcher.isLoginOrHomeRedirect(shareFetch.finalUrl)) {
                        resolvedCanonicalList.add(0, YouTubeMetadataFetcher.unwrapLoginNextUrl(shareFetch.finalUrl))
                    }
                }
            }
            val fbTargets = buildList {
                resolvedCanonicalList.forEach { src ->
                    add(src)
                    val noQuery = src.substringBefore('?').trimEnd('/')
                    val fbVidMatch = Regex("""(?:videos/|reel/|/watch/?\?v=|story_fbid=)(\d{8,24})""").find(src)
                    if (fbVidMatch != null) {
                        val vidId = fbVidMatch.groupValues[1]
                        add("https://www.facebook.com/watch/?v=$vidId")
                        add("https://www.facebook.com/reel/$vidId")
                        add("https://mbasic.facebook.com/watch/?v=$vidId")
                    } else if (noQuery.isNotBlank()) {
                        add(noQuery)
                    }
                }
                if (canonicalFbTarget != cleanInput) add(YouTubeMetadataFetcher.unwrapLoginNextUrl(cleanInput))
            }.distinct()

            for (candidateFbUrl in fbTargets) {
                val encodedFb = java.net.URLEncoder.encode(candidateFbUrl, "UTF-8")
                val mbasicUrl = candidateFbUrl
                    .replace("://www.facebook.com/", "://mbasic.facebook.com/", ignoreCase = true)
                    .replace("://m.facebook.com/", "://mbasic.facebook.com/", ignoreCase = true)
                    .replace("://web.facebook.com/", "://mbasic.facebook.com/", ignoreCase = true)
                    .replace("://facebook.com/", "://mbasic.facebook.com/", ignoreCase = true)

                val fbPages = listOf(
                    "https://www.facebook.com/plugins/video.php?href=$encodedFb&show_text=0" to DESKTOP_CHROME_UA,
                    candidateFbUrl to DESKTOP_CHROME_UA,
                    candidateFbUrl to MOBILE_WEB_UA,
                    mbasicUrl to MOBILE_WEB_UA,
                ).distinct()
                for ((fbPageUrl, ua) in fbPages) {
                    val fetched = fetchHtmlWithCookies(
                        urlString = fbPageUrl,
                        userAgent = ua,
                        initialCookies = activeCookies,
                        referer = "https://www.facebook.com/",
                    ) ?: continue
                    if (fetched.cookiesHeader.isNotBlank()) activeCookies = fetched.cookiesHeader
                    emitOutcome(
                        parseSocialHtmlCandidates(
                            html = fetched.body,
                            maxHeight = maxHeight,
                            audioOnly = audioOnly,
                            userAgent = ua,
                            cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                            refererUrl = "https://www.facebook.com/",
                        )
                    )?.let { out ->
                        if (out.candidates.isNotEmpty()) yield(out)
                    }
                }
            }

            val encodedFbPrimary = java.net.URLEncoder.encode(canonicalFbTarget, "UTF-8")
            val getMyFbResp = fetchJsonText(
                urlString = "https://getmyfb.com/process",
                method = "POST",
                formBody = "id=$encodedFbPrimary&locale=en",
                referer = "https://getmyfb.com/",
                origin = "https://getmyfb.com",
                userAgent = DESKTOP_CHROME_UA,
                extraHeaders = mapOf("HX-Request" to "true"),
            )
            if (getMyFbResp != null) {
                emitOutcome(
                    parseHtmlAnchorLinks(
                        htmlOrJsonText = getMyFbResp,
                        maxHeight = maxHeight,
                        audioOnly = audioOnly,
                        userAgent = DESKTOP_CHROME_UA,
                        refererUrl = "https://www.facebook.com/",
                    )
                )?.let { if (it.candidates.isNotEmpty()) yield(it) }
            }

            val fdownResp = fetchJsonText(
                urlString = "https://fdown.net/download.php",
                method = "POST",
                formBody = "URLz=$encodedFbPrimary",
                referer = "https://fdown.net/",
                origin = "https://fdown.net",
                userAgent = DESKTOP_CHROME_UA,
            )
            if (fdownResp != null) {
                emitOutcome(
                    parseHtmlAnchorLinks(
                        htmlOrJsonText = fdownResp,
                        maxHeight = maxHeight,
                        audioOnly = audioOnly,
                        userAgent = DESKTOP_CHROME_UA,
                        refererUrl = "https://www.facebook.com/",
                    )
                )?.let { if (it.candidates.isNotEmpty()) yield(it) }
            }
        }

        // 8. Telegram public channel/post resolver (?embed=1&mode=tme and /s/ channel preview)
        if (SocialMediaLinkHelper.isTelegramUrl(targetUrl) || SocialMediaLinkHelper.isTelegramUrl(cleanInput)) {
            val embedUrl = YouTubeMetadataFetcher.buildTelegramEmbedUrl(targetUrl)
            val normalizedBase = targetUrl.substringBefore('?').substringBefore('#').trimEnd('/')
                .replace("://telegram.me/", "://t.me/", ignoreCase = true)
                .replace("://telegram.dog/", "://t.me/", ignoreCase = true)
                .replace("://www.t.me/", "://t.me/", ignoreCase = true)
            val previewUrl = if ("://t.me/s/" in normalizedBase.lowercase()) {
                normalizedBase
            } else {
                normalizedBase.replace("://t.me/", "://t.me/s/", ignoreCase = true)
            }
            for (tgUrl in listOf(embedUrl, previewUrl, targetUrl).distinct()) {
                val fetched = fetchHtmlWithCookies(
                    urlString = tgUrl,
                    userAgent = DESKTOP_CHROME_UA,
                    initialCookies = activeCookies,
                    referer = "https://t.me/",
                ) ?: continue
                if (fetched.cookiesHeader.isNotBlank()) activeCookies = fetched.cookiesHeader
                emitOutcome(
                    parseSocialHtmlCandidates(
                        html = fetched.body,
                        maxHeight = maxHeight,
                        audioOnly = audioOnly,
                        userAgent = DESKTOP_CHROME_UA,
                        cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                        refererUrl = "https://t.me/",
                    )
                )?.let { out ->
                    if (out.candidates.isNotEmpty()) yield(out)
                }
            }
        }

        // 7. Generic Mobile Web + Desktop Chrome HTML extraction (Facebook, Threads, SnackVideo, Likee, Kwai, Pinterest, Snapchat, etc.)
        val uaProfiles = listOf(MOBILE_WEB_UA, DESKTOP_CHROME_UA)
        for (ua in uaProfiles) {
            val fetched = fetchHtmlWithCookies(
                urlString = targetUrl,
                userAgent = ua,
                initialCookies = activeCookies,
                referer = originForUrl(targetUrl).takeIf { it.isNotBlank() }?.let { "$it/" },
            ) ?: continue
            if (fetched.cookiesHeader.isNotBlank()) activeCookies = fetched.cookiesHeader
            val outcome = parseSocialHtmlCandidates(
                html = fetched.body,
                maxHeight = maxHeight,
                audioOnly = audioOnly,
                userAgent = ua,
                cookiesHeader = activeCookies.takeIf { it.isNotBlank() },
                refererUrl = originForUrl(fetched.finalUrl).takeIf { it.isNotBlank() }?.let { "$it/" },
            )
            emitOutcome(outcome)?.let { out ->
                yield(out)
                if (out.candidates.isNotEmpty()) return@sequence
            }
        }

        if (seenUrls.isEmpty()) {
            yield(
                ClientResolutionOutcome(
                    restrictionMessage = lastDetectedRestriction
                        ?: "Could not download this link automatically. It may be private, login-protected, or photo-only."
                )
            )
        }
    }

    internal fun parseSocialApiCandidates(
        jsonText: String,
        maxHeight: Int,
        audioOnly: Boolean,
        userAgent: String,
    ): ClientResolutionOutcome =
        Companion.parseSocialApiCandidates(jsonText, maxHeight, audioOnly, userAgent)

    internal fun parseTwitterSyndicationCandidates(
        jsonText: String,
        maxHeight: Int,
        audioOnly: Boolean,
        userAgent: String,
    ): ClientResolutionOutcome =
        Companion.parseTwitterSyndicationCandidates(jsonText, maxHeight, audioOnly, userAgent)

    internal fun parseFxTwitterCandidates(
        jsonText: String,
        maxHeight: Int,
        audioOnly: Boolean,
        userAgent: String,
    ): ClientResolutionOutcome =
        Companion.parseFxTwitterCandidates(jsonText, maxHeight, audioOnly, userAgent)

    internal fun parseRedditJsonCandidates(
        jsonText: String,
        maxHeight: Int,
        audioOnly: Boolean,
        userAgent: String,
    ): ClientResolutionOutcome =
        Companion.parseRedditJsonCandidates(jsonText, maxHeight, audioOnly, userAgent)

    internal fun parseVimeoConfigCandidates(
        jsonText: String,
        maxHeight: Int,
        audioOnly: Boolean,
        userAgent: String,
    ): ClientResolutionOutcome =
        Companion.parseVimeoConfigCandidates(jsonText, maxHeight, audioOnly, userAgent)

    internal fun parseDailymotionMetadataCandidates(
        jsonText: String,
        maxHeight: Int,
        audioOnly: Boolean,
        userAgent: String,
    ): ClientResolutionOutcome =
        Companion.parseDailymotionMetadataCandidates(jsonText, maxHeight, audioOnly, userAgent)

    internal fun parseSocialHtmlCandidates(
        html: String,
        maxHeight: Int,
        audioOnly: Boolean,
        userAgent: String,
        cookiesHeader: String? = null,
        refererUrl: String? = null,
    ): ClientResolutionOutcome =
        Companion.parseSocialHtmlCandidates(html, maxHeight, audioOnly, userAgent, cookiesHeader, refererUrl)

    private fun fetchPlayerJson(
        profile: YouTubeClientProfile,
        payload: String,
        visitorData: String? = null,
    ): JSONObject? {
        return runCatching {
            val url = URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = PLAYER_JSON_READ_TIMEOUT_MS
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", profile.userAgent)
                setRequestProperty("X-YouTube-Client-Name", profile.clientIdHeader)
                setRequestProperty("X-YouTube-Client-Version", profile.clientVersion)
                if (!visitorData.isNullOrBlank()) {
                    setRequestProperty("X-Goog-Visitor-Id", visitorData)
                }
                if (isBrowserUserAgent(profile.userAgent)) {
                    setRequestProperty("Origin", "https://www.youtube.com")
                    setRequestProperty("Referer", "https://www.youtube.com/")
                }
            }
            try {
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    JSONObject(body)
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    internal fun resolveClientCandidates(
        playerJson: JSONObject,
        maxHeight: Int,
        audioOnly: Boolean,
        userAgent: String,
    ): ClientResolutionOutcome {
        val playability = playerJson.optJSONObject("playabilityStatus")
        val status = playability?.optString("status", "OK").orEmpty()
        val reason = playability?.optString("reason", "").orEmpty()
        val streamingData = playerJson.optJSONObject("streamingData")

        if (streamingData == null) {
            val msg = when {
                status.equals("LOGIN_REQUIRED", true) -> "Sign-in required by YouTube: ${reason.ifBlank { "Age/account restricted" }}"
                status.equals("UNPLAYABLE", true) || status.equals("ERROR", true) ->
                    reason.ifBlank { "This video is unavailable for offline download." }
                else -> null
            }
            return ClientResolutionOutcome(restrictionMessage = msg)
        }

        val drmFamilies = streamingData.optJSONArray("drmFamilies")
        val hasDrm = (drmFamilies != null && drmFamilies.length() > 0) ||
            streamingData.optJSONArray("licenseInfos")?.let { it.length() > 0 } == true

        val candidates = mutableListOf<MediaStreamCandidate>()

        if (audioOnly) {
            for (audioPick in pickAudioCandidatesWithSize(streamingData)) {
                candidates += MediaStreamCandidate(
                    primaryUrl = audioPick.first,
                    secondaryAudioUrl = null,
                    primaryExpectedBytes = audioPick.second,
                    userAgent = userAgent,
                    audioOnly = true,
                    isWebmAudio = audioPick.third,
                )
            }
            val muxedFallback = pickBestMuxedMp4WithSize(streamingData, 720)
            if (muxedFallback != null) {
                candidates += MediaStreamCandidate(
                    primaryUrl = muxedFallback.first,
                    secondaryAudioUrl = null,
                    primaryExpectedBytes = muxedFallback.second,
                    userAgent = userAgent,
                    audioOnly = true,
                    requiresAudioExtraction = true,
                )
            }
        } else {
            val muxedPick = pickBestMuxedMp4WithHeightAndSize(streamingData, maxHeight)
            val muxedHeight = muxedPick?.third ?: -1
            val adaptiveVideos = pickAdaptiveVideoCandidatesWithSize(streamingData, maxHeight)
            val mp4Audio = pickBestM4aAudioFormatWithSize(streamingData)
            val webmAudio = pickBestWebmAudioFormatWithSize(streamingData)

            val adaptiveCandidates = adaptiveVideos
                .filter { it.isMediaMuxerCompatible }
                .mapNotNull { pick ->
                    val pairedAudio = if (pick.isWebm) {
                        webmAudio
                    } else {
                        mp4Audio
                    } ?: return@mapNotNull null
                    MediaStreamCandidate(
                        primaryUrl = pick.url,
                        secondaryAudioUrl = pairedAudio.first,
                        primaryExpectedBytes = pick.contentLength,
                        secondaryExpectedBytes = pairedAudio.second,
                        userAgent = userAgent,
                        audioOnly = false,
                        isWebmVideo = pick.isWebm,
                        actualHeight = pick.height,
                    )
                }

            val topAdaptiveHeight = adaptiveCandidates.firstOrNull()?.actualHeight ?: -1
            if ((muxedHeight < maxHeight || topAdaptiveHeight > muxedHeight) && adaptiveCandidates.isNotEmpty()) {
                candidates += adaptiveCandidates
                if (muxedPick != null) {
                    candidates += MediaStreamCandidate(
                        primaryUrl = muxedPick.first,
                        secondaryAudioUrl = null,
                        primaryExpectedBytes = muxedPick.second,
                        userAgent = userAgent,
                        audioOnly = false,
                        actualHeight = muxedPick.third,
                    )
                }
            } else {
                if (muxedPick != null) {
                    candidates += MediaStreamCandidate(
                        primaryUrl = muxedPick.first,
                        secondaryAudioUrl = null,
                        primaryExpectedBytes = muxedPick.second,
                        userAgent = userAgent,
                        audioOnly = false,
                        actualHeight = muxedPick.third,
                    )
                }
                candidates += adaptiveCandidates
            }
        }

        val restriction = if (candidates.isEmpty()) {
            when {
                hasDrm -> "This video is DRM-protected and cannot be downloaded."
                hasOnlyCipheredFormats(streamingData) ->
                    "Source platform restricted direct stream (encrypted signature)."
                status != "OK" && reason.isNotBlank() -> reason
                else -> null
            }
        } else {
            null
        }

        return ClientResolutionOutcome(candidates = candidates, restrictionMessage = restriction)
    }

    /**
     * Downloads an HTTP resource using chunked HTTP Range requests (4 MB chunks) with resumable recovery
     * from partial disk bytes on timeouts, EOF drops, or transient HTTP errors. Streams straight to disk
     * via a fixed 64 KB buffer without loading media into RAM.
     */
    internal fun downloadStreamWithRangeResume(
        sourceUrl: String,
        targetFile: File,
        userAgent: String,
        expectedSizeHint: Long = -1L,
        chunkSizeBytes: Long = DEFAULT_RANGE_CHUNK_BYTES,
        cookiesHeader: String? = null,
        refererUrl: String? = null,
        shouldPause: (() -> Boolean)? = null,
        isNetworkReady: (() -> Boolean)? = null,
        videoId: String? = null,
        onProgress: ((loaded: Long, total: Long, speedBytesPerSec: Long) -> Unit)?,
    ): StreamTransferOutcome {
        val exactClenFromUrl = extractClenFromUrl(sourceUrl)
        var knownTotal = expectedSizeHint.takeIf { it > 0L } ?: exactClenFromUrl
        var serverConfirmedTotal = exactClenFromUrl
        var downloaded = 0L

        val parentDir = targetFile.parentFile
        val sigFile = parentDir?.let { File(it, "${targetFile.name}.sig") }

        if (targetFile.exists()) {
            val savedTotal = sigFile?.takeIf { it.exists() }
                ?.runCatching { readText().trim().toLongOrNull() }
                ?.getOrNull()
            if (savedTotal != null && knownTotal > 0L && savedTotal > 0L && savedTotal != knownTotal) {
                targetFile.delete()
                sigFile.delete()
            } else {
                val existing = targetFile.length()
                if (knownTotal > 0L && existing == knownTotal && existing > 0L) {
                    sigFile?.runCatching { delete() }
                    return StreamTransferOutcome.Success(existing)
                } else if (knownTotal in 1 until existing) {
                    targetFile.delete()
                    sigFile?.runCatching { delete() }
                } else if (existing > 0L) {
                    downloaded = existing
                }
            }
        }

        if (knownTotal > 0L) {
            sigFile?.runCatching { writeText(knownTotal.toString()) }
        }

        if (parentDir != null && knownTotal > 0L) {
            val freeBytes = availableDiskBytes(parentDir)
            val needed = (knownTotal - downloaded).coerceAtLeast(0L) + MIN_FREE_DISK_HEADROOM_BYTES
            if (freeBytes in 1L until needed) {
                return StreamTransferOutcome.Failure(
                    reason = "Not enough device storage (${formatBytes(knownTotal)} required).",
                    retryable = false,
                )
            }
        }

        val transferStartNs = System.nanoTime()
        var lastEmitMs = 0L
        var consecutiveRetries = 0
        var lastError = "Connection interrupted."
        val isGoogleVideo = isGoogleVideoUrl(sourceUrl)
        var useGoogleVideoRangeQuery = false
        var disableRangeHeader = !isGoogleVideo
        var omitRefererHeaders = false
        var useAlternateUa = false

        fun sleepCheckingPause(totalMs: Long): Boolean {
            var remaining = totalMs
            while (remaining > 0L) {
                if (shouldPause?.invoke() == true) return true
                val step = minOf(remaining, 100L)
                runCatching { Thread.sleep(step) }
                remaining -= step
            }
            return shouldPause?.invoke() == true
        }

        fun openStreamConnectionFollowingRedirects(
            targetUrlStr: String,
            rangeStart: Long,
            rangeEnd: Long,
        ): HttpURLConnection {
            var currentUrl = targetUrlStr
            val initialHost = runCatching { URL(targetUrlStr).host.lowercase() }.getOrDefault("")
            val effectiveUa = if (!useAlternateUa) {
                userAgent
            } else if (userAgent == MOBILE_WEB_UA) {
                DESKTOP_CHROME_UA
            } else {
                MOBILE_WEB_UA
            }
            repeat(6) {
                val currentHost = runCatching { URL(currentUrl).host.lowercase() }.getOrDefault("")
                val sameHostOrCdn = isSameOrCdnHost(initialHost, currentHost, refererUrl)
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = STREAM_READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", effectiveUa)
                    setRequestProperty("Accept", "*/*")
                    setRequestProperty("Accept-Encoding", "identity")
                    setRequestProperty("Connection", "keep-alive")
                    if (!cookiesHeader.isNullOrBlank() && sameHostOrCdn) {
                        setRequestProperty("Cookie", cookiesHeader)
                    }
                    if (!omitRefererHeaders) {
                        if (isGoogleVideo) {
                            if (isBrowserUserAgent(effectiveUa)) {
                                setRequestProperty("Referer", "https://www.youtube.com/")
                                setRequestProperty("Origin", "https://www.youtube.com")
                            }
                        } else if (!refererUrl.isNullOrBlank() && refererUrl.contains("tikwm.com", ignoreCase = true) && sameHostOrCdn) {
                            setRequestProperty("Referer", refererUrl)
                            val refOrigin = originForUrl(refererUrl)
                            if (refOrigin.isNotBlank()) setRequestProperty("Origin", refOrigin)
                        } else if (currentHost.contains("tiktokcdn", ignoreCase = true) ||
                            currentHost.contains("tiktokv", ignoreCase = true) ||
                            currentHost.contains("muscdn", ignoreCase = true) ||
                            currentHost.contains("byteoversea", ignoreCase = true)
                        ) {
                            setRequestProperty("Referer", "https://www.tiktok.com/")
                        } else if (!refererUrl.isNullOrBlank() && sameHostOrCdn) {
                            setRequestProperty("Referer", refererUrl)
                        } else if (currentHost.contains("kwimgs.com", ignoreCase = true) ||
                            currentHost.contains("yximgs.com", ignoreCase = true) ||
                            currentHost.contains("kwaicdn.com", ignoreCase = true) ||
                            currentHost.contains("snackvideo.com", ignoreCase = true)
                        ) {
                            setRequestProperty("Referer", "https://www.snackvideo.com/")
                        } else if (currentHost.contains("cdninstagram.com", ignoreCase = true) ||
                            currentHost.contains("fbcdn.net", ignoreCase = true)
                        ) {
                            setRequestProperty("Referer", "https://www.instagram.com/")
                        } else if (isBrowserUserAgent(effectiveUa) && sameHostOrCdn) {
                            val origin = originForUrl(currentUrl)
                            if (origin.isNotBlank()) {
                                setRequestProperty("Referer", "$origin/")
                            }
                        }
                    }
                    if (!useGoogleVideoRangeQuery && (!disableRangeHeader || rangeStart > 0L)) {
                        setRequestProperty("Range", "bytes=$rangeStart-$rangeEnd")
                    }
                }
                registerConnection(videoId, conn)
                val respCode = conn.responseCode
                if (respCode in listOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location")?.trim()
                    unregisterConnection(videoId, conn)
                    conn.disconnect()
                    if (!loc.isNullOrBlank()) {
                        currentUrl = if (loc.startsWith("http")) loc else URL(URL(currentUrl), loc).toString()
                    } else {
                        return conn
                    }
                } else {
                    return conn
                }
            }
            return (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = STREAM_READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
            }.also { registerConnection(videoId, it) }
        }

        while (consecutiveRetries <= MAX_CHUNK_RETRIES) {
            if (shouldPause?.invoke() == true) {
                return StreamTransferOutcome.Paused(downloaded, byNetwork = !(isNetworkReady?.invoke() ?: true))
            }
            if (knownTotal > 0L && downloaded >= knownTotal) {
                sigFile?.runCatching { delete() }
                return StreamTransferOutcome.Success(downloaded)
            }

            val rangeStart = downloaded
            val rangeEnd = if (knownTotal > 0L) {
                minOf(rangeStart + chunkSizeBytes - 1L, knownTotal - 1L)
            } else {
                rangeStart + chunkSizeBytes - 1L
            }

            val requestUrl = if (isGoogleVideo && useGoogleVideoRangeQuery) {
                appendOrReplaceRangeParam(sourceUrl, rangeStart, rangeEnd)
            } else {
                sourceUrl
            }

            var conn: HttpURLConnection? = null
            try {
                conn = openStreamConnectionFollowingRedirects(requestUrl, rangeStart, rangeEnd)

                val code = conn.responseCode
                val contentTypeLower = conn.contentType?.lowercase().orEmpty()
                if (code in 200..299 && isRejectedNonMediaContentType(contentTypeLower)) {
                    return StreamTransferOutcome.Failure(
                        reason = "Link returned a webpage instead of video/audio.",
                        httpCode = code,
                        retryable = false,
                    )
                }
                when (code) {
                    HttpURLConnection.HTTP_PARTIAL -> {
                        val contentRange = parseContentRangeHeader(conn.getHeaderField("Content-Range"))
                        if (contentRange != null && contentRange.totalBytes > 0L) {
                            knownTotal = contentRange.totalBytes
                            serverConfirmedTotal = contentRange.totalBytes
                            sigFile?.runCatching { writeText(knownTotal.toString()) }
                        }
                        val writeOffset = contentRange?.startByte ?: rangeStart
                        if (writeOffset > downloaded) {
                            targetFile.delete()
                            downloaded = 0L
                            consecutiveRetries++
                            continue
                        }
                        onProgress?.invoke(downloaded, knownTotal, 0L)

                        var chunkRead = 0L
                        var invalidPayload = false
                        val buffer = ByteArray(STREAM_BUFFER_BYTES)
                        targetFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
                        RandomAccessFile(targetFile, "rw").use { raf ->
                            raf.seek(writeOffset)
                            var currentPos = writeOffset
                            conn.inputStream.use { input ->
                                while (true) {
                                    if (shouldPause?.invoke() == true) {
                                        return StreamTransferOutcome.Paused(
                                            downloaded,
                                            byNetwork = !(isNetworkReady?.invoke() ?: true),
                                        )
                                    }
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    if (chunkRead == 0L && writeOffset == 0L && looksLikeHtmlOrErrorPayload(buffer, read)) {
                                        invalidPayload = true
                                        break
                                    }
                                    raf.write(buffer, 0, read)
                                    chunkRead += read
                                    currentPos += read
                                    if (currentPos > downloaded) {
                                        downloaded = currentPos
                                    }
                                    if (onProgress != null) {
                                        val nowMs = System.currentTimeMillis()
                                        if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || (knownTotal > 0L && downloaded >= knownTotal)) {
                                            lastEmitMs = nowMs
                                            val elapsedNs = (System.nanoTime() - transferStartNs).coerceAtLeast(1_000_000L)
                                            val speedBps = (downloaded * 1_000_000_000L) / elapsedNs
                                            onProgress(downloaded, knownTotal, speedBps)
                                        }
                                    }
                                }
                            }
                        }
                        if (invalidPayload) {
                            targetFile.delete()
                            sigFile?.runCatching { delete() }
                            return StreamTransferOutcome.Failure(
                                reason = "Source returned an error page instead of media.",
                                retryable = false,
                            )
                        }

                        if (chunkRead > 0L) {
                            consecutiveRetries = 0
                            // If total size was still unknown and server gave less than requested chunk, stream reached EOF
                            if (knownTotal <= 0L && chunkRead < chunkSizeBytes) {
                                sigFile?.runCatching { delete() }
                                return StreamTransferOutcome.Success(downloaded)
                            }
                        } else {
                            consecutiveRetries++
                            lastError = "Download stalled at ${formatBytes(downloaded)}."
                        }
                    }

                    HttpURLConnection.HTTP_OK -> {
                        val lenHeader = conn.contentLengthLong.takeIf { it > 0L } ?: -1L
                        if (useGoogleVideoRangeQuery && isGoogleVideo) {
                            // googlevideo.com &range=start-end returns HTTP 200 with ONLY the requested chunk bytes
                            var chunkRead = 0L
                            var invalidPayload = false
                            val buffer = ByteArray(STREAM_BUFFER_BYTES)
                            targetFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
                            RandomAccessFile(targetFile, "rw").use { raf ->
                                raf.seek(rangeStart)
                                var currentPos = rangeStart
                                conn.inputStream.use { input ->
                                    while (true) {
                                        if (shouldPause?.invoke() == true) {
                                            return StreamTransferOutcome.Paused(
                                                downloaded,
                                                byNetwork = !(isNetworkReady?.invoke() ?: true),
                                            )
                                        }
                                        val read = input.read(buffer)
                                        if (read <= 0) break
                                        if (chunkRead == 0L && rangeStart == 0L && looksLikeHtmlOrErrorPayload(buffer, read)) {
                                            invalidPayload = true
                                            break
                                        }
                                        raf.write(buffer, 0, read)
                                        chunkRead += read
                                        currentPos += read
                                        if (currentPos > downloaded) {
                                            downloaded = currentPos
                                        }
                                        if (onProgress != null) {
                                            val nowMs = System.currentTimeMillis()
                                            if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || (knownTotal > 0L && downloaded >= knownTotal)) {
                                                lastEmitMs = nowMs
                                                val elapsedNs = (System.nanoTime() - transferStartNs).coerceAtLeast(1_000_000L)
                                                val speedBps = (downloaded * 1_000_000_000L) / elapsedNs
                                                onProgress(downloaded, knownTotal, speedBps)
                                            }
                                        }
                                    }
                                }
                            }
                            if (invalidPayload) {
                                targetFile.delete()
                                sigFile?.runCatching { delete() }
                                return StreamTransferOutcome.Failure(
                                    reason = "Source returned an error page instead of media.",
                                    retryable = false,
                                )
                            }

                            if (chunkRead > 0L) {
                                consecutiveRetries = 0
                                val expectedChunk = rangeEnd - rangeStart + 1L
                                if (knownTotal > 0L && downloaded >= knownTotal) {
                                    sigFile?.runCatching { delete() }
                                    return StreamTransferOutcome.Success(downloaded)
                                }
                                if (knownTotal <= 0L && chunkRead < expectedChunk) {
                                    sigFile?.runCatching { delete() }
                                    return StreamTransferOutcome.Success(downloaded)
                                }
                            } else {
                                consecutiveRetries++
                                lastError = "Download stalled at ${formatBytes(downloaded)}."
                            }
                        } else {
                            if (lenHeader > 0L) {
                                knownTotal = lenHeader
                                serverConfirmedTotal = lenHeader
                                sigFile?.runCatching { writeText(lenHeader.toString()) }
                            }
                            if (rangeStart > 0L) {
                                if (isGoogleVideo && !useGoogleVideoRangeQuery) {
                                    useGoogleVideoRangeQuery = true
                                    consecutiveRetries++
                                    lastError = "Switching to CDN range resume."
                                    continue
                                }
                                disableRangeHeader = true
                            }
                            if (parentDir != null && knownTotal > 0L) {
                                val freeBytes = availableDiskBytes(parentDir)
                                if (freeBytes in 1L until (knownTotal + MIN_FREE_DISK_HEADROOM_BYTES)) {
                                    return StreamTransferOutcome.Failure(
                                        reason = "Not enough device storage (${formatBytes(knownTotal)} required).",
                                        retryable = false,
                                    )
                                }
                            }
                            onProgress?.invoke(0L, knownTotal, 0L)

                            var copied = 0L
                            var invalidPayload = false
                            val buffer = ByteArray(STREAM_BUFFER_BYTES)
                            targetFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
                            RandomAccessFile(targetFile, "rw").use { raf ->
                                raf.setLength(0L)
                                raf.seek(0L)
                                downloaded = 0L
                                conn.inputStream.use { input ->
                                    while (true) {
                                        if (shouldPause?.invoke() == true) {
                                            return StreamTransferOutcome.Paused(
                                                downloaded,
                                                byNetwork = !(isNetworkReady?.invoke() ?: true),
                                            )
                                        }
                                        val read = input.read(buffer)
                                        if (read <= 0) break
                                        if (copied == 0L && looksLikeHtmlOrErrorPayload(buffer, read)) {
                                            invalidPayload = true
                                            break
                                        }
                                        raf.write(buffer, 0, read)
                                        copied += read
                                        if (copied > downloaded) {
                                            downloaded = copied
                                        }
                                        if (onProgress != null) {
                                            val nowMs = System.currentTimeMillis()
                                            if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || (knownTotal > 0L && downloaded >= knownTotal)) {
                                                lastEmitMs = nowMs
                                                val elapsedNs = (System.nanoTime() - transferStartNs).coerceAtLeast(1_000_000L)
                                                val speedBps = (downloaded * 1_000_000_000L) / elapsedNs
                                                onProgress(downloaded, knownTotal, speedBps)
                                            }
                                        }
                                    }
                                }
                            }
                            if (invalidPayload) {
                                targetFile.delete()
                                sigFile?.runCatching { delete() }
                                return StreamTransferOutcome.Failure(
                                    reason = "Source returned an error page instead of media.",
                                    retryable = false,
                                )
                            }

                            val verifiedExpected = if (lenHeader > 0L) lenHeader else serverConfirmedTotal
                            if (verifiedExpected > 0L && copied < verifiedExpected) {
                                downloaded = maxOf(downloaded, copied)
                                if (isGoogleVideo) {
                                    useGoogleVideoRangeQuery = true
                                }
                                consecutiveRetries++
                                lastError = "Connection interrupted at ${formatBytes(downloaded)} of ${formatBytes(verifiedExpected)}."
                                if (sleepCheckingPause((350L * consecutiveRetries).coerceAtMost(1500L))) {
                                    return StreamTransferOutcome.Paused(downloaded, byNetwork = !(isNetworkReady?.invoke() ?: true))
                                }
                            } else if (copied > 0L) {
                                sigFile?.runCatching { delete() }
                                return StreamTransferOutcome.Success(copied)
                            } else {
                                consecutiveRetries++
                                lastError = "Empty stream received from server."
                            }
                        }
                    }

                    400, 403 -> {
                        if (isGoogleVideo && !useGoogleVideoRangeQuery && !disableRangeHeader) {
                            useGoogleVideoRangeQuery = true
                            consecutiveRetries++
                            lastError = "Retrying stream with CDN range parameter."
                        } else if (!disableRangeHeader) {
                            targetFile.delete()
                            downloaded = 0L
                            useGoogleVideoRangeQuery = false
                            disableRangeHeader = true
                            consecutiveRetries++
                            lastError = "Retrying direct stream without Range header."
                        } else if (!omitRefererHeaders) {
                            targetFile.delete()
                            downloaded = 0L
                            omitRefererHeaders = true
                            useGoogleVideoRangeQuery = false
                            disableRangeHeader = true
                            consecutiveRetries++
                            lastError = "Retrying stream without referer header."
                        } else if (!useAlternateUa) {
                            targetFile.delete()
                            downloaded = 0L
                            useAlternateUa = true
                            useGoogleVideoRangeQuery = false
                            disableRangeHeader = true
                            consecutiveRetries++
                            lastError = "Retrying stream with alternate browser profile."
                        } else {
                            return StreamTransferOutcome.Failure(
                                reason = "Stream request failed (HTTP $code).",
                                httpCode = code,
                                retryable = false,
                            )
                        }
                    }

                    416 -> {
                        val cr = parseContentRangeHeader(conn.getHeaderField("Content-Range"))
                        if (cr != null && cr.totalBytes > 0L && downloaded >= cr.totalBytes) {
                            sigFile?.runCatching { delete() }
                            return StreamTransferOutcome.Success(downloaded)
                        }
                        if (!disableRangeHeader && downloaded == 0L) {
                            disableRangeHeader = true
                        }
                        targetFile.delete()
                        sigFile?.runCatching { delete() }
                        downloaded = 0L
                        consecutiveRetries++
                        lastError = "Range mismatch; restarting stream."
                    }

                    429, in 500..599 -> {
                        consecutiveRetries++
                        lastError = "Server busy (HTTP $code). Retrying..."
                        if (sleepCheckingPause((500L * consecutiveRetries).coerceAtMost(2000L))) {
                            return StreamTransferOutcome.Paused(downloaded, byNetwork = !(isNetworkReady?.invoke() ?: true))
                        }
                    }

                    else -> {
                        return StreamTransferOutcome.Failure(
                            reason = "Stream request failed (HTTP $code).",
                            httpCode = code,
                            retryable = false,
                        )
                    }
                }
            } catch (e: IOException) {
                downloaded = if (targetFile.exists()) targetFile.length() else 0L
                val netStillReady = isNetworkReady?.invoke() ?: hasWorkingInternet()
                if (shouldPause?.invoke() == true || !netStillReady) {
                    return StreamTransferOutcome.Paused(
                        downloadedBytes = downloaded,
                        byNetwork = !netStillReady,
                    )
                }
                consecutiveRetries++
                if (isGoogleVideo) {
                    useGoogleVideoRangeQuery = true
                }
                lastError = "Network interrupted (${e.localizedMessage ?: "timeout"})."
                if (consecutiveRetries <= MAX_CHUNK_RETRIES) {
                    if (sleepCheckingPause((400L * consecutiveRetries).coerceAtMost(2000L))) {
                        return StreamTransferOutcome.Paused(downloaded, byNetwork = !(isNetworkReady?.invoke() ?: true))
                    }
                }
            } catch (e: Exception) {
                val netStillReady = isNetworkReady?.invoke() ?: hasWorkingInternet()
                if (shouldPause?.invoke() == true || !netStillReady) {
                    downloaded = if (targetFile.exists()) targetFile.length() else 0L
                    return StreamTransferOutcome.Paused(
                        downloadedBytes = downloaded,
                        byNetwork = !netStillReady,
                    )
                }
                return StreamTransferOutcome.Failure(
                    reason = e.localizedMessage ?: "Download error occurred.",
                    retryable = false,
                )
            } finally {
                unregisterConnection(videoId, conn)
                runCatching { conn?.disconnect() }
            }
        }

        val finalNetReady = isNetworkReady?.invoke() ?: hasWorkingInternet()
        if (shouldPause?.invoke() == true || !finalNetReady) {
            return StreamTransferOutcome.Paused(
                downloadedBytes = if (targetFile.exists()) targetFile.length() else downloaded,
                byNetwork = !finalNetReady,
            )
        }
        return StreamTransferOutcome.Failure(
            reason = "$lastError Resume failed after $MAX_CHUNK_RETRIES attempts.",
            retryable = true,
        )
    }

    private fun availableDiskBytes(dir: File): Long {
        return runCatching {
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes
        }.getOrDefault(-1L)
    }

    private fun writeMetadataFile(file: File, item: DownloadedVideoItem) {
        val json = JSONObject().apply {
            put("videoId", item.videoId)
            put("youtubeVideoId", item.youtubeVideoId)
            put("youtubeUrl", item.youtubeUrl)
            put("title", item.title)
            put("channelName", item.channelName)
            put("channelId", item.channelId)
            put("durationText", item.durationText)
            put("qualityLabel", item.qualityLabel)
            put("sizeBytes", item.sizeBytes)
            put("folderPath", item.folderPath)
            put("localThumbPath", item.localThumbPath)
            put("localVideoPath", item.localVideoPath)
            put("publicUriString", item.publicUriString)
            put("storageLabel", item.storageLabel)
            put("downloadedAtMillis", item.downloadedAtMillis)
        }
        file.writeText(json.toString(2), Charsets.UTF_8)
    }

    private fun readMetadataFile(file: File, folder: File): DownloadedVideoItem? {
        if (!file.exists()) return null
        return runCatching {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val rawThumb = json.optString("localThumbPath", "")
            val validThumb = if (rawThumb.isNotBlank() && File(rawThumb).exists()) rawThumb else ""
            val rawVideo = json.optString("localVideoPath", "")
            val validLocalVideo = rawVideo.isNotBlank() && File(rawVideo).let { it.exists() && it.length() > 1024L }
            val publicUri = json.optString("publicUriString", "")
            val sizeBytes = json.optLong("sizeBytes", 0L)
            val hasVideoReady = validLocalVideo || (publicUri.startsWith("content://") && sizeBytes > 1024L)
            DownloadedVideoItem(
                videoId = json.optString("videoId", folder.name),
                youtubeVideoId = json.optString("youtubeVideoId", ""),
                youtubeUrl = json.optString("youtubeUrl", ""),
                title = json.optString("title", "Downloaded Video"),
                channelName = json.optString("channelName", "Creator"),
                channelId = json.optString("channelId", ""),
                durationText = json.optString("durationText", "0:00"),
                qualityLabel = json.optString("qualityLabel", "720p HD"),
                sizeBytes = sizeBytes,
                folderPath = json.optString("folderPath", folder.absolutePath),
                localThumbPath = validThumb,
                localVideoPath = if (validLocalVideo) rawVideo else "",
                publicUriString = publicUri,
                storageLabel = json.optString("storageLabel", "Device Storage"),
                downloadedAtMillis = json.optLong("downloadedAtMillis", file.lastModified()),
                hasLocalVideoFile = hasVideoReady,
                hasLocalThumbFile = validThumb.isNotBlank(),
            )
        }.getOrNull()
    }

    internal data class ContentRangeInfo(
        val startByte: Long,
        val endByte: Long,
        val totalBytes: Long,
    )

    companion object {
        const val MAX_CONCURRENT_DOWNLOADS = 10
        const val MAX_SHORTS_PRECACHE = 10
        private const val MAX_SHORTS_PRECACHE_DISK_CAP = 12
        private const val MIN_SHORT_PRECACHE_BYTES = 16L * 1024L
        private const val MAX_SHORT_PRECACHE_BYTES = 24L * 1024L * 1024L
        private const val MIN_PRECACHE_FREE_DISK_BYTES = 80L * 1024L * 1024L
        internal const val DEFAULT_RANGE_CHUNK_BYTES = 4L * 1024L * 1024L
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        private const val CONNECT_TIMEOUT_MS = 6_500
        private const val PLAYER_JSON_READ_TIMEOUT_MS = 8_000
        private const val STREAM_READ_TIMEOUT_MS = 18_000
        private const val MAX_CHUNK_RETRIES = 4
        private const val PROGRESS_EMIT_INTERVAL_MS = 140L
        private const val MIN_FREE_DISK_HEADROOM_BYTES = 4L * 1024L * 1024L

        internal fun evaluateRealInternetReachability(
            hasNetworkCapability: Boolean,
            isValidated: Boolean,
            httpProbeSucceeded: Boolean,
        ): Boolean = hasNetworkCapability && (isValidated || httpProbeSucceeded)

        fun buildShortPrecacheLookupKeys(
            videoId: String = "",
            youtubeVideoId: String = "",
            youtubeUrl: String = "",
        ): List<String> {
            fun sanitize(raw: String): String =
                raw.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)

            val parsedYt = YouTubeLinkParser.parse(youtubeUrl)?.videoId.orEmpty()
            val canonical = SocialMediaLinkHelper.canonicalMediaKey(
                youtubeUrl.ifBlank { youtubeVideoId }
            )
            return listOf(
                sanitize(videoId),
                sanitize(parsedYt),
                sanitize(youtubeVideoId),
                sanitize(canonical),
            ).filter { it.isNotBlank() }.distinct()
        }

        fun selectOfflinePlayableShortsFeed(
            allVideos: List<VideoPost>,
            downloadedItems: List<DownloadedVideoItem>,
            cachedShortPaths: Map<String, String>,
            maxPreCachedCount: Int = MAX_SHORTS_PRECACHE,
        ): List<VideoPost> {
            val readyDownloadedIds = downloadedItems
                .asSequence()
                .filter { it.hasLocalVideoFile }
                .map { it.videoId }
                .toHashSet()
            val shortsInFeed = allVideos.filter { it.parsedType == VideoType.SHORT }
                .ifEmpty { allVideos }
            val byId = allVideos.associateBy { it.id }

            val cachedFromFeed = ArrayList<VideoPost>(maxPreCachedCount + 4)
            var preCachedAdded = 0
            for (video in shortsInFeed) {
                val keys = buildShortPrecacheLookupKeys(
                    videoId = video.id,
                    youtubeVideoId = video.youtubeVideoId,
                    youtubeUrl = video.youtubeUrl,
                )
                val isDownloaded = video.id in readyDownloadedIds
                val isPreCached = keys.any { !cachedShortPaths[it].isNullOrBlank() }
                if (isDownloaded) {
                    cachedFromFeed += video
                } else if (isPreCached && preCachedAdded < maxPreCachedCount) {
                    cachedFromFeed += video
                    preCachedAdded++
                }
            }

            val downloadedExtras = downloadedItems
                .asSequence()
                .filter { it.hasLocalVideoFile }
                .map { dl ->
                    byId[dl.videoId] ?: VideoPost(
                        id = dl.videoId,
                        channelId = dl.channelId,
                        channelName = dl.channelName.ifBlank { "Offline" },
                        youtubeUrl = dl.youtubeUrl,
                        youtubeVideoId = dl.youtubeVideoId,
                        thumbnailUrl = if (dl.youtubeVideoId.isNotBlank()) "https://img.youtube.com/vi/${dl.youtubeVideoId}/hqdefault.jpg" else "",
                        title = dl.title.ifBlank { "Offline Video" },
                        category = "Downloads",
                        durationText = dl.durationText.ifBlank { "OFFLINE" },
                        videoType = VideoType.SHORT.name,
                    )
                }
                .toList()

            return (cachedFromFeed + downloadedExtras).distinctBy { it.id }
        }

        private const val IOS_UA = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_1 like Mac OS X;)"
        private const val ANDROID_VR_UA = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val ANDROID_MUSIC_UA = "com.google.android.apps.youtube.music/7.29.52 (Linux; U; Android 14) gzip"
        private const val ANDROID_UA = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
        private const val TIKTOK_ANDROID_APP_UA =
            "com.zhiliaoapp.musically/2023501030 (Linux; U; Android 13; en_US; Pixel 7; Build/TD1A.220804.031; Cronet/TTNetVersion:b4d74d15)"
        private const val TV_EMBED_UA = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"
        private const val MOBILE_WEB_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        internal fun isBrowserUserAgent(ua: String): Boolean =
            ua == TV_EMBED_UA || ua == MOBILE_WEB_UA || ua == DESKTOP_CHROME_UA

        internal fun isSameOrCdnHost(
            initialHost: String,
            currentHost: String,
            refererUrl: String? = null,
        ): Boolean {
            if (initialHost.isBlank() || currentHost.isBlank()) return false
            if (currentHost == initialHost) return true
            val refererHost = refererUrl?.let { originForUrl(it).substringAfter("://").lowercase() }.orEmpty()
            val groups = listOf(
                listOf("tiktok.com", "tiktokv.com", "tiktokcdn", "muscdn.com", "tikwm.com", "byteoversea", "ibytedtos", "akamaized.net"),
                listOf("snackvideo.com", "sck.io", "kwai.com", "kwimgs.com", "yximgs.com", "kwaicdn.com", "kuaishou.com"),
                listOf("instagram.com", "instagr.am", "cdninstagram.com", "facebook.com", "fb.com", "fb.watch", "fbcdn.net", "fbsbx.com"),
                listOf("snapchat.com", "sc-cdn.net"),
                listOf("t.me", "telegram.me", "telegram.dog", "cdn-telegram.org", "telesco.pe"),
            )
            return groups.any { group ->
                val currentInGroup = group.any { currentHost.contains(it, ignoreCase = true) }
                val sourceInGroup = group.any { initialHost.contains(it, ignoreCase = true) || refererHost.contains(it, ignoreCase = true) }
                currentInGroup && sourceInGroup
            }
        }

        internal fun originForUrl(url: String): String {
            return runCatching {
                val parsed = URL(url)
                if (parsed.protocol.isNullOrBlank() || parsed.host.isNullOrBlank()) "" else "${parsed.protocol}://${parsed.host}"
            }.getOrDefault("")
        }

        internal fun isGoogleVideoUrl(url: String): Boolean =
            url.contains("googlevideo.com", ignoreCase = true) ||
                url.contains("/videoplayback", ignoreCase = true)

        internal fun appendOrReplaceRangeParam(url: String, start: Long, end: Long): String {
            val cleaned = url.replace(Regex("([?&])range=[^&]*"), "$1")
                .replace("?&", "?")
                .trimEnd('&', '?')
            val sep = if (cleaned.contains('?')) '&' else '?'
            return "$cleaned${sep}range=$start-$end"
        }

        private fun estimateUnknownProgress(loadedBytes: Long): Float {
            if (loadedBytes <= 0L) return 0.05f
            val f = loadedBytes.toFloat()
            return (0.05f + (f / (f + 18f * 1024f * 1024f)) * 0.85f).coerceIn(0.05f, 0.90f)
        }

        internal fun parseContentRangeHeader(header: String?): ContentRangeInfo? {
            if (header.isNullOrBlank()) return null
            val trimmed = header.trim()
            val afterUnit = trimmed.substringAfter("bytes ", missingDelimiterValue = "").trim()
            if (afterUnit.isEmpty()) return null
            val slashIdx = afterUnit.indexOf('/')
            if (slashIdx <= 0) return null
            val rangePart = afterUnit.substring(0, slashIdx).trim()
            val totalPart = afterUnit.substring(slashIdx + 1).trim()
            val total = if (totalPart == "*") -1L else (totalPart.toLongOrNull() ?: -1L)
            if (rangePart == "*") {
                return ContentRangeInfo(startByte = -1L, endByte = -1L, totalBytes = total)
            }
            val dashIdx = rangePart.indexOf('-')
            if (dashIdx <= 0) return null
            val start = rangePart.substring(0, dashIdx).toLongOrNull() ?: return null
            val end = rangePart.substring(dashIdx + 1).toLongOrNull() ?: return null
            return ContentRangeInfo(startByte = start, endByte = end, totalBytes = total)
        }

        internal fun extractClenFromUrl(url: String): Long {
            val match = Regex("[?&]clen=(\\d+)").find(url) ?: return -1L
            return match.groupValues[1].toLongOrNull() ?: -1L
        }

        private fun extractFormatContentLength(fmt: JSONObject, url: String): Long {
            val raw = fmt.optString("contentLength", "").toLongOrNull()
                ?: fmt.optLong("contentLength", -1L).takeIf { it > 0L }
            return raw ?: extractClenFromUrl(url)
        }

        fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return ""
            val kb = bytesPerSec / 1024.0
            val mb = kb / 1024.0
            return when {
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB/s", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB/s", kb)
                else -> "$bytesPerSec B/s"
            }
        }

        private fun hasOnlyCipheredFormats(streamingData: JSONObject): Boolean {
            val formats = streamingData.optJSONArray("formats")
            val adaptive = streamingData.optJSONArray("adaptiveFormats")
            var hasAny = false
            listOfNotNull(formats, adaptive).forEach { arr ->
                for (i in 0 until arr.length()) {
                    val fmt = arr.optJSONObject(i) ?: continue
                    hasAny = true
                    if (fmt.optString("url", "").isNotBlank()) return false
                }
            }
            return hasAny
        }

        internal fun resolveHonestQualityBadge(requested: DownloadQuality, actualHeight: Int): String {
            if (requested.audioOnly || actualHeight <= 0) return requested.badge
            return when {
                actualHeight >= 2160 -> "4K 2160p"
                actualHeight >= 1440 -> "2K 1440p"
                actualHeight >= 1080 -> "1080p HD"
                actualHeight >= 720 -> "720p HD"
                else -> "${actualHeight}p"
            }
        }

        private fun pickBestMuxedMp4WithHeightAndSize(streamingData: JSONObject, maxHeight: Int): Triple<String, Long, Int>? {
            val formats = streamingData.optJSONArray("formats") ?: return null
            var bestUrl: String? = null
            var bestLen = -1L
            var bestHeight = -1
            for (i in 0 until formats.length()) {
                val fmt = formats.optJSONObject(i) ?: continue
                val mime = fmt.optString("mimeType", "")
                val url = fmt.optString("url", "")
                val height = fmt.optInt("height", 0)
                if (url.isNotBlank() && mime.contains("video/mp4", ignoreCase = true) && height in 1..maxHeight) {
                    if (height > bestHeight) {
                        bestHeight = height
                        bestUrl = url
                        bestLen = extractFormatContentLength(fmt, url)
                    }
                }
            }
            return bestUrl?.let { Triple(it, bestLen, bestHeight) }
        }

        private fun pickBestMuxedMp4WithSize(streamingData: JSONObject, maxHeight: Int): Pair<String, Long>? =
            pickBestMuxedMp4WithHeightAndSize(streamingData, maxHeight)?.let { it.first to it.second }

        internal data class AdaptiveVideoPick(
            val url: String,
            val contentLength: Long,
            val height: Int,
            val isWebm: Boolean,
            val codecPriority: Int,
            val isMediaMuxerCompatible: Boolean = true,
        )

        /**
         * Selects highest-resolution adaptive tracks up to maxHeight (up to 4K 2160p),
         * prioritizing H.264 (avc1) MP4 and WebM VP9 (for MUXER_OUTPUT_WEBM) and filtering out
         * VP9-in-MP4 / AV1 streams that fail Android MediaMuxer.
         */
        internal fun evaluateAdaptiveMimeCodec(mime: String): Pair<Boolean, Int> {
            val isMp4 = mime.contains("video/mp4", ignoreCase = true)
            val isWebm = mime.contains("video/webm", ignoreCase = true)
            if (!isMp4 && !isWebm) return false to 0

            val isAv1 = mime.contains("av01", ignoreCase = true)
            val isVp9 = mime.contains("vp09", ignoreCase = true) || mime.contains("vp9", ignoreCase = true)
            val isMuxerCompatible = (!isAv1) && !(isMp4 && isVp9)

            val codecPriority = when {
                isMp4 && (mime.contains("avc1", ignoreCase = true) || !mime.contains("codecs=", ignoreCase = true)) -> 400
                isMp4 && (mime.contains("hev1", ignoreCase = true) || mime.contains("hvc1", ignoreCase = true)) -> 320
                isWebm && mime.contains("vp09", ignoreCase = true) -> 240
                isWebm && mime.contains("vp9", ignoreCase = true) -> 230
                isWebm && !isAv1 -> 180
                isMp4 && isVp9 -> 120
                isAv1 -> 80
                else -> 90
            }
            return isMuxerCompatible to codecPriority
        }

        internal fun pickAdaptiveVideoCandidatesWithSize(
            streamingData: JSONObject,
            maxHeight: Int,
        ): List<AdaptiveVideoPick> {
            val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: return emptyList()
            val picks = mutableListOf<AdaptiveVideoPick>()

            for (i in 0 until adaptive.length()) {
                val fmt = adaptive.optJSONObject(i) ?: continue
                val mime = fmt.optString("mimeType", "")
                val url = fmt.optString("url", "")
                val height = fmt.optInt("height", 0)
                if (url.isBlank() || height !in 1..maxHeight) continue

                val isWebm = mime.contains("video/webm", ignoreCase = true)
                val isMp4 = mime.contains("video/mp4", ignoreCase = true)
                if (!isMp4 && !isWebm) continue

                val (isMuxerCompatible, codecPriority) = evaluateAdaptiveMimeCodec(mime)
                picks += AdaptiveVideoPick(
                    url = url,
                    contentLength = extractFormatContentLength(fmt, url),
                    height = height,
                    isWebm = isWebm,
                    codecPriority = codecPriority,
                    isMediaMuxerCompatible = isMuxerCompatible,
                )
            }

            return picks
                .sortedWith(
                    compareByDescending<AdaptiveVideoPick> { it.isMediaMuxerCompatible }
                        .thenByDescending { it.height }
                        .thenByDescending { it.codecPriority }
                )
                .distinctBy { it.url }
        }

        /**
         * Prioritizes H.264 (avc1) adaptive MP4 tracks over AV1 (av01) for MP4 adaptive streams.
         */
        internal fun pickAdaptiveMp4VideoWithSize(streamingData: JSONObject, maxHeight: Int): Pair<String, Long>? {
            val bestMp4 = pickAdaptiveVideoCandidatesWithSize(streamingData, maxHeight)
                .firstOrNull { !it.isWebm }
            return bestMp4?.let { it.url to it.contentLength }
        }

        internal fun pickBestWebmAudioFormatWithSize(streamingData: JSONObject): Pair<String, Long>? {
            val firstWebm = pickAudioCandidatesWithSize(streamingData).firstOrNull { it.third }
            return firstWebm?.let { it.first to it.second }
        }

        internal fun pickAudioCandidatesWithSize(streamingData: JSONObject): List<Triple<String, Long, Boolean>> {
            val adaptive = streamingData.optJSONArray("adaptiveFormats")
            val formats = streamingData.optJSONArray("formats")
            val m4aItems = mutableListOf<Triple<String, Long, Int>>()
            val webmItems = mutableListOf<Triple<String, Long, Int>>()

            listOfNotNull(adaptive, formats).forEachIndexed { arrIdx, arr ->
                val isAdaptiveBonus = if (arrIdx == 0 && adaptive != null) 1_000_000 else 0
                for (i in 0 until arr.length()) {
                    val fmt = arr.optJSONObject(i) ?: continue
                    val mime = fmt.optString("mimeType", "")
                    val url = fmt.optString("url", "")
                    if (url.isBlank()) continue
                    if (mime.contains("ec-3", ignoreCase = true) || mime.contains("ac-3", ignoreCase = true)) {
                        continue
                    }
                    val bitrate = fmt.optInt("bitrate", fmt.optInt("averageBitrate", 0))
                    val len = extractFormatContentLength(fmt, url)
                    if (mime.contains("audio/mp4", ignoreCase = true)) {
                        val mp4aBonus = if (mime.contains("mp4a", ignoreCase = true) || !mime.contains("codecs=", ignoreCase = true)) 500_000 else 0
                        m4aItems += Triple(url, len, isAdaptiveBonus + mp4aBonus + bitrate.coerceAtMost(499_999))
                    } else if (mime.contains("audio/webm", ignoreCase = true)) {
                        webmItems += Triple(url, len, isAdaptiveBonus + bitrate.coerceAtMost(499_999))
                    }
                }
            }
            val sortedM4a = m4aItems.sortedByDescending { it.third }.map { Triple(it.first, it.second, false) }
            val sortedWebm = webmItems.sortedByDescending { it.third }.map { Triple(it.first, it.second, true) }
            return (sortedM4a + sortedWebm).distinctBy { it.first }
        }

        internal fun pickBestM4aAudioFormatWithSize(streamingData: JSONObject): Pair<String, Long>? {
            val firstM4a = pickAudioCandidatesWithSize(streamingData).firstOrNull { !it.third }
            return firstM4a?.let { it.first to it.second }
        }

        internal fun pickBestAudioFormatWithSize(streamingData: JSONObject): Pair<String, Long>? {
            val firstM4a = pickAudioCandidatesWithSize(streamingData).firstOrNull { !it.third }
            if (firstM4a != null) return firstM4a.first to firstM4a.second
            val firstAny = pickAudioCandidatesWithSize(streamingData).firstOrNull()
            return firstAny?.let { it.first to it.second }
        }

        internal fun buildSocialMp4ProbeResultForPlatform(
            platformLabel: String,
            maxHeight: Int,
            hdBytes: Long = -1L,
            stdBytes: Long = -1L,
            audioBytes: Long = -1L,
        ): MediaDownloadProbeResult {
            val normalizedMax = maxHeight.coerceIn(480, 2160)
            val bestTier = when {
                normalizedMax >= 2000 -> 2160
                normalizedMax >= 1400 -> 1440
                normalizedMax >= 1000 -> 1080
                normalizedMax >= 700 -> 720
                else -> 480
            }
            val recommended = when {
                bestTier >= 2160 -> DownloadQuality.ULTRA_HD_4K
                bestTier >= 1440 -> DownloadQuality.QHD_1440P
                bestTier >= 1080 -> DownloadQuality.FULL_HD_1080P
                bestTier >= 720 -> DownloadQuality.HD_720P
                else -> DownloadQuality.SD_480P
            }
            val allQualities = if (bestTier >= 720) {
                listOf(
                    DownloadQuality.ULTRA_HD_4K,
                    DownloadQuality.QHD_1440P,
                    DownloadQuality.FULL_HD_1080P,
                    DownloadQuality.HD_720P,
                    DownloadQuality.AUDIO_HD,
                )
            } else {
                listOf(
                    DownloadQuality.SD_480P,
                    DownloadQuality.AUDIO_HD,
                )
            }
            val options = allQualities.mapNotNull { q ->
                val available = q.audioOnly || q.maxHeight <= bestTier
                if (!available) return@mapNotNull null
                val est = when {
                    q.audioOnly -> audioBytes
                    q.maxHeight >= 1080 -> hdBytes
                    else -> stdBytes.takeIf { it > 0L } ?: hdBytes
                }
                val labelText = when (q) {
                    DownloadQuality.ULTRA_HD_4K -> "4K UHD (2160p)"
                    DownloadQuality.QHD_1440P -> "2K QHD (1440p)"
                    DownloadQuality.FULL_HD_1080P -> "MP4 Full HD (1080p)"
                    DownloadQuality.HD_720P -> "MP4 720p HD"
                    DownloadQuality.SD_480P -> "MP4 480p Standard"
                    DownloadQuality.AUDIO_HD -> "MP3 / M4A"
                }
                ProbedQualityOption(
                    quality = q,
                    available = true,
                    isNativeBest = !q.audioOnly && q.maxHeight == bestTier,
                    estimatedBytes = est,
                    resolutionText = labelText,
                )
            }
            return MediaDownloadProbeResult(
                maxNativeHeight = normalizedMax,
                platformLabel = platformLabel,
                options = options,
                recommendedQuality = recommended,
                isYouTubeSource = false,
            )
        }

        internal fun buildDefaultProbeResultForPlatform(
            platformLabel: String,
            maxHeight: Int,
            hdBytes: Long = -1L,
            stdBytes: Long = -1L,
            audioBytes: Long = -1L,
        ): MediaDownloadProbeResult {
            val normalizedMax = maxHeight.coerceIn(480, 2160)
            val bestTier = when {
                normalizedMax >= 2000 -> 2160
                normalizedMax >= 1400 -> 1440
                normalizedMax >= 1000 -> 1080
                normalizedMax >= 700 -> 720
                else -> 480
            }
            val options = DownloadQuality.entries.map { q ->
                val avail = q.audioOnly || q.maxHeight <= bestTier
                val est = when {
                    q.audioOnly -> audioBytes
                    q.maxHeight >= 1080 -> hdBytes
                    else -> stdBytes.takeIf { it > 0L } ?: hdBytes
                }
                ProbedQualityOption(
                    quality = q,
                    available = avail,
                    isNativeBest = !q.audioOnly && q.maxHeight == bestTier,
                    estimatedBytes = if (avail) est else -1L,
                    resolutionText = when {
                        q.audioOnly -> "MP3 / M4A"
                        !avail -> "Source max ${normalizedMax}p"
                        else -> "${q.maxHeight}p"
                    },
                )
            }
            val recommended = when {
                bestTier >= 2160 -> DownloadQuality.ULTRA_HD_4K
                bestTier >= 1440 -> DownloadQuality.QHD_1440P
                bestTier >= 1080 -> DownloadQuality.FULL_HD_1080P
                bestTier >= 720 -> DownloadQuality.HD_720P
                else -> DownloadQuality.SD_480P
            }
            return MediaDownloadProbeResult(
                maxNativeHeight = normalizedMax,
                platformLabel = platformLabel,
                options = options,
                recommendedQuality = recommended,
                isYouTubeSource = true,
            )
        }

        internal fun isRejectedNonMediaContentType(contentTypeLower: String): Boolean {
            if (contentTypeLower.isBlank()) return false
            return contentTypeLower.startsWith("text/html") ||
                contentTypeLower.startsWith("application/xhtml") ||
                contentTypeLower.startsWith("application/json") ||
                contentTypeLower.startsWith("text/plain") ||
                contentTypeLower.startsWith("application/xml") ||
                contentTypeLower.startsWith("text/xml")
        }

        internal fun looksLikeHtmlOrErrorPayload(buffer: ByteArray, length: Int): Boolean {
            if (length <= 0) return false
            val snippet = String(buffer, 0, minOf(length, 96), Charsets.UTF_8).trimStart().lowercase()
            return snippet.startsWith("<!doctype") ||
                snippet.startsWith("<html") ||
                snippet.startsWith("<?xml") ||
                snippet.startsWith("{\"error") ||
                snippet.startsWith("{\"code\"") ||
                snippet.startsWith("{\"status\":\"error")
        }

        internal fun parsePipedStreamsJson(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val candidates = mutableListOf<MediaStreamCandidate>()
                val audioArr = root.optJSONArray("audioStreams")
                val videoArr = root.optJSONArray("videoStreams")

                val m4aAudioPicks = mutableListOf<Pair<String, Long>>()
                val anyAudioPicks = mutableListOf<Triple<String, Long, Boolean>>()
                if (audioArr != null) {
                    for (i in 0 until audioArr.length()) {
                        val a = audioArr.optJSONObject(i) ?: continue
                        val url = a.optString("url", "").trim()
                        if (!url.startsWith("http")) continue
                        val mime = a.optString("mimeType", "").lowercase()
                        val bytes = a.optLong("contentLength", -1L).takeIf { it > 0L } ?: -1L
                        val isWebm = "webm" in mime || "opus" in mime
                        anyAudioPicks += Triple(url, bytes, isWebm)
                        if (!isWebm) m4aAudioPicks += url to bytes
                    }
                }

                if (audioOnly) {
                    anyAudioPicks.forEach { (url, bytes, isWebm) ->
                        candidates += MediaStreamCandidate(
                            primaryUrl = url,
                            primaryExpectedBytes = bytes,
                            userAgent = userAgent,
                            audioOnly = true,
                            isWebmAudio = isWebm,
                        )
                    }
                } else if (videoArr != null) {
                    val muxedList = mutableListOf<Triple<String, Long, Int>>()
                    val adaptiveList = mutableListOf<AdaptiveVideoPick>()
                    for (i in 0 until videoArr.length()) {
                        val v = videoArr.optJSONObject(i) ?: continue
                        val url = v.optString("url", "").trim()
                        if (!url.startsWith("http")) continue
                        val qualityStr = v.optString("quality", "")
                        val height = v.optInt("height", 0).takeIf { it > 0 }
                            ?: Regex("(\\d{3,4})p").find(qualityStr)?.groupValues?.get(1)?.toIntOrNull()
                            ?: 0
                        if (height !in 1..maxHeight) continue
                        val mime = v.optString("mimeType", "").lowercase()
                        val bytes = v.optLong("contentLength", -1L).takeIf { it > 0L } ?: -1L
                        val videoOnly = v.optBoolean("videoOnly", true)
                        val isWebm = "webm" in mime
                        if (!videoOnly && "mp4" in mime) {
                            muxedList += Triple(url, bytes, height)
                        } else {
                            adaptiveList += AdaptiveVideoPick(
                                url = url,
                                contentLength = bytes,
                                height = height,
                                isWebm = isWebm,
                                codecPriority = if (!isWebm) 200 else 100,
                            )
                        }
                    }
                    val bestM4a = m4aAudioPicks.firstOrNull()
                    val bestWebmAudio = anyAudioPicks.firstOrNull { it.third }?.let { it.first to it.second }
                    adaptiveList.sortedWith(compareByDescending<AdaptiveVideoPick> { it.height }.thenByDescending { it.codecPriority })
                        .forEach { pick ->
                            val audioPair = if (pick.isWebm) bestWebmAudio else bestM4a
                            if (audioPair != null) {
                                candidates += MediaStreamCandidate(
                                    primaryUrl = pick.url,
                                    secondaryAudioUrl = audioPair.first,
                                    primaryExpectedBytes = pick.contentLength,
                                    secondaryExpectedBytes = audioPair.second,
                                    userAgent = userAgent,
                                    audioOnly = false,
                                    isWebmVideo = pick.isWebm,
                                    actualHeight = pick.height,
                                )
                            }
                        }
                    muxedList.sortedByDescending { it.third }.forEach { (u, b, h) ->
                        candidates += MediaStreamCandidate(
                            primaryUrl = u,
                            primaryExpectedBytes = b,
                            userAgent = userAgent,
                            audioOnly = false,
                            actualHeight = h,
                        )
                    }
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseInvidiousVideoJson(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val normalized = JSONObject().apply {
                    root.optJSONArray("formatStreams")?.let { put("formats", it) }
                    root.optJSONArray("adaptiveFormats")?.let { put("adaptiveFormats", it) }
                }
                val candidates = mutableListOf<MediaStreamCandidate>()
                val wrapped = JSONObject().apply { put("streamingData", normalized) }
                val m4a = pickBestM4aAudioFormatWithSize(normalized)
                if (audioOnly) {
                    pickAudioCandidatesWithSize(normalized).forEach { (u, len, isWebm) ->
                        candidates += MediaStreamCandidate(
                            primaryUrl = u,
                            primaryExpectedBytes = len,
                            userAgent = userAgent,
                            audioOnly = true,
                            isWebmAudio = isWebm,
                        )
                    }
                } else {
                    pickAdaptiveVideoCandidatesWithSize(normalized, maxHeight).forEach { pick ->
                        val aPair = if (pick.isWebm) pickBestWebmAudioFormatWithSize(normalized) else m4a
                        if (aPair != null) {
                            candidates += MediaStreamCandidate(
                                primaryUrl = pick.url,
                                secondaryAudioUrl = aPair.first,
                                primaryExpectedBytes = pick.contentLength,
                                secondaryExpectedBytes = aPair.second,
                                userAgent = userAgent,
                                audioOnly = false,
                                isWebmVideo = pick.isWebm,
                                actualHeight = pick.height,
                            )
                        }
                    }
                    pickBestMuxedMp4WithHeightAndSize(normalized, maxHeight)?.let { (u, len, h) ->
                        candidates += MediaStreamCandidate(
                            primaryUrl = u,
                            primaryExpectedBytes = len,
                            userAgent = userAgent,
                            audioOnly = false,
                            actualHeight = h,
                        )
                    }
                }
                if (candidates.isEmpty()) {
                    pickBestMediaFormatUrl(wrapped, maxHeight, audioOnly)?.let { url ->
                        candidates += MediaStreamCandidate(
                            primaryUrl = url,
                            userAgent = userAgent,
                            audioOnly = audioOnly,
                            requiresAudioExtraction = audioOnly,
                        )
                    }
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun pickBestMp4FormatUrl(playerJson: JSONObject, maxHeight: Int): String? =
            pickBestMediaFormatUrl(playerJson, maxHeight, audioOnly = false)

        internal fun pickBestMediaFormatUrl(
            playerJson: JSONObject,
            maxHeight: Int,
            audioOnly: Boolean,
        ): String? {
            val streamingData = playerJson.optJSONObject("streamingData") ?: return null
            if (audioOnly) {
                return pickBestAudioFormatWithSize(streamingData)?.first
            }

            val muxed = pickBestMuxedMp4WithHeightAndSize(streamingData, maxHeight)
            val topAdaptive = pickAdaptiveVideoCandidatesWithSize(streamingData, maxHeight).firstOrNull()
            if (topAdaptive != null && (muxed == null || topAdaptive.height > muxed.third)) {
                return topAdaptive.url
            }
            if (muxed != null) return muxed.first

            val formats = streamingData.optJSONArray("formats")
            val adaptive = streamingData.optJSONArray("adaptiveFormats")
            listOfNotNull(formats, adaptive).forEach { arr ->
                for (i in 0 until arr.length()) {
                    val fmt = arr.optJSONObject(i) ?: continue
                    val mime = fmt.optString("mimeType", "")
                    val url = fmt.optString("url", "")
                    if (url.isNotBlank() && (mime.contains("video/mp4", ignoreCase = true) || mime.contains("video/webm", ignoreCase = true))) {
                        return url
                    }
                }
            }
            return null
        }

        internal fun parseSocialApiCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                if (root.optInt("code", -1) != 0) {
                    val err = root.optString("msg", "").trim()
                    val lowerErr = err.lowercase()
                    val isPermanentError = err.isNotBlank() && (
                        "private" in lowerErr ||
                            "deleted" in lowerErr ||
                            "not exist" in lowerErr ||
                            "unavailable" in lowerErr ||
                            "removed" in lowerErr ||
                            "copyright" in lowerErr
                        )
                    return@runCatching if (isPermanentError) {
                        ClientResolutionOutcome(restrictionMessage = err)
                    } else {
                        ClientResolutionOutcome()
                    }
                }
                val data = root.optJSONObject("data") ?: return@runCatching ClientResolutionOutcome()
                fun normalizeTikWmUrl(raw: String): String? {
                    val trimmed = raw.trim()
                    if (trimmed.isBlank()) return null
                    return when {
                        trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
                        trimmed.startsWith("//") -> "https:$trimmed"
                        trimmed.startsWith("/") -> "https://www.tikwm.com$trimmed"
                        else -> null
                    }
                }
                fun refererFor(url: String): String? =
                    if ("tikwm.com" in url.lowercase()) "https://www.tikwm.com/" else "https://www.tiktok.com/"

                val candidates = mutableListOf<MediaStreamCandidate>()
                val hdPlay = normalizeTikWmUrl(data.optString("hdplay", ""))
                val play = normalizeTikWmUrl(data.optString("play", ""))
                val wmPlay = normalizeTikWmUrl(data.optString("wmplay", ""))
                val music = normalizeTikWmUrl(data.optString("music", ""))
                val hdSize = data.optLong("hd_size", -1L).takeIf { it > 0L } ?: -1L
                val stdSize = data.optLong("size", -1L).takeIf { it > 0L } ?: -1L

                val imagesArr = data.optJSONArray("images")
                val hasImagesOnly = imagesArr != null && imagesArr.length() > 0 &&
                    hdPlay == null && play == null && wmPlay == null

                if (audioOnly) {
                    if (music != null) {
                        candidates += MediaStreamCandidate(
                            primaryUrl = music,
                            primaryExpectedBytes = -1L,
                            userAgent = userAgent,
                            audioOnly = true,
                            isMp3Audio = music.contains(".mp3", ignoreCase = true) || !music.contains(".m4a", ignoreCase = true),
                            refererUrl = refererFor(music),
                        )
                    }
                    val fallbackVideo = play ?: hdPlay ?: wmPlay
                    if (fallbackVideo != null) {
                        candidates += MediaStreamCandidate(
                            primaryUrl = fallbackVideo,
                            primaryExpectedBytes = stdSize,
                            userAgent = userAgent,
                            audioOnly = true,
                            requiresAudioExtraction = true,
                            refererUrl = refererFor(fallbackVideo),
                        )
                    }
                } else {
                    val ordered = if (maxHeight >= 720) {
                        listOfNotNull(
                            hdPlay?.let { it to hdSize },
                            play?.let { it to stdSize },
                            wmPlay?.let { it to stdSize },
                        )
                    } else {
                        listOfNotNull(
                            play?.let { it to stdSize },
                            hdPlay?.let { it to hdSize },
                            wmPlay?.let { it to stdSize },
                        )
                    }
                    val mp4First = ordered.filterNot { isLowRes3gpOrFlv(it.first) }.ifEmpty { ordered }
                    mp4First.distinctBy { it.first }.forEach { (url, size) ->
                        candidates += MediaStreamCandidate(
                            primaryUrl = url,
                            primaryExpectedBytes = size,
                            userAgent = userAgent,
                            audioOnly = false,
                            refererUrl = refererFor(url),
                        )
                    }
                    if (candidates.isEmpty() && music != null && !hasImagesOnly) {
                        candidates += MediaStreamCandidate(
                            primaryUrl = music,
                            primaryExpectedBytes = -1L,
                            userAgent = userAgent,
                            audioOnly = true,
                            isMp3Audio = music.contains(".mp3", ignoreCase = true) || !music.contains(".m4a", ignoreCase = true),
                            refererUrl = refererFor(music),
                        )
                    }
                }
                val slideshowNotice = if (hasImagesOnly && !audioOnly) {
                    "This TikTok post is a photo slideshow (no video stream). Try HD Audio instead."
                } else {
                    null
                }
                ClientResolutionOutcome(candidates = candidates, restrictionMessage = slideshowNotice)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseTwitterSyndicationCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val variantsList = mutableListOf<Pair<String, Int>>()
                fun collectVariants(arr: org.json.JSONArray?) {
                    if (arr == null) return
                    for (i in 0 until arr.length()) {
                        val v = arr.optJSONObject(i) ?: continue
                        val contentType = v.optString("content_type", "")
                        val url = v.optString("url", "").trim()
                        if (url.startsWith("http") && (contentType.contains("mp4", true) || url.contains(".mp4", true))) {
                            variantsList += url to v.optInt("bitrate", 0)
                        }
                    }
                }
                collectVariants(root.optJSONObject("video")?.optJSONArray("variants"))
                val mediaDetails = root.optJSONArray("mediaDetails")
                if (mediaDetails != null) {
                    for (i in 0 until mediaDetails.length()) {
                        val m = mediaDetails.optJSONObject(i) ?: continue
                        collectVariants(m.optJSONObject("video_info")?.optJSONArray("variants"))
                    }
                }
                val ordered = if (maxHeight >= 720) {
                    variantsList.sortedByDescending { it.second }
                } else {
                    variantsList.sortedBy { it.second }
                }.map { it.first }.distinct()
                val candidates = ordered.map { url ->
                    MediaStreamCandidate(
                        primaryUrl = url,
                        userAgent = userAgent,
                        audioOnly = audioOnly,
                        requiresAudioExtraction = audioOnly,
                        refererUrl = "https://x.com/",
                    )
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseFxTwitterCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val tweet = root.optJSONObject("tweet") ?: return@runCatching ClientResolutionOutcome()
                val videos = tweet.optJSONObject("media")?.optJSONArray("videos") ?: return@runCatching ClientResolutionOutcome()
                val urls = mutableListOf<Pair<String, Int>>()
                for (i in 0 until videos.length()) {
                    val vid = videos.optJSONObject(i) ?: continue
                    val mainUrl = vid.optString("url", "").trim()
                    if (mainUrl.startsWith("http")) {
                        urls += mainUrl to vid.optInt("height", 720)
                    }
                    val formats = vid.optJSONArray("formats")
                    if (formats != null) {
                        for (j in 0 until formats.length()) {
                            val fmt = formats.optJSONObject(j) ?: continue
                            val u = fmt.optString("url", "").trim()
                            if (u.startsWith("http") && fmt.optString("container", "mp4").equals("mp4", true)) {
                                urls += u to fmt.optInt("bitrate", 0)
                            }
                        }
                    }
                }
                val sorted = if (maxHeight >= 720) urls.sortedByDescending { it.second } else urls.sortedBy { it.second }
                val candidates = sorted.map { it.first }.distinct().map { url ->
                    MediaStreamCandidate(
                        primaryUrl = url,
                        userAgent = userAgent,
                        audioOnly = audioOnly,
                        requiresAudioExtraction = audioOnly,
                        refererUrl = "https://x.com/",
                    )
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseRedditJsonCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val rootArr = org.json.JSONArray(jsonText)
                val postData = rootArr.optJSONObject(0)
                    ?.optJSONObject("data")
                    ?.optJSONArray("children")
                    ?.optJSONObject(0)
                    ?.optJSONObject("data")
                    ?: return@runCatching ClientResolutionOutcome()

                fun findRedditVideo(obj: JSONObject?): JSONObject? {
                    if (obj == null) return null
                    return obj.optJSONObject("secure_media")?.optJSONObject("reddit_video")
                        ?: obj.optJSONObject("media")?.optJSONObject("reddit_video")
                }

                val redditVideo = findRedditVideo(postData)
                    ?: postData.optJSONArray("crosspost_parent_list")?.optJSONObject(0)?.let(::findRedditVideo)
                    ?: return@runCatching ClientResolutionOutcome()

                val fallbackUrl = redditVideo.optString("fallback_url", "").replace("&amp;", "&").trim()
                if (!fallbackUrl.startsWith("http")) return@runCatching ClientResolutionOutcome()

                val baseVideoDir = fallbackUrl.substringBefore('?').substringBeforeLast('/')
                val audioUrls = listOf(
                    "$baseVideoDir/DASH_AUDIO_128.mp4",
                    "$baseVideoDir/DASH_AUDIO_64.mp4",
                    "$baseVideoDir/DASH_audio.mp4",
                )

                val candidates = mutableListOf<MediaStreamCandidate>()
                if (audioOnly) {
                    audioUrls.forEach { aUrl ->
                        candidates += MediaStreamCandidate(
                            primaryUrl = aUrl,
                            userAgent = userAgent,
                            audioOnly = true,
                            refererUrl = "https://www.reddit.com/",
                        )
                    }
                } else {
                    val hasAudioFlag = redditVideo.optBoolean("has_audio", true)
                    if (hasAudioFlag) {
                        audioUrls.forEach { aUrl ->
                            candidates += MediaStreamCandidate(
                                primaryUrl = fallbackUrl,
                                secondaryAudioUrl = aUrl,
                                userAgent = userAgent,
                                audioOnly = false,
                                actualHeight = redditVideo.optInt("height", maxHeight),
                                refererUrl = "https://www.reddit.com/",
                            )
                        }
                    }
                    candidates += MediaStreamCandidate(
                        primaryUrl = fallbackUrl,
                        userAgent = userAgent,
                        audioOnly = false,
                        actualHeight = redditVideo.optInt("height", maxHeight),
                        refererUrl = "https://www.reddit.com/",
                    )
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseVimeoConfigCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val progressive = root.optJSONObject("request")
                    ?.optJSONObject("files")
                    ?.optJSONArray("progressive")
                    ?: return@runCatching ClientResolutionOutcome()
                val items = mutableListOf<Pair<String, Int>>()
                for (i in 0 until progressive.length()) {
                    val f = progressive.optJSONObject(i) ?: continue
                    val url = f.optString("url", "").trim()
                    val height = f.optInt("height", 0)
                    if (url.startsWith("http")) {
                        items += url to height
                    }
                }
                val withinMax = items.filter { it.second <= maxHeight }.sortedByDescending { it.second }
                val ordered = (withinMax + items.sortedBy { it.second }).distinctBy { it.first }
                val candidates = ordered.map { (url, height) ->
                    MediaStreamCandidate(
                        primaryUrl = url,
                        userAgent = userAgent,
                        audioOnly = audioOnly,
                        requiresAudioExtraction = audioOnly,
                        actualHeight = height,
                        refererUrl = "https://vimeo.com/",
                    )
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseDailymotionMetadataCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val qualities = root.optJSONObject("qualities") ?: return@runCatching ClientResolutionOutcome()
                val mp4Picks = mutableListOf<Pair<String, Int>>()
                val keys = qualities.keys()
                while (keys.hasNext()) {
                    val qKey = keys.next()
                    val height = qKey.toIntOrNull() ?: continue
                    val arr = qualities.optJSONArray(qKey) ?: continue
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val type = item.optString("type", "")
                        val url = item.optString("url", "").trim()
                        if (url.startsWith("http") && type.contains("mp4", true)) {
                            mp4Picks += url to height
                        }
                    }
                }
                val withinMax = mp4Picks.filter { it.second <= maxHeight }.sortedByDescending { it.second }
                val ordered = (withinMax + mp4Picks.sortedBy { it.second }).distinctBy { it.first }
                val candidates = ordered.map { (url, height) ->
                    MediaStreamCandidate(
                        primaryUrl = url,
                        userAgent = userAgent,
                        audioOnly = audioOnly,
                        requiresAudioExtraction = audioOnly,
                        actualHeight = height,
                        refererUrl = "https://www.dailymotion.com/",
                    )
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseSocialHtmlCandidates(
            html: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
            cookiesHeader: String? = null,
            refererUrl: String? = null,
        ): ClientResolutionOutcome {
            data class ScoredSocialStream(val url: String, val height: Int, val expectedBytes: Long = -1L)
            val tikTokBitrateStreams = mutableListOf<ScoredSocialStream>()
            val hdMatches = mutableListOf<String>()
            val sdMatches = mutableListOf<String>()
            val audioMatches = mutableListOf<String>()

            fun cleanUrl(raw: String): String? {
                val unescaped = raw
                    .replace("\\u002F", "/")
                    .replace("\\u0026", "&")
                    .replace("\\/", "/")
                    .replace("&amp;", "&")
                    .trim()
                return unescaped.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            }

            // Parse structured TikTok __UNIVERSAL_DATA_FOR_REHYDRATION__ / SIGI_STATE bitrateInfo streams
            runCatching {
                val scriptRegex = Regex(
                    """<script[^>]+id=["'](?:__UNIVERSAL_DATA_FOR_REHYDRATION__|SIGI_STATE)["'][^>]*>(.*?)</script>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
                )
                val jsonText = scriptRegex.find(html)?.groupValues?.get(1)?.trim()
                if (!jsonText.isNullOrBlank()) {
                    val root = JSONObject(jsonText)
                    val videoObj = root.optJSONObject("__DEFAULT_SCOPE__")
                        ?.optJSONObject("webapp.video-detail")
                        ?.optJSONObject("itemInfo")
                        ?.optJSONObject("itemStruct")
                        ?.optJSONObject("video")
                        ?: root.optJSONObject("ItemModule")?.let { mod ->
                            val keys = mod.keys()
                            if (keys.hasNext()) mod.optJSONObject(keys.next())?.optJSONObject("video") else null
                        }

                    fun extractAddrUrlList(obj: JSONObject?, key: String, fallbackHeight: Int, target: MutableList<ScoredSocialStream>, fallbackStringList: MutableList<String>) {
                        if (obj == null) return
                        val nestedObj = obj.optJSONObject(key)
                        if (nestedObj != null) {
                            val w = nestedObj.optInt("Width", nestedObj.optInt("width", 0))
                            val h = nestedObj.optInt("Height", nestedObj.optInt("height", 0))
                            val effHeight = if (w > 0 && h > 0) minOf(w, h) else maxOf(w, h, fallbackHeight)
                            val dataSize = nestedObj.optString("DataSize", "").toLongOrNull()
                                ?: nestedObj.optLong("DataSize", -1L).takeIf { it > 0L }
                                ?: nestedObj.optLong("data_size", -1L).takeIf { it > 0L }
                                ?: -1L
                            val list = nestedObj.optJSONArray("UrlList") ?: nestedObj.optJSONArray("url_list")
                            if (list != null) {
                                for (uIdx in 0 until list.length()) {
                                    cleanUrl(list.optString(uIdx, ""))?.let { u ->
                                        target += ScoredSocialStream(u, effHeight, dataSize)
                                    }
                                }
                            }
                        } else {
                            obj.optString(key, "").takeIf { it.isNotBlank() }?.let(::cleanUrl)?.let {
                                fallbackStringList += it
                            }
                        }
                    }

                    val bitrateInfo = videoObj?.optJSONArray("bitrateInfo")
                    if (bitrateInfo != null) {
                        for (i in 0 until bitrateInfo.length()) {
                            val item = bitrateInfo.optJSONObject(i) ?: continue
                            val playAddr = item.optJSONObject("PlayAddr") ?: item.optJSONObject("play_addr") ?: continue
                            val w = playAddr.optInt("Width", playAddr.optInt("width", 0))
                            val h = playAddr.optInt("Height", playAddr.optInt("height", 0))
                            val effHeight = if (w > 0 && h > 0) minOf(w, h) else maxOf(w, h, 720)
                            val dataSize = playAddr.optString("DataSize", "").toLongOrNull()
                                ?: playAddr.optLong("DataSize", -1L).takeIf { it > 0L }
                                ?: playAddr.optLong("data_size", -1L).takeIf { it > 0L }
                                ?: -1L
                            val urlList = playAddr.optJSONArray("UrlList") ?: playAddr.optJSONArray("url_list")
                            if (urlList != null) {
                                for (uIdx in 0 until urlList.length()) {
                                    val u = cleanUrl(urlList.optString(uIdx, "")) ?: continue
                                    tikTokBitrateStreams += ScoredSocialStream(u, effHeight, dataSize)
                                }
                            }
                        }
                    }
                    extractAddrUrlList(videoObj, "downloadAddr", 1080, tikTokBitrateStreams, hdMatches)
                    extractAddrUrlList(videoObj, "playAddr", 720, tikTokBitrateStreams, sdMatches)
                }
            }

            // Parse structured Snapchat __NEXT_DATA__ media URLs
            runCatching {
                val nextRegex = Regex(
                    """<script[^>]+id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
                )
                val nextJson = nextRegex.find(html)?.groupValues?.get(1)?.trim()
                if (!nextJson.isNullOrBlank()) {
                    val nextRoot = JSONObject(nextJson)
                    val pageProps = nextRoot.optJSONObject("props")?.optJSONObject("pageProps")
                    val snapList = pageProps?.optJSONObject("story")?.optJSONArray("snapList")
                    if (snapList != null) {
                        for (i in 0 until snapList.length()) {
                            val snap = snapList.optJSONObject(i) ?: continue
                            val snapUrls = snap.optJSONObject("snapUrls")
                            val mediaUrl = cleanUrl(snapUrls?.optString("mediaUrl", "").orEmpty())
                                ?: cleanUrl(snap.optString("mediaUrl", ""))
                            val previewUrl = cleanUrl(snap.optJSONObject("videoPreview")?.optString("url", "").orEmpty())
                            if (mediaUrl != null) {
                                tikTokBitrateStreams += ScoredSocialStream(mediaUrl, 1080)
                                hdMatches += mediaUrl
                            }
                            if (previewUrl != null) {
                                sdMatches += previewUrl
                            }
                        }
                    }
                    pageProps?.optJSONObject("videoMetadata")?.optString("contentUrl", "")
                        ?.let(::cleanUrl)?.let { hdMatches += it }
                    pageProps?.optJSONObject("linkPreview")?.optString("mediaUrl", "")
                        ?.let(::cleanUrl)?.let { hdMatches += it }
                }
            }

            // Unescaped copy ensures double-escaped JSON inside Instagram/Facebook embed HTML matches cleanly
            val unescapedHtml = html
                .replace("\\\"", "\"")
                .replace("\\\\/", "/")
                .replace("\\/", "/")
                .replace("\\u002F", "/")
                .replace("\\u0026", "&")
                .replace("&amp;", "&")
            val htmlInputs = if (unescapedHtml == html) listOf(html) else listOf(html, unescapedHtml)

            val hdPatterns = listOf(
                Regex("""["']playable_url_quality_hd["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']hd_src_no_ratelimit["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']hd_src["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']browser_native_hd_url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']progressive_url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']downloadAddr["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']srcNoMark["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']mediaUrl["']\s*:\s*["'](https?:[^"']*(?:sc-cdn\.net|snapchat)[^"']*)["']""", RegexOption.IGNORE_CASE),
            )
            val sdAndMetaPatterns = listOf(
                Regex("""<meta\s+(?:property|name)=["']og:video(?::secure_url|:url)?["']\s+content=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta\s+content=["'](https?:[^"']+)["']\s+(?:property|name)=["']og:video(?::secure_url|:url)?["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta\s+(?:property|name)=["']twitter:player:stream["']\s+content=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<(?:video|source)[^>]+src=["'](https?:[^"']+\.(?:mp4|m4a|webm)[^"']*)["']""", RegexOption.IGNORE_CASE),
                Regex("""<video[^>]+src=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<source[^>]+src=["'](https?:[^"']+)["'][^>]+type=["']video/mp4["']""", RegexOption.IGNORE_CASE),
                Regex("""<video[^>]+class=["'][^"']*tgme_widget_message_video[^"']*["'][^>]+src=["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""(https?://[^"'\s<>]+(?:cdn-telegram\.org|telesco\.pe)/[^"'\s<>]+\.mp4[^"'\s<>]*)""", RegexOption.IGNORE_CASE),
                Regex("""(https?://[^"'\s<>]*sc-cdn\.net/[^"'\s<>]+\.mp4[^"'\s<>]*)""", RegexOption.IGNORE_CASE),
                Regex("""(https?://[^"'\s<>]*(?:kwimgs\.com|yximgs\.com|kwaicdn\.com)/[^"'\s<>]+\.mp4[^"'\s<>]*)""", RegexOption.IGNORE_CASE),
                Regex("""["']playable_url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']sd_src_no_ratelimit["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']sd_src["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']browser_native_sd_url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']base_url["']\s*:\s*["'](https?://[^"']*(?:fbcdn\.net|cdninstagram\.com)[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']video_url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']playbackUrl["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']contentUrl["']\s*:\s*["'](https?:[^"']+\.mp4[^"']*)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']fallback_url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']mp4_url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']mp4Url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']mvUrl["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']videoSrc["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']playAddr["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']playUrl["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']urlList["']\s*:\s*\[\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']url_list["']\s*:\s*\[\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']mainMvUrls["']\s*:\s*\[\s*\{[^\]]*?["']url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""["']video_versions["']\s*:\s*\[\s*\{[^\]]*?["']url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<BaseURL[^>]*>(https?://[^<\s]+\.mp4[^<\s]*)</BaseURL>""", RegexOption.IGNORE_CASE),
                Regex("""<BaseURL[^>]*>(https?://[^<\s]*(?:fbcdn\.net|cdninstagram\.com)[^<\s]*)</BaseURL>""", RegexOption.IGNORE_CASE),
            )
            val fbRedirectRegex = Regex("""/video_redirect/\?src=([^"'\s&<>]+)""", RegexOption.IGNORE_CASE)
            val audioPatterns = listOf(
                Regex("""["']audio_url["']\s*:\s*["'](https?:[^"']+)["']""", RegexOption.IGNORE_CASE),
            )

            htmlInputs.forEach { source ->
                hdPatterns.forEach { pat -> pat.findAll(source).forEach { cleanUrl(it.groupValues[1])?.let(hdMatches::add) } }
                sdAndMetaPatterns.forEach { pat -> pat.findAll(source).forEach { cleanUrl(it.groupValues[1])?.let(sdMatches::add) } }
                fbRedirectRegex.findAll(source).forEach { m ->
                    runCatching { java.net.URLDecoder.decode(m.groupValues[1], "UTF-8") }.getOrNull()
                        ?.let(::cleanUrl)
                        ?.let(hdMatches::add)
                }
                audioPatterns.forEach { pat -> pat.findAll(source).forEach { cleanUrl(it.groupValues[1])?.let(audioMatches::add) } }
            }

            val sortedTikTokStreams = if (maxHeight >= 720) {
                tikTokBitrateStreams.filter { it.height <= maxHeight }.sortedByDescending { it.height } +
                    tikTokBitrateStreams.sortedByDescending { it.height }
            } else {
                tikTokBitrateStreams.filter { it.height <= maxHeight }.sortedByDescending { it.height } +
                    tikTokBitrateStreams.sortedBy { it.height }
            }
            val orderedScored = sortedTikTokStreams
                .filterNot { it.url.contains(".m3u8", true) || it.url.contains(".mpd", true) }
                .distinctBy { it.url }

            val orderedVideo = prioritizeMp4OverLowRes(
                (orderedScored.map { it.url } + if (maxHeight >= 720) hdMatches + sdMatches else sdMatches + hdMatches)
                    .filterNot { it.contains(".m3u8", true) || it.contains(".mpd", true) }
            )
            val scoredLookup = orderedScored.associateBy { it.url }
            val orderedAudio = (audioMatches + sdMatches.filter {
                it.contains(".mp3", true) || it.contains(".m4a", true) || it.contains("muscdn", true)
            }).distinct()

            if (orderedVideo.isEmpty() && orderedAudio.isEmpty()) return ClientResolutionOutcome()

            val candidates = if (audioOnly) {
                orderedAudio.map { url ->
                    MediaStreamCandidate(
                        primaryUrl = url,
                        userAgent = userAgent,
                        audioOnly = true,
                        isMp3Audio = url.contains(".mp3", true) || url.contains("muscdn", true),
                        cookiesHeader = cookiesHeader,
                        refererUrl = refererUrl,
                    )
                } + orderedVideo.filterNot { it in orderedAudio }.map { url ->
                    MediaStreamCandidate(
                        primaryUrl = url,
                        userAgent = userAgent,
                        audioOnly = true,
                        requiresAudioExtraction = true,
                        cookiesHeader = cookiesHeader,
                        refererUrl = refererUrl,
                    )
                }
            } else {
                orderedVideo.filterNot { it.endsWith(".mp3", true) }.map { url ->
                    val info = scoredLookup[url]
                    MediaStreamCandidate(
                        primaryUrl = url,
                        primaryExpectedBytes = info?.expectedBytes ?: -1L,
                        userAgent = userAgent,
                        audioOnly = false,
                        actualHeight = info?.height ?: 0,
                        cookiesHeader = cookiesHeader,
                        refererUrl = refererUrl,
                    )
                }
            }
            return ClientResolutionOutcome(candidates = candidates)
        }

        internal fun extractTikTokVideoIdFromUrl(url: String): String? {
            return Regex("""/(?:video|photo)/(\d{8,24})""").find(url)?.groupValues?.get(1)
                ?: Regex("""[?&](?:item_id|aweme_id|share_item_id)=(\d{8,24})""").find(url)?.groupValues?.get(1)
        }

        internal fun extractTikTokVideoIdFromOembed(oembedJson: String): String? {
            return runCatching {
                val obj = JSONObject(oembedJson)
                obj.optString("embed_product_id", "").trim().takeIf { it.all(Char::isDigit) && it.length >= 8 }
                    ?: Regex("""data-video-id=["'](\d{8,24})["']""").find(obj.optString("html", ""))?.groupValues?.get(1)
            }.getOrNull()
        }

        internal fun parseTikTokFeedApiCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
            targetAwemeId: String? = null,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val list = root.optJSONArray("aweme_list")
                    ?: root.optJSONArray("aweme_details")
                    ?: return@runCatching ClientResolutionOutcome()
                var matchedAweme: JSONObject? = null
                if (!targetAwemeId.isNullOrBlank()) {
                    for (i in 0 until list.length()) {
                        val entry = list.optJSONObject(i) ?: continue
                        if (entry.optString("aweme_id", "") == targetAwemeId) {
                            matchedAweme = entry
                            break
                        }
                    }
                }
                val aweme = matchedAweme ?: list.optJSONObject(0) ?: return@runCatching ClientResolutionOutcome()
                val video = aweme.optJSONObject("video") ?: return@runCatching ClientResolutionOutcome()

                data class FeedStream(val url: String, val height: Int, val bitrate: Int, val bytes: Long)
                val streams = mutableListOf<FeedStream>()

                fun addUrlList(addrObj: JSONObject?, defaultHeight: Int, defaultBitrate: Int) {
                    if (addrObj == null) return
                    val w = addrObj.optInt("width", 0)
                    val h = addrObj.optInt("height", 0)
                    val effH = if (w > 0 && h > 0) minOf(w, h) else maxOf(w, h, defaultHeight)
                    val size = addrObj.optLong("data_size", -1L).takeIf { it > 0L } ?: -1L
                    val urls = addrObj.optJSONArray("url_list") ?: return
                    for (i in 0 until urls.length()) {
                        val u = urls.optString(i, "").trim()
                        if (u.startsWith("http") && !u.contains(".m3u8", true)) {
                            streams += FeedStream(u, effH, defaultBitrate, size)
                        }
                    }
                }

                val bitRates = video.optJSONArray("bit_rate")
                if (bitRates != null) {
                    for (i in 0 until bitRates.length()) {
                        val br = bitRates.optJSONObject(i) ?: continue
                        val bitrateVal = br.optInt("bit_rate", 0)
                        val gearName = br.optString("gear_name", "")
                        val inferred = when {
                            "2160" in gearName || "4k" in gearName.lowercase() -> 2160
                            "1440" in gearName || "2k" in gearName.lowercase() -> 1440
                            "1080" in gearName -> 1080
                            "720" in gearName -> 720
                            "540" in gearName -> 540
                            else -> 720
                        }
                        addUrlList(br.optJSONObject("play_addr"), inferred, bitrateVal)
                    }
                }
                addUrlList(video.optJSONObject("play_addr"), 720, 500_000)
                addUrlList(video.optJSONObject("download_addr"), 1080, 900_000)

                val musicUrls = aweme.optJSONObject("music")
                    ?.optJSONObject("play_url")
                    ?.optJSONArray("url_list")
                val audioUrls = mutableListOf<String>()
                if (musicUrls != null) {
                    for (i in 0 until musicUrls.length()) {
                        val u = musicUrls.optString(i, "").trim()
                        if (u.startsWith("http")) audioUrls += u
                    }
                }

                val orderedStreams = if (maxHeight >= 720) {
                    streams.sortedWith(compareByDescending<FeedStream> { it.height }.thenByDescending { it.bitrate })
                } else {
                    streams.sortedWith(compareBy<FeedStream> { it.height }.thenBy { it.bitrate })
                }.distinctBy { it.url }

                val candidates = if (audioOnly) {
                    audioUrls.distinct().map { url ->
                        MediaStreamCandidate(
                            primaryUrl = url,
                            userAgent = userAgent,
                            audioOnly = true,
                            isMp3Audio = url.contains(".mp3", true) || !url.contains(".m4a", true),
                            refererUrl = "https://www.tiktok.com/",
                        )
                    } + orderedStreams.map { st ->
                        MediaStreamCandidate(
                            primaryUrl = st.url,
                            primaryExpectedBytes = st.bytes,
                            userAgent = userAgent,
                            audioOnly = true,
                            requiresAudioExtraction = true,
                            refererUrl = "https://www.tiktok.com/",
                        )
                    }
                } else {
                    orderedStreams.map { st ->
                        MediaStreamCandidate(
                            primaryUrl = st.url,
                            primaryExpectedBytes = st.bytes,
                            userAgent = userAgent,
                            audioOnly = false,
                            actualHeight = st.height,
                            refererUrl = "https://www.tiktok.com/",
                        )
                    }
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseTiklyDownCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val dataObj = root.optJSONObject("data") ?: root
                val videoObj = dataObj.optJSONObject("video")
                val musicObj = dataObj.optJSONObject("music")

                val hdUrl = videoObj?.optString("noWatermark", "").orEmpty().trim().takeIf { it.startsWith("http") }
                    ?: dataObj.optString("play", "").trim().takeIf { it.startsWith("http") }
                val wmUrl = videoObj?.optString("watermark", "").orEmpty().trim().takeIf { it.startsWith("http") }
                val audioUrl = musicObj?.optString("play_url", "").orEmpty().trim().takeIf { it.startsWith("http") }
                    ?: dataObj.optString("music", "").trim().takeIf { it.startsWith("http") }

                val videoUrls = listOfNotNull(hdUrl, wmUrl).distinct()
                val candidates = if (audioOnly) {
                    listOfNotNull(audioUrl).map { u ->
                        MediaStreamCandidate(
                            primaryUrl = u,
                            userAgent = userAgent,
                            audioOnly = true,
                            isMp3Audio = !u.contains(".m4a", true),
                        )
                    } + videoUrls.map { u ->
                        MediaStreamCandidate(
                            primaryUrl = u,
                            userAgent = userAgent,
                            audioOnly = true,
                            requiresAudioExtraction = true,
                        )
                    }
                } else {
                    videoUrls.map { u ->
                        MediaStreamCandidate(
                            primaryUrl = u,
                            userAgent = userAgent,
                            audioOnly = false,
                            actualHeight = if (u == hdUrl && maxHeight >= 1080) 1080 else 720,
                        )
                    }
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseLoveTikCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val links = root.optJSONArray("links") ?: return@runCatching ClientResolutionOutcome()
                val videoUrls = mutableListOf<Pair<String, Int>>()
                val audioUrls = mutableListOf<String>()
                for (i in 0 until links.length()) {
                    val item = links.optJSONObject(i) ?: continue
                    val u = item.optString("a", "").trim()
                    if (!u.startsWith("http")) continue
                    val type = item.optString("t", "") + " " + item.optString("s", "")
                    if (type.contains("mp3", true) || type.contains("audio", true)) {
                        audioUrls += u
                    } else {
                        val score = when {
                            type.contains("4k", true) || type.contains("2160", true) -> 2160
                            type.contains("2k", true) || type.contains("1440", true) -> 1440
                            type.contains("hd", true) || type.contains("without", true) -> 1080
                            else -> 720
                        }
                        videoUrls += u to score
                    }
                }
                val ordered = if (maxHeight >= 720) videoUrls.sortedByDescending { it.second } else videoUrls.sortedBy { it.second }
                val candidates = if (audioOnly) {
                    audioUrls.distinct().map { u ->
                        MediaStreamCandidate(
                            primaryUrl = u,
                            userAgent = userAgent,
                            audioOnly = true,
                            isMp3Audio = true,
                        )
                    } + ordered.map { it.first }.distinct().map { u ->
                        MediaStreamCandidate(
                            primaryUrl = u,
                            userAgent = userAgent,
                            audioOnly = true,
                            requiresAudioExtraction = true,
                        )
                    }
                } else {
                    ordered.distinctBy { it.first }.map { (u, h) ->
                        MediaStreamCandidate(
                            primaryUrl = u,
                            userAgent = userAgent,
                            audioOnly = false,
                            actualHeight = h,
                        )
                    }
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseInstagramJsonCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
            cookiesHeader: String? = null,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val collected = mutableListOf<Pair<String, Int>>()
                var sawLoginRequired = root.optBoolean("require_login", false)
                var sawPhotoType = false

                fun unescapeIgUrl(raw: String): String {
                    return raw.trim()
                        .replace("\\u002F", "/")
                        .replace("\\u0026", "&")
                        .replace("\\/", "/")
                        .replace("&amp;", "&")
                }

                val dashBaseUrlRegex = Regex(
                    """<BaseURL[^>]*>(https?://[^<\s]+)</BaseURL>""",
                    RegexOption.IGNORE_CASE,
                )

                fun scan(node: Any?) {
                    when (node) {
                        is JSONObject -> {
                            if (node.optBoolean("require_login", false)) {
                                sawLoginRequired = true
                            }
                            val typeName = node.optString("__typename", "")
                            val mediaType = node.optInt("media_type", 0)
                            if (typeName.equals("GraphImage", ignoreCase = true) || mediaType == 1) {
                                sawPhotoType = true
                            }
                            val versions = node.optJSONArray("video_versions")
                            if (versions != null) {
                                for (i in 0 until versions.length()) {
                                    val v = versions.optJSONObject(i) ?: continue
                                    val url = unescapeIgUrl(v.optString("url", ""))
                                    if (url.startsWith("http")) {
                                        val h = v.optInt("height", v.optInt("width", 720))
                                        collected += url to h
                                    }
                                }
                            }
                            val directUrl = unescapeIgUrl(node.optString("video_url", ""))
                            if (directUrl.startsWith("http")) {
                                collected += directUrl to node.optInt("original_height", 1080)
                            }
                            val playbackUrl = unescapeIgUrl(node.optString("playback_url", ""))
                            if (playbackUrl.startsWith("http") && playbackUrl.contains(".mp4", ignoreCase = true)) {
                                collected += playbackUrl to node.optInt("original_height", 720)
                            }
                            val dashManifest = node.optString("video_dash_manifest", "")
                            if (dashManifest.isNotBlank()) {
                                dashBaseUrlRegex.findAll(dashManifest).forEach { m ->
                                    val url = unescapeIgUrl(m.groupValues[1])
                                    if (url.startsWith("http") && url.contains(".mp4", ignoreCase = true)) {
                                        collected += url to 720
                                    }
                                }
                            }
                            val keys = node.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                if (k != "video_versions" && k != "video_url" && k != "playback_url" && k != "video_dash_manifest") {
                                    scan(node.opt(k))
                                }
                            }
                        }
                        is org.json.JSONArray -> {
                            for (i in 0 until node.length()) {
                                scan(node.opt(i))
                            }
                        }
                    }
                }
                scan(root)

                val ordered = if (maxHeight >= 720) {
                    collected.filter { it.second <= maxHeight }.sortedByDescending { it.second } +
                        collected.sortedByDescending { it.second }
                } else {
                    collected.sortedBy { it.second }
                }.distinctBy { it.first }

                val candidates = ordered.map { (url, h) ->
                    MediaStreamCandidate(
                        primaryUrl = url,
                        userAgent = userAgent,
                        audioOnly = audioOnly,
                        requiresAudioExtraction = audioOnly,
                        actualHeight = h,
                        cookiesHeader = cookiesHeader,
                        refererUrl = "https://www.instagram.com/",
                    )
                }
                val restriction = when {
                    candidates.isNotEmpty() -> null
                    sawLoginRequired -> "Instagram requires login for this post (private or restricted account)."
                    sawPhotoType -> "This Instagram link is a photo post with no video stream."
                    else -> null
                }
                ClientResolutionOutcome(candidates = candidates, restrictionMessage = restriction)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun extractSnackVideoPhotoId(url: String): String? {
            return Regex("""/(?:fw/)?photo/(\d{6,24})""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)
                ?: Regex("""[?&]photoId=(\d{6,24})""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)
                ?: Regex("""/p/(\d{6,24})""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)
        }

        internal fun parseSnackVideoJsonCandidates(
            jsonOrHtmlText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
            cookiesHeader: String? = null,
        ): ClientResolutionOutcome {
            val urls = mutableListOf<Pair<String, Int>>()

            fun cleanSnackUrl(raw: String): String? {
                val u = raw.replace("\\u002F", "/")
                    .replace("\\u0026", "&")
                    .replace("\\/", "/")
                    .replace("&amp;", "&")
                    .trim()
                return u.takeIf { it.startsWith("http") && !it.contains(".m3u8", true) }
            }

            runCatching {
                val jsonPayload = if (jsonOrHtmlText.trimStart().startsWith("{")) {
                    jsonOrHtmlText
                } else {
                    Regex("""window\.__INITIAL_STATE__\s*=\s*(\{.*?\})\s*;?\s*</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(jsonOrHtmlText)?.groupValues?.get(1)
                        ?: Regex("""<script[^>]+type=["']application/json["'][^>]*>(\{.*?\})</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                            .find(jsonOrHtmlText)?.groupValues?.get(1)
                        ?: return@runCatching
                }
                val root = JSONObject(jsonPayload)
                fun scanSnack(node: Any?) {
                    when (node) {
                        is JSONObject -> {
                            listOf("mainMvUrls" to 1080, "photoH265Urls" to 1080, "backupUrls" to 720).forEach { (arrKey, h) ->
                                val arr = node.optJSONArray(arrKey)
                                if (arr != null) {
                                    for (i in 0 until arr.length()) {
                                        val entry = arr.optJSONObject(i)
                                        val raw = entry?.optString("url", "") ?: arr.optString(i, "")
                                        cleanSnackUrl(raw)?.let { urls += it to h }
                                    }
                                }
                            }
                            listOf("srcNoMark" to 1080, "mp4Url" to 1080, "mvUrl" to 720, "photoUrl" to 720).forEach { (k, h) ->
                                cleanSnackUrl(node.optString(k, ""))?.let { urls += it to h }
                            }
                            val keys = node.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                if (k !in setOf("mainMvUrls", "photoH265Urls", "backupUrls", "srcNoMark", "mp4Url", "mvUrl", "photoUrl")) {
                                    scanSnack(node.opt(k))
                                }
                            }
                        }
                        is org.json.JSONArray -> {
                            for (i in 0 until node.length()) scanSnack(node.opt(i))
                        }
                    }
                }
                scanSnack(root)
            }

            if (urls.isEmpty()) return ClientResolutionOutcome()
            val ordered = if (maxHeight >= 720) {
                urls.sortedByDescending { it.second }
            } else {
                urls.sortedBy { it.second }
            }.distinctBy { it.first }

            val candidates = ordered.map { (u, h) ->
                MediaStreamCandidate(
                    primaryUrl = u,
                    userAgent = userAgent,
                    audioOnly = audioOnly,
                    requiresAudioExtraction = audioOnly,
                    actualHeight = h,
                    cookiesHeader = cookiesHeader,
                    refererUrl = "https://www.snackvideo.com/",
                )
            }
            return ClientResolutionOutcome(candidates = candidates)
        }

        internal fun parseTikMateCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val urls = mutableListOf<Pair<String, Int>>()
                val token = root.optString("token", "").trim()
                val id = root.optString("id", "").trim()
                if (token.isNotBlank() && id.isNotBlank()) {
                    urls += "https://tikmate.app/download/$token/$id.mp4?hd=1" to 1080
                    urls += "https://tikmate.app/download/$token/$id.mp4" to 720
                }
                listOf("hdplay" to 1080, "video_url" to 1080, "play" to 720).forEach { (key, h) ->
                    val u = root.optString(key, "").trim()
                    if (u.startsWith("http")) urls += u to h
                }
                val ordered = if (maxHeight >= 720) urls else urls.reversed()
                val candidates = ordered.distinctBy { it.first }.map { (u, h) ->
                    MediaStreamCandidate(
                        primaryUrl = u,
                        userAgent = userAgent,
                        audioOnly = audioOnly,
                        requiresAudioExtraction = audioOnly,
                        actualHeight = h,
                        refererUrl = "https://tikmate.app/",
                    )
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun parseHtmlAnchorLinks(
            htmlOrJsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
            refererUrl: String? = null,
        ): ClientResolutionOutcome {
            val rawHtml = runCatching {
                val trimmed = htmlOrJsonText.trim()
                if (trimmed.startsWith("{")) {
                    val obj = JSONObject(trimmed)
                    obj.optString("data", "").ifBlank { trimmed }
                } else {
                    trimmed
                }
            }.getOrDefault(htmlOrJsonText)
                .replace("\\\"", "\"")
                .replace("\\/", "/")
                .replace("&amp;", "&")

            val links = mutableListOf<Pair<String, Int>>()
            val anchorRegex = Regex("""<a\b[^>]*href=["'](https?://[^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            for (m in anchorRegex.findAll(rawHtml)) {
                val href = m.groupValues[1].trim()
                val label = m.groupValues[2].lowercase()
                val isMediaHref = href.contains(".mp4", true) ||
                    href.contains("fbcdn.net", true) ||
                    href.contains("cdninstagram.com", true) ||
                    href.contains("snapcdn", true) ||
                    href.contains("rapidcdn", true) ||
                    href.contains("token=", true) ||
                    label.contains("download") ||
                    label.contains("hd") ||
                    label.contains("sd")
                if (isMediaHref && !href.contains(".jpg", true) && !href.contains(".png", true) && !href.contains(".webp", true)) {
                    val h = when {
                        "2160" in label || "4k" in label || "uhd" in label -> 2160
                        "1440" in label || "2k" in label || "qhd" in label -> 1440
                        "1080" in label || "hd" in label -> 1080
                        "720" in label -> 720
                        "480" in label || "sd" in label -> 480
                        else -> 720
                    }
                    links += href to h
                }
            }

            val sortedLinks = if (maxHeight >= 720) {
                links.filter { it.second <= maxHeight }.sortedByDescending { it.second } + links.sortedByDescending { it.second }
            } else {
                links.sortedBy { it.second }
            }.distinctBy { it.first }
            val ordered = sortedLinks.filterNot { isLowRes3gpOrFlv(it.first) }.ifEmpty { sortedLinks }

            val candidates = ordered.map { (u, h) ->
                MediaStreamCandidate(
                    primaryUrl = u,
                    userAgent = userAgent,
                    audioOnly = audioOnly,
                    requiresAudioExtraction = audioOnly,
                    actualHeight = h,
                    refererUrl = refererUrl,
                )
            }
            return ClientResolutionOutcome(candidates = candidates)
        }

        internal fun parseCobaltApiCandidates(
            jsonText: String,
            maxHeight: Int,
            audioOnly: Boolean,
            userAgent: String,
            refererUrl: String? = null,
        ): ClientResolutionOutcome {
            return runCatching {
                val root = JSONObject(jsonText)
                val status = root.optString("status", "").lowercase()
                if (status == "error") return@runCatching ClientResolutionOutcome()

                val urls = mutableListOf<Pair<String, Boolean>>() // url to isAudio
                val directUrl = root.optString("url", "").trim()
                if (directUrl.startsWith("http")) {
                    val isAudioUrl = audioOnly || status == "audio" ||
                        directUrl.substringBefore('?').endsWith(".mp3", true) ||
                        directUrl.substringBefore('?').endsWith(".m4a", true)
                    urls += directUrl to isAudioUrl
                }
                val directAudio = root.optString("audio", "").trim()
                if (directAudio.startsWith("http")) {
                    urls += directAudio to true
                }

                val picker = root.optJSONArray("picker")
                if (picker != null) {
                    for (i in 0 until picker.length()) {
                        val entry = picker.optJSONObject(i) ?: continue
                        val pUrl = entry.optString("url", "").trim()
                        val pType = entry.optString("type", "").lowercase()
                        if (pUrl.startsWith("http") && pType != "photo") {
                            urls += pUrl to (pType == "audio")
                        }
                        val pAudio = entry.optString("audio", "").trim()
                        if (pAudio.startsWith("http")) {
                            urls += pAudio to true
                        }
                    }
                }

                val filtered = if (audioOnly) {
                    val audioOnlyUrls = urls.filter { it.second }
                    audioOnlyUrls.ifEmpty { urls }
                } else {
                    urls.filter { !it.second }.ifEmpty { urls }
                }.distinctBy { it.first }

                val candidates = filtered.map { (u, isAudio) ->
                    val cleanPath = u.substringBefore('?').lowercase()
                    val isMp3 = audioOnly && (cleanPath.endsWith(".mp3") || isAudio)
                    MediaStreamCandidate(
                        primaryUrl = u,
                        userAgent = userAgent,
                        audioOnly = audioOnly,
                        requiresAudioExtraction = audioOnly && !isAudio && !cleanPath.endsWith(".mp3") && !cleanPath.endsWith(".m4a"),
                        isMp3Audio = isMp3 && !cleanPath.endsWith(".m4a"),
                        actualHeight = when {
                            maxHeight >= 2160 -> 2160
                            maxHeight >= 1440 -> 1440
                            maxHeight >= 1080 -> 1080
                            else -> 720
                        },
                        refererUrl = refererUrl,
                    )
                }
                ClientResolutionOutcome(candidates = candidates)
            }.getOrElse { ClientResolutionOutcome() }
        }

        internal fun isLowRes3gpOrFlv(url: String): Boolean {
            val clean = url.substringBefore('?').substringBefore('#').lowercase()
            val fullLower = url.lowercase()
            return clean.endsWith(".3gp") ||
                clean.endsWith(".3g2") ||
                clean.endsWith(".flv") ||
                "video%2f3gpp" in fullLower ||
                "video/3gpp" in fullLower
        }

        internal fun prioritizeMp4OverLowRes(urls: List<String>): List<String> {
            val distinct = urls.distinct()
            if (distinct.isEmpty()) return distinct
            val nonLowRes = distinct.filterNot { isLowRes3gpOrFlv(it) }
            val preferred = nonLowRes.ifEmpty { distinct }
            val mp4Preferred = preferred.filter {
                val p = it.substringBefore('?').lowercase()
                p.endsWith(".mp4") || ".mp4" in p || "mime=video%2fmp4" in it.lowercase()
            }
            return (mp4Preferred + preferred).distinct()
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "Offline Ready"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
                else -> "$bytes B"
            }
        }
    }
}

package com.example.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.StreamTubeApplication
import com.example.data.model.VideoPost
import com.example.data.offline.DownloadedVideoItem
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AudioRequestHeaders(
    val userAgent: String,
    val refererUrl: String?,
    val cookiesHeader: String?,
)

object StreamTubeAudioHeaderStore {
    private val map = ConcurrentHashMap<String, AudioRequestHeaders>()
    private val hostMap = ConcurrentHashMap<String, AudioRequestHeaders>()

    @Volatile
    private var lastHeaders: AudioRequestHeaders? = null

    fun put(uri: String, headers: AudioRequestHeaders) {
        if (uri.isNotBlank()) {
            map[uri] = headers
            runCatching { uri.toUri().host?.lowercase() }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { hostMap[it] = headers }
            lastHeaders = headers
        }
    }

    fun lookup(uri: String): AudioRequestHeaders? = map[uri]

    fun lookupOrFallback(uri: Uri): AudioRequestHeaders? {
        val raw = uri.toString()
        map[raw]?.let { return it }
        val host = uri.host?.lowercase()
        if (!host.isNullOrBlank()) {
            hostMap[host]?.let { return it }
        }
        return lastHeaders
    }
}

data class AudioPlayerUiState(
    val isAudioMode: Boolean = false,
    val currentVideo: VideoPost? = null,
    val queue: List<VideoPost> = emptyList(),
    val isPreparing: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val sourceLabel: String = "HD Audio",
    val errorMessage: String? = null,
) {
    val hasNext: Boolean
        get() = resolveAdjacentTrackIndex(queue, currentVideo?.id, +1) >= 0

    val hasPrevious: Boolean
        get() = resolveAdjacentTrackIndex(queue, currentVideo?.id, -1) >= 0
}

internal fun resolveAdjacentTrackIndex(
    queue: List<VideoPost>,
    currentVideoId: String?,
    offset: Int,
): Int {
    if (queue.isEmpty() || currentVideoId.isNullOrBlank()) return -1
    val curIdx = queue.indexOfFirst { it.id == currentVideoId }
    if (curIdx < 0) return if (offset > 0 && queue.isNotEmpty()) 0 else -1
    val nextIdx = curIdx + offset
    return if (nextIdx in queue.indices) nextIdx else -1
}

object StreamTubeAudioController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(AudioPlayerUiState())
    val uiState: StateFlow<AudioPlayerUiState> = _uiState.asStateFlow()

    private val _trackChangedEvents = MutableStateFlow<VideoPost?>(null)
    val trackChangedEvents: StateFlow<VideoPost?> = _trackChangedEvents.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var loadJob: Job? = null
    private var positionTickerJob: Job? = null
    private var appContextRef: Context? = null
    private var pendingResumePosMs: Long = 0L
    private var lastRecoveredTrackId: String? = null
    private var midTrackRecoveryCount: Int = 0
    private val pendingFallbackStreams = mutableListOf<com.example.data.offline.OfflineDownloadManager.PlayableAudioStream>()

    fun consumeTrackChangedEvent() {
        _trackChangedEvents.value = null
    }

    fun updateQueue(videos: List<VideoPost>) {
        if (videos.isEmpty()) return
        val distinct = videos.distinctBy { it.id }
        _uiState.update { state -> state.copy(queue = distinct) }
    }

    fun hasNextInQueue(): Boolean = _uiState.value.hasNext

    fun hasPreviousInQueue(): Boolean = _uiState.value.hasPrevious

    fun playAudioForVideo(
        context: Context,
        video: VideoPost,
        queueVideos: List<VideoPost> = emptyList(),
        downloadedItem: DownloadedVideoItem? = null,
        startPositionMs: Long = 0L,
    ) {
        val appContext = context.applicationContext
        appContextRef = appContext
        val mergedQueue = buildList {
            if (queueVideos.none { it.id == video.id }) add(video)
            addAll(queueVideos)
        }.distinctBy { it.id }
        val safeStartPosMs = startPositionMs.coerceAtLeast(0L)
        if (lastRecoveredTrackId != video.id) {
            lastRecoveredTrackId = video.id
            midTrackRecoveryCount = 0
        }
        pendingResumePosMs = safeStartPosMs
        pendingFallbackStreams.clear()

        _uiState.update {
            it.copy(
                isAudioMode = true,
                currentVideo = video,
                queue = mergedQueue,
                isPreparing = true,
                isPlaying = false,
                positionMs = safeStartPosMs,
                durationMs = video.parseDurationSeconds() * 1000L,
                errorMessage = null,
                sourceLabel = "Loading background audio...",
            )
        }

        loadJob?.cancel()
        loadJob = scope.launch {
            val offlineMgr = (appContext as? StreamTubeApplication)?.offlineDownloadManager
            val resolvedStreams = withContext(Dispatchers.IO) {
                if (downloadedItem?.hasLocalVideoFile == true) {
                    val localUri = when {
                        downloadedItem.localVideoPath.isNotBlank() && java.io.File(downloadedItem.localVideoPath).exists() ->
                            Uri.fromFile(java.io.File(downloadedItem.localVideoPath)).toString()
                        downloadedItem.publicUriString.startsWith("content://") -> downloadedItem.publicUriString
                        else -> ""
                    }
                    if (localUri.isNotBlank()) {
                        return@withContext listOf(
                            com.example.data.offline.OfflineDownloadManager.PlayableAudioStream(
                                uri = localUri,
                                isLocalFile = true,
                                sourceLabel = "Offline • ${downloadedItem.qualityLabel}",
                            )
                        )
                    }
                }
                offlineMgr?.resolvePlayableAudioStreams(video, maxCandidates = 5).orEmpty()
            }

            if (!isActive) return@launch
            val resolvedStream = resolvedStreams.firstOrNull { it.uri.isNotBlank() }
            if (resolvedStream == null) {
                _uiState.update {
                    it.copy(
                        isPreparing = false,
                        isPlaying = false,
                        errorMessage = "Could not load audio stream for this link. Download HD Audio for guaranteed offline/screen-off play.",
                        sourceLabel = "Audio unavailable",
                    )
                }
                return@launch
            }

            pendingFallbackStreams.clear()
            pendingFallbackStreams.addAll(resolvedStreams.drop(1).filter { it.uri.isNotBlank() })

            val controller = getOrConnectController(appContext)
            if (controller == null || !isActive) {
                _uiState.update {
                    it.copy(
                        isPreparing = false,
                        errorMessage = "Could not start background audio service.",
                    )
                }
                return@launch
            }

            startStreamOnController(
                controller = controller,
                video = video,
                stream = resolvedStream,
                startPositionMs = safeStartPosMs,
            )
        }
    }

    private fun startStreamOnController(
        controller: MediaController,
        video: VideoPost,
        stream: com.example.data.offline.OfflineDownloadManager.PlayableAudioStream,
        startPositionMs: Long,
    ) {
        StreamTubeAudioHeaderStore.put(
            uri = stream.uri,
            headers = AudioRequestHeaders(
                userAgent = stream.userAgent,
                refererUrl = stream.refererUrl,
                cookiesHeader = stream.cookiesHeader,
            ),
        )

        val metadata = MediaMetadata.Builder()
            .setTitle(video.title)
            .setArtist(video.channelName)
            .apply {
                if (video.thumbnailUrl.startsWith("http")) {
                    setArtworkUri(video.thumbnailUrl.toUri())
                }
            }
            .build()

        val mediaItem = MediaItem.Builder()
            .setMediaId(video.id)
            .setUri(stream.uri)
            .apply {
                if (stream.uri.contains(".m3u8", ignoreCase = true) ||
                    stream.uri.contains("mime=hls", ignoreCase = true)
                ) {
                    setMimeType(MimeTypes.APPLICATION_M3U8)
                }
            }
            .setMediaMetadata(metadata)
            .build()

        if (startPositionMs > 1_000L) {
            controller.setMediaItem(mediaItem, startPositionMs)
        } else {
            controller.setMediaItem(mediaItem)
        }
        controller.playWhenReady = true
        controller.prepare()
        controller.play()

        _uiState.update {
            it.copy(
                isAudioMode = true,
                currentVideo = video,
                sourceLabel = stream.sourceLabel,
                errorMessage = null,
            )
        }
        startPositionTicker()
    }

    fun togglePlayPause(context: Context) {
        val state = _uiState.value
        val controller = mediaController
        if (state.errorMessage != null && state.currentVideo != null) {
            val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
            val downloaded = offlineMgr?.findExistingDownload(
                videoId = state.currentVideo.id,
                youtubeVideoId = state.currentVideo.youtubeVideoId,
                youtubeUrl = state.currentVideo.youtubeUrl,
            )
            playAudioForVideo(context, state.currentVideo, state.queue, downloaded, state.positionMs)
        } else if (controller != null && controller.mediaItemCount > 0) {
            if (controller.isPlaying) {
                controller.pause()
            } else {
                controller.play()
            }
        } else if (state.currentVideo != null) {
            val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
            val downloaded = offlineMgr?.findExistingDownload(
                videoId = state.currentVideo.id,
                youtubeVideoId = state.currentVideo.youtubeVideoId,
                youtubeUrl = state.currentVideo.youtubeUrl,
            )
            playAudioForVideo(context, state.currentVideo, state.queue, downloaded, state.positionMs)
        }
    }

    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(target)
        _uiState.update { it.copy(positionMs = target) }
    }

    fun skipToNext(context: Context) {
        val state = _uiState.value
        val nextIdx = resolveAdjacentTrackIndex(state.queue, state.currentVideo?.id, +1)
        if (nextIdx in state.queue.indices) {
            val nextVideo = state.queue[nextIdx]
            _trackChangedEvents.value = nextVideo
            val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
            val downloaded = offlineMgr?.findExistingDownload(
                videoId = nextVideo.id,
                youtubeVideoId = nextVideo.youtubeVideoId,
                youtubeUrl = nextVideo.youtubeUrl,
            )
            playAudioForVideo(context, nextVideo, state.queue, downloaded)
        }
    }

    fun skipToPrevious(context: Context) {
        val state = _uiState.value
        val prevIdx = resolveAdjacentTrackIndex(state.queue, state.currentVideo?.id, -1)
        if (prevIdx in state.queue.indices) {
            val prevVideo = state.queue[prevIdx]
            _trackChangedEvents.value = prevVideo
            val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
            val downloaded = offlineMgr?.findExistingDownload(
                videoId = prevVideo.id,
                youtubeVideoId = prevVideo.youtubeVideoId,
                youtubeUrl = prevVideo.youtubeUrl,
            )
            playAudioForVideo(context, prevVideo, state.queue, downloaded)
        } else {
            seekTo(0L)
        }
    }

    fun pauseIfPlaying() {
        val mc = mediaController
        if (mc != null && mc.isPlaying) {
            mc.pause()
        }
        positionTickerJob?.cancel()
        if (_uiState.value.isPlaying) {
            _uiState.update { it.copy(isPlaying = false, isPreparing = false) }
        }
    }

    fun switchToVideoMode() {
        loadJob?.cancel()
        positionTickerJob?.cancel()
        pendingFallbackStreams.clear()
        mediaController?.pause()
        mediaController?.stop()
        mediaController?.clearMediaItems()
        _uiState.update {
            it.copy(
                isAudioMode = false,
                isPreparing = false,
                isPlaying = false,
                errorMessage = null,
            )
        }
    }

    internal fun onServicePlayerStateChanged(
        playbackState: Int,
        isPlaying: Boolean,
        durationMs: Long,
        positionMs: Long,
    ) {
        val isPreparingNow = playbackState == Player.STATE_BUFFERING
        _uiState.update { state ->
            state.copy(
                isPlaying = isPlaying,
                isPreparing = isPreparingNow,
                durationMs = if (durationMs > 0L) durationMs else state.durationMs,
                positionMs = positionMs,
            )
        }
        if (isPlaying) {
            pendingResumePosMs = positionMs
            startPositionTicker()
        } else if (!isPreparingNow) {
            positionTickerJob?.cancel()
        }
    }

    internal fun onServicePlaybackError(message: String) {
        val state = _uiState.value
        val video = state.currentVideo
        val controller = mediaController
        val resumePos = state.positionMs.coerceAtLeast(pendingResumePosMs)
        if (state.isAudioMode && video != null && controller != null && pendingFallbackStreams.isNotEmpty()) {
            val nextFallback = pendingFallbackStreams.removeAt(0)
            _uiState.update {
                it.copy(
                    isPreparing = true,
                    isPlaying = false,
                    errorMessage = null,
                    sourceLabel = "Switching to ${nextFallback.sourceLabel}...",
                )
            }
            startStreamOnController(
                controller = controller,
                video = video,
                stream = nextFallback,
                startPositionMs = resumePos,
            )
            return
        }
        val appCtx = appContextRef
        if (state.isAudioMode && video != null && appCtx != null && midTrackRecoveryCount < 2) {
            midTrackRecoveryCount += 1
            val offlineMgr = (appCtx as? StreamTubeApplication)?.offlineDownloadManager
            val downloaded = offlineMgr?.findExistingDownload(
                videoId = video.id,
                youtubeVideoId = video.youtubeVideoId,
                youtubeUrl = video.youtubeUrl,
            )
            playAudioForVideo(
                context = appCtx,
                video = video,
                queueVideos = state.queue,
                downloadedItem = downloaded,
                startPositionMs = resumePos,
            )
            return
        }
        positionTickerJob?.cancel()
        _uiState.update {
            it.copy(
                isPreparing = false,
                isPlaying = false,
                errorMessage = message,
            )
        }
    }

    internal fun onTrackEnded(context: Context) {
        val state = _uiState.value
        val currentVideo = state.currentVideo
        val resumePos = state.positionMs.coerceAtLeast(pendingResumePosMs)
        val isPrematureStop = state.isAudioMode &&
            currentVideo != null &&
            state.durationMs > 25_000L &&
            resumePos > 5_000L &&
            resumePos + 8_000L < state.durationMs
        if (isPrematureStop && currentVideo != null && midTrackRecoveryCount < 3) {
            midTrackRecoveryCount += 1
            val controller = mediaController
            if (controller != null && pendingFallbackStreams.isNotEmpty()) {
                val nextFallback = pendingFallbackStreams.removeAt(0)
                startStreamOnController(
                    controller = controller,
                    video = currentVideo,
                    stream = nextFallback,
                    startPositionMs = resumePos,
                )
                return
            }
            val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
            val downloaded = offlineMgr?.findExistingDownload(
                videoId = currentVideo.id,
                youtubeVideoId = currentVideo.youtubeVideoId,
                youtubeUrl = currentVideo.youtubeUrl,
            )
            playAudioForVideo(
                context = context,
                video = currentVideo,
                queueVideos = state.queue,
                downloadedItem = downloaded,
                startPositionMs = resumePos,
            )
            return
        }
        if (state.isAudioMode && state.hasNext) {
            skipToNext(context)
        } else {
            positionTickerJob?.cancel()
            _uiState.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (isActive) {
                val mc = mediaController
                if (mc != null && mc.isPlaying) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
                    _uiState.update { it.copy(positionMs = pos, durationMs = dur) }
                }
                delay(500L)
            }
        }
    }

    private suspend fun getOrConnectController(appContext: Context): MediaController? {
        mediaController?.takeIf { it.isConnected }?.let { return it }
        return runCatching {
            val token = SessionToken(appContext, ComponentName(appContext, StreamTubeAudioService::class.java))
            val future = MediaController.Builder(appContext, token).buildAsync()
            controllerFuture = future
            val controller = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                future.addListener(
                    {
                        try {
                            cont.resume(future.get())
                        } catch (e: Exception) {
                            cont.resumeWithException(e)
                        }
                    },
                    ContextCompat.getMainExecutor(appContext),
                )
            }
            mediaController = controller
            controller.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    onServicePlayerStateChanged(
                        playbackState = controller.playbackState,
                        isPlaying = isPlaying,
                        durationMs = controller.duration.coerceAtLeast(0L),
                        positionMs = controller.currentPosition.coerceAtLeast(0L),
                    )
                }
            })
            if (controller.mediaItemCount > 0) {
                onServicePlayerStateChanged(
                    playbackState = controller.playbackState,
                    isPlaying = controller.isPlaying,
                    durationMs = controller.duration.coerceAtLeast(0L),
                    positionMs = controller.currentPosition.coerceAtLeast(0L),
                )
            }
            controller
        }.getOrNull()
    }
}

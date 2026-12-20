package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.PlayerView
import com.example.data.tv.ChannelStreamHealth
import com.example.data.tv.TvChannelCatalog
import com.example.data.tv.TvChannelItem
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.TaraGold
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import java.io.ByteArrayInputStream
import kotlinx.coroutines.delay

enum class DualLoadingCallSlot(val number: Int, val label: String) {
    CALL_1(1, "Call 1 • Primary"),
    CALL_2(2, "Call 2 • Backup"),
}

private const val DEFAULT_IPTV_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

internal const val LIVE_TV_MAX_AUTO_RECOVERIES: Int = 12

internal fun shouldAttemptContinuousAutoRecovery(
    isRecoverableError: Boolean,
    hasStartedPlayback: Boolean,
    recoveryAttempts: Int,
): Boolean {
    val maxAttempts = if (hasStartedPlayback) LIVE_TV_MAX_AUTO_RECOVERIES else 1
    return (isRecoverableError || hasStartedPlayback) && recoveryAttempts < maxAttempts
}

internal fun shouldRecoverStalledLivePlayback(
    consecutiveStallChecks: Int,
    thresholdChecks: Int = 3,
): Boolean = consecutiveStallChecks >= thresholdChecks

@OptIn(UnstableApi::class)
internal fun createFastLiveTvPlayer(
    context: Context,
): Pair<ExoPlayer, DefaultHttpDataSource.Factory> {
    val isLowRam = com.example.DevicePerformanceTier.isLowRamDevice(context)
    val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(DEFAULT_IPTV_USER_AGENT)
        .setConnectTimeoutMs(7_000)
        .setReadTimeoutMs(9_000)
        .setAllowCrossProtocolRedirects(true)
    val renderersFactory = DefaultRenderersFactory(context)
        .setEnableDecoderFallback(true)
    val trackSelector = DefaultTrackSelector(context).apply {
        setParameters(
            buildUponParameters()
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .apply {
                    if (isLowRam) {
                        setMaxVideoSize(854, 480)
                        setMaxVideoBitrate(900_000)
                    } else {
                        setMaxVideoSize(1280, 720)
                        setMaxVideoBitrate(2_200_000)
                    }
                }
        )
    }
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            /* minBufferMs = */ com.example.DevicePerformanceTier.liveTvMinBufferMsForTier(isLowRam),
            /* maxBufferMs = */ com.example.DevicePerformanceTier.liveTvMaxBufferMsForTier(isLowRam),
            /* bufferForPlaybackMs = */ com.example.DevicePerformanceTier.liveTvPlaybackStartMsForTier(isLowRam),
            /* bufferForPlaybackAfterRebufferMs = */ com.example.DevicePerformanceTier.liveTvRebufferMsForTier(isLowRam),
        )
        .setTargetBufferBytes(com.example.DevicePerformanceTier.liveTvMaxBufferBytesForTier(isLowRam))
        .setPrioritizeTimeOverSizeThresholds(true)
        .setBackBuffer(8_000, false)
        .build()
    val resilientErrorPolicy = DefaultLoadErrorHandlingPolicy(4)
    val player = ExoPlayer.Builder(context, renderersFactory)
        .setTrackSelector(trackSelector)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(httpFactory)
                .setLoadErrorHandlingPolicy(resilientErrorPolicy)
        )
        .setLoadControl(loadControl)
        .build().apply {
            videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
            playWhenReady = true
        }
    return player to httpFactory
}

internal fun shouldAutoFailoverLiveChannel(
    hasStartedPlayback: Boolean,
    isExplicitUserSelection: Boolean,
    autoFailoverHops: Int,
    isConnected: Boolean,
): Boolean = isConnected && !hasStartedPlayback && !isExplicitUserSelection && autoFailoverHops < 6

internal fun isRecoverableLiveErrorCode(
    errorCode: Int,
    cause: Throwable?,
): Boolean {
    if (errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW ||
        errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
        errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
        errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
        errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
        errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
        errorCode == PlaybackException.ERROR_CODE_TIMEOUT
    ) {
        return true
    }
    var cur: Throwable? = cause
    var depth = 0
    while (cur != null && depth < 5) {
        if (cur is androidx.media3.exoplayer.source.BehindLiveWindowException ||
            cur is androidx.media3.datasource.HttpDataSource.HttpDataSourceException ||
            cur is java.net.SocketTimeoutException ||
            cur is java.net.UnknownHostException ||
            cur is java.io.EOFException
        ) {
            return true
        }
        cur = cur.cause
        depth++
    }
    return false
}

@OptIn(UnstableApi::class)
internal fun isRecoverableLivePlaybackError(error: PlaybackException): Boolean =
    isRecoverableLiveErrorCode(error.errorCode, error.cause)

internal fun resolveInitialCallSlot(
    preferredSlot: Int,
    primaryUrl: String,
    fallbackUrl: String,
): DualLoadingCallSlot {
    val hasDistinctFallback = fallbackUrl.isNotBlank() && fallbackUrl != primaryUrl
    return if (preferredSlot == 1 && hasDistinctFallback) {
        DualLoadingCallSlot.CALL_2
    } else {
        DualLoadingCallSlot.CALL_1
    }
}

@OptIn(UnstableApi::class)
internal fun prepareLiveTvStream(
    exoPlayer: ExoPlayer,
    httpFactory: DefaultHttpDataSource.Factory,
    streamUrl: String,
    channel: TvChannelItem,
    forceHls: Boolean = false,
) {
    val cleanUrl = streamUrl.trim()
    val ua = channel.httpUserAgent.trim().ifBlank { DEFAULT_IPTV_USER_AGENT }
    httpFactory.setUserAgent(ua)
    val props = HashMap<String, String>()
    props["Accept"] = "*/*"
    props["Accept-Encoding"] = "identity"
    if (channel.httpReferer.isNotBlank()) {
        props["Referer"] = channel.httpReferer.trim()
    }
    httpFactory.setDefaultRequestProperties(props)

    val isHlsUrl = forceHls ||
        cleanUrl.contains(".m3u8", ignoreCase = true) ||
        cleanUrl.contains("/hls/", ignoreCase = true) ||
        cleanUrl.contains("chunklist", ignoreCase = true) ||
        cleanUrl.contains("playlist.m3u", ignoreCase = true)

    val mediaItem = MediaItem.Builder()
        .setUri(cleanUrl)
        .apply {
            if (isHlsUrl) {
                setMimeType(MimeTypes.APPLICATION_M3U8)
            }
        }
        .setLiveConfiguration(
            MediaItem.LiveConfiguration.Builder()
                .setTargetOffsetMs(8_000L)
                .setMinPlaybackSpeed(0.97f)
                .setMaxPlaybackSpeed(1.03f)
                .build()
        )
        .build()

    if (isHlsUrl) {
        val hlsSource = HlsMediaSource.Factory(httpFactory)
            .setAllowChunklessPreparation(true)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(4))
            .createMediaSource(mediaItem)
        exoPlayer.setMediaSource(hlsSource)
    } else {
        exoPlayer.setMediaItem(mediaItem)
    }
    exoPlayer.prepare()
    exoPlayer.playWhenReady = true
}

/**
 * Dual-Call Live TV Player engineered for fast HLS IPTV playback:
 * - Call 1: Direct HLS / ExoPlayer stream with sub-second startup & dynamic #EXTVLCOPT headers
 * - Call 2: Backup stream failover or next working pk.m3u channel jump
 * - Zero Firestore writes while watching TV
 */
@OptIn(UnstableApi::class)
@Composable
fun LiveTvPlayerOverlay(
    channel: TvChannelItem,
    allChannels: List<TvChannelItem>,
    hasDataConnection: Boolean,
    isOnline: Boolean,
    onSelectChannel: (TvChannelItem) -> Unit,
    onRetryConnectivity: () -> Unit,
    onClose: () -> Unit,
    isAdOverlayVisible: Boolean = false,
    onOpenSponsoredAd: () -> Unit = {},
    onTriggerLiveTvAd: ((activeWatchSeconds: Long, slotIndex: Int, sessionKey: String) -> Unit)? = null,
    channelHealthMap: Map<String, ChannelStreamHealth> = emptyMap(),
    onChannelHealthUpdated: (String, ChannelStreamHealth) -> Unit = { _, _ -> },
    onDeleteChannel: ((TvChannelItem) -> Unit)? = null,
    initialStreamSlot: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val primaryUrl = channel.primaryStreamUrl.trim()
    val fallbackUrl = channel.fallbackStreamUrl.trim().ifBlank { primaryUrl }
    var activeCall by remember(channel.id, initialStreamSlot) {
        mutableStateOf(resolveInitialCallSlot(initialStreamSlot, primaryUrl, fallbackUrl))
    }
    var reloadNonce by remember(channel.id) { mutableIntStateOf(0) }
    var retriedAsHls by remember(channel.id) { mutableStateOf(false) }
    var transientRecoveryCount by remember(channel.id, activeCall) { mutableIntStateOf(0) }
    var hasStartedPlayback by remember(channel.id, activeCall) { mutableStateOf(false) }
    var call1Status by remember(channel.id) { mutableStateOf("Connecting Call 1...") }
    var call2Status by remember(channel.id) { mutableStateOf("Standby (Backup Ready)") }
    var isBuffering by remember(channel.id) { mutableStateOf(true) }
    var streamOfflineError by remember(channel.id) { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var autoFailoverHops by remember { mutableIntStateOf(0) }
    val recentlyFailedIds = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    val activeUrl = if (activeCall == DualLoadingCallSlot.CALL_1) primaryUrl else fallbackUrl
    val useExoPlayer = TvChannelCatalog.shouldUseExoPlayerForUrl(channel, activeUrl)
    val latestAdVisible by rememberUpdatedState(isAdOverlayVisible)
    val latestOpenAd by rememberUpdatedState(onOpenSponsoredAd)
    val latestOnTriggerLiveTvAd by rememberUpdatedState(onTriggerLiveTvAd)
    val latestOnHealthUpdated by rememberUpdatedState(onChannelHealthUpdated)
    val relatedChannels = remember(allChannels, channel.id, channelHealthMap) {
        TvChannelCatalog.deduplicateDisplayChannels(
            TvChannelCatalog.sortChannelsByHealth(
                channels = TvChannelCatalog.pruneBrokenNonCustomChannels(
                    channels = allChannels.filter { it.id != channel.id },
                    healthMap = channelHealthMap,
                ),
                healthMap = channelHealthMap,
            )
        )
    }
    val nextChannel = remember(relatedChannels, channelHealthMap) {
        relatedChannels.firstOrNull {
            (channelHealthMap[it.id] ?: ChannelStreamHealth.UNKNOWN) == ChannelStreamHealth.LIVE
        } ?: relatedChannels.firstOrNull()
    }

    val latestIsOnline by rememberUpdatedState(isOnline)
    val latestOnRetryConnectivity by rememberUpdatedState(onRetryConnectivity)
    var activeTvWatchSeconds by remember { mutableLongStateOf(0L) }
    var nextLiveTvAdSlot by remember { mutableIntStateOf(0) }
    LaunchedEffect(isOnline) {
        if (!isOnline) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            val isPlaybackReady = !streamOfflineError && (!useExoPlayer || !isBuffering || hasStartedPlayback)
            if (isPlaybackReady && !latestAdVisible) {
                activeTvWatchSeconds += 1L
                val threshold = com.example.ads.AdScheduleController.thresholdSecondsForLiveTvSlot(nextLiveTvAdSlot)
                if (activeTvWatchSeconds >= threshold) {
                    val slotToFire = nextLiveTvAdSlot
                    nextLiveTvAdSlot += 1
                    val triggerCb = latestOnTriggerLiveTvAd
                    if (triggerCb != null) {
                        triggerCb(activeTvWatchSeconds, slotToFire, "live_tv_player")
                    } else {
                        latestOpenAd()
                    }
                }
            }
        }
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            onClose()
        }
    }

    val (exoPlayer, httpFactory) = remember(context) { createFastLiveTvPlayer(context) }

    // Auto-reset recovery counters once playback stays stable so streams never give up permanently
    LaunchedEffect(channel.id, activeCall, isBuffering, hasStartedPlayback, streamOfflineError) {
        if (hasStartedPlayback && !isBuffering && !streamOfflineError) {
            delay(2_500L)
            autoFailoverHops = 0
            delay(3_500L)
            transientRecoveryCount = 0
        }
    }

    // Automatic reconnect when network recovers or fluctuates (no manual Refresh button needed)
    DisposableEffect(context, useExoPlayer) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) return@DisposableEffect onDispose {}
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post {
                    if (!latestIsOnline) {
                        latestOnRetryConnectivity()
                    } else if (streamOfflineError || (useExoPlayer && exoPlayer.playbackState == Player.STATE_IDLE)) {
                        streamOfflineError = false
                        isBuffering = true
                        reloadNonce += 1
                    }
                }
            }
        }
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(req, callback) }
        onDispose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }

    // Periodic ready sync so buffering indicator never lingers while ExoPlayer is already playing
    LaunchedEffect(channel.id, activeCall, useExoPlayer, isOnline) {
        if (!useExoPlayer || !isOnline) return@LaunchedEffect
        while (true) {
            delay(400L)
            if (isBuffering && (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying || exoPlayer.videoSize.width > 0)) {
                isBuffering = false
                streamOfflineError = false
                hasStartedPlayback = true
                latestOnHealthUpdated(channel.id, ChannelStreamHealth.LIVE)
            }
        }
    }

    // Frozen-frame / playback stall detector: recovers automatically if video stops advancing for ~7.5s
    LaunchedEffect(channel.id, activeCall, useExoPlayer, isOnline, hasStartedPlayback, streamOfflineError) {
        if (!useExoPlayer || !isOnline || !hasStartedPlayback || streamOfflineError) return@LaunchedEffect
        var lastPos = exoPlayer.currentPosition
        var stalledChecks = 0
        while (true) {
            delay(2_500L)
            if (latestAdVisible || !exoPlayer.playWhenReady) {
                stalledChecks = 0
                lastPos = exoPlayer.currentPosition
                continue
            }
            val currentPos = exoPlayer.currentPosition
            if (currentPos == lastPos) {
                stalledChecks += 1
                if (shouldRecoverStalledLivePlayback(stalledChecks)) {
                    stalledChecks = 0
                    if (activeCall == DualLoadingCallSlot.CALL_1 && fallbackUrl != primaryUrl) {
                        call1Status = "Call 1 stalled — Switched"
                        call2Status = "Auto-switched to Call 2"
                        activeCall = DualLoadingCallSlot.CALL_2
                        retriedAsHls = false
                        isBuffering = true
                    } else {
                        isBuffering = true
                        call1Status = "Recovering frozen stream..."
                        runCatching {
                            exoPlayer.seekToDefaultPosition()
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        }
                    }
                }
            } else {
                stalledChecks = 0
                lastPos = currentPos
            }
        }
    }

    // Cap web-portal buffering spinner cleanly so SPAs never spin forever
    LaunchedEffect(channel.id, activeCall, reloadNonce, isBuffering, useExoPlayer, isOnline) {
        if (!useExoPlayer && isBuffering && isOnline) {
            delay(4_000L)
            if (isBuffering) {
                isBuffering = false
                streamOfflineError = false
                call1Status = "In-App Live Web Portal"
            }
        }
    }

    // Gentle non-destructive watchdog: gives Media3 + adaptive bitrate plenty of room to ride weak signals,
    // re-syncs cleanly without killing the stream every 5s, and keeps auto-retrying if connection dips
    LaunchedEffect(channel.id, activeCall, reloadNonce, isBuffering, useExoPlayer, hasStartedPlayback) {
        if (!useExoPlayer) return@LaunchedEffect
        if (isBuffering) {
            if (hasStartedPlayback) {
                delay(12_000L)
                if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying) {
                    isBuffering = false
                    streamOfflineError = false
                    return@LaunchedEffect
                }
                if (isBuffering) {
                    call1Status = "Weak Signal • Buffering..."
                    runCatching {
                        if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.playbackState == Player.STATE_ENDED) {
                            exoPlayer.seekToDefaultPosition()
                            exoPlayer.prepare()
                        }
                        exoPlayer.playWhenReady = true
                    }
                    delay(9_500L)
                }
            } else {
                val waitMs = if (activeCall == DualLoadingCallSlot.CALL_1 && fallbackUrl != primaryUrl) {
                    4_000L
                } else {
                    6_200L
                }
                delay(waitMs)
            }
            if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying) {
                isBuffering = false
                streamOfflineError = false
                hasStartedPlayback = true
                return@LaunchedEffect
            }
            if (isBuffering) {
                if (activeCall == DualLoadingCallSlot.CALL_1 && fallbackUrl != primaryUrl) {
                    call1Status = "Call 1 weak — Switched"
                    call2Status = "Auto-switched to Call 2"
                    activeCall = DualLoadingCallSlot.CALL_2
                    retriedAsHls = false
                    isBuffering = true
                } else if (shouldAttemptContinuousAutoRecovery(true, hasStartedPlayback, transientRecoveryCount)) {
                    transientRecoveryCount += 1
                    isBuffering = true
                    streamOfflineError = false
                    call1Status = "Auto-protecting stream (${transientRecoveryCount})..."
                    runCatching {
                        prepareLiveTvStream(exoPlayer, httpFactory, activeUrl, channel, forceHls = retriedAsHls)
                    }
                } else {
                    isBuffering = false
                    streamOfflineError = true
                    call1Status = "Weak Signal — Reconnecting..."
                    call2Status = "Retrying stream in place"
                    latestOnHealthUpdated(channel.id, ChannelStreamHealth.OFFLINE)
                }
            }
        }
    }

    // Never kick the user off a channel that has already started playing; only auto-failover before first frame if allowed
    LaunchedEffect(channel.id, streamOfflineError, isOnline, useExoPlayer, hasStartedPlayback) {
        if (streamOfflineError && isOnline) {
            if (shouldAutoFailoverLiveChannel(
                    hasStartedPlayback = hasStartedPlayback,
                    isExplicitUserSelection = false,
                    autoFailoverHops = autoFailoverHops,
                    isConnected = true,
                )
            ) {
                delay(900L)
                if (channel.id !in recentlyFailedIds) {
                    recentlyFailedIds.add(channel.id)
                    if (recentlyFailedIds.size > 15) recentlyFailedIds.removeAt(0)
                }
                val failoverChannel = TvChannelCatalog.findNextFailoverChannel(
                    currentChannelId = channel.id,
                    allChannels = allChannels,
                    healthMap = channelHealthMap,
                    recentlyFailedIds = recentlyFailedIds.toSet(),
                )
                if (failoverChannel != null) {
                    autoFailoverHops += 1
                    onSelectChannel(failoverChannel)
                    return@LaunchedEffect
                }
            }
            if (useExoPlayer) {
                delay(4_500L)
                transientRecoveryCount = 0
                streamOfflineError = false
                isBuffering = true
                if (fallbackUrl != primaryUrl) {
                    activeCall = if (activeCall == DualLoadingCallSlot.CALL_1) {
                        DualLoadingCallSlot.CALL_2
                    } else {
                        DualLoadingCallSlot.CALL_1
                    }
                }
                reloadNonce += 1
            }
        }
    }

    val latestChannelId by rememberUpdatedState(channel.id)
    val attachedPlayerViewRef = remember(exoPlayer) { arrayOfNulls<PlayerView>(1) }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        isBuffering = false
                        streamOfflineError = false
                        hasStartedPlayback = true
                        latestOnHealthUpdated(latestChannelId, ChannelStreamHealth.LIVE)
                        if (activeCall == DualLoadingCallSlot.CALL_1) {
                            call1Status = "Call 1 Live (Protected)"
                        } else {
                            call2Status = "Call 2 Live (Backup)"
                        }
                    }
                    Player.STATE_BUFFERING -> {
                        if (!streamOfflineError) isBuffering = true
                    }
                    Player.STATE_ENDED -> {
                        if (useExoPlayer) {
                            isBuffering = true
                            runCatching {
                                exoPlayer.seekToDefaultPosition()
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = true
                            }
                        }
                    }
                    else -> Unit
                }
            }

            override fun onRenderedFirstFrame() {
                isBuffering = false
                streamOfflineError = false
                hasStartedPlayback = true
                latestOnHealthUpdated(latestChannelId, ChannelStreamHealth.LIVE)
                if (activeCall == DualLoadingCallSlot.CALL_1) {
                    call1Status = "Call 1 Live (Protected)"
                } else {
                    call2Status = "Call 2 Live (Backup)"
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    isBuffering = false
                    streamOfflineError = false
                    hasStartedPlayback = true
                    latestOnHealthUpdated(latestChannelId, ChannelStreamHealth.LIVE)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val isFatalBadStatusBeforePlay = !hasStartedPlayback &&
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                val recoverable = isRecoverableLivePlaybackError(error) && !isFatalBadStatusBeforePlay
                if (shouldAttemptContinuousAutoRecovery(recoverable, hasStartedPlayback, transientRecoveryCount)) {
                    transientRecoveryCount += 1
                    isBuffering = true
                    streamOfflineError = false
                    call1Status = "Auto-recovering signal..."
                    runCatching {
                        exoPlayer.seekToDefaultPosition()
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    }
                    return
                }
                if (!retriedAsHls && !activeUrl.contains(".m3u8", ignoreCase = true)) {
                    retriedAsHls = true
                    isBuffering = true
                    runCatching {
                        prepareLiveTvStream(exoPlayer, httpFactory, activeUrl, channel, forceHls = true)
                    }
                    return
                }
                if (activeCall == DualLoadingCallSlot.CALL_1 && fallbackUrl != primaryUrl) {
                    call1Status = "Call 1 offline — Switching..."
                    call2Status = "Call 2 Active (Backup)"
                    retriedAsHls = false
                    activeCall = DualLoadingCallSlot.CALL_2
                    isBuffering = true
                } else {
                    isBuffering = false
                    streamOfflineError = true
                    call2Status = "Signal Weak • Auto-retrying"
                    latestOnHealthUpdated(latestChannelId, ChannelStreamHealth.OFFLINE)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            runCatching { attachedPlayerViewRef[0]?.player = null }
            attachedPlayerViewRef[0] = null
            exoPlayer.removeListener(listener)
            runCatching {
                exoPlayer.stop()
                exoPlayer.release()
            }
        }
    }

    LaunchedEffect(activeUrl, useExoPlayer, reloadNonce, isOnline) {
        if (!isOnline) {
            runCatching {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            }
            isBuffering = false
            return@LaunchedEffect
        }
        if (useExoPlayer) {
            isBuffering = true
            streamOfflineError = false
            if (activeCall == DualLoadingCallSlot.CALL_1) {
                call1Status = "Call 1 Loading HLS..."
            } else {
                call2Status = "Call 2 Loading Backup..."
            }
            runCatching {
                prepareLiveTvStream(exoPlayer, httpFactory, activeUrl, channel, forceHls = retriedAsHls)
            }.onFailure {
                if (activeCall == DualLoadingCallSlot.CALL_1 && fallbackUrl != primaryUrl) {
                    activeCall = DualLoadingCallSlot.CALL_2
                } else {
                    streamOfflineError = true
                    isBuffering = false
                }
            }
        } else {
            runCatching { exoPlayer.pause() }
            streamOfflineError = false
            call1Status = "In-App Live Web Portal"
        }
    }

    val fastFling = rememberFastSmoothFlingBehavior()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground)
            .let { if (!isFullscreen) it.statusBarsPadding().navigationBarsPadding() else it }
            .testTag("live_tv_player_overlay"),
    ) {
        val tvStageHeightDp = (maxWidth * (9f / 16f)).coerceAtMost(maxHeight * 0.40f)
        Column(modifier = Modifier.fillMaxSize()) {
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFF0B0E16), Color(0xFF131927)),
                        ),
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(48.dp).testTag("live_tv_player_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Live TV",
                            tint = Color.White,
                        )
                    }
                    LiveTvBrandIcon(
                        selected = true,
                        size = 24.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = channel.name,
                                color = YtTextPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Surface(
                                color = YtRed,
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            text = "${channel.country.displayName} • ${channel.category}",
                            color = YtTextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(48.dp).testTag("live_tv_player_close"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Live TV",
                        tint = Color.White,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .let { if (isFullscreen) it.weight(1f) else it.height(tvStageHeightDp) }
                .background(Color.Black),
        ) {
            if (!isOnline) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Wifi,
                        contentDescription = null,
                        tint = TaraGold,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No internet — Turn on working Mobile Data or Wi-Fi to play ${channel.name}",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onRetryConnectivity()
                            reloadNonce += 1
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = YtRed),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Signal", fontWeight = FontWeight.Bold)
                    }
                }
            } else if (useExoPlayer) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            setBackgroundColor(AndroidColor.BLACK)
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }.also { attachedPlayerViewRef[0] = it }
                    },
                    update = { pv ->
                        attachedPlayerViewRef[0] = pv
                        if (pv.player !== exoPlayer) {
                            pv.player = exoPlayer
                        }
                    },
                    onRelease = { pv ->
                        pv.player = null
                        if (attachedPlayerViewRef[0] === pv) {
                            attachedPlayerViewRef[0] = null
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                LiveTvWebStreamView(
                    streamUrl = activeUrl,
                    reloadNonce = reloadNonce,
                    onPageStarted = {
                        isBuffering = true
                        streamOfflineError = false
                    },
                    onPageProgressVisible = {
                        isBuffering = false
                        streamOfflineError = false
                        hasStartedPlayback = true
                    },
                    onPageFinished = {
                        isBuffering = false
                        streamOfflineError = false
                        hasStartedPlayback = true
                        latestOnHealthUpdated(channel.id, ChannelStreamHealth.LIVE)
                    },
                    onPageError = {
                        isBuffering = false
                        streamOfflineError = true
                        latestOnHealthUpdated(channel.id, ChannelStreamHealth.OFFLINE)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (isBuffering && isOnline && (!useExoPlayer || !exoPlayer.isPlaying)) {
                PremiumVideoLoadingOverlay(
                    showBackdrop = false,
                    label = if (activeCall == DualLoadingCallSlot.CALL_1) "Loading Live Stream..." else "Trying Backup Stream...",
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (streamOfflineError && isOnline) {
                Surface(
                    color = Color(0xEB141822),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Wifi,
                                contentDescription = "Stream Offline",
                                tint = TaraGold,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "${channel.name} • Stream Offline",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = "This stream didn't respond right now. Tap Retry Stream or switch channel below.",
                            color = YtTextSecondary,
                            fontSize = 11.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    streamOfflineError = false
                                    retriedAsHls = false
                                    activeCall = DualLoadingCallSlot.CALL_1
                                    isBuffering = true
                                    reloadNonce += 1
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = YtSurfaceVariant, contentColor = Color.White),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry Stream", fontWeight = FontWeight.Bold)
                            }
                            if (nextChannel != null) {
                                Button(
                                    onClick = { onSelectChannel(nextChannel) },
                                    colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Next Live", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (onDeleteChannel != null) {
                            TextButton(
                                onClick = {
                                    onDeleteChannel(channel)
                                    if (nextChannel != null) {
                                        onSelectChannel(nextChannel)
                                    } else {
                                        onClose()
                                    }
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("live_tv_offline_delete_channel_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete broken channel",
                                    tint = Color(0xFFFF8A80),
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Delete Channel", color = Color(0xFFFF8A80), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = { isFullscreen = !isFullscreen },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                    .testTag("live_tv_fullscreen_button"),
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                    tint = Color.White,
                )
            }
        }

        if (!isFullscreen) {
            Surface(
                color = Color(0xFF131822),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val isCall1 = activeCall == DualLoadingCallSlot.CALL_1
                        Surface(
                            onClick = {
                                activeCall = DualLoadingCallSlot.CALL_1
                                retriedAsHls = false
                                reloadNonce += 1
                                isBuffering = true
                            },
                            color = if (isCall1) YtRed else YtSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_tv_call_1_button"),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = "Stream Call 1",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = call1Status,
                                    color = if (isCall1) Color.White.copy(alpha = 0.9f) else YtTextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        val isCall2 = activeCall == DualLoadingCallSlot.CALL_2
                        Surface(
                            onClick = {
                                activeCall = DualLoadingCallSlot.CALL_2
                                retriedAsHls = false
                                reloadNonce += 1
                                isBuffering = true
                            },
                            color = if (isCall2) Color(0xFF0A6E3D) else YtSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_tv_call_2_button"),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = "Stream Call 2",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = call2Status,
                                    color = if (isCall2) Color.White.copy(alpha = 0.9f) else YtTextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            val switcherListState = androidx.compose.foundation.lazy.rememberLazyListState()
            val switcherLogoGate = rememberProgressiveThumbnailGate(
                listState = switcherListState,
                totalItems = relatedChannels.size,
                initialBatchSize = 10,
                stepBatchSize = 10,
                batchIntervalMs = 260L,
                isOnline = isOnline,
                headerItemsCount = 1,
                itemsPerRow = 4,
            )
            LazyColumn(
                state = switcherListState,
                flingBehavior = fastFling,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "tv_switcher_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Pakistan • India • USA Live TV",
                            color = YtTextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${relatedChannels.size} Channels",
                            color = EarningsGreenBright,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                val rows = relatedChannels.chunked(4)
                items(rows.size, key = { idx -> "tv_switch_row_${rows[idx].first().id}_$idx" }) { rowIdx ->
                    val rowItems = rows[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEachIndexed { colIdx, item ->
                            val itemIdx = rowIdx * 4 + colIdx
                            val shouldLoadLogo = switcherLogoGate.canLoadThumbnail(itemIdx)
                            val settledSwitcherCb = remember(itemIdx, switcherLogoGate) {
                                {
                                    val lastVis = switcherListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                    val mappedLast = computeMappedLastVideoIndex(
                                        lastLazyIndex = lastVis,
                                        headerItemsCount = 1,
                                        itemsPerRow = 4,
                                    )
                                    switcherLogoGate.markSettled(itemIdx, mappedLast)
                                }
                            }
                            TvTwoColumnChannelCard(
                                channel = item,
                                hasDataConnection = isOnline,
                                onWatchClick = { onSelectChannel(item) },
                                streamHealth = channelHealthMap[item.id] ?: ChannelStreamHealth.UNKNOWN,
                                isThreeColumn = true,
                                loadLogo = shouldLoadLogo,
                                onLogoSettled = settledSwitcherCb,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun TvTwoColumnChannelCard(
    channel: TvChannelItem,
    hasDataConnection: Boolean,
    onWatchClick: () -> Unit,
    streamHealth: ChannelStreamHealth = ChannelStreamHealth.UNKNOWN,
    @Suppress("UNUSED_PARAMETER") isThreeColumn: Boolean = false,
    loadLogo: Boolean = true,
    onLogoSettled: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onWatchClick,
        color = YtSurface,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .heightIn(min = 68.dp)
            .border(
                width = 1.dp,
                color = if (streamHealth == ChannelStreamHealth.LIVE && hasDataConnection) EarningsGreenBright.copy(alpha = 0.6f) else YtSurfaceVariant,
                shape = RoundedCornerShape(10.dp),
            ),
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(channel.accentHex)),
                contentAlignment = Alignment.Center,
            ) {
                if (loadLogo && channel.logoUrl.isNotBlank()) {
                    AsyncImage(
                        model = channel.logoUrl,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Crop,
                        onSuccess = { onLogoSettled?.invoke() },
                        onError = { onLogoSettled?.invoke() },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = channel.shortTag.take(3).ifBlank { "TV" },
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = channel.name,
                color = YtTextPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

object LiveTvInAppNavigationGuard {
    sealed interface WebNavAction {
        data object Allow : WebNavAction
        data object BlockExternal : WebNavAction
        data class LoadInAppUrl(val url: String) : WebNavAction
        data class PlayYouTubeEmbed(val videoId: String) : WebNavAction
    }

    private val STORE_OR_APP_HOSTS = listOf(
        "play.google.com",
        "market.android.com",
        "apps.apple.com",
        "itunes.apple.com",
        "onelink.me",
        "app.link",
        "adjust.com",
        "app.adjust.com",
        "appsflyer.com",
        "app.appsflyer.com",
    )

    private fun isStoreOrAppRedirectHost(host: String): Boolean {
        val h = host.lowercase()
        return STORE_OR_APP_HOSTS.any { blocked -> h == blocked || h.endsWith(".$blocked") }
    }

    fun extractIntentFallbackUrl(intentUri: String): String? {
        val trimmed = intentUri.trim()
        if (!trimmed.startsWith("intent://", ignoreCase = true)) return null
        val match = Regex("S\\.browser_fallback_url=([^;]+)", RegexOption.IGNORE_CASE).find(trimmed)
        val rawFallback = match?.groupValues?.getOrNull(1)?.let { encoded ->
            runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
        }?.trim()
        if (!rawFallback.isNullOrBlank()) {
            val uri = runCatching { java.net.URI(rawFallback) }.getOrNull()
            val scheme = uri?.scheme?.lowercase().orEmpty()
            val host = uri?.host?.lowercase().orEmpty()
            if ((scheme == "https" || scheme == "http") && host.isNotBlank() && !isStoreOrAppRedirectHost(host)) {
                return rawFallback
            }
        }
        val schemeMatch = Regex(";scheme=(https?);", RegexOption.IGNORE_CASE).find(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            val afterPrefix = trimmed.substringAfter("://").substringBefore("#Intent;")
            if (afterPrefix.isNotBlank() && afterPrefix.contains(".")) {
                val candidate = "$scheme://$afterPrefix"
                val host = runCatching { java.net.URI(candidate).host?.lowercase().orEmpty() }.getOrDefault("")
                if (host.isNotBlank() && !isStoreOrAppRedirectHost(host)) {
                    return candidate
                }
            }
        }
        return null
    }

    fun evaluate(rawUrl: String, isMainFrame: Boolean): WebNavAction {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() ||
            trimmed.equals("about:blank", ignoreCase = true) ||
            trimmed.startsWith("blob:", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true)
        ) {
            return WebNavAction.Allow
        }

        val lower = trimmed.lowercase()
        if (lower.startsWith("intent://")) {
            val fallback = extractIntentFallbackUrl(trimmed) ?: return WebNavAction.BlockExternal
            if (LiveTvWebAdBlocker.isThirdPartyAdRequest(fallback)) return WebNavAction.BlockExternal
            val yt = com.example.data.model.YouTubeLinkParser.parse(fallback)
            return if (yt != null) {
                WebNavAction.PlayYouTubeEmbed(yt.videoId)
            } else {
                WebNavAction.LoadInAppUrl(fallback)
            }
        }

        if (!(lower.startsWith("http://") || lower.startsWith("https://"))) {
            return WebNavAction.BlockExternal
        }

        if (LiveTvWebAdBlocker.isThirdPartyAdRequest(trimmed)) {
            return WebNavAction.BlockExternal
        }

        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
        val host = uri?.host?.lowercase().orEmpty()
        val path = uri?.path?.lowercase().orEmpty()
        if (host.isBlank()) return WebNavAction.BlockExternal

        if (isMainFrame && isStoreOrAppRedirectHost(host)) {
            return WebNavAction.BlockExternal
        }

        val isAppOrigin = host.startsWith("com.aistudio.streamtube")
        if (isAppOrigin) {
            return WebNavAction.Allow
        }

        val isYtHost = host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" ||
            host.endsWith(".youtube-nocookie.com") ||
            host == "youtu.be"
        if (isYtHost) {
            val isEmbedAsset = path.startsWith("/embed/") ||
                path.startsWith("/iframe_api") ||
                path.startsWith("/s/player") ||
                path.startsWith("/youtubei/") ||
                path.startsWith("/api/") ||
                path.startsWith("/generate_204") ||
                path.startsWith("/error_204") ||
                path.startsWith("/ptracking")
            if (isEmbedAsset) return WebNavAction.Allow
            if (isMainFrame) {
                val parsedYt = com.example.data.model.YouTubeLinkParser.parse(trimmed)
                if (parsedYt != null) {
                    return WebNavAction.PlayYouTubeEmbed(parsedYt.videoId)
                }
            }
        }

        return WebNavAction.Allow
    }
}

internal fun shouldIgnoreLiveTvWebErrorCode(errorCode: Int): Boolean =
    errorCode == WebViewClient.ERROR_UNKNOWN ||
        errorCode == WebViewClient.ERROR_UNSUPPORTED_SCHEME ||
        errorCode == WebViewClient.ERROR_TOO_MANY_REQUESTS

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LiveTvWebStreamView(
    streamUrl: String,
    reloadNonce: Int,
    onPageStarted: () -> Unit,
    onPageProgressVisible: () -> Unit = {},
    onPageFinished: () -> Unit,
    onPageError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var crashToken by remember(streamUrl, reloadNonce) { mutableIntStateOf(0) }
    var softRetryCount by remember(streamUrl, reloadNonce) { mutableIntStateOf(0) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    var customFullscreenView by remember { mutableStateOf<android.view.View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    LaunchedEffect(softRetryCount, streamUrl, reloadNonce) {
        if (softRetryCount in 1..2) {
            delay(2_200L)
            activeWebView?.reload()
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                runCatching {
                WebView(ctx).apply {
                    setBackgroundColor(AndroidColor.BLACK)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                    }
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.userAgentString = DEFAULT_IPTV_USER_AGENT
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            if (newProgress >= 35) {
                                onPageProgressVisible()
                                runCatching {
                                    view?.evaluateJavascript(LiveTvWebAdBlocker.COSMETIC_CLEANUP_JS, null)
                                    view?.evaluateJavascript(LiveTvWebAdBlocker.IN_APP_STAY_JS, null)
                                }
                            }
                        }

                        override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                            result?.cancel()
                            return true
                        }

                        override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                            result?.cancel()
                            return true
                        }

                        override fun onJsPrompt(
                            view: WebView?,
                            url: String?,
                            message: String?,
                            defaultValue: String?,
                            result: JsPromptResult?,
                        ): Boolean {
                            result?.cancel()
                            return true
                        }

                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: android.os.Message?,
                        ): Boolean {
                            if (isUserGesture) {
                                val hitUrl = view?.hitTestResult?.extra?.trim().orEmpty()
                                when (val decision = LiveTvInAppNavigationGuard.evaluate(hitUrl, true)) {
                                    is LiveTvInAppNavigationGuard.WebNavAction.Allow -> view?.loadUrl(hitUrl)
                                    is LiveTvInAppNavigationGuard.WebNavAction.LoadInAppUrl -> view?.loadUrl(decision.url)
                                    is LiveTvInAppNavigationGuard.WebNavAction.PlayYouTubeEmbed -> {
                                        val origin = com.example.data.model.YouTubeLinkParser.buildAppOrigin(ctx.packageName)
                                        val html = com.example.data.model.YouTubeLinkParser.buildEmbedHtml(
                                            videoId = decision.videoId,
                                            autoplay = true,
                                            loop = false,
                                            appOrigin = origin,
                                        )
                                        view?.loadDataWithBaseURL(origin, html, "text/html", "utf-8", "$origin/")
                                    }
                                    is LiveTvInAppNavigationGuard.WebNavAction.BlockExternal -> Unit
                                }
                            }
                            return false
                        }

                        override fun onShowCustomView(view: android.view.View?, callback: CustomViewCallback?) {
                            if (view == null) return
                            customViewCallback?.onCustomViewHidden()
                            customFullscreenView = view
                            customViewCallback = callback
                        }

                        override fun onHideCustomView() {
                            customViewCallback?.onCustomViewHidden()
                            customViewCallback = null
                            customFullscreenView = null
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (LiveTvWebAdBlocker.isThirdPartyAdRequest(reqUrl)) {
                                return WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    ByteArrayInputStream(ByteArray(0)),
                                )
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val url = request?.url?.toString().orEmpty()
                            val isMain = request?.isForMainFrame ?: true
                            return when (val decision = LiveTvInAppNavigationGuard.evaluate(url, isMain)) {
                                LiveTvInAppNavigationGuard.WebNavAction.Allow -> false
                                LiveTvInAppNavigationGuard.WebNavAction.BlockExternal -> true
                                is LiveTvInAppNavigationGuard.WebNavAction.LoadInAppUrl -> {
                                    view?.loadUrl(decision.url)
                                    true
                                }
                                is LiveTvInAppNavigationGuard.WebNavAction.PlayYouTubeEmbed -> {
                                    val origin = com.example.data.model.YouTubeLinkParser.buildAppOrigin(ctx.packageName)
                                    val html = com.example.data.model.YouTubeLinkParser.buildEmbedHtml(
                                        videoId = decision.videoId,
                                        autoplay = true,
                                        loop = false,
                                        appOrigin = origin,
                                    )
                                    view?.loadDataWithBaseURL(origin, html, "text/html", "utf-8", "$origin/")
                                    true
                                }
                            }
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            onPageStarted()
                            runCatching {
                                view?.evaluateJavascript(LiveTvWebAdBlocker.IN_APP_STAY_JS, null)
                            }
                        }

                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                            onPageProgressVisible()
                            runCatching {
                                view?.evaluateJavascript(LiveTvWebAdBlocker.COSMETIC_CLEANUP_JS, null)
                                view?.evaluateJavascript(LiveTvWebAdBlocker.IN_APP_STAY_JS, null)
                                view?.evaluateJavascript(LiveTvWebAdBlocker.AUTO_PLAY_VIDEO_JS, null)
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            softRetryCount = 0
                            onPageFinished()
                            runCatching {
                                view?.evaluateJavascript(LiveTvWebAdBlocker.COSMETIC_CLEANUP_JS, null)
                                view?.evaluateJavascript(LiveTvWebAdBlocker.IN_APP_STAY_JS, null)
                                view?.evaluateJavascript(LiveTvWebAdBlocker.AUTO_PLAY_VIDEO_JS, null)
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?,
                        ) {
                            if (request?.isForMainFrame == true) {
                                val code = error?.errorCode ?: 0
                                if (shouldIgnoreLiveTvWebErrorCode(code)) return
                                if (softRetryCount < 2) {
                                    softRetryCount += 1
                                } else {
                                    onPageError()
                                }
                            }
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: android.webkit.RenderProcessGoneDetail?,
                        ): Boolean {
                            runCatching {
                                (view?.parent as? ViewGroup)?.removeView(view)
                                view?.destroy()
                            }
                            activeWebView = null
                            crashToken += 1
                            return true
                        }
                    }
                    activeWebView = this
                    loadUrl(streamUrl)
                }
                }.getOrElse {
                    onPageError()
                    android.view.View(ctx).apply {
                        setBackgroundColor(AndroidColor.BLACK)
                    }
                }
            },
            update = { view ->
                val webView = view as? WebView ?: return@AndroidView
                activeWebView = webView
                val targetKey = "${streamUrl}_${reloadNonce}_$crashToken"
                if (webView.tag != targetKey) {
                    webView.tag = targetKey
                    val parsedYt = com.example.data.model.YouTubeLinkParser.parse(streamUrl)
                    if (parsedYt != null && !streamUrl.contains("/embed/", ignoreCase = true)) {
                        val origin = com.example.data.model.YouTubeLinkParser.buildAppOrigin(webView.context.packageName)
                        val html = com.example.data.model.YouTubeLinkParser.buildEmbedHtml(
                            videoId = parsedYt.videoId,
                            autoplay = true,
                            loop = false,
                            appOrigin = origin,
                        )
                        webView.loadDataWithBaseURL(origin, html, "text/html", "utf-8", "$origin/")
                    } else {
                        webView.loadUrl(streamUrl)
                    }
                }
            },
            onRelease = { view ->
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                customFullscreenView = null
                activeWebView = null
                (view as? WebView)?.let { webView ->
                    runCatching {
                        webView.stopLoading()
                        webView.loadUrl("about:blank")
                        webView.clearHistory()
                        webView.removeAllViews()
                        webView.destroy()
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        customFullscreenView?.let { fsView ->
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        setBackgroundColor(AndroidColor.BLACK)
                        (fsView.parent as? ViewGroup)?.removeView(fsView)
                        addView(
                            fsView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                },
                onRelease = { container ->
                    container.removeAllViews()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (crashToken > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(8.dp),
            ) {
                Surface(
                    onClick = { crashToken = 0 },
                    color = YtSurface,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = "Recovered stream view • Tap to refresh",
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

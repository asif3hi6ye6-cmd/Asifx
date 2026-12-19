package com.example.ui.components

import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.tv.ChannelStreamHealth
import com.example.data.tv.TvChannelCatalog
import com.example.data.tv.TvChannelItem
import com.example.data.tv.TvCountry
import com.example.data.tv.TvRegionFilter
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.TaraGold
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtChipSelectedBg
import com.example.ui.theme.YtChipSelectedText
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun LiveTvTabHubContent(
    iptvChannels: List<TvChannelItem> = emptyList(),
    isLoadingPlaylist: Boolean = false,
    playlistError: String? = null,
    onRefreshPlaylist: () -> Unit = {},
    customLinks: List<TvChannelItem>,
    hasDataConnection: Boolean,
    isOnline: Boolean,
    onWatchChannel: (TvChannelItem) -> Unit,
    onAddCustomLinks: (rawInput: String, optionalName: String, country: TvCountry) -> Int,
    onRemoveCustomLink: (String) -> Unit,
    onRetryConnectivity: () -> Unit,
    isAdOverlayVisible: Boolean = false,
    isViewportActive: Boolean = true,
    onOpenSponsoredAd: () -> Unit = {},
    onTriggerLiveTvAd: ((activeWatchSeconds: Long, slotIndex: Int, sessionKey: String) -> Unit)? = null,
    onSwitchToFollowing: (() -> Unit)? = null,
    onCloseOverlay: (() -> Unit)? = null,
    channelHealthMap: Map<String, ChannelStreamHealth> = emptyMap(),
    workingUrlSlotMap: Map<String, Int> = emptyMap(),
    isCheckingChannels: Boolean = false,
    onCheckAllChannels: () -> Unit = {},
    onChannelHealthUpdated: (String, ChannelStreamHealth) -> Unit = { _, _ -> },
    onDeleteChannel: ((TvChannelItem) -> Unit)? = null,
    onOpenTutorial: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val combinedUniqueChannels = remember(customLinks, iptvChannels) {
        (customLinks + iptvChannels).distinctBy { it.id }
    }
    val allAvailableChannels by androidx.compose.runtime.produceState(
        initialValue = combinedUniqueChannels,
        key1 = combinedUniqueChannels,
        key2 = channelHealthMap,
    ) {
        if (channelHealthMap.isNotEmpty()) {
            delay(250L)
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            TvChannelCatalog.sortChannelsByHealth(
                channels = TvChannelCatalog.pruneBrokenNonCustomChannels(
                    channels = combinedUniqueChannels,
                    healthMap = channelHealthMap,
                ),
                healthMap = channelHealthMap,
            )
        }
    }

    var selectedFilter by remember { mutableStateOf(TvRegionFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddLinkDrawer by remember { mutableStateOf(false) }
    var linkUrlInput by remember { mutableStateOf("") }
    var linkNameInput by remember { mutableStateOf("") }

    val filteredChannels by androidx.compose.runtime.produceState(
        initialValue = TvChannelCatalog.filterChannels(
            regionFilter = selectedFilter,
            query = searchQuery,
            playlistChannels = iptvChannels,
            customChannels = customLinks,
            channelHealthMap = channelHealthMap,
        ),
        key1 = selectedFilter,
        key2 = searchQuery,
        key3 = Triple(iptvChannels, customLinks, channelHealthMap),
    ) {
        if (searchQuery.isNotBlank()) {
            delay(80L)
        } else if (channelHealthMap.isNotEmpty()) {
            delay(250L)
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            TvChannelCatalog.filterChannels(
                regionFilter = selectedFilter,
                query = searchQuery,
                playlistChannels = iptvChannels,
                customChannels = customLinks,
                channelHealthMap = channelHealthMap,
            )
        }
    }

    val liveChannelsCount = remember(allAvailableChannels, channelHealthMap) {
        allAvailableChannels.count { channelHealthMap[it.id] == ChannelStreamHealth.LIVE }
    }
    val offlineRemovedCount = remember(combinedUniqueChannels, channelHealthMap) {
        combinedUniqueChannels.count { !it.isCustomLink && channelHealthMap[it.id] == ChannelStreamHealth.OFFLINE }
    }

    var userSelectedChannelId by remember { mutableStateOf<String?>(null) }
    var lockedAutoChannelId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedFilter) {
        if (userSelectedChannelId == null) {
            lockedAutoChannelId = null
        }
    }
    LaunchedEffect(lockedAutoChannelId, channelHealthMap) {
        val lockedId = lockedAutoChannelId ?: return@LaunchedEffect
        if (userSelectedChannelId == null && channelHealthMap[lockedId] == ChannelStreamHealth.OFFLINE) {
            lockedAutoChannelId = null
        }
    }
    val activeChannel = remember(allAvailableChannels, filteredChannels, userSelectedChannelId, lockedAutoChannelId, channelHealthMap) {
        val explicit = userSelectedChannelId?.let { id ->
            allAvailableChannels.firstOrNull { it.id == id }
        }
        val locked = lockedAutoChannelId?.let { id ->
            allAvailableChannels.firstOrNull { it.id == id }
        }
        explicit
            ?: locked
            ?: filteredChannels.firstOrNull {
                channelHealthMap[it.id] == ChannelStreamHealth.LIVE &&
                    TvChannelCatalog.shouldUseExoPlayerForUrl(it, it.primaryStreamUrl)
            }
            ?: filteredChannels.firstOrNull {
                TvChannelCatalog.shouldUseExoPlayerForUrl(it, it.primaryStreamUrl)
            }
            ?: filteredChannels.firstOrNull()
            ?: allAvailableChannels.firstOrNull()
    }
    LaunchedEffect(activeChannel?.id, userSelectedChannelId) {
        if (userSelectedChannelId == null && activeChannel != null && lockedAutoChannelId == null) {
            lockedAutoChannelId = activeChannel.id
        }
    }

    var activeStreamSlot by remember(activeChannel?.id) {
        mutableIntStateOf(activeChannel?.let { workingUrlSlotMap[it.id] } ?: 0)
    }
    var reloadNonce by remember(activeChannel?.id) { mutableIntStateOf(0) }
    var retriedAsHls by remember(activeChannel?.id) { mutableStateOf(false) }
    var transientRecoveryCount by remember(activeChannel?.id, activeStreamSlot) { mutableIntStateOf(0) }
    var hasStartedPlayback by remember(activeChannel?.id, activeStreamSlot) { mutableStateOf(false) }
    var isBuffering by remember(activeChannel?.id) { mutableStateOf(true) }
    var streamStatusText by remember(activeChannel?.id) { mutableStateOf("Connecting...") }
    var streamOfflineError by remember(activeChannel?.id) { mutableStateOf(false) }
    var autoFailoverHops by remember { mutableIntStateOf(0) }
    val recentlyFailedIds = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    val dataActive = isOnline
    val latestIsOnline by rememberUpdatedState(isOnline)
    val latestOnRetryConnectivity by rememberUpdatedState(onRetryConnectivity)
    val latestAdVisible by rememberUpdatedState(isAdOverlayVisible)
    val latestOpenAd by rememberUpdatedState(onOpenSponsoredAd)
    val latestOnTriggerLiveTvAd by rememberUpdatedState(onTriggerLiveTvAd)
    val latestOnHealthUpdated by rememberUpdatedState(onChannelHealthUpdated)
    val fastFling = rememberFastSmoothFlingBehavior()

    // Ensure pk.m3u + in.m3u + us.m3u load when opening Live TV hub if only curated channels are present
    LaunchedEffect(dataActive, iptvChannels.size) {
        if (dataActive && iptvChannels.size <= TvChannelCatalog.ALL_CURATED_FEATURED_CHANNELS.size && !isLoadingPlaylist) {
            onRefreshPlaylist()
        }
    }

    // Schedule owner's non-blocking Live TV ads cleanly at 4 minutes, then every 4.5 minutes
    var activeHubWatchSeconds by remember { mutableLongStateOf(0L) }
    var nextHubAdSlot by remember { mutableIntStateOf(0) }
    LaunchedEffect(dataActive, isViewportActive) {
        if (!dataActive || !isViewportActive) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            if (isViewportActive && !latestAdVisible && !streamOfflineError) {
                activeHubWatchSeconds += 1L
                val threshold = com.example.ads.AdScheduleController.thresholdSecondsForLiveTvSlot(nextHubAdSlot)
                if (activeHubWatchSeconds >= threshold) {
                    val slotToFire = nextHubAdSlot
                    nextHubAdSlot += 1
                    val triggerCb = latestOnTriggerLiveTvAd
                    if (triggerCb != null) {
                        triggerCb(activeHubWatchSeconds, slotToFire, "live_tv_hub")
                    } else {
                        latestOpenAd()
                    }
                }
            }
        }
    }

    val (exoPlayer, httpFactory) = remember(context) { createFastLiveTvPlayer(context) }

    val currentActiveChannel by rememberUpdatedState(activeChannel)
    val currentFiltered by rememberUpdatedState(filteredChannels)
    val latestHealthMap by rememberUpdatedState(channelHealthMap)
    val latestFallbackUrl = remember(activeChannel) {
        activeChannel?.fallbackStreamUrl?.trim().orEmpty()
    }
    val latestPrimaryUrl = remember(activeChannel) {
        activeChannel?.primaryStreamUrl?.trim().orEmpty()
    }

    val jumpRelativeChannel: (Int) -> Unit = { delta ->
        val list = currentFiltered.ifEmpty { allAvailableChannels }
        val cur = currentActiveChannel
        if (list.isNotEmpty()) {
            val idx = list.indexOfFirst { it.id == cur?.id }.coerceAtLeast(0)
            val nextIdx = ((idx + delta) % list.size + list.size) % list.size
            userSelectedChannelId = list[nextIdx].id
        }
    }

    val activeStreamUrl = remember(activeChannel, activeStreamSlot) {
        val ch = activeChannel ?: return@remember ""
        if (activeStreamSlot == 0) ch.primaryStreamUrl.trim() else ch.fallbackStreamUrl.trim().ifBlank { ch.primaryStreamUrl.trim() }
    }
    val useExoPlayer = remember(activeChannel, activeStreamUrl) {
        val ch = activeChannel ?: return@remember false
        TvChannelCatalog.shouldUseExoPlayerForUrl(ch, activeStreamUrl)
    }

    // Reset recovery counters after smooth live playback so streams keep playing cleanly
    LaunchedEffect(activeChannel?.id, activeStreamSlot, isBuffering, hasStartedPlayback, streamOfflineError) {
        if (hasStartedPlayback && !isBuffering && !streamOfflineError) {
            delay(2_500L)
            autoFailoverHops = 0
            delay(3_500L)
            transientRecoveryCount = 0
        }
    }

    // Auto-resume only when real working internet reconnects while Live TV hub is active
    DisposableEffect(context, isViewportActive, useExoPlayer) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) return@DisposableEffect onDispose {}
        val mainHandler = Handler(Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post {
                    if (!latestIsOnline) {
                        latestOnRetryConnectivity()
                    } else if (isViewportActive &&
                        (streamOfflineError || (useExoPlayer && exoPlayer.playbackState == Player.STATE_IDLE))
                    ) {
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

    val attachedPlayerViewRef = remember(exoPlayer) { arrayOfNulls<PlayerView>(1) }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        isBuffering = false
                        streamOfflineError = false
                        hasStartedPlayback = true
                        currentActiveChannel?.id?.let { chId ->
                            latestOnHealthUpdated(chId, ChannelStreamHealth.LIVE)
                        }
                        streamStatusText = if (activeStreamSlot == 0) "LIVE HD • Protected" else "LIVE HD • Backup"
                    }
                    Player.STATE_BUFFERING -> {
                        if (!streamOfflineError) {
                            isBuffering = true
                            streamStatusText = "Buffering (Protected)..."
                        }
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
                currentActiveChannel?.id?.let { chId ->
                    latestOnHealthUpdated(chId, ChannelStreamHealth.LIVE)
                }
                streamStatusText = if (activeStreamSlot == 0) "LIVE HD • Protected" else "LIVE HD • Backup"
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    isBuffering = false
                    streamOfflineError = false
                    hasStartedPlayback = true
                    currentActiveChannel?.id?.let { chId ->
                        latestOnHealthUpdated(chId, ChannelStreamHealth.LIVE)
                    }
                    streamStatusText = if (activeStreamSlot == 0) "LIVE HD • Protected" else "LIVE HD • Backup"
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val ch = currentActiveChannel
                val isFatalBadStatusBeforePlay = !hasStartedPlayback &&
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                val recoverable = isRecoverableLivePlaybackError(error) && !isFatalBadStatusBeforePlay
                if (shouldAttemptContinuousAutoRecovery(recoverable, hasStartedPlayback, transientRecoveryCount)) {
                    transientRecoveryCount += 1
                    isBuffering = true
                    streamOfflineError = false
                    streamStatusText = "Weak Signal • Auto-reconnecting..."
                    runCatching {
                        exoPlayer.seekToDefaultPosition()
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    }
                    return
                }
                val curUrl = if (activeStreamSlot == 0) ch?.primaryStreamUrl.orEmpty() else ch?.fallbackStreamUrl.orEmpty()
                if (ch != null && !retriedAsHls && !curUrl.contains(".m3u8", ignoreCase = true)) {
                    retriedAsHls = true
                    isBuffering = true
                    runCatching {
                        prepareLiveTvStream(exoPlayer, httpFactory, curUrl, ch, forceHls = true)
                    }
                    return
                }
                if (ch != null && activeStreamSlot == 0 && ch.fallbackStreamUrl.isNotBlank() && ch.fallbackStreamUrl != ch.primaryStreamUrl) {
                    activeStreamSlot = 1
                    retriedAsHls = false
                    isBuffering = true
                    streamStatusText = "Trying backup stream..."
                } else {
                    isBuffering = false
                    streamOfflineError = true
                    streamStatusText = "Signal Weak • Auto-retrying..."
                    ch?.id?.let { chId ->
                        latestOnHealthUpdated(chId, ChannelStreamHealth.OFFLINE)
                    }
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

    LaunchedEffect(activeChannel?.id, activeStreamUrl, useExoPlayer, dataActive, reloadNonce, isViewportActive) {
        val ch = activeChannel
        if (!isViewportActive || ch == null || activeStreamUrl.isBlank()) {
            // Fully stop and clear media items when leaving viewport / opening fullscreen overlay
            // so MediaCodec hardware decoders never collide on low-RAM devices.
            runCatching {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            }
            if (!isViewportActive) {
                isBuffering = false
            }
            return@LaunchedEffect
        }
        if (!dataActive) {
            if (hasStartedPlayback && useExoPlayer) {
                delay(4_500L)
            }
            runCatching {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            }
            return@LaunchedEffect
        }
        if (!useExoPlayer) {
            runCatching {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            }
            streamOfflineError = false
            isBuffering = true
            streamStatusText = "In-App Live Web Stream"
            return@LaunchedEffect
        }
        isBuffering = true
        streamOfflineError = false
        streamStatusText = if (activeStreamSlot == 0) "Starting ${ch.name}..." else "Trying Backup..."
        runCatching {
            prepareLiveTvStream(exoPlayer, httpFactory, activeStreamUrl, ch, forceHls = retriedAsHls)
        }.onFailure {
            if (activeStreamSlot == 0 && latestFallbackUrl.isNotBlank() && latestFallbackUrl != latestPrimaryUrl) {
                activeStreamSlot = 1
            } else {
                isBuffering = false
                streamOfflineError = true
                streamStatusText = "Signal Weak • Reconnecting..."
                latestOnHealthUpdated(ch.id, ChannelStreamHealth.OFFLINE)
            }
        }
    }

    // Periodic ready sync so buffering spinner never lingers while ExoPlayer is already playing
    LaunchedEffect(activeChannel?.id, activeStreamSlot, useExoPlayer, dataActive, isViewportActive) {
        if (!useExoPlayer || !dataActive || !isViewportActive) return@LaunchedEffect
        while (true) {
            delay(400L)
            if (isBuffering && (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying || exoPlayer.videoSize.width > 0)) {
                isBuffering = false
                streamOfflineError = false
                hasStartedPlayback = true
                currentActiveChannel?.id?.let { chId ->
                    latestOnHealthUpdated(chId, ChannelStreamHealth.LIVE)
                }
                streamStatusText = if (activeStreamSlot == 0) "LIVE HD • Protected" else "LIVE HD • Backup"
            }
        }
    }

    // Frozen-frame / playback stall detector for inline Live TV hub
    LaunchedEffect(activeChannel?.id, activeStreamSlot, useExoPlayer, dataActive, isViewportActive, hasStartedPlayback, streamOfflineError) {
        val ch = activeChannel ?: return@LaunchedEffect
        if (!useExoPlayer || !dataActive || !isViewportActive || !hasStartedPlayback || streamOfflineError) return@LaunchedEffect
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
                    if (activeStreamSlot == 0 && ch.fallbackStreamUrl.isNotBlank() && ch.fallbackStreamUrl != ch.primaryStreamUrl) {
                        activeStreamSlot = 1
                        retriedAsHls = false
                        isBuffering = true
                        streamStatusText = "Switching backup stream..."
                    } else {
                        isBuffering = true
                        streamStatusText = "Recovering frozen stream..."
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

    // Cap web-portal spinner at 4s so interactive portals never show an infinite loader
    LaunchedEffect(activeChannel?.id, activeStreamSlot, reloadNonce, isBuffering, useExoPlayer, dataActive, isViewportActive) {
        if (!useExoPlayer && isBuffering && dataActive && isViewportActive) {
            delay(4_000L)
            if (isBuffering) {
                isBuffering = false
                streamOfflineError = false
                streamStatusText = "${activeChannel?.name ?: "TV"} • Live In-App"
            }
        }
    }

    // Gentle non-destructive watchdog + automatic background recovery without manual Refresh
    LaunchedEffect(activeChannel?.id, activeStreamSlot, isBuffering, reloadNonce, isViewportActive, hasStartedPlayback, useExoPlayer) {
        val ch = activeChannel ?: return@LaunchedEffect
        if (useExoPlayer && isBuffering && isViewportActive) {
            if (hasStartedPlayback) {
                delay(12_000L)
                if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying) {
                    isBuffering = false
                    streamOfflineError = false
                    return@LaunchedEffect
                }
                if (isBuffering && currentActiveChannel?.id == ch.id) {
                    streamStatusText = "Weak Signal • Buffering..."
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
                val waitMs = if (activeStreamSlot == 0 && ch.fallbackStreamUrl.isNotBlank() && ch.fallbackStreamUrl != ch.primaryStreamUrl) {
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
            if (isBuffering && currentActiveChannel?.id == ch.id) {
                if (activeStreamSlot == 0 && ch.fallbackStreamUrl.isNotBlank() && ch.fallbackStreamUrl != ch.primaryStreamUrl) {
                    activeStreamSlot = 1
                    retriedAsHls = false
                } else if (shouldAttemptContinuousAutoRecovery(true, hasStartedPlayback, transientRecoveryCount)) {
                    transientRecoveryCount += 1
                    isBuffering = true
                    streamOfflineError = false
                    streamStatusText = "Auto-protecting stream (${transientRecoveryCount})..."
                    runCatching {
                        prepareLiveTvStream(exoPlayer, httpFactory, activeStreamUrl, ch, forceHls = retriedAsHls)
                    }
                } else {
                    isBuffering = false
                    streamOfflineError = true
                    streamStatusText = "Weak Signal • Reconnecting..."
                    latestOnHealthUpdated(ch.id, ChannelStreamHealth.OFFLINE)
                }
            }
        }
    }

    // Never kick the user away from a chosen or actively playing channel; only failover initial auto-pick before first frame
    LaunchedEffect(activeChannel?.id, streamOfflineError, dataActive, isViewportActive, useExoPlayer, hasStartedPlayback, userSelectedChannelId) {
        val ch = activeChannel ?: return@LaunchedEffect
        if (streamOfflineError && dataActive && isViewportActive) {
            if (shouldAutoFailoverLiveChannel(
                    hasStartedPlayback = hasStartedPlayback,
                    isExplicitUserSelection = userSelectedChannelId != null,
                    autoFailoverHops = autoFailoverHops,
                    isConnected = true,
                )
            ) {
                delay(900L)
                if (ch.id !in recentlyFailedIds) {
                    recentlyFailedIds.add(ch.id)
                    if (recentlyFailedIds.size > 15) recentlyFailedIds.removeAt(0)
                }
                val failoverChannel = TvChannelCatalog.findNextFailoverChannel(
                    currentChannelId = ch.id,
                    allChannels = currentFiltered.ifEmpty { allAvailableChannels },
                    healthMap = latestHealthMap,
                    recentlyFailedIds = recentlyFailedIds.toSet(),
                )
                if (failoverChannel != null) {
                    autoFailoverHops += 1
                    lockedAutoChannelId = failoverChannel.id
                    activeStreamSlot = workingUrlSlotMap[failoverChannel.id] ?: 0
                    retriedAsHls = false
                    streamOfflineError = false
                    isBuffering = true
                    reloadNonce += 1
                    return@LaunchedEffect
                }
            }
            if (useExoPlayer) {
                delay(4_500L)
                transientRecoveryCount = 0
                streamOfflineError = false
                isBuffering = true
                if (ch.fallbackStreamUrl.isNotBlank() && ch.fallbackStreamUrl != ch.primaryStreamUrl) {
                    activeStreamSlot = if (activeStreamSlot == 0) 1 else 0
                }
                reloadNonce += 1
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground)
            .testTag("live_tv_hub_container"),
    ) {
        // Top Branded Live TV Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFF0A0D14), Color(0xFF131926)),
                    ),
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                LiveTvBrandIcon(selected = true, size = 24.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Pakistan • India • USA TV",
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
                                text = "${allAvailableChannels.size} CH",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        text = activeChannel?.let { "${it.name} • $streamStatusText" }
                            ?: "Loading channels from pk.m3u...",
                        color = if (streamOfflineError) TaraGold else EarningsGreenBright,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onSwitchToFollowing != null) {
                    Surface(
                        onClick = onSwitchToFollowing,
                        color = YtSurfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .testTag("live_tv_switch_to_following"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.Subscriptions, contentDescription = null, tint = YtTextPrimary, modifier = Modifier.size(14.dp))
                            Text("Subscriptions", color = YtTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                IconButton(
                    onClick = { showAddLinkDrawer = !showAddLinkDrawer },
                    modifier = Modifier.size(44.dp).testTag("tv_feed_all_links_toggle"),
                ) {
                    Icon(
                        imageVector = if (showAddLinkDrawer) Icons.Filled.Close else Icons.Filled.AddLink,
                        contentDescription = "Add TV Stream Link",
                        tint = TaraGold,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = {
                        onRefreshPlaylist()
                        onCheckAllChannels()
                        reloadNonce += 1
                    },
                    modifier = Modifier.size(44.dp).testTag("tv_refresh_playlist_btn"),
                ) {
                    if (isLoadingPlaylist || isCheckingChannels) {
                        CircularProgressIndicator(
                            color = TaraGold,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh & Check Channels",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (onCloseOverlay != null) {
                    IconButton(
                        onClick = onCloseOverlay,
                        modifier = Modifier.size(44.dp).testTag("tv_directory_close_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // Sticky Fast ExoPlayer Live Viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black),
        ) {
            if (!dataActive) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Filled.WifiOff, contentDescription = null, tint = TaraGold, modifier = Modifier.size(30.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("No internet — Turn on working Mobile Data or Wi-Fi", color = YtTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onRetryConnectivity()
                            if (dataActive) {
                                onRefreshPlaylist()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Check Connection", fontWeight = FontWeight.Bold)
                    }
                }
            } else if (activeChannel == null) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (isLoadingPlaylist) {
                        CircularProgressIndicator(color = YtRed, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Loading Pakistan TV channels...", color = Color.White, fontSize = 12.5.sp)
                    } else {
                        Text(playlistError ?: "Tap refresh to load pk.m3u channels", color = YtTextSecondary, fontSize = 12.5.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onRefreshPlaylist,
                            colors = ButtonDefaults.buttonColors(containerColor = YtRed),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Load All Channels", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                if (useExoPlayer) {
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
                        streamUrl = activeStreamUrl,
                        reloadNonce = reloadNonce,
                        onPageStarted = {
                            isBuffering = true
                            streamOfflineError = false
                        },
                        onPageProgressVisible = {
                            isBuffering = false
                            streamOfflineError = false
                            hasStartedPlayback = true
                            streamStatusText = "${activeChannel.name} • Live In-App"
                        },
                        onPageFinished = {
                            isBuffering = false
                            streamOfflineError = false
                            hasStartedPlayback = true
                            streamStatusText = "${activeChannel.name} • Live In-App"
                            latestOnHealthUpdated(activeChannel.id, ChannelStreamHealth.LIVE)
                        },
                        onPageError = {
                            isBuffering = false
                            streamOfflineError = true
                            streamStatusText = "Portal Unreachable"
                            latestOnHealthUpdated(activeChannel.id, ChannelStreamHealth.OFFLINE)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (isBuffering && (!useExoPlayer || !exoPlayer.isPlaying)) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(color = YtRed, strokeWidth = 2.5.dp, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Starting ${activeChannel.name}...",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } else if (streamOfflineError) {
                    Surface(
                        color = Color(0xEB141822),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WifiOff,
                                    contentDescription = "Signal Offline",
                                    tint = TaraGold,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = "${activeChannel.name} • Stream Offline",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        streamOfflineError = false
                                        retriedAsHls = false
                                        activeStreamSlot = 0
                                        isBuffering = true
                                        reloadNonce += 1
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = YtSurfaceVariant, contentColor = Color.White),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Retry Stream", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = { jumpRelativeChannel(+1) },
                                    colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Next Live", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (onDeleteChannel != null) {
                                TextButton(
                                    onClick = {
                                        val removed = activeChannel
                                        jumpRelativeChannel(+1)
                                        onDeleteChannel(removed)
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tv_offline_delete_channel_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete broken channel",
                                        tint = Color(0xFFFF8A80),
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Delete Channel", color = Color(0xFFFF8A80), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Channel Zap + Fullscreen Pill Overlay
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { jumpRelativeChannel(-1) },
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                    ) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous Channel", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { jumpRelativeChannel(+1) },
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                    ) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "Next Channel", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            runCatching {
                                exoPlayer.stop()
                                exoPlayer.clearMediaItems()
                            }
                            onWatchChannel(activeChannel)
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .testTag("live_tv_expand_fullscreen_btn"),
                    ) {
                        Icon(Icons.Filled.Fullscreen, contentDescription = "Fullscreen Live TV", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        // Optional Add Custom Link Drawer
        AnimatedVisibility(visible = showAddLinkDrawer) {
            Surface(
                color = YtSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = linkUrlInput,
                        onValueChange = { linkUrlInput = it },
                        placeholder = { Text("Paste .m3u8 or live TV stream URL...") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = YtBackground,
                            unfocusedContainerColor = YtBackground,
                            focusedBorderColor = YtRed,
                            unfocusedBorderColor = YtSurfaceVariant,
                            focusedTextColor = YtTextPrimary,
                            unfocusedTextColor = YtTextPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("tv_feed_link_url_input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = linkNameInput,
                            onValueChange = { linkNameInput = it },
                            placeholder = { Text("Channel Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = YtBackground,
                                unfocusedContainerColor = YtBackground,
                                focusedBorderColor = YtRed,
                                unfocusedBorderColor = YtSurfaceVariant,
                                focusedTextColor = YtTextPrimary,
                                unfocusedTextColor = YtTextPrimary,
                            ),
                            modifier = Modifier.weight(1f).testTag("tv_feed_link_name_input"),
                        )
                        Button(
                            onClick = {
                                val added = onAddCustomLinks(linkUrlInput, linkNameInput, TvCountry.PAKISTAN)
                                if (added > 0) {
                                    linkUrlInput = ""
                                    linkNameInput = ""
                                    showAddLinkDrawer = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("tv_feed_link_submit_button"),
                        ) {
                            Text("Add", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Search Box + Category Chips
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search ${allAvailableChannels.size} PK, India & USA TV channels...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = YtTextSecondary) },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = YtTextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = YtSurface,
                unfocusedContainerColor = YtSurface,
                focusedBorderColor = YtRed,
                unfocusedBorderColor = YtSurfaceVariant,
                focusedTextColor = YtTextPrimary,
                unfocusedTextColor = YtTextPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .testTag("tv_search_input"),
        )

        val visibleFilters = remember(customLinks.size) {
            listOf(
                TvRegionFilter.ALL,
                TvRegionFilter.PAKISTAN,
                TvRegionFilter.INDIA,
                TvRegionFilter.USA,
                TvRegionFilter.DRAMAS,
                TvRegionFilter.MOVIES,
                TvRegionFilter.MUSIC,
                TvRegionFilter.NEWS,
                TvRegionFilter.ENTERTAINMENT,
                TvRegionFilter.SPORTS,
                TvRegionFilter.RELIGIOUS,
                TvRegionFilter.KIDS,
                TvRegionFilter.WORKING_ONLY,
            ) + if (customLinks.isNotEmpty()) listOf(TvRegionFilter.CUSTOM_LINKS) else emptyList()
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            items(visibleFilters, key = { it.name }) { filter ->
                val isSelected = selectedFilter == filter
                Surface(
                    onClick = { selectedFilter = filter },
                    color = if (isSelected) YtChipSelectedBg else YtSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("tv_filter_${filter.name.lowercase()}"),
                ) {
                    Text(
                        text = if (filter == TvRegionFilter.WORKING_ONLY && liveChannelsCount > 0) {
                            "Working ($liveChannelsCount)"
                        } else {
                            filter.label
                        },
                        color = if (isSelected) YtChipSelectedText else YtTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        // All Parsed Channels Equal 4-Column Circular Grid with 10-by-10 Cached Logos
        val tvListState = androidx.compose.foundation.lazy.rememberLazyListState()
        val tvRows = remember(filteredChannels) { filteredChannels.chunked(4) }
        val tvLogoGate = rememberProgressiveThumbnailGate(
            listState = tvListState,
            totalItems = filteredChannels.size,
            initialBatchSize = 10,
            stepBatchSize = 10,
            batchIntervalMs = 260L,
            isOnline = dataActive,
            headerItemsCount = 0,
            itemsPerRow = 4,
        )
        LazyColumn(
            state = tvListState,
            flingBehavior = fastFling,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (filteredChannels.isEmpty()) {
                item(key = "tv_empty_state") {
                    Surface(
                        color = YtSurface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (isLoadingPlaylist) "Loading Pakistan IPTV Channels..." else "No matching channels",
                                color = YtTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (!isLoadingPlaylist) {
                                Button(
                                    onClick = {
                                        searchQuery = ""
                                        selectedFilter = TvRegionFilter.ALL
                                        onRefreshPlaylist()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = YtRed),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Reload pk.m3u Channels", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                items(
                    count = tvRows.size,
                    key = { idx -> "tv_grid_row_" + tvRows[idx].joinToString("_") { it.id } },
                    contentType = { "tv_grid_row" },
                ) { rowIdx ->
                    val rowItems = tvRows[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEachIndexed { colIdx, item ->
                            val itemIdx = rowIdx * 4 + colIdx
                            val shouldLoadLogo = tvLogoGate.canLoadThumbnail(itemIdx)
                            val chHealth = channelHealthMap[item.id] ?: ChannelStreamHealth.UNKNOWN
                            val settledLogoCb = remember(itemIdx, tvLogoGate) {
                                {
                                    val lastVis = tvListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                    val mappedLast = computeMappedLastVideoIndex(
                                        lastLazyIndex = lastVis,
                                        headerItemsCount = 0,
                                        itemsPerRow = 4,
                                    )
                                    tvLogoGate.markSettled(itemIdx, mappedLast)
                                }
                            }
                            TvTwoColumnChannelCard(
                                channel = item,
                                hasDataConnection = dataActive,
                                isCurrentlyPlaying = item.id == activeChannel?.id,
                                streamHealth = chHealth,
                                isThreeColumn = true,
                                loadLogo = shouldLoadLogo,
                                onLogoSettled = settledLogoCb,
                                onWatchClick = {
                                    if (!dataActive) {
                                        onRetryConnectivity()
                                    } else {
                                        userSelectedChannelId = item.id
                                        lockedAutoChannelId = null
                                        autoFailoverHops = 0
                                        activeStreamSlot = workingUrlSlotMap[item.id] ?: 0
                                        retriedAsHls = false
                                        streamOfflineError = false
                                        isBuffering = true
                                        reloadNonce += 1
                                    }
                                },
                                onRemoveCustomLink = when {
                                    item.isCustomLink -> {
                                        { onRemoveCustomLink(item.id) }
                                    }
                                    chHealth == ChannelStreamHealth.OFFLINE && onDeleteChannel != null -> {
                                        { onDeleteChannel(item) }
                                    }
                                    else -> null
                                },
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

@Composable
fun TvTwoColumnChannelCard(
    channel: TvChannelItem,
    hasDataConnection: Boolean,
    onWatchClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrentlyPlaying: Boolean = false,
    streamHealth: ChannelStreamHealth = ChannelStreamHealth.UNKNOWN,
    onRemoveCustomLink: (() -> Unit)? = null,
    showStreamLinksHint: Boolean = false,
    isThreeColumn: Boolean = false,
    loadLogo: Boolean = true,
    onLogoSettled: (() -> Unit)? = null,
) {
    val accent = Color(channel.accentHex)
    val countryColor = Color(channel.country.badgeHex)
    val isOfflineHint = streamHealth == ChannelStreamHealth.OFFLINE
    val isVerifiedLive = streamHealth == ChannelStreamHealth.LIVE
    val avatarSize = if (isThreeColumn) 66.dp else 76.dp

    Surface(
        onClick = onWatchClick,
        color = if (isCurrentlyPlaying) Color(0xFF15202E) else Color(0xFF101319),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .heightIn(min = 104.dp)
            .border(
                width = if (isCurrentlyPlaying) 1.5.dp else 0.8.dp,
                color = when {
                    isCurrentlyPlaying -> EarningsGreenBright
                    isVerifiedLive -> EarningsGreenBright.copy(alpha = 0.45f)
                    else -> Color.White.copy(alpha = 0.10f)
                },
                shape = RoundedCornerShape(16.dp),
            )
            .testTag("tv_channel_card_${channel.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier.size(avatarSize),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .border(
                            width = if (isCurrentlyPlaying) 2.2.dp else 1.4.dp,
                            color = when {
                                isCurrentlyPlaying -> EarningsGreenBright
                                isVerifiedLive -> EarningsGreenBright.copy(alpha = 0.72f)
                                else -> accent.copy(alpha = 0.65f)
                            },
                            shape = CircleShape,
                        ),
                ) {
                    // Instant 0ms static broadcast emblem inside round channel tile
                    TvChannelStaticBrandLogo(
                        channelName = channel.name,
                        shortTag = channel.shortTag,
                        category = channel.category,
                        countryColorHex = channel.country.badgeHex,
                        accentHex = channel.accentHex,
                        isCompact = isThreeColumn,
                        modifier = Modifier.fillMaxSize(),
                    )

                    var remoteLogoLoaded by remember(channel.id, channel.logoUrl) { mutableStateOf(false) }
                    var logoSettledEmitted by remember(channel.id, channel.logoUrl) { mutableStateOf(false) }
                    LaunchedEffect(loadLogo, channel.id, channel.logoUrl) {
                        if (loadLogo && channel.logoUrl.isBlank() && !logoSettledEmitted) {
                            logoSettledEmitted = true
                            onLogoSettled?.invoke()
                        }
                    }
                    if (channel.logoUrl.isNotBlank() && loadLogo) {
                        val logoReq = rememberOptimizedImageRequest(
                            data = channel.logoUrl,
                            widthPx = 160,
                            heightPx = 160,
                        )
                        AsyncImage(
                            model = logoReq,
                            contentDescription = channel.name,
                            contentScale = ContentScale.Fit,
                            onSuccess = {
                                remoteLogoLoaded = true
                                if (!logoSettledEmitted) {
                                    logoSettledEmitted = true
                                    onLogoSettled?.invoke()
                                }
                            },
                            onError = {
                                remoteLogoLoaded = false
                                if (!logoSettledEmitted) {
                                    logoSettledEmitted = true
                                    onLogoSettled?.invoke()
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    if (remoteLogoLoaded) Color(0xBB0C1018) else Color.Transparent,
                                )
                                .padding(10.dp),
                        )
                    }
                }

                // Compact Country Dot Badge (bottom-start of circle)
                Surface(
                    color = countryColor,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomStart),
                ) {
                    Text(
                        text = channel.country.shortCode,
                        color = Color.White,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }

                // Compact Live / Status Dot Badge (top-end of circle)
                val statusDotColor = when {
                    isCurrentlyPlaying -> EarningsGreenBright
                    isVerifiedLive -> Color(0xFF0E8A49)
                    isOfflineHint -> Color(0xFF795548)
                    hasDataConnection -> YtRed
                    else -> Color(0xFF555555)
                }
                Surface(
                    color = statusDotColor,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .border(1.2.dp, Color(0xFF101319), CircleShape),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when {
                                isCurrentlyPlaying -> "ON"
                                isOfflineHint -> "!"
                                else -> "LIVE"
                            },
                            color = if (isCurrentlyPlaying) Color.Black else Color.White,
                            fontSize = 6.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }

                if (onRemoveCustomLink != null) {
                    IconButton(
                        onClick = onRemoveCustomLink,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(24.dp)
                            .background(Color(0xCC1B1F27), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Remove custom link",
                            tint = Color(0xFFFF6B6B),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }

            Text(
                text = channel.name,
                color = if (isCurrentlyPlaying) EarningsGreenBright else YtTextPrimary,
                fontSize = if (isThreeColumn) 10.5.sp else 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            if (showStreamLinksHint) {
                Text(
                    text = channel.primaryStreamUrl,
                    color = YtTextSecondary,
                    fontSize = 8.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun TvChannelsFullDirectoryDialog(
    iptvChannels: List<TvChannelItem> = emptyList(),
    isLoadingPlaylist: Boolean = false,
    playlistError: String? = null,
    onRefreshPlaylist: () -> Unit = {},
    customLinks: List<TvChannelItem>,
    hasDataConnection: Boolean,
    isOnline: Boolean,
    onWatchChannel: (TvChannelItem) -> Unit,
    onAddCustomLinks: (rawInput: String, optionalName: String, country: TvCountry) -> Int,
    onRemoveCustomLink: (String) -> Unit,
    onRetryConnectivity: () -> Unit,
    onDismiss: () -> Unit,
    isAdOverlayVisible: Boolean = false,
    onOpenSponsoredAd: () -> Unit = {},
    onTriggerLiveTvAd: ((activeWatchSeconds: Long, slotIndex: Int, sessionKey: String) -> Unit)? = null,
    channelHealthMap: Map<String, ChannelStreamHealth> = emptyMap(),
    workingUrlSlotMap: Map<String, Int> = emptyMap(),
    isCheckingChannels: Boolean = false,
    onCheckAllChannels: () -> Unit = {},
    onChannelHealthUpdated: (String, ChannelStreamHealth) -> Unit = { _, _ -> },
    onDeleteChannel: ((TvChannelItem) -> Unit)? = null,
    onOpenTutorial: (() -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        LiveTvTabHubContent(
            iptvChannels = iptvChannels,
            isLoadingPlaylist = isLoadingPlaylist,
            playlistError = playlistError,
            onRefreshPlaylist = onRefreshPlaylist,
            customLinks = customLinks,
            hasDataConnection = hasDataConnection,
            isOnline = isOnline,
            onWatchChannel = { ch ->
                onDismiss()
                onWatchChannel(ch)
            },
            onAddCustomLinks = onAddCustomLinks,
            onRemoveCustomLink = onRemoveCustomLink,
            onRetryConnectivity = onRetryConnectivity,
            isAdOverlayVisible = isAdOverlayVisible,
            onOpenSponsoredAd = onOpenSponsoredAd,
            onTriggerLiveTvAd = onTriggerLiveTvAd,
            onCloseOverlay = onDismiss,
            channelHealthMap = channelHealthMap,
            workingUrlSlotMap = workingUrlSlotMap,
            isCheckingChannels = isCheckingChannels,
            onCheckAllChannels = onCheckAllChannels,
            onChannelHealthUpdated = onChannelHealthUpdated,
            onDeleteChannel = onDeleteChannel,
            onOpenTutorial = onOpenTutorial,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding(),
        )
    }
}

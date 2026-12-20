package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ads.AdCreative
import com.example.ads.AdScheduleController
import com.example.data.model.CategoryRecommendationEngine
import com.example.data.model.ChannelProfile
import com.example.data.model.EarningsCalculator
import com.example.data.model.LibraryEntryType
import com.example.data.model.UserLibraryEntry
import com.example.data.model.VideoComment
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.model.WatchTier
import com.example.data.model.YouTubeLinkParser
import com.example.data.offline.ActiveDownloadProgress
import com.example.data.offline.DownloadedVideoItem
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.OfflineUnavailablePlaceholder
import com.example.ui.components.OfflineVideoPlayer
import com.example.ui.components.PrefetchVideoThumbnailsEffect
import com.example.ui.components.SponsoredAdFeedCard
import com.example.ui.components.StableVideoFeedCard
import com.example.ui.components.YouTubeStyleInPlayerAdOverlay
import com.example.ui.components.YouTubeWebPlayer
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.rememberFastSmoothFlingBehavior
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtDivider
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.player.AudioPlayerUiState
import com.example.ui.components.VideoPlaybackController
import com.example.ui.theme.YtRed
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal fun shouldTriggerMinimize(
    dragOffsetPx: Float,
    velocityYPxPerSec: Float,
    distanceThresholdPx: Float,
    velocityThresholdPx: Float,
): Boolean {
    return dragOffsetPx >= distanceThresholdPx ||
        (dragOffsetPx > distanceThresholdPx * 0.35f && velocityYPxPerSec >= velocityThresholdPx)
}

@Composable
fun VideoPlayerScreen(
    video: VideoPost,
    relatedVideos: List<VideoPost>,
    comments: List<VideoComment>,
    channels: List<ChannelProfile>,
    libraryEntries: List<UserLibraryEntry>,
    downloadedItem: DownloadedVideoItem?,
    activeDownload: ActiveDownloadProgress? = null,
    isOnline: Boolean,
    onBack: () -> Unit,
    onLikeClick: () -> Unit,
    onDislikeClick: () -> Unit,
    onShareClick: () -> Unit,
    onWatchLaterClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onSubscribeClick: (ChannelProfile?) -> Unit,
    onChannelClick: (String) -> Unit,
    onOpenComments: () -> Unit,
    onSelectRelatedVideo: (VideoPost) -> Unit,
    onMoreRelatedClick: (VideoPost) -> Unit,
    onReportWatchTier: ((WatchTier, Int) -> Unit)? = null,
    activeDownloadsFlow: StateFlow<List<ActiveDownloadProgress>>? = null,
    forceLocalPlayer: Boolean = false,
    onRetryConnectivity: (() -> Unit)? = null,
    onLikeRelatedClick: ((VideoPost) -> Unit)? = null,
    onShareRelatedClick: ((VideoPost) -> Unit)? = null,
    onSubscribeRelatedClick: ((VideoPost) -> Unit)? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onFullscreenChanged: (Boolean) -> Unit = {},
    audioState: AudioPlayerUiState = AudioPlayerUiState(),
    onToggleAudioMode: (Boolean) -> Unit = {},
    onStartAudioAtPosition: (Long) -> Unit = { onToggleAudioMode(true) },
    onMinimize: (Long) -> Unit = { onBack() },
    onAudioTogglePlayPause: () -> Unit = {},
    onAudioSeekTo: (Long) -> Unit = {},
    onNextTrack: () -> Unit = {},
    onPreviousTrack: () -> Unit = {},
    canPlayNext: Boolean = false,
    canPlayPrevious: Boolean = false,
    onDownloadRelatedClick: ((VideoPost) -> Unit)? = null,
    isBellEnabled: Boolean = true,
    onBellClick: (ChannelProfile?) -> Unit = {},
    isMinimized: Boolean = false,
    miniBarBottomPaddingDp: Dp = 0.dp,
    onRestoreFromMini: () -> Unit = {},
    onCloseMini: () -> Unit = onBack,
    isAdOverlayVisible: Boolean = false,
    onTriggerMidRollAd: ((videoId: String, activeSeconds: Long, midRollSlotIndex: Int, videoDurationSeconds: Long, viewsCount: Long) -> Unit)? = null,
    onWatchSecondsTick: ((videoId: String, activeSeconds: Long) -> Unit)? = null,
    onPlaybackSnapshotChanged: ((positionMs: Long, isPlaying: Boolean, isManuallyPaused: Boolean) -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null,
    onOpenInAppVideoUrl: ((String) -> Unit)? = null,
    onDurationResolved: ((videoId: String, durationSeconds: Double) -> Unit)? = null,
    onOpenCreatorAd: ((VideoPost) -> Unit)? = null,
    activeAdUrl: String? = null,
    activeAdCreative: AdCreative? = null,
    onDismissInPlayerAd: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var reportedSnapshotPosMs by remember(video.id) { mutableLongStateOf(0L) }
    BackHandler(enabled = !isMinimized) {
        if (isFullscreen) {
            onFullscreenChanged(false)
        } else if (isAdOverlayVisible && !activeAdUrl.isNullOrBlank()) {
            onDismissInPlayerAd()
        } else {
            onMinimize(if (audioState.isAudioMode && audioState.currentVideo?.id == video.id) audioState.positionMs else reportedSnapshotPosMs)
        }
    }

    var descriptionExpanded by remember(video.id) { mutableStateOf(false) }
    var activePlaySeconds by remember(video.id) { mutableLongStateOf(0L) }
    var reportedHalf by remember(video.id) { mutableStateOf(false) }
    var reportedFull by remember(video.id) { mutableStateOf(false) }
    var isPausedByPlayer by remember(video.id) { mutableStateOf(false) }
    var hasConfirmedPlay by remember(video.id) { mutableStateOf(false) }
    var isManuallyPaused by remember(video.id) { mutableStateOf(false) }
    var activeOpenSeconds by remember(video.id) { mutableLongStateOf(0L) }
    val fallbackDurationSec = remember(video.id, video.durationText) {
        video.parseDurationSeconds().coerceAtLeast(10L)
    }
    val playbackController = remember(video.id) { VideoPlaybackController() }
    var videoPositionMs by remember(video.id) { mutableLongStateOf(0L) }
    var videoDurationMs by remember(video.id, fallbackDurationSec) {
        mutableLongStateOf(fallbackDurationSec * 1000L)
    }
    var isVideoPlaying by remember(video.id) { mutableStateOf(true) }
    var isUserSeeking by remember(video.id) { mutableStateOf(false) }
    val isCurrentAudioMode = audioState.isAudioMode && audioState.currentVideo?.id == video.id
    val latestSnapshotCb by rememberUpdatedState(onPlaybackSnapshotChanged)
    LaunchedEffect(videoPositionMs, isVideoPlaying, isManuallyPaused, isCurrentAudioMode, audioState.positionMs, audioState.isPlaying) {
        val pos = if (isCurrentAudioMode) audioState.positionMs else videoPositionMs
        reportedSnapshotPosMs = pos
        val playing = if (isCurrentAudioMode) audioState.isPlaying else isVideoPlaying
        latestSnapshotCb?.invoke(pos, playing, isManuallyPaused)
    }
    val isLocalOfflineVideo = downloadedItem?.hasLocalVideoFile == true &&
        (forceLocalPlayer || !isOnline || YouTubeLinkParser.parse(video.youtubeUrl) == null)
    val useWebAudioFallback = isCurrentAudioMode &&
        audioState.errorMessage != null &&
        isOnline &&
        YouTubeLinkParser.parse(video.youtubeUrl) != null

    val effectiveAudioState = remember(audioState, useWebAudioFallback, isVideoPlaying, videoPositionMs, videoDurationMs) {
        if (useWebAudioFallback) {
            audioState.copy(
                isPlaying = isVideoPlaying,
                isPreparing = false,
                positionMs = videoPositionMs,
                durationMs = videoDurationMs,
                sourceLabel = "Streaming Audio • Keep screen on or Download for screen-off",
                errorMessage = null,
            )
        } else {
            audioState
        }
    }
    val effectiveAudioTogglePlayPause: () -> Unit = {
        if (useWebAudioFallback) {
            isVideoPlaying = !isVideoPlaying
            playbackController.togglePlayPause()
        } else {
            onAudioTogglePlayPause()
        }
    }
    val effectiveAudioSeekTo: (Long) -> Unit = { targetMs ->
        if (useWebAudioFallback) {
            videoPositionMs = targetMs
            playbackController.seekToSeconds(targetMs / 1000.0)
        } else {
            onAudioSeekTo(targetMs)
        }
    }

    val isLiveStreamVideo = video.parsedType == VideoType.LIVE
    var hasStartedPlayingOnce by remember(video.id) { mutableStateOf(false) }
    var triggeredAutoNext by remember(video.id) { mutableStateOf(false) }
    var nextMidRollSlot by remember(video.id) { mutableStateOf(0) }
    var pausedPlaybackForAd by remember(video.id) { mutableStateOf(false) }
    val latestVideo by rememberUpdatedState(video)
    val latestIsAdOverlayVisible by rememberUpdatedState(isAdOverlayVisible)
    val latestOnTriggerMidRollAd by rememberUpdatedState(onTriggerMidRollAd)
    val latestOnWatchSecondsTick by rememberUpdatedState(onWatchSecondsTick)
    val latestOnDurationResolved by rememberUpdatedState(onDurationResolved)
    var reportedResolvedDurationForId by remember(video.id) { mutableStateOf(false) }

    val pausePlaybackForAdNow = shouldPausePlaybackForAd(video.parsedType, isAdOverlayVisible)
    LaunchedEffect(pausePlaybackForAdNow, video.id, isCurrentAudioMode) {
        if (pausePlaybackForAdNow) {
            if (!isCurrentAudioMode && isVideoPlaying) {
                pausedPlaybackForAd = true
                isVideoPlaying = false
                isPausedByPlayer = true
                playbackController.pause()
            }
        } else if (pausedPlaybackForAd) {
            pausedPlaybackForAd = false
            if (!isCurrentAudioMode) {
                isVideoPlaying = true
                isPausedByPlayer = false
                playbackController.play()
            }
        }
    }

    val latestOnReportWatchTier by rememberUpdatedState(onReportWatchTier)

    // Ensure any video watched for at least 1s records its view even if user navigates away quickly
    androidx.compose.runtime.DisposableEffect(video.id) {
        val capturedReportCb = onReportWatchTier
        val capturedType = video.parsedType
        onDispose {
            if (!reportedHalf && !isManuallyPaused && activeOpenSeconds >= 1L) {
                reportedHalf = true
                if (capturedType == VideoType.SHORT) {
                    reportedFull = true
                    capturedReportCb?.invoke(WatchTier.SHORT, 100)
                } else {
                    capturedReportCb?.invoke(WatchTier.HALF, 15)
                }
            }
        }
    }

    // Active-watch timer: records +1 view reliably without letting initial buffering/unstarted iframe states stall it,
    // upgrades to 100% FULL at 60s/end, and triggers 1 ad per eligible regular video or every 10m for long movies.
    LaunchedEffect(video.id, isOnline, isCurrentAudioMode, useWebAudioFallback) {
        while (!reportedFull || latestOnTriggerMidRollAd != null || latestOnWatchSecondsTick != null) {
            kotlinx.coroutines.delay(1000L)
            if (shouldPausePlaybackForAd(latestVideo.parsedType, latestIsAdOverlayVisible)) continue

            if (!isManuallyPaused) {
                activeOpenSeconds += 1L
            }

            val playingNow = if (isCurrentAudioMode && !useWebAudioFallback) {
                audioState.isPlaying || (!reportedHalf && !isManuallyPaused)
            } else {
                !isManuallyPaused && (!isPausedByPlayer || !hasConfirmedPlay)
            }
            if (playingNow) {
                hasStartedPlayingOnce = true
            }
            if (!playingNow && !hasStartedPlayingOnce) continue
            if (!playingNow) continue
            activePlaySeconds += 1L
            latestOnWatchSecondsTick?.invoke(video.id, activePlaySeconds)
            val currentPosSec = if (isCurrentAudioMode && !useWebAudioFallback) {
                (audioState.positionMs / 1000L).coerceAtLeast(activePlaySeconds)
            } else {
                maxOf(activePlaySeconds, videoPositionMs / 1000L)
            }
            val effectiveDurSec = if (videoDurationMs > 1000L) (videoDurationMs / 1000L) else fallbackDurationSec
            if (!reportedFull) {
                resolveWatchProgressTier(
                    videoType = video.parsedType,
                    watchedSeconds = currentPosSec,
                    durationSeconds = effectiveDurSec,
                    isEnded = false,
                    reportedHalf = reportedHalf,
                    reportedFull = reportedFull,
                )?.let { (tier, pct) ->
                    when (tier) {
                        WatchTier.SHORT, WatchTier.FULL -> {
                            reportedHalf = true
                            reportedFull = true
                        }
                        WatchTier.HALF -> reportedHalf = true
                    }
                    latestOnReportWatchTier?.invoke(tier, pct)
                }
            }
            val midRollCb = latestOnTriggerMidRollAd
            if (midRollCb != null) {
                val curViews = latestVideo.viewsCount
                val thresholdSec = AdScheduleController.thresholdSecondsForSlot(
                    slotIndex = nextMidRollSlot,
                    videoDurationSeconds = effectiveDurSec,
                    viewsCount = curViews,
                )
                if (thresholdSec < Long.MAX_VALUE && activePlaySeconds >= thresholdSec) {
                    val slotToFire = nextMidRollSlot
                    nextMidRollSlot += 1
                    midRollCb(latestVideo.id, activePlaySeconds, slotToFire, effectiveDurSec, curViews)
                }
            }
        }
    }

    val isLiked = remember(libraryEntries, video.id) {
        libraryEntries.any { it.parsedType == LibraryEntryType.LIKED && it.targetId == video.id }
    }
    val isDisliked = remember(libraryEntries, video.id) {
        libraryEntries.any { it.parsedType == LibraryEntryType.DISLIKED && it.targetId == video.id }
    }
    val isWatchLater = remember(libraryEntries, video.id) {
        libraryEntries.any { it.parsedType == LibraryEntryType.WATCH_LATER && it.targetId == video.id }
    }
    val isDownloaded = remember(downloadedItem, libraryEntries, video.id) {
        downloadedItem != null || libraryEntries.any { it.parsedType == LibraryEntryType.SAVED && it.targetId == video.id }
    }
    val channelObj = remember(channels, video.channelId, video.ownerId) {
        com.example.data.model.resolveChannelForKeys(channels, video.channelId, video.ownerId)
    }
    val isSubscribed = remember(libraryEntries, video.channelId, video.ownerId, channelObj) {
        libraryEntries.any {
            it.parsedType == LibraryEntryType.SUBSCRIPTION &&
                (it.targetId == video.channelId ||
                    (video.ownerId.isNotBlank() && it.targetId == video.ownerId) ||
                    (channelObj != null && (it.targetId == channelObj.id || it.targetId == channelObj.ownerId)))
        }
    }
    val uniqueRelated = remember(relatedVideos, video.id) {
        relatedVideos.filter { it.id != video.id }.distinctBy { it.id }
    }
    val likedIds = remember(libraryEntries) {
        libraryEntries.asSequence()
            .filter { it.parsedType == LibraryEntryType.LIKED }
            .map { it.targetId }
            .toHashSet()
    }
    val subscribedIds = remember(libraryEntries) {
        libraryEntries.asSequence()
            .filter { it.parsedType == LibraryEntryType.SUBSCRIPTION }
            .map { it.targetId }
            .toHashSet()
    }
    val channelById = remember(channels) {
        com.example.data.model.buildChannelLookupMap(channels)
    }

    val density = LocalDensity.current
    var containerHeightPx by remember { mutableFloatStateOf(with(density) { 640.dp.toPx() }) }
    val maxDragPx = remember(density, containerHeightPx) {
        (containerHeightPx * 0.72f).coerceAtLeast(with(density) { 280.dp.toPx() })
    }
    val minimizeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
    val velocityThresholdPx = remember(density) { with(density) { 360.dp.toPx() } }
    val initialEntryOffsetPx = remember(density) { with(density) { 36.dp.toPx() } }
    var isDraggingSheet by remember { mutableStateOf(false) }
    var isMinimizing by remember(video.id) { mutableStateOf(false) }
    var rawDragOffsetY by remember { mutableFloatStateOf(0f) }
    val stageDragOffsetY = remember { Animatable(0f) }
    val entryOffsetPx = remember { Animatable(initialEntryOffsetPx) }
    val dragScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        entryOffsetPx.animateTo(
            targetValue = 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        )
    }

    LaunchedEffect(video.id, isMinimized) {
        if (!isMinimized) {
            isMinimizing = false
            isDraggingSheet = false
            rawDragOffsetY = 0f
            stageDragOffsetY.snapTo(0f)
        }
    }

    val animateMinimizeOut: () -> Unit = {
        if (!isMinimizing && !isMinimized) {
            isMinimizing = true
            val pos = if (isCurrentAudioMode) effectiveAudioState.positionMs else videoPositionMs
            dragScope.launch {
                if (isDraggingSheet) {
                    stageDragOffsetY.snapTo(rawDragOffsetY)
                    isDraggingSheet = false
                }
                stageDragOffsetY.animateTo(
                    targetValue = (containerHeightPx * 0.68f).coerceAtLeast(maxDragPx),
                    animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                )
                rawDragOffsetY = 0f
                isMinimizing = false
                onMinimize(pos)
            }
        }
    }

    val handleSwipeDelta: (Float) -> Unit = { delta ->
        if (!isFullscreen && !isMinimized && !isMinimizing) {
            if (!isDraggingSheet) {
                rawDragOffsetY = stageDragOffsetY.value
                isDraggingSheet = true
            }
            rawDragOffsetY = (rawDragOffsetY + delta).coerceIn(0f, maxDragPx)
            if (rawDragOffsetY <= 1f && delta < 0f) {
                rawDragOffsetY = 0f
                isDraggingSheet = false
                dragScope.launch {
                    stageDragOffsetY.snapTo(0f)
                }
            }
        }
    }

    val handleSwipeEnd: (Float) -> Unit = { velocityY ->
        if (!isFullscreen && !isMinimized && !isMinimizing) {
            val activeY = if (isDraggingSheet) rawDragOffsetY else stageDragOffsetY.value
            if (shouldTriggerMinimize(
                    dragOffsetPx = activeY,
                    velocityYPxPerSec = velocityY,
                    distanceThresholdPx = minimizeThresholdPx,
                    velocityThresholdPx = velocityThresholdPx,
                )
            ) {
                animateMinimizeOut()
            } else {
                isDraggingSheet = false
                rawDragOffsetY = 0f
                if (activeY > 0.5f || stageDragOffsetY.value > 0.5f) {
                    dragScope.launch {
                        stageDragOffsetY.snapTo(activeY)
                        stageDragOffsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                        )
                    }
                }
            }
        }
    }

    val handleSwipeCancel: () -> Unit = {
        if (!isMinimized && !isMinimizing) {
            val activeY = if (isDraggingSheet) rawDragOffsetY else stageDragOffsetY.value
            isDraggingSheet = false
            rawDragOffsetY = 0f
            if (activeY > 0.5f || stageDragOffsetY.value > 0.5f) {
                dragScope.launch {
                    stageDragOffsetY.snapTo(activeY)
                    stageDragOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                    )
                }
            }
        }
    }

    val latestSwipeDelta by rememberUpdatedState(handleSwipeDelta)
    val latestSwipeEnd by rememberUpdatedState(handleSwipeEnd)
    val latestSwipeCancel by rememberUpdatedState(handleSwipeCancel)

    val displayedDragY = if (isDraggingSheet) rawDragOffsetY else stageDragOffsetY.value
    val dragFraction = (displayedDragY / maxDragPx).coerceIn(0f, 1f)
    val cornerDp = (dragFraction * 22f).dp
    val totalOffsetY = (displayedDragY + entryOffsetPx.value).roundToInt().coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { containerHeightPx = it.height.toFloat() },
    ) {
        val normalStageMaxHeightDp = maxHeight * 0.44f
        val normalStageMaxWidthDp = normalStageMaxHeightDp * (16f / 9f)
        val normalStageHeightDp = (maxWidth * (9f / 16f)).coerceAtMost(normalStageMaxHeightDp)
        if (!isMinimized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (0.78f * (1f - dragFraction)).coerceIn(0f, 0.78f)))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
                            }
                        }
                    },
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .offset { IntOffset(0, totalOffsetY) }
                    .graphicsLayer {
                        val s = 1f - (dragFraction * 0.045f)
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        alpha = 1f - (dragFraction * 0.16f)
                        if (dragFraction > 0.01f) {
                            clip = true
                            shape = RoundedCornerShape(cornerDp)
                        }
                    }
                    .background(if (isFullscreen) Color.Black else YtBackground),
            ) {
                Spacer(
                    modifier = if (isFullscreen) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .height(normalStageHeightDp)
                    },
                )
                if (!isFullscreen) {
        val listState = rememberLazyListState()
        val listScope = rememberCoroutineScope()
        val fastFling = rememberFastSmoothFlingBehavior()
        LaunchedEffect(video.id) {
            listState.scrollToItem(0)
        }
        val showScrollTop by remember(listState) {
            derivedStateOf { listState.firstVisibleItemIndex >= 2 }
        }
        val relatedThumbGate = com.example.ui.components.rememberProgressiveThumbnailGate(
            listState = listState,
            totalItems = uniqueRelated.size,
            initialBatchSize = 10,
            stepBatchSize = 10,
            batchIntervalMs = 280L,
            isOnline = isOnline,
            headerItemsCount = 4,
            itemsPerRow = 1,
        )
        PrefetchVideoThumbnailsEffect(
            listState = listState,
            videos = uniqueRelated,
            prefetchAheadCount = 1,
            maxAllowedIndex = (relatedThumbGate.revealedLimit - 1).coerceAtLeast(0),
            isOnline = isOnline,
            headerItemsCount = 4,
            itemsPerRow = 1,
        )
        val pullDownEngageThresholdPx = with(density) { 28.dp.toPx() }
        val playerMinimizeNestedScroll = remember(listState, pullDownEngageThresholdPx) {
            object : NestedScrollConnection {
                private var pullDownAccumulatorPx = 0f

                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val curDrag = if (isDraggingSheet) rawDragOffsetY else 0f
                    if (curDrag > 2f && available.y < 0f && source == NestedScrollSource.UserInput) {
                        val consumedY = available.y.coerceAtLeast(-curDrag)
                        latestSwipeDelta(consumedY)
                        if (curDrag + consumedY <= 2f) {
                            pullDownAccumulatorPx = 0f
                        }
                        return Offset(0f, consumedY)
                    }
                    if (available.y < 0f && pullDownAccumulatorPx > 0f) {
                        pullDownAccumulatorPx = (pullDownAccumulatorPx + available.y).coerceAtLeast(0f)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (available.y > 0f && source == NestedScrollSource.UserInput && !listState.canScrollBackward) {
                        val curDrag = if (isDraggingSheet) rawDragOffsetY else 0f
                        if (curDrag > 2f) {
                            latestSwipeDelta(available.y)
                            return Offset(0f, available.y)
                        }
                        pullDownAccumulatorPx += available.y
                        if (pullDownAccumulatorPx > pullDownEngageThresholdPx) {
                            val overflow = pullDownAccumulatorPx - pullDownEngageThresholdPx
                            pullDownAccumulatorPx = pullDownEngageThresholdPx
                            latestSwipeDelta(overflow)
                            return Offset(0f, overflow)
                        }
                    } else if (available.y <= 0f) {
                        pullDownAccumulatorPx = 0f
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    pullDownAccumulatorPx = 0f
                    if (isDraggingSheet && rawDragOffsetY > 6f) {
                        latestSwipeEnd(available.y)
                        return available
                    }
                    return Velocity.Zero
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    pullDownAccumulatorPx = 0f
                    if (isDraggingSheet && rawDragOffsetY > 6f) {
                        latestSwipeEnd(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(playerMinimizeNestedScroll),
        ) {
        LazyColumn(
            state = listState,
            flingBehavior = fastFling,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item(key = "player_header_info", contentType = "player_header") {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            )
                        ),
                ) {
                    Text(
                        text = video.title,
                        color = YtTextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${EarningsCalculator.formatCompactCount(video.viewsCount)} views  •  ${formatRelativeTime(video.createdAt)}  ...more",
                        color = YtTextSecondary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.clickable { descriptionExpanded = !descriptionExpanded },
                    )

                    if (descriptionExpanded) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = YtSurface),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = video.description.ifBlank {
                                        "Watch in Video or Background Audio mode."
                                    },
                                    color = YtTextPrimary,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Channel Row + Subscribe Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onChannelClick(video.channelId) },
                        ) {
                            ChannelAvatar(
                                name = video.channelName,
                                avatarUrl = video.channelAvatarUrl,
                                sizeDp = 38,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = video.channelName,
                                    color = YtTextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subsCount = (channelObj?.subscribersCount ?: if (isSubscribed) 1L else 0L).coerceAtLeast(0L)
                                Text(
                                    text = "${EarningsCalculator.formatCompactCount(subsCount)} subscribers",
                                    color = YtTextSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                        }

                        val subsCount = (channelObj?.subscribersCount ?: if (isSubscribed) 1L else 0L).coerceAtLeast(0L)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = { onBellClick(channelObj) },
                                color = if (isSubscribed && isBellEnabled) YtRed.copy(alpha = 0.2f) else YtSurfaceVariant,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("player_bell_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isSubscribed && isBellEnabled) {
                                            Icons.Filled.NotificationsActive
                                        } else {
                                            Icons.Outlined.NotificationsOff
                                        },
                                        contentDescription = if (isSubscribed && isBellEnabled) {
                                            "Notifications On"
                                        } else {
                                            "Turn on Bell Notifications"
                                        },
                                        tint = if (isSubscribed && isBellEnabled) Color.White else YtTextSecondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Surface(
                                onClick = { onSubscribeClick(channelObj) },
                                color = if (isSubscribed) YtSurfaceVariant else Color.White,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("player_subscribe_button"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = if (isSubscribed) {
                                            "Subscribed • ${EarningsCalculator.formatCompactCount(subsCount)}"
                                        } else {
                                            "Subscribe • ${EarningsCalculator.formatCompactCount(subsCount)}"
                                        },
                                        color = if (isSubscribed) YtTextPrimary else Color.Black,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    if (video.hasCreatorAd()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val creatorDomain = remember(video.creatorAdUrl) {
                            runCatching {
                                java.net.URI(video.creatorAdUrl.trim()).host?.removePrefix("www.").orEmpty()
                            }.getOrDefault("")
                        }
                        Surface(
                            onClick = { onOpenCreatorAd?.invoke(video) },
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("video_creator_ad_pill"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Surface(
                                        color = YtRed,
                                        shape = RoundedCornerShape(4.dp),
                                    ) {
                                        Text(
                                            text = "CREATOR AD",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = video.creatorAdTitle.ifBlank { "Creator Sponsor Link" },
                                            color = YtTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (creatorDomain.isNotBlank()) {
                                            Text(
                                                text = creatorDomain,
                                                color = YtTextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Open",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            // Action Pills Row: Like/Dislike | Share | Watch Later | Download
            item(key = "player_action_pills", contentType = "action_pills") {
                LazyRow(
                    flingBehavior = fastFling,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Surface(
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clickable(onClick = onLikeClick)
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .testTag("player_like_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                        contentDescription = "Like",
                                        tint = if (isLiked) Color.White else YtTextPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = EarningsCalculator.formatCompactCount(video.likesCount),
                                        color = YtTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                VerticalDivider(
                                    color = YtDivider,
                                    modifier = Modifier.height(20.dp),
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clickable(onClick = onDislikeClick)
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .testTag("player_dislike_button"),
                                ) {
                                    Icon(
                                        imageVector = if (isDisliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                                        contentDescription = "Dislike",
                                        tint = if (isDisliked) YtRed else YtTextPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    if (video.dislikesCount > 0L) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = EarningsCalculator.formatCompactCount(video.dislikesCount),
                                            color = if (isDisliked) YtRed else YtTextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val shareLabel = if (video.sharesCount > 0L) {
                            "Share • ${EarningsCalculator.formatCompactCount(video.sharesCount)}"
                        } else {
                            "Share"
                        }
                        ActionPill(
                            icon = Icons.Filled.Share,
                            label = shareLabel,
                            onClick = onShareClick,
                            modifier = Modifier.testTag("player_share_button"),
                        )
                    }
                    item {
                        ActionPill(
                            icon = if (isWatchLater) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            label = if (isWatchLater) "Saved" else "Save",
                            onClick = onWatchLaterClick,
                        )
                    }
                    item {
                        ActionPill(
                            icon = if (isCurrentAudioMode) Icons.Filled.PlayCircle else Icons.Filled.Headphones,
                            label = if (isCurrentAudioMode) "Video Mode" else "Audio (Screen-Off)",
                            onClick = {
                                if (isCurrentAudioMode) onToggleAudioMode(false) else onStartAudioAtPosition(videoPositionMs)
                            },
                            modifier = Modifier.testTag("action_pill_audio_mode"),
                        )
                    }
                    item {
                        PlayerDownloadActionPill(
                            videoId = video.id,
                            downloadedItem = downloadedItem,
                            isDownloaded = isDownloaded,
                            fallbackActiveDownload = activeDownload,
                            activeDownloadsFlow = activeDownloadsFlow,
                            onDownloadClick = onDownloadClick,
                        )
                    }
                }
            }

            // Comments Preview Card
            item(key = "player_comments_preview", contentType = "comments_preview") {
                Card(
                    onClick = onOpenComments,
                    colors = CardDefaults.cardColors(containerColor = YtSurfaceVariant),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("player_comments_card"),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Comments",
                                color = YtTextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = EarningsCalculator.formatCompactCount(comments.size.toLong()),
                                color = YtTextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        val latest = comments.firstOrNull()
                        if (latest != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ChannelAvatar(
                                    name = latest.authorName,
                                    avatarUrl = latest.authorAvatarUrl,
                                    sizeDp = 24,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = latest.text,
                                    color = YtTextPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Text(
                                text = "Tap to add the first comment...",
                                color = YtTextSecondary,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
                HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (uniqueRelated.isNotEmpty()) {
                item(key = "up_next_category_header", contentType = "up_next_header") {
                    val activeCat = remember(video) {
                        CategoryRecommendationEngine.inferEffectiveCategory(video)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Up Next",
                                color = YtTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Surface(
                                color = YtSurfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = activeCat,
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (canPlayNext) {
                            Surface(
                                onClick = onNextTrack,
                                color = YtSurfaceVariant,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.testTag("up_next_play_next_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "Next",
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.SkipNext,
                                        contentDescription = "Play Next $activeCat",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (uniqueRelated.isEmpty()) {
                item(
                    key = "player_scroll_ad_bottom_empty",
                    contentType = "sponsored_feed_ad",
                ) {
                    SponsoredAdFeedCard(
                        creativeOffset = 0,
                        contextLabel = "Sponsored • Up Next Ad",
                        onOpenSponsoredAd = onOpenSponsoredAd,
                    )
                }
            }
            uniqueRelated.forEachIndexed { idx, related ->
                item(
                    key = related.id,
                    contentType = "related_video",
                ) {
                    val relChannel = channelById[related.channelId] ?: channelById[related.ownerId]
                    val isRelSub = related.channelId in subscribedIds ||
                        (related.ownerId.isNotBlank() && related.ownerId in subscribedIds) ||
                        (relChannel != null && (relChannel.id in subscribedIds || relChannel.ownerId in subscribedIds))
                    val canLoadRelThumb = relatedThumbGate.canLoadThumbnail(idx)
                    val settledRelCb = remember(idx, relatedThumbGate) {
                        {
                            val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            val mappedLast = com.example.ui.components.computeMappedLastVideoIndex(
                                lastLazyIndex = lastVis,
                                headerItemsCount = 4,
                                itemsPerRow = 1,
                            )
                            relatedThumbGate.markSettled(idx, mappedLast)
                        }
                    }
                    StableVideoFeedCard(
                        video = related,
                        onVideoClick = onSelectRelatedVideo,
                        onChannelClick = onChannelClick,
                        onMoreClick = onMoreRelatedClick,
                        onDownloadClick = onDownloadRelatedClick,
                        isLiked = related.id in likedIds,
                        isSubscribed = isRelSub,
                        channelSubscribersCount = relChannel?.subscribersCount,
                        onLikeClick = onLikeRelatedClick,
                        onShareClick = onShareRelatedClick,
                        onSubscribeClick = onSubscribeRelatedClick,
                        adSlotOffset = idx,
                        onOpenSponsoredAd = onOpenSponsoredAd,
                        loadThumbnail = canLoadRelThumb,
                        onThumbnailSettled = settledRelCb,
                    )
                }
                if (shouldShowPlayerScrollAdAfterIndex(idx, uniqueRelated.size)) {
                    item(
                        key = "player_scroll_ad_$idx",
                        contentType = "sponsored_feed_ad",
                    ) {
                        SponsoredAdFeedCard(
                            creativeOffset = (idx / AdScheduleController.INLINE_SCROLL_AD_INTERVAL) + if (idx == 1) 1 else 0,
                            contextLabel = "Sponsored • Up Next Ad",
                            onOpenSponsoredAd = onOpenSponsoredAd,
                        )
                    }
                }
            }
        }
        if (showScrollTop) {
            Surface(
                onClick = {
                    listScope.launch {
                        runCatching { listState.animateScrollToItem(0) }
                            .onFailure { listState.scrollToItem(0) }
                    }
                },
                color = YtRed,
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .zIndex(5f)
                    .padding(end = 16.dp, bottom = 18.dp)
                    .heightIn(min = 48.dp)
                    .testTag("player_scroll_top_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowUp,
                        contentDescription = "Scroll to top",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Top",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
                }
                }
            }
            }
        } else if (!isCurrentAudioMode && !isLocalOfflineVideo) {
            DockedMiniVideoPlayerBar(
                video = video,
                isPlaying = isVideoPlaying,
                onRestoreFromMini = onRestoreFromMini,
                onTogglePlayPause = {
                    isVideoPlaying = !isVideoPlaying
                    playbackController.togglePlayPause()
                },
                onCloseMini = onCloseMini,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = miniBarBottomPaddingDp),
            )
        }

        val showMiniLiveStage = isMinimized && !isCurrentAudioMode && !isLocalOfflineVideo
        Box(
            contentAlignment = if (showMiniLiveStage) Alignment.TopStart else Alignment.Center,
            modifier = when {
                isMinimized && !showMiniLiveStage -> {
                    Modifier
                        .align(Alignment.BottomStart)
                        .size(if (useWebAudioFallback) 1.dp else 0.dp)
                        .alpha(if (useWebAudioFallback) 0.01f else 0f)
                }
                showMiniLiveStage -> {
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = miniBarBottomPaddingDp + 5.dp)
                        .size(width = 104.dp, height = 58.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black)
                        .zIndex(2f)
                }
                isFullscreen -> {
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .zIndex(2f)
                }
                else -> {
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .widthIn(max = normalStageMaxWidthDp)
                        .aspectRatio(16f / 9f)
                        .offset { IntOffset(0, totalOffsetY) }
                        .graphicsLayer {
                            val s = 1f - (dragFraction * 0.045f)
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            alpha = 1f - (dragFraction * 0.16f)
                            clip = true
                            shape = RoundedCornerShape(if (dragFraction > 0.01f) cornerDp else 12.dp)
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .clipToBounds()
                        .zIndex(2f)
                        .pointerInput(video.id, isFullscreen, isCurrentAudioMode) {
                            val vt = VelocityTracker()
                            detectVerticalDragGestures(
                                onDragStart = { vt.resetTracking() },
                                onDragEnd = {
                                    val vy = vt.calculateVelocity().y
                                    latestSwipeEnd(vy)
                                },
                                onDragCancel = { latestSwipeCancel() },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    vt.addPosition(change.uptimeMillis, change.position)
                                    latestSwipeDelta(dragAmount)
                                },
                            )
                        }
                }
            },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = if (showMiniLiveStage) {
                    Modifier
                        .requiredSize(width = 240.dp, height = 135.dp)
                        .graphicsLayer {
                            scaleX = 104f / 240f
                            scaleY = 58f / 135f
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                } else {
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                },
            ) {
                when {
                    isCurrentAudioMode -> {
                        if (useWebAudioFallback) {
                            YouTubeWebPlayer(
                                youtubeVideoId = video.youtubeVideoId,
                                youtubeUrl = video.youtubeUrl,
                                showOpenExternalChip = false,
                                isFullscreen = false,
                                pauseForAudioMode = false,
                                playbackController = playbackController,
                                onPlaybackProgress = { curSec, durSec, isPlaying, isEnded ->
                                    isPausedByPlayer = !isPlaying && !isEnded
                                    isVideoPlaying = isPlaying
                                    if (!isUserSeeking && curSec >= 0.0) {
                                        videoPositionMs = (curSec * 1000.0).toLong()
                                    }
                                    if (durSec > 1.0) {
                                        videoDurationMs = (durSec * 1000.0).toLong()
                                        if (!reportedResolvedDurationForId) {
                                            reportedResolvedDurationForId = true
                                            latestOnDurationResolved?.invoke(video.id, durSec)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(0.01f),
                            )
                        }
                        if (!isMinimized) {
                            AudioModePlayerStage(
                                video = video,
                                audioState = effectiveAudioState,
                                canPlayPrevious = canPlayPrevious,
                                canPlayNext = canPlayNext,
                                onTogglePlayPause = effectiveAudioTogglePlayPause,
                                onSeekTo = effectiveAudioSeekTo,
                                onPreviousTrack = onPreviousTrack,
                                onNextTrack = onNextTrack,
                                onSwitchToVideo = { onToggleAudioMode(false) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    isLocalOfflineVideo -> {
                        if (!isMinimized) {
                            OfflineVideoPlayer(
                                localVideoPath = downloadedItem.localVideoPath,
                                publicUriString = downloadedItem.publicUriString,
                                qualityLabel = downloadedItem.qualityLabel,
                                isFullscreen = isFullscreen,
                                playbackController = playbackController,
                                onSwitchToAudioMode = { onStartAudioAtPosition(videoPositionMs) },
                                onToggleFullscreen = onToggleFullscreen,
                                onProgressUpdate = { posMs, durMs, playing ->
                                    if (!isUserSeeking) {
                                        videoPositionMs = posMs
                                    }
                                    if (durMs > 0L) {
                                        videoDurationMs = durMs
                                        if (durMs > 1000L && !reportedResolvedDurationForId) {
                                            reportedResolvedDurationForId = true
                                            latestOnDurationResolved?.invoke(video.id, durMs / 1000.0)
                                        }
                                    }
                                    isVideoPlaying = playing
                                    isPausedByPlayer = !playing
                                    if (isOnline && playing) {
                                        val posSec = maxOf(posMs / 1000L, activePlaySeconds)
                                        if (posSec > activePlaySeconds) activePlaySeconds = posSec
                                        val effDurSec = if (durMs > 1000L) durMs / 1000L else fallbackDurationSec
                                        resolveWatchProgressTier(
                                            videoType = video.parsedType,
                                            watchedSeconds = posSec,
                                            durationSeconds = effDurSec,
                                            isEnded = false,
                                            reportedHalf = reportedHalf,
                                            reportedFull = reportedFull,
                                        )?.let { (tier, pct) ->
                                            when (tier) {
                                                WatchTier.SHORT, WatchTier.FULL -> {
                                                    reportedHalf = true
                                                    reportedFull = true
                                                }
                                                WatchTier.HALF -> reportedHalf = true
                                            }
                                            onReportWatchTier?.invoke(tier, pct)
                                        }
                                    }
                                },
                                enableSwipeMinimize = !isFullscreen,
                                onSwipeDragDelta = handleSwipeDelta,
                                onSwipeDragEnd = handleSwipeEnd,
                                onSwipeDragCancel = handleSwipeCancel,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    !isOnline -> {
                        OfflineUnavailablePlaceholder(
                            localThumbPath = downloadedItem?.localThumbPath.orEmpty(),
                            fallbackThumbUrl = video.thumbnailUrl,
                            title = video.title,
                            onRetryConnectivity = onRetryConnectivity,
                            onOpenDownloads = onOpenDownloads,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    else -> {
                        YouTubeWebPlayer(
                            youtubeVideoId = video.youtubeVideoId,
                            youtubeUrl = video.youtubeUrl,
                            showOpenExternalChip = false,
                            isFullscreen = isFullscreen && !isMinimized,
                            pauseForAudioMode = isCurrentAudioMode || pausePlaybackForAdNow,
                            keepPlayingOnResume = !isManuallyPaused && !pausePlaybackForAdNow,
                            playbackController = playbackController,
                            onSwitchToAudioMode = if (isMinimized) null else { { onStartAudioAtPosition(videoPositionMs) } },
                            onDownloadClick = if (isMinimized) null else onDownloadClick,
                            onToggleFullscreen = if (isMinimized) null else onToggleFullscreen,
                            onFullscreenChanged = onFullscreenChanged,
                            onPlaybackProgress = { curSec, durSec, isPlaying, isEnded ->
                                if (isPlaying) {
                                    hasConfirmedPlay = true
                                    isManuallyPaused = false
                                    isPausedByPlayer = false
                                } else if (!isEnded && hasConfirmedPlay) {
                                    isPausedByPlayer = true
                                }
                                isVideoPlaying = isPlaying || (!hasConfirmedPlay && !isManuallyPaused)
                                if (!isUserSeeking && curSec >= 0.0) {
                                    videoPositionMs = (curSec * 1000.0).toLong()
                                }
                                if (durSec > 1.0) {
                                    videoDurationMs = (durSec * 1000.0).toLong()
                                    if (!reportedResolvedDurationForId) {
                                        reportedResolvedDurationForId = true
                                        latestOnDurationResolved?.invoke(video.id, durSec)
                                    }
                                }
                                if (isPlaying || isEnded) {
                                    val posSec = maxOf(curSec.toLong(), activePlaySeconds)
                                    if (posSec > activePlaySeconds) activePlaySeconds = posSec
                                    val effectiveDurSec = if (durSec > 1.0) durSec.toLong() else fallbackDurationSec
                                    resolveWatchProgressTier(
                                        videoType = video.parsedType,
                                        watchedSeconds = posSec,
                                        durationSeconds = effectiveDurSec,
                                        isEnded = isEnded,
                                        reportedHalf = reportedHalf,
                                        reportedFull = reportedFull,
                                    )?.let { (tier, pct) ->
                                        when (tier) {
                                            WatchTier.SHORT, WatchTier.FULL -> {
                                                reportedHalf = true
                                                reportedFull = true
                                            }
                                            WatchTier.HALF -> reportedHalf = true
                                        }
                                        latestOnReportWatchTier?.invoke(tier, pct)
                                    }
                                    if (isEnded && canPlayNext && !triggeredAutoNext && !isAdOverlayVisible) {
                                        triggeredAutoNext = true
                                        onNextTrack()
                                    }
                                }
                            },
                            enableSwipeMinimize = !isFullscreen && !isMinimized,
                            onSwipeDragDelta = handleSwipeDelta,
                            onSwipeDragEnd = handleSwipeEnd,
                            onSwipeDragCancel = handleSwipeCancel,
                            onOpenInAppVideoUrl = onOpenInAppVideoUrl,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            if (showMiniLiveStage) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(onClick = onRestoreFromMini)
                        .testTag("mini_video_preview_tap"),
                )
            } else {
                if (!activeAdUrl.isNullOrBlank() && !isMinimized) {
                    YouTubeStyleInPlayerAdOverlay(
                        adUrl = activeAdUrl,
                        creative = activeAdCreative,
                        allowCreatorAdUrl = activeAdCreative?.promoBadge == "CREATOR AD" ||
                            video.isCreatorSubmittedVideo(),
                        isFullscreen = isFullscreen,
                        onDismiss = onDismissInPlayerAd,
                        modifier = Modifier
                            .matchParentSize()
                            .zIndex(6f),
                    )
                }
                if (!isFullscreen) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 6.dp)
                            .size(width = 38.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.55f)),
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .zIndex(8f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            if (isFullscreen) onFullscreenChanged(false) else onBack()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                            .testTag("player_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isFullscreen) "Exit Fullscreen" else "Back",
                            tint = Color.White,
                        )
                    }
                    if (!isFullscreen) {
                        IconButton(
                            onClick = animateMinimizeOut,
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                                .testTag("player_minimize_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Minimize Player",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerDownloadActionPill(
    videoId: String,
    downloadedItem: DownloadedVideoItem?,
    isDownloaded: Boolean,
    fallbackActiveDownload: ActiveDownloadProgress?,
    activeDownloadsFlow: StateFlow<List<ActiveDownloadProgress>>?,
    onDownloadClick: () -> Unit,
) {
    val activeList by (activeDownloadsFlow ?: remember { MutableStateFlow(emptyList()) })
        .collectAsStateWithLifecycle()
    val currentActive = remember(activeList, fallbackActiveDownload, videoId) {
        activeList.firstOrNull { it.videoId == videoId }
            ?: fallbackActiveDownload?.takeIf { it.videoId == videoId }
    }
    val downloadLabel = when {
        currentActive != null -> "${currentActive.percent}%"
        downloadedItem != null -> "${downloadedItem.qualityLabel} Saved"
        isDownloaded -> "Downloaded"
        else -> "Download"
    }
    ActionPill(
        icon = if (isDownloaded) Icons.Filled.DownloadDone else Icons.Filled.Download,
        label = downloadLabel,
        onClick = onDownloadClick,
        modifier = Modifier.testTag("player_download_button"),
    )
}

@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        color = YtSurfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = YtTextPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = YtTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun AudioModePlayerStage(
    video: VideoPost,
    audioState: AudioPlayerUiState,
    canPlayPrevious: Boolean,
    canPlayNext: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSwitchToVideo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(Color(0xFF121212)),
        contentAlignment = Alignment.Center,
    ) {
        if (video.thumbnailUrl.isNotBlank()) {
            AsyncImage(
                model = video.thumbnailUrl,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f)),
        )

        Surface(
            onClick = onSwitchToVideo,
            color = Color.White.copy(alpha = 0.16f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .heightIn(min = 40.dp)
                .testTag("stage_switch_to_video_button"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayCircle,
                    contentDescription = "Switch to Video",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Watch Video",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = YtRed.copy(alpha = 0.92f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Headphones,
                        contentDescription = "Audio Mode",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Background Audio • Screen-Off Ready",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                IconButton(
                    onClick = onPreviousTrack,
                    enabled = canPlayPrevious || audioState.hasPrevious,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.White.copy(alpha = 0.14f), CircleShape)
                        .testTag("audio_stage_prev_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Previous Song",
                        tint = Color.White,
                    )
                }

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(YtRed)
                        .testTag("audio_stage_play_pause_button"),
                ) {
                    if (audioState.isPreparing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp),
                        )
                    } else {
                        Icon(
                            imageVector = if (audioState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (audioState.isPlaying) "Pause Audio" else "Play Audio",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }

                IconButton(
                    onClick = onNextTrack,
                    enabled = canPlayNext || audioState.hasNext,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.White.copy(alpha = 0.14f), CircleShape)
                        .testTag("audio_stage_next_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Next Song",
                        tint = Color.White,
                    )
                }
            }

            Text(
                text = if (audioState.errorMessage != null) {
                    "${audioState.errorMessage} • Tap Play to retry"
                } else {
                    audioState.sourceLabel
                },
                color = if (audioState.errorMessage != null) Color(0xFFFF8A80) else Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            val safeDur = audioState.durationMs.coerceAtLeast(1000L)
            var sliderDragPos by remember { mutableLongStateOf(0L) }
            var isDragging by remember { mutableStateOf(false) }
            val shownPos = if (isDragging) sliderDragPos else audioState.positionMs
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatMillisClock(shownPos),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                )
                Slider(
                    value = (shownPos.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { fraction ->
                        isDragging = true
                        sliderDragPos = (fraction * safeDur).toLong()
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        onSeekTo(sliderDragPos)
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = YtRed,
                        activeTrackColor = YtRed,
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .testTag("audio_stage_seek_slider"),
                )
                Text(
                    text = formatMillisClock(safeDur),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun DockedMiniVideoPlayerBar(
    video: VideoPost,
    isPlaying: Boolean,
    onRestoreFromMini: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onCloseMini: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = YtSurface,
        tonalElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onRestoreFromMini)
            .testTag("mini_video_player_bar"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.width(104.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        color = YtTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = video.channelName,
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_video_play_pause_button"),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                    )
                }
                IconButton(
                    onClick = onCloseMini,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_video_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Mini Player",
                        tint = YtTextSecondary,
                    )
                }
            }
        }
    }
}

private fun formatMillisClock(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", mins, secs)
    }
}

internal fun resolveWatchProgressTier(
    videoType: VideoType,
    watchedSeconds: Long,
    durationSeconds: Long,
    isEnded: Boolean,
    reportedHalf: Boolean,
    reportedFull: Boolean,
): Pair<WatchTier, Int>? {
    val safeDur = durationSeconds.coerceAtLeast(1L)
    val pct = if (isEnded) {
        100
    } else {
        ((watchedSeconds.toDouble() / safeDur.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }
    return if (videoType == VideoType.SHORT) {
        if (!reportedFull && (watchedSeconds >= 1L || isEnded)) {
            WatchTier.SHORT to 100
        } else {
            null
        }
    } else {
        val reachedFull = isEnded || watchedSeconds >= 60L || pct >= 80
        if (!reportedFull && reachedFull) {
            WatchTier.FULL to 100
        } else if (!reportedHalf && (watchedSeconds >= 2L || pct >= 15)) {
            WatchTier.HALF to pct.coerceAtLeast(15)
        } else {
            null
        }
    }
}

internal fun shouldPausePlaybackForAd(
    videoType: VideoType,
    isAdOverlayVisible: Boolean,
): Boolean = isAdOverlayVisible && videoType != VideoType.LIVE

internal fun shouldShowPlayerScrollAdAfterIndex(
    index: Int,
    totalCount: Int,
): Boolean {
    if (totalCount <= 0 || index < 0 || index >= totalCount) return false
    if (totalCount == 1 && index == 0) return true
    if (index == 1) return true
    return (index + 1) % AdScheduleController.INLINE_SCROLL_AD_INTERVAL == 0
}

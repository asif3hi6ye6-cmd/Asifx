package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.imageLoader
import androidx.compose.ui.draw.alpha
import com.example.data.model.ChannelProfile
import com.example.data.model.EarningsCalculator
import com.example.data.model.LibraryEntryType
import com.example.data.model.UserLibraryEntry
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.offline.ActiveDownloadProgress
import com.example.data.offline.DownloadedVideoItem
import com.example.data.offline.OfflineDownloadManager
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.OfflineUnavailablePlaceholder
import com.example.ui.components.OfflineVideoPlayer
import com.example.ui.components.VideoPlaybackController
import com.example.ui.components.YouTubeWebPlayer
import com.example.ui.components.buildOptimizedImageRequest
import com.example.ui.components.rememberOptimizedImageRequest
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.example.ui.viewmodel.UiState
import com.example.player.StreamTubeAudioController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private val SHORTS_BOTTOM_SCRIM = Brush.verticalGradient(
    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
)

@Composable
fun ShortsScreen(
    videosState: UiState<List<VideoPost>>,
    libraryEntries: List<UserLibraryEntry>,
    initialShortId: String?,
    onShortVisible: (VideoPost) -> Unit,
    onLikeClick: (VideoPost) -> Unit,
    onCommentClick: (VideoPost) -> Unit,
    onSaveClick: (VideoPost) -> Unit,
    onShareClick: (VideoPost) -> Unit,
    onSubscribeClick: (VideoPost) -> Unit,
    onChannelClick: (String) -> Unit,
    onSearchClick: () -> Unit,
    onMoreClick: (VideoPost) -> Unit,
    onPublishShortClick: () -> Unit,
    onDownloadClick: ((VideoPost) -> Unit)? = null,
    activeDownloads: List<ActiveDownloadProgress> = emptyList(),
    downloadedItems: List<DownloadedVideoItem> = emptyList(),
    onOpenDownloadsFolderClick: (() -> Unit)? = null,
    onShortWatched: ((VideoPost) -> Unit)? = null,
    activeDownloadsFlow: StateFlow<List<ActiveDownloadProgress>>? = null,
    isOnline: Boolean = true,
    onRetryConnectivity: () -> Unit = {},
    channels: List<ChannelProfile> = emptyList(),
    isViewportActive: Boolean = true,
    isAdOverlayVisible: Boolean = false,
    onShortBriefWatched: ((VideoPost) -> Unit)? = null,
    cachedShortPaths: Map<String, String> = emptyMap(),
    onPrefetchUpcomingShorts: ((List<VideoPost>) -> Unit)? = null,
    onOpenInAppVideoUrl: ((String) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onOpenSponsoredAd: (() -> Unit)? = null,
    categoryAffinities: Map<String, Int> = emptyMap(),
    userInterestTokens: Set<String> = emptySet(),
    watchedVideoIds: Set<String> = emptySet(),
    onDurationResolved: ((videoId: String, durationSeconds: Double) -> Unit)? = null,
    onOpenCreatorAd: ((VideoPost) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val allVideos = (videosState as? UiState.Success)?.data.orEmpty()
    val sessionKeepIds = remember { mutableSetOf<String>() }
    initialShortId?.takeIf { it.isNotBlank() }?.let { sessionKeepIds.add(it) }
    val sessionWatchedSnapshot = remember { watchedVideoIds.toSet() }
    val shortsList = remember(
        allVideos,
        downloadedItems,
        cachedShortPaths,
        isOnline,
        categoryAffinities,
        userInterestTokens,
        sessionWatchedSnapshot,
        initialShortId,
    ) {
        if (!isOnline) {
            OfflineDownloadManager.selectOfflinePlayableShortsFeed(
                allVideos = allVideos,
                downloadedItems = downloadedItems,
                cachedShortPaths = cachedShortPaths,
            )
        } else {
            val uniqueAll = com.example.data.model.deduplicateVideosByCanonicalLink(allVideos)
            val shorts = uniqueAll.filter { it.parsedType == VideoType.SHORT }
            val otherVideos = uniqueAll.filter { it.parsedType != VideoType.SHORT }
            val orderedShorts = (shorts.filter { it.id in sessionKeepIds } +
                shorts.filterNot { it.id in sessionKeepIds || it.id in sessionWatchedSnapshot } +
                shorts.filter { it.id in sessionWatchedSnapshot && it.id !in sessionKeepIds })
            val orderedOthers = (otherVideos.filter { it.id in sessionKeepIds } +
                otherVideos.filterNot { it.id in sessionKeepIds || it.id in sessionWatchedSnapshot } +
                otherVideos.filter { it.id in sessionWatchedSnapshot && it.id !in sessionKeepIds })
            com.example.data.model.deduplicateVideosByCanonicalLink(orderedShorts + orderedOthers)
        }
    }

    if (shortsList.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(YtBackground)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(Color(0xFF272727), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (!isOnline) Icons.Filled.CloudOff else Icons.Filled.Whatshot,
                    contentDescription = if (!isOnline) "No internet" else "Shorts",
                    tint = if (!isOnline) Color.White else YtRed,
                    modifier = Modifier.size(38.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (!isOnline) "No internet" else "No Shorts Published Yet",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (!isOnline) {
                    "Check your connection. Turn on mobile data or Wi-Fi to watch online Shorts, or open your offline Downloads."
                } else {
                    "Publish any YouTube Short link using + to watch and share full-screen here."
                },
                color = YtTextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            if (!isOnline) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onRetryConnectivity,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0F0F0F)),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", fontWeight = FontWeight.SemiBold)
                    }
                    if (onOpenDownloadsFolderClick != null) {
                        Button(
                            onClick = onOpenDownloadsFolderClick,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF272727), contentColor = Color.White),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Downloads", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                Button(
                    onClick = onPublishShortClick,
                    colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Publish YouTube Short")
                }
            }
        }
        return
    }

    val likedIds = remember(libraryEntries) {
        libraryEntries.asSequence()
            .filter { it.parsedType == LibraryEntryType.LIKED }
            .map { it.targetId }
            .toHashSet()
    }
    val savedIds = remember(libraryEntries) {
        libraryEntries.asSequence()
            .filter { it.parsedType == LibraryEntryType.WATCH_LATER }
            .map { it.targetId }
            .toHashSet()
    }
    val subscribedChannelIds = remember(libraryEntries) {
        libraryEntries.asSequence()
            .filter { it.parsedType == LibraryEntryType.SUBSCRIPTION }
            .map { it.targetId }
            .toHashSet()
    }
    val downloadedByVideoId = remember(downloadedItems) {
        downloadedItems.associateBy { it.videoId }
    }
    val channelById = remember(channels) {
        com.example.data.model.buildChannelLookupMap(channels)
    }

    val startIndex = remember(initialShortId, shortsList) {
        shortsList.indexOfFirst { it.id == initialShortId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { shortsList.size })
    val pagerFlingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        snapPositionalThreshold = 0.20f,
        snapAnimationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 220f,
        ),
    )

    val context = LocalContext.current
    val isLowRamDevice = remember(context) { com.example.DevicePerformanceTier.isLowRamDevice(context) }
    val posterWidthPx = if (isLowRamDevice) 480 else 540
    val posterHeightPx = if (isLowRamDevice) 854 else 960
    LaunchedEffect(pagerState.currentPage, shortsList, isViewportActive, isOnline) {
        if (!isViewportActive || !isOnline || shortsList.isEmpty()) return@LaunchedEffect
        delay(180L)
        val loader = context.imageLoader
        val nextIdx = pagerState.currentPage + 1
        if (nextIdx <= shortsList.lastIndex) {
            val url = shortsList[nextIdx].thumbnailUrl
            if (url.isNotBlank()) {
                loader.enqueue(buildOptimizedImageRequest(context, url, posterWidthPx, posterHeightPx))
            }
        }
        val aheadSlice = shortsList.drop(pagerState.currentPage).take(if (isLowRamDevice) 3 else 5)
        onPrefetchUpcomingShorts?.invoke(aheadSlice)
    }

    LaunchedEffect(initialShortId, shortsList.size) {
        if (!initialShortId.isNullOrBlank()) {
            val targetIdx = shortsList.indexOfFirst { it.id == initialShortId }
            if (targetIdx >= 0 && targetIdx != pagerState.currentPage) {
                pagerState.scrollToPage(targetIdx)
            }
        }
    }

    val currentShort = shortsList.getOrNull(pagerState.currentPage)
    var settledShortId by remember { mutableStateOf<String?>(null) }
    val reportedBriefAdShorts = remember { HashSet<String>() }

    // Settle fast (30ms) after scroll stops so Shorts start playing smoothly & immediately
    LaunchedEffect(pagerState.isScrollInProgress, currentShort?.id, isViewportActive) {
        if (!isViewportActive || pagerState.isScrollInProgress || currentShort == null) {
            settledShortId = null
        } else {
            delay(30L)
            settledShortId = currentShort.id
        }
    }

    LaunchedEffect(settledShortId, isViewportActive) {
        if (!isViewportActive) return@LaunchedEffect
        val targetId = settledShortId ?: return@LaunchedEffect
        val focusedShort = shortsList.firstOrNull { it.id == targetId } ?: return@LaunchedEffect
        sessionKeepIds.add(focusedShort.id)
        StreamTubeAudioController.pauseIfPlaying()
        onShortVisible(focusedShort)
        delay(450L)
        onShortWatched?.invoke(focusedShort)
        delay(4_550L)
        if (reportedBriefAdShorts.size > 120) {
            reportedBriefAdShorts.clear()
        }
        if (!isAdOverlayVisible && reportedBriefAdShorts.add(focusedShort.id)) {
            onShortBriefWatched?.invoke(focusedShort)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
    VerticalPager(
        state = pagerState,
        beyondViewportPageCount = if (isLowRamDevice) 0 else 1,
        flingBehavior = pagerFlingBehavior,
        key = { idx -> shortsList.getOrNull(idx)?.id ?: "short_$idx" },
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val shortVideo = shortsList.getOrNull(page) ?: return@VerticalPager
        val isLiked = shortVideo.id in likedIds
        val isSaved = shortVideo.id in savedIds
        val matchedChannel = channelById[shortVideo.channelId] ?: channelById[shortVideo.ownerId]
        val isSubscribed = shortVideo.channelId in subscribedChannelIds ||
            shortVideo.ownerId in subscribedChannelIds ||
            (matchedChannel != null && matchedChannel.id in subscribedChannelIds)
        val creatorSubsCount = (matchedChannel?.subscribersCount ?: if (isSubscribed) 1L else 0L).coerceAtLeast(0L)
        val downloadedItem = downloadedByVideoId[shortVideo.id]
        val cachedShortPath = remember(
            cachedShortPaths,
            shortVideo.id,
            shortVideo.youtubeVideoId,
            shortVideo.youtubeUrl,
        ) {
            OfflineDownloadManager.buildShortPrecacheLookupKeys(
                videoId = shortVideo.id,
                youtubeVideoId = shortVideo.youtubeVideoId,
                youtubeUrl = shortVideo.youtubeUrl,
            ).firstNotNullOfOrNull { key ->
                cachedShortPaths[key]?.takeIf { path -> java.io.File(path).exists() }
            }
        }
        val isShortDownloaded = downloadedItem != null
        val isOfflineMediaAvailable = downloadedItem?.hasLocalVideoFile == true || !cachedShortPath.isNullOrBlank()
        val isCurrentSettled = pagerState.currentPage == page && settledShortId == shortVideo.id
        val isPreloadNextSlot = !isLowRamDevice &&
            isOnline &&
            isViewportActive &&
            !pagerState.isScrollInProgress &&
            settledShortId != null &&
            page == pagerState.currentPage + 1 &&
            !isOfflineMediaAvailable
        val shortController = remember(shortVideo.id) { VideoPlaybackController() }
        var isPausedByTap by remember(shortVideo.id) { mutableStateOf(false) }
        LaunchedEffect(isCurrentSettled) {
            if (!isCurrentSettled) {
                isPausedByTap = false
            }
        }
        LaunchedEffect(isCurrentSettled, isAdOverlayVisible, isViewportActive, isPausedByTap) {
            if (!isCurrentSettled || isAdOverlayVisible || !isViewportActive || isPausedByTap) {
                shortController.pause()
            } else {
                shortController.play()
            }
        }

        var reportedDurationForShort by remember(shortVideo.id) { mutableStateOf(false) }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
        ) {
            if (isCurrentSettled || isPreloadNextSlot) {
                when {
                    downloadedItem?.hasLocalVideoFile == true &&
                        (!isOnline || com.example.data.model.YouTubeLinkParser.parse(shortVideo.youtubeUrl) == null) -> {
                        if (isCurrentSettled) {
                            OfflineVideoPlayer(
                                localVideoPath = downloadedItem.localVideoPath,
                                publicUriString = downloadedItem.publicUriString,
                                qualityLabel = downloadedItem.qualityLabel,
                                loopPlayback = true,
                                playbackController = shortController,
                                onProgressUpdate = { _, durMs, _ ->
                                    if (durMs > 1000L && !reportedDurationForShort) {
                                        reportedDurationForShort = true
                                        onDurationResolved?.invoke(shortVideo.id, durMs / 1000.0)
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    !isOnline && !cachedShortPath.isNullOrBlank() -> {
                        if (isCurrentSettled) {
                            OfflineVideoPlayer(
                                localVideoPath = cachedShortPath,
                                qualityLabel = "480p",
                                badgeText = "Cached • Offline Ready",
                                loopPlayback = true,
                                playbackController = shortController,
                                onProgressUpdate = { _, durMs, _ ->
                                    if (durMs > 1000L && !reportedDurationForShort) {
                                        reportedDurationForShort = true
                                        onDurationResolved?.invoke(shortVideo.id, durMs / 1000.0)
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    !isOnline -> {
                        // Rendered cleanly on top below — skip background poster while offline!
                    }
                    else -> {
                        YouTubeWebPlayer(
                            youtubeVideoId = shortVideo.youtubeVideoId,
                            youtubeUrl = shortVideo.youtubeUrl,
                            showOpenExternalChip = false,
                            pauseForAudioMode = isAdOverlayVisible || !isViewportActive || isPausedByTap,
                            keepPlayingOnResume = !isPausedByTap && !isAdOverlayVisible,
                            isPreloadingOnly = !isCurrentSettled,
                            loopPlayback = true,
                            playbackController = shortController,
                            onDownloadClick = onDownloadClick?.let { cb -> { cb(shortVideo) } },
                            onOpenInAppVideoUrl = onOpenInAppVideoUrl,
                            onPlaybackProgress = { curSec, durSec, isPlaying, isEnded ->
                                if (durSec > 1.0 && !reportedDurationForShort) {
                                    reportedDurationForShort = true
                                    onDurationResolved?.invoke(shortVideo.id, durSec)
                                }
                                if ((isPlaying && curSec >= 0.4) || isEnded) {
                                    onShortWatched?.invoke(shortVideo)
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(if (isCurrentSettled) 1f else 0.01f),
                        )
                    }
                }
            }

            if (!isCurrentSettled && isOnline && (page == pagerState.currentPage || page == pagerState.currentPage + 1)) {
                // Crisp GPU-cached thumbnail poster stays visible one-by-one during swipe
                val posterRequest = rememberOptimizedImageRequest(
                    data = shortVideo.thumbnailUrl,
                    widthPx = posterWidthPx,
                    heightPx = posterHeightPx,
                )
                AsyncImage(
                    model = posterRequest,
                    contentDescription = shortVideo.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (isCurrentSettled && !isOnline && !isOfflineMediaAvailable) {
                OfflineUnavailablePlaceholder(
                    localThumbPath = downloadedItem?.localThumbPath.orEmpty(),
                    fallbackThumbUrl = shortVideo.thumbnailUrl,
                    title = shortVideo.title,
                    onRetryConnectivity = onRetryConnectivity,
                    onOpenDownloads = onOpenDownloadsFolderClick,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (isCurrentSettled && isOnline) {
                // Tap-to-pause/resume overlay layer above YouTube Short
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) {
                            isPausedByTap = !isPausedByTap
                            if (isPausedByTap) shortController.pause() else shortController.play()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPausedByTap) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Resume Short",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                }
            }

            // Bottom gradient scrim for legible text overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .align(Alignment.BottomCenter)
                    .background(SHORTS_BOTTOM_SCRIM),
            )

            // Top right Search & More menu (Downloads lives cleanly on the bottom folder tab)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 8.dp),
            ) {
                IconButton(onClick = onSearchClick) {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = Color.White)
                }
                IconButton(onClick = { onMoreClick(shortVideo) }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White)
                }
            }

            // Right-side vertical Shorts action bar (Like, Comment, Save, Download, Share)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val likesLabel = remember(shortVideo.likesCount) {
                    EarningsCalculator.formatCompactCount(shortVideo.likesCount)
                }
                val commentsLabel = remember(shortVideo.commentsCount) {
                    EarningsCalculator.formatCompactCount(shortVideo.commentsCount)
                }
                ShortsActionItem(
                    icon = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    tint = if (isLiked) YtRed else Color.White,
                    label = likesLabel,
                    onClick = { onLikeClick(shortVideo) },
                    modifier = Modifier.testTag("shorts_like_button"),
                )
                ShortsActionItem(
                    icon = Icons.AutoMirrored.Filled.Comment,
                    tint = Color.White,
                    label = commentsLabel,
                    onClick = { onCommentClick(shortVideo) },
                    modifier = Modifier.testTag("shorts_comment_button"),
                )
                ShortsActionItem(
                    icon = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    tint = Color.White,
                    label = if (isSaved) "Saved" else "Save",
                    onClick = { onSaveClick(shortVideo) },
                )
                if (onDownloadClick != null) {
                    ShortsDownloadActionButton(
                        videoId = shortVideo.id,
                        isShortDownloaded = isShortDownloaded,
                        activeDownloadsFlow = activeDownloadsFlow,
                        fallbackActiveDownloads = activeDownloads,
                        onClick = { onDownloadClick(shortVideo) },
                    )
                }
                val sharesLabel = remember(shortVideo.sharesCount) {
                    if (shortVideo.sharesCount > 0L) {
                        EarningsCalculator.formatCompactCount(shortVideo.sharesCount)
                    } else {
                        "Share"
                    }
                }
                ShortsActionItem(
                    icon = Icons.Filled.Share,
                    tint = Color.White,
                    label = sharesLabel,
                    onClick = { onShareClick(shortVideo) },
                    modifier = Modifier.testTag("shorts_share_button"),
                )
            }

            // Bottom-left channel info, Subscribe pill, title & music ticker
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.78f)
                    .padding(start = 14.dp, bottom = 18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onChannelClick(shortVideo.channelId) },
                    ) {
                        ChannelAvatar(
                            name = shortVideo.channelName,
                            avatarUrl = shortVideo.channelAvatarUrl,
                            sizeDp = 34,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = shortVideo.channelHandle,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Surface(
                        onClick = { onSubscribeClick(shortVideo) },
                        color = if (isSubscribed) Color(0xFF333333) else Color.White,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("shorts_subscribe_button"),
                    ) {
                        Text(
                            text = if (isSubscribed) {
                                "Subscribed • ${EarningsCalculator.formatCompactCount(creatorSubsCount)}"
                            } else {
                                "Subscribe • ${EarningsCalculator.formatCompactCount(creatorSubsCount)}"
                            },
                            color = if (isSubscribed) Color.White else Color.Black,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                if (shortVideo.hasCreatorAd()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        onClick = { onOpenCreatorAd?.invoke(shortVideo) },
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("shorts_creator_ad_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                color = YtRed,
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(
                                    text = "CREATOR AD",
                                    color = Color.White,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                text = shortVideo.creatorAdTitle.ifBlank { "Creator Sponsor Link" },
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = shortVideo.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                val footerText = remember(shortVideo.id, shortVideo.channelName, shortVideo.viewsCount) {
                    "${shortVideo.channelName} • ${EarningsCalculator.formatCompactCount(shortVideo.viewsCount)} views"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = footerText,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun ShortsDownloadActionButton(
    videoId: String,
    isShortDownloaded: Boolean,
    activeDownloadsFlow: StateFlow<List<ActiveDownloadProgress>>?,
    fallbackActiveDownloads: List<ActiveDownloadProgress>,
    onClick: () -> Unit,
) {
    val activeList = if (activeDownloadsFlow != null) {
        val collected by activeDownloadsFlow.collectAsStateWithLifecycle()
        collected
    } else {
        fallbackActiveDownloads
    }
    val activeShortDownload = activeList.firstOrNull { it.videoId == videoId }
    val dlIcon = if (activeShortDownload?.isCompleted == true || isShortDownloaded) {
        Icons.Filled.DownloadDone
    } else {
        Icons.Filled.Download
    }
    val dlTint = when {
        activeShortDownload?.isCompleted == true || isShortDownloaded -> EarningsGreenBright
        activeShortDownload != null -> YtRed
        else -> Color.White
    }
    val dlLabel = when {
        activeShortDownload != null -> "${activeShortDownload.percent}%"
        isShortDownloaded -> "Saved"
        else -> "Download"
    }
    ShortsActionItem(
        icon = dlIcon,
        tint = dlTint,
        label = dlLabel,
        onClick = onClick,
        modifier = Modifier.testTag("shorts_download_button"),
    )
}

@Composable
private fun ShortsActionItem(
    icon: ImageVector,
    tint: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(Color.Black.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

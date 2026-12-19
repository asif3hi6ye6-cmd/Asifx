package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.StreamTubeApplication
import com.example.ads.AdScheduleController
import com.example.data.model.CategoryRecommendationEngine
import com.example.data.model.ChannelProfile
import com.example.data.model.LibraryEntryType
import com.example.data.model.SocialMediaLinkHelper
import com.example.data.model.UserLibraryEntry
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.network.YouTubeMetadataFetcher
import com.example.data.network.YouTubeVideoMetadata
import com.example.data.offline.DownloadQuality
import com.example.data.offline.DownloadedVideoItem
import com.example.data.offline.MediaDownloadProbeResult
import com.example.data.offline.OfflineDownloadManager
import com.example.ui.components.PrefetchVideoThumbnailsEffect
import com.example.ui.components.ShortShelfCard
import com.example.ui.components.SponsoredAdFeedCard
import com.example.ui.components.StableVideoFeedCard
import com.example.ui.components.YouTubeLoadingFeedSkeleton
import com.example.ui.components.YouTubeTopBar
import com.example.ui.components.rememberFastSmoothFlingBehavior
import com.example.ui.components.rememberProgressiveThumbnailGate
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
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private val HOME_CATEGORIES = CategoryRecommendationEngine.HOME_CATEGORIES

@Composable
fun HomeScreen(
    videosState: UiState<List<VideoPost>>,
    selectedCategory: String,
    unreadNotificationsCount: Int,
    onSelectCategory: (String) -> Unit,
    onVideoClick: (VideoPost) -> Unit,
    onShortClick: (VideoPost) -> Unit,
    onChannelClick: (String) -> Unit,
    onMoreVideoClick: (VideoPost) -> Unit,
    onSearchClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onPublishClick: () -> Unit,
    onDownloadVideoClick: ((VideoPost) -> Unit)? = null,
    downloadsCount: Int = 0,
    activeDownloadsCount: Int = 0,
    onDownloadsFolderClick: (() -> Unit)? = null,
    isOnline: Boolean = true,
    onRetryConnectivity: () -> Unit = {},
    libraryEntries: List<UserLibraryEntry> = emptyList(),
    channels: List<ChannelProfile> = emptyList(),
    onLikeVideoClick: ((VideoPost) -> Unit)? = null,
    onShareVideoClick: ((VideoPost) -> Unit)? = null,
    onSubscribeVideoClick: ((VideoPost) -> Unit)? = null,
    onQuickDownloadUrl: ((String) -> Unit)? = null,
    onQuickDownloadWithQuality: ((String, DownloadQuality) -> Unit)? = null,
    onQuickDownloadOptionsUrl: ((String) -> Unit)? = null,
    onQuickWatchUrl: ((String) -> Unit)? = null,
    onOpenWebsiteSetup: ((String) -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onOpenTvChannels: (() -> Unit)? = null,
    downloadedItems: List<DownloadedVideoItem> = emptyList(),
    onPlayDownloadedOffline: ((DownloadedVideoItem) -> Unit)? = null,
    recentCategoryAffinities: Map<String, Int> = emptyMap(),
    userInterestTokens: Set<String> = emptySet(),
    watchedVideoIds: Set<String> = emptySet(),
    isLoadingMoreVideos: Boolean = false,
    canLoadMoreVideos: Boolean = false,
    onLoadMoreVideos: (() -> Unit)? = null,
    onOpenTutorial: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
    ) {
        YouTubeTopBar(
            unreadCount = unreadNotificationsCount,
            onNotificationsClick = onNotificationsClick,
            onSearchClick = onSearchClick,
            activeDownloadsCount = activeDownloadsCount,
            onDownloadsClick = onDownloadsFolderClick,
        )

        val fastFling = rememberFastSmoothFlingBehavior()

        // Category Filter Chips Row with Explore compass icon (exact Screenshot 1)
        LazyRow(
            flingBehavior = fastFling,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item(key = "explore_chip", contentType = "explore_chip") {
                Surface(
                    onClick = { onSelectCategory("All") },
                    color = YtSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Explore,
                            contentDescription = "Explore",
                            tint = YtTextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            if (onOpenTvChannels != null) {
                item(key = "live_tv_shortcut_chip", contentType = "live_tv_chip") {
                    Surface(
                        onClick = onOpenTvChannels,
                        color = YtRed.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .border(1.dp, YtRed.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .testTag("home_live_tv_chip"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            com.example.ui.components.LiveTvBrandIcon(
                                selected = true,
                                size = 16.dp,
                            )
                            Text(
                                text = "Live TV",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            items(HOME_CATEGORIES, key = { it }, contentType = { "category_chip" }) { category ->
                val isSelected = selectedCategory == category
                val selectCb = remember(category, onSelectCategory) { { onSelectCategory(category) } }
                Surface(
                    onClick = selectCb,
                    color = if (isSelected) YtChipSelectedBg else YtSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("category_chip_$category"),
                ) {
                    Text(
                        text = category,
                        color = if (isSelected) YtChipSelectedText else YtTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        if (!isOnline) {
            OfflineHomeLockedDashboard(
                downloadedItems = downloadedItems,
                downloadsCount = downloadsCount,
                onPlayDownloadedOffline = onPlayDownloadedOffline,
                onDownloadsFolderClick = onDownloadsFolderClick,
                onOpenTvChannels = null,
                onRetryConnectivity = onRetryConnectivity,
            )
            return
        }

        when (videosState) {
            is UiState.Loading -> {
                YouTubeLoadingFeedSkeleton(modifier = Modifier.fillMaxSize())
            }

            is UiState.Error -> {
                if (!isOnline) {
                    NoInternetEmptyState(
                        downloadsCount = downloadsCount,
                        onDownloadsFolderClick = onDownloadsFolderClick,
                        onRetryConnectivity = onRetryConnectivity,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = videosState.message,
                            color = Color(0xFFFF8A80),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onRetryConnectivity,
                            colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                            shape = RoundedCornerShape(24.dp),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            is UiState.Success -> {
                val allVideos = videosState.data
                val feedSlices by androidx.compose.runtime.produceState(
                    initialValue = Triple(
                        allVideos.distinctBy { it.id },
                        emptyList<VideoPost>(),
                        emptyList<VideoPost>(),
                    ),
                    key1 = allVideos,
                    key2 = selectedCategory,
                    key3 = Triple(recentCategoryAffinities, userInterestTokens, watchedVideoIds),
                ) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        val unique = allVideos.distinctBy { it.id }
                        val filtered = CategoryRecommendationEngine.filterAndPersonalizeHomeFeed(
                            allVideos = unique,
                            selectedCategory = selectedCategory,
                            categoryAffinities = recentCategoryAffinities,
                            interestTokens = userInterestTokens,
                            watchedVideoIds = watchedVideoIds,
                            diversifyTrending = true,
                        )
                        val regular = filtered.filter { it.parsedType != VideoType.SHORT }
                        val rawShorts = if (selectedCategory.equals("All", ignoreCase = true)) {
                            unique.filter { it.parsedType == VideoType.SHORT }
                        } else {
                            unique.filter {
                                it.parsedType == VideoType.SHORT &&
                                    CategoryRecommendationEngine.matchesCategory(it, selectedCategory)
                            }.ifEmpty { unique.filter { it.parsedType == VideoType.SHORT } }
                        }
                        val shorts = filtered.filter { it.parsedType == VideoType.SHORT }.ifEmpty {
                            CategoryRecommendationEngine.personalizeShortsFeed(
                                shorts = rawShorts,
                                categoryAffinities = recentCategoryAffinities,
                                interestTokens = userInterestTokens,
                                watchedVideoIds = watchedVideoIds,
                                diversifyTrending = true,
                            )
                        }
                        Triple(unique, regular, shorts)
                    }
                }
                val uniqueVideos = feedSlices.first
                val regularVideos = feedSlices.second
                val shortsVideos = feedSlices.third

                if (uniqueVideos.isEmpty()) {
                    if (!isOnline) {
                        NoInternetEmptyState(
                            downloadsCount = downloadsCount,
                            onDownloadsFolderClick = onDownloadsFolderClick,
                            onRetryConnectivity = onRetryConnectivity,
                        )
                    } else {
                        EmptyFeedPrompt(onPublishClick = onPublishClick)
                    }
                } else {
                    val listState = rememberLazyListState()
                    var visibleBatchCount by androidx.compose.runtime.saveable.rememberSaveable(selectedCategory) {
                        androidx.compose.runtime.mutableIntStateOf(com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE)
                    }
                    val displayedRegularVideos = remember(regularVideos, visibleBatchCount) {
                        regularVideos.take(visibleBatchCount)
                    }
                    val hasMoreBufferedRegular = regularVideos.size > displayedRegularVideos.size
                    val dominantInterestCategory = remember(recentCategoryAffinities) {
                        recentCategoryAffinities.maxByOrNull { it.value }?.key
                    }
                    val hasInterestBanner = selectedCategory.equals("All", ignoreCase = true) && dominantInterestCategory != null
                    val homeHeaderCount = (if (hasInterestBanner) 1 else 0) +
                        (if (shortsVideos.isNotEmpty()) 1 else 0) +
                        (if (displayedRegularVideos.size >= 3) 1 else 0)

                    LaunchedEffect(regularVideos.size, visibleBatchCount, canLoadMoreVideos, isOnline) {
                        if (isOnline && regularVideos.size < 3 && canLoadMoreVideos) {
                            kotlinx.coroutines.delay(220L)
                            onLoadMoreVideos?.invoke()
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val twoColumns = maxWidth >= 560.dp
                        val itemsPerRow = if (twoColumns) 2 else 1
                        val lastVisibleFeedIndex by remember(listState, homeHeaderCount, itemsPerRow) {
                            androidx.compose.runtime.derivedStateOf {
                                val lastLazyIdx = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                com.example.ui.components.computeMappedLastVideoIndex(
                                    lastLazyIndex = lastLazyIdx,
                                    headerItemsCount = homeHeaderCount,
                                    itemsPerRow = itemsPerRow,
                                )
                            }
                        }
                        LaunchedEffect(
                            lastVisibleFeedIndex,
                            displayedRegularVideos.size,
                            regularVideos.size,
                            canLoadMoreVideos,
                            isOnline,
                        ) {
                            val triggerIdx = (displayedRegularVideos.size - 2).coerceAtLeast(1)
                            if (displayedRegularVideos.isNotEmpty() && lastVisibleFeedIndex >= triggerIdx) {
                                if (regularVideos.size > visibleBatchCount) {
                                    visibleBatchCount += com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE
                                } else if (isOnline && canLoadMoreVideos) {
                                    onLoadMoreVideos?.invoke()
                                    visibleBatchCount += com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE
                                }
                            }
                        }
                        val thumbnailGate = rememberProgressiveThumbnailGate(
                            listState = listState,
                            totalItems = displayedRegularVideos.size,
                            headerItemsCount = homeHeaderCount,
                            itemsPerRow = itemsPerRow,
                            initialBatchSize = com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE,
                            stepBatchSize = com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE,
                            batchIntervalMs = 320L,
                            isOnline = isOnline,
                        )
                        PrefetchVideoThumbnailsEffect(
                            listState = listState,
                            videos = displayedRegularVideos,
                            prefetchAheadCount = 1,
                            maxAllowedIndex = (thumbnailGate.revealedLimit - 1).coerceAtLeast(0),
                            isOnline = isOnline,
                            headerItemsCount = homeHeaderCount,
                            itemsPerRow = itemsPerRow,
                        )
                        val rows = remember(displayedRegularVideos) { displayedRegularVideos.chunked(2) }
                        val topRows = remember(rows) { rows.take(1) }
                        val remainingRows = remember(rows) { rows.drop(1) }
                        val topVideos = remember(displayedRegularVideos) { displayedRegularVideos.take(2) }
                        val remainingVideos = remember(displayedRegularVideos) { displayedRegularVideos.drop(2) }

                        LazyColumn(
                            state = listState,
                            flingBehavior = fastFling,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 96.dp),
                        ) {
                            if (hasInterestBanner && dominantInterestCategory != null) {
                                item(key = "personalized_interest_banner", contentType = "interest_banner") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            color = EarningsGreenBright.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.border(
                                                width = 1.dp,
                                                color = EarningsGreenBright.copy(alpha = 0.4f),
                                                shape = RoundedCornerShape(10.dp),
                                            ),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = EarningsGreenBright,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Text(
                                                    text = "Recommended For You • $dominantInterestCategory",
                                                    color = EarningsGreenBright,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (twoColumns) {
                                items(
                                    items = topRows,
                                    key = { row -> row.joinToString("_") { it.id } },
                                    contentType = { "video_row" },
                                ) { rowVideos ->
                                    TwoColumnVideoRow(
                                        rowVideos = rowVideos,
                                        rowStartIndex = 0,
                                        headerItemsCount = homeHeaderCount,
                                        thumbnailGate = thumbnailGate,
                                        listState = listState,
                                        likedIds = likedIds,
                                        subscribedIds = subscribedIds,
                                        channelById = channelById,
                                        onVideoClick = onVideoClick,
                                        onChannelClick = onChannelClick,
                                        onMoreVideoClick = onMoreVideoClick,
                                        onDownloadVideoClick = onDownloadVideoClick,
                                        onLikeVideoClick = onLikeVideoClick,
                                        onShareVideoClick = onShareVideoClick,
                                        onSubscribeVideoClick = onSubscribeVideoClick,
                                        onOpenSponsoredAd = onOpenSponsoredAd,
                                    )
                                }
                                if (shortsVideos.isNotEmpty()) {
                                    item(key = "shorts_shelf", contentType = "shorts_shelf") {
                                        ShortsShelfSection(
                                            shorts = shortsVideos,
                                            onShortClick = onShortClick,
                                            onOpenSponsoredAd = onOpenSponsoredAd,
                                            isOnline = isOnline,
                                        )
                                    }
                                }
                                if (displayedRegularVideos.size >= 3) {
                                    item(key = "home_2col_early_ad", contentType = "sponsored_feed_ad") {
                                        SponsoredAdFeedCard(
                                            creativeOffset = 0,
                                            contextLabel = "Sponsored • Active Offer",
                                            onOpenSponsoredAd = onOpenSponsoredAd,
                                        )
                                    }
                                }
                                var shown2ColCount = topRows.sumOf { it.size }
                                var last2ColAdBucket = shown2ColCount / AdScheduleController.INLINE_SCROLL_AD_INTERVAL
                                remainingRows.forEachIndexed { rowIdx, rowVideos ->
                                    val rowStartIdx = topRows.sumOf { it.size } + rowIdx * 2
                                    item(
                                        key = rowVideos.joinToString("_") { it.id },
                                        contentType = "video_row",
                                    ) {
                                        TwoColumnVideoRow(
                                            rowVideos = rowVideos,
                                            rowStartIndex = rowStartIdx,
                                            headerItemsCount = homeHeaderCount,
                                            thumbnailGate = thumbnailGate,
                                            listState = listState,
                                            likedIds = likedIds,
                                            subscribedIds = subscribedIds,
                                            channelById = channelById,
                                            onVideoClick = onVideoClick,
                                            onChannelClick = onChannelClick,
                                            onMoreVideoClick = onMoreVideoClick,
                                            onDownloadVideoClick = onDownloadVideoClick,
                                            onLikeVideoClick = onLikeVideoClick,
                                            onShareVideoClick = onShareVideoClick,
                                            onSubscribeVideoClick = onSubscribeVideoClick,
                                            onOpenSponsoredAd = onOpenSponsoredAd,
                                        )
                                    }
                                    shown2ColCount += rowVideos.size
                                    val newBucket = shown2ColCount / AdScheduleController.INLINE_SCROLL_AD_INTERVAL
                                    if (newBucket > last2ColAdBucket) {
                                        last2ColAdBucket = newBucket
                                        item(key = "home_2col_scroll_ad_$rowIdx", contentType = "sponsored_feed_ad") {
                                            SponsoredAdFeedCard(
                                                creativeOffset = newBucket - 1,
                                                contextLabel = "Sponsored • Recommended Feed",
                                                onOpenSponsoredAd = onOpenSponsoredAd,
                                            )
                                        }
                                    }
                                }
                            } else {
                                topVideos.forEachIndexed { topIdx, video ->
                                    item(
                                        key = video.id,
                                        contentType = "video_card",
                                    ) {
                                        val ch = channelById[video.channelId] ?: channelById[video.ownerId]
                                        val isSub = video.channelId in subscribedIds ||
                                            (video.ownerId.isNotBlank() && video.ownerId in subscribedIds) ||
                                            (ch != null && (ch.id in subscribedIds || ch.ownerId in subscribedIds))
                                        val canLoad = thumbnailGate.canLoadThumbnail(topIdx)
                                        val settledCb = remember(topIdx, thumbnailGate, homeHeaderCount) {
                                            {
                                                val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                                val mappedLast = com.example.ui.components.computeMappedLastVideoIndex(
                                                    lastLazyIndex = lastVis,
                                                    headerItemsCount = homeHeaderCount,
                                                    itemsPerRow = 1,
                                                )
                                                thumbnailGate.markSettled(topIdx, mappedLast)
                                            }
                                        }
                                        StableVideoFeedCard(
                                            video = video,
                                            onVideoClick = onVideoClick,
                                            onChannelClick = onChannelClick,
                                            onMoreClick = onMoreVideoClick,
                                            onDownloadClick = onDownloadVideoClick,
                                            isLiked = video.id in likedIds,
                                            isSubscribed = isSub,
                                            channelSubscribersCount = ch?.subscribersCount,
                                            onLikeClick = onLikeVideoClick,
                                            onShareClick = onShareVideoClick,
                                            onSubscribeClick = onSubscribeVideoClick,
                                            onOpenSponsoredAd = onOpenSponsoredAd,
                                            loadThumbnail = canLoad,
                                            onThumbnailSettled = settledCb,
                                        )
                                    }
                                }
                                if (shortsVideos.isNotEmpty()) {
                                    item(key = "shorts_shelf", contentType = "shorts_shelf") {
                                        ShortsShelfSection(
                                            shorts = shortsVideos,
                                            onShortClick = onShortClick,
                                            onOpenSponsoredAd = onOpenSponsoredAd,
                                            isOnline = isOnline,
                                        )
                                    }
                                }
                                if (displayedRegularVideos.size >= 3) {
                                    item(key = "home_1col_early_ad", contentType = "sponsored_feed_ad") {
                                        SponsoredAdFeedCard(
                                            creativeOffset = 0,
                                            contextLabel = "Sponsored • Active Offer",
                                            onOpenSponsoredAd = onOpenSponsoredAd,
                                        )
                                    }
                                }
                                remainingVideos.forEachIndexed { idx, video ->
                                    val overallIdx = topVideos.size + idx
                                    item(
                                        key = video.id,
                                        contentType = "video_card",
                                    ) {
                                        val ch = channelById[video.channelId] ?: channelById[video.ownerId]
                                        val isSub = video.channelId in subscribedIds ||
                                            (video.ownerId.isNotBlank() && video.ownerId in subscribedIds) ||
                                            (ch != null && (ch.id in subscribedIds || ch.ownerId in subscribedIds))
                                        val canLoad = thumbnailGate.canLoadThumbnail(overallIdx)
                                        val settledCb = remember(overallIdx, thumbnailGate, homeHeaderCount) {
                                            {
                                                val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                                val mappedLast = com.example.ui.components.computeMappedLastVideoIndex(
                                                    lastLazyIndex = lastVis,
                                                    headerItemsCount = homeHeaderCount,
                                                    itemsPerRow = 1,
                                                )
                                                thumbnailGate.markSettled(overallIdx, mappedLast)
                                            }
                                        }
                                        StableVideoFeedCard(
                                            video = video,
                                            onVideoClick = onVideoClick,
                                            onChannelClick = onChannelClick,
                                            onMoreClick = onMoreVideoClick,
                                            onDownloadClick = onDownloadVideoClick,
                                            isLiked = video.id in likedIds,
                                            isSubscribed = isSub,
                                            channelSubscribersCount = ch?.subscribersCount,
                                            onLikeClick = onLikeVideoClick,
                                            onShareClick = onShareVideoClick,
                                            onSubscribeClick = onSubscribeVideoClick,
                                            adSlotOffset = overallIdx,
                                            onOpenSponsoredAd = onOpenSponsoredAd,
                                            loadThumbnail = canLoad,
                                            onThumbnailSettled = settledCb,
                                        )
                                    }
                                    if ((overallIdx + 1) % AdScheduleController.INLINE_SCROLL_AD_INTERVAL == 0) {
                                        item(key = "home_1col_scroll_ad_$overallIdx", contentType = "sponsored_feed_ad") {
                                            SponsoredAdFeedCard(
                                                creativeOffset = overallIdx / AdScheduleController.INLINE_SCROLL_AD_INTERVAL,
                                                contextLabel = "Sponsored • Home Feed",
                                                onOpenSponsoredAd = onOpenSponsoredAd,
                                            )
                                        }
                                    }
                                }
                            }

                            if (displayedRegularVideos.isEmpty() && shortsVideos.isEmpty()) {
                                item(key = "empty_category_msg") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(32.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "No videos in \"$selectedCategory\" yet. Tap + to publish a link!",
                                            color = YtTextSecondary,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            } else {
                                if (isLoadingMoreVideos || hasMoreBufferedRegular || (isOnline && canLoadMoreVideos && onLoadMoreVideos != null)) {
                                    item(key = "home_load_more_batch", contentType = "load_more_batch") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (isLoadingMoreVideos) {
                                                com.example.ui.components.PremiumCircularLoadingOrb(sizeDp = 32)
                                                com.example.ui.components.BottomGrowingLoadingStrip(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(4.dp)),
                                                )
                                            } else {
                                                Surface(
                                                    onClick = {
                                                        if (regularVideos.size > visibleBatchCount) {
                                                            visibleBatchCount += com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE
                                                        } else {
                                                            onLoadMoreVideos?.invoke()
                                                            visibleBatchCount += com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE
                                                        }
                                                    },
                                                    color = YtSurfaceVariant,
                                                    shape = RoundedCornerShape(20.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("home_load_more_videos_button"),
                                                ) {
                                                    Text(
                                                        text = "Load next 5 videos",
                                                        color = YtTextPrimary,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                item(key = "home_bottom_owner_ad", contentType = "sponsored_feed_ad") {
                                    SponsoredAdFeedCard(
                                        creativeOffset = 3,
                                        contextLabel = "Sponsored • Bottom Feed Ad",
                                        onOpenSponsoredAd = onOpenSponsoredAd,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuickVideoLinkDownloaderBar(
    onDownloadLink: (String) -> Unit,
    onDownloadWithQuality: ((String, DownloadQuality) -> Unit)? = null,
    onOpenOptions: ((String) -> Unit)? = null,
    onWatchUrl: ((String) -> Unit)? = null,
    onOpenWebsiteSetup: ((String) -> Unit)? = null,
    inputTestTag: String = "quick_download_input",
    buttonTestTag: String = "quick_download_button",
    websiteSetupTestTag: String = "${buttonTestTag}_website_setup",
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    var linkText by rememberSaveable { mutableStateOf("") }
    var inlineError by remember { mutableStateOf<String?>(null) }
    var inlineStatus by remember { mutableStateOf<String?>(null) }
    var selectedQuality by remember { mutableStateOf(DownloadQuality.FULL_HD_1080P) }
    var isAutoBestHd by remember { mutableStateOf(true) }
    var isDetecting by remember { mutableStateOf(false) }
    var probeResult by remember { mutableStateOf<MediaDownloadProbeResult?>(null) }
    var previewMeta by remember { mutableStateOf<YouTubeVideoMetadata?>(null) }

    val cleanedPreviewUrl = remember(linkText) {
        SocialMediaLinkHelper.extractOrCleanUrl(linkText)
    }
    val hasValidPreviewUrl = remember(cleanedPreviewUrl) {
        SocialMediaLinkHelper.isValidHttpUrl(cleanedPreviewUrl)
    }
    val detectedPlatform = remember(cleanedPreviewUrl, hasValidPreviewUrl, previewMeta) {
        previewMeta?.platformLabel?.takeIf { it.isNotBlank() }
            ?: if (hasValidPreviewUrl) SocialMediaLinkHelper.detectPlatformLabel(cleanedPreviewUrl) else ""
    }

    LaunchedEffect(cleanedPreviewUrl, hasValidPreviewUrl) {
        if (!hasValidPreviewUrl) {
            isDetecting = false
            probeResult = null
            previewMeta = null
            isAutoBestHd = true
            return@LaunchedEffect
        }
        isDetecting = true
        delay(240L)
        val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
        coroutineScope {
            val metaJob = async {
                withTimeoutOrNull(5200L) {
                    YouTubeMetadataFetcher.fetchDownloadMetadata(cleanedPreviewUrl)
                }
            }
            val probeJob = async {
                runCatching {
                    withTimeoutOrNull(6500L) {
                        offlineMgr?.probeAvailableQualities(cleanedPreviewUrl)
                    }
                }.getOrNull()
            }
            val fetchedMeta = metaJob.await()
            val probed = probeJob.await()
            previewMeta = fetchedMeta
            probeResult = probed
            if (isAutoBestHd) {
                selectedQuality = when {
                    probed != null -> probed.recommendedQuality
                    fetchedMeta != null -> {
                        val metaHeight = fetchedMeta.maxNativeHeight
                        when {
                            metaHeight >= 2160 -> DownloadQuality.ULTRA_HD_4K
                            metaHeight >= 1440 -> DownloadQuality.QHD_1440P
                            metaHeight >= 1080 || fetchedMeta.hasHdSource -> DownloadQuality.FULL_HD_1080P
                            metaHeight >= 720 -> DownloadQuality.HD_720P
                            metaHeight >= 480 -> DownloadQuality.SD_480P
                            else -> DownloadQuality.FULL_HD_1080P
                        }
                    }
                    else -> DownloadQuality.FULL_HD_1080P
                }
            }
        }
        isDetecting = false
    }

    fun readClipboardSafely(): String = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
    }.getOrDefault("")

    fun resolveValidatedLink(): String? {
        val typed = linkText.trim()
        val candidate = if (typed.isNotEmpty()) {
            typed
        } else {
            readClipboardSafely().also { clip ->
                if (clip.isNotBlank()) linkText = clip
            }
        }
        val cleaned = SocialMediaLinkHelper.extractOrCleanUrl(candidate)
        return if (SocialMediaLinkHelper.isValidHttpUrl(cleaned)) {
            inlineError = null
            cleaned
        } else {
            inlineStatus = null
            inlineError = if (candidate.isEmpty()) {
                "Paste a video link first (YouTube, TikTok, Instagram, Facebook)."
            } else {
                "Enter a valid http/https video link (YouTube, TikTok, Instagram, Facebook, etc.)."
            }
            null
        }
    }

    fun submitLink(quality: DownloadQuality = selectedQuality) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val validUrl = resolveValidatedLink() ?: return
        focusManager.clearFocus()
        val platform = SocialMediaLinkHelper.detectPlatformLabel(validUrl)
        val containerNote = if (quality.audioOnly) "Audio" else "MP4"
        inlineStatus = "Downloading $containerNote (${quality.badge}) from $platform..."
        if (onDownloadWithQuality != null) {
            onDownloadWithQuality(validUrl, quality)
        } else {
            onDownloadLink(validUrl)
        }
    }

    fun playInApp() {
        val watchCb = onWatchUrl ?: return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val validUrl = resolveValidatedLink() ?: return
        focusManager.clearFocus()
        val platform = SocialMediaLinkHelper.detectPlatformLabel(validUrl)
        inlineStatus = "Playing $platform link inside StreamTube..."
        watchCb(validUrl)
    }

    val quickQualityChips = remember {
        listOf(
            DownloadQuality.ULTRA_HD_4K to "4K UHD",
            DownloadQuality.QHD_1440P to "2K 1440p",
            DownloadQuality.FULL_HD_1080P to "1080p HD",
            DownloadQuality.HD_720P to "720p HD",
            DownloadQuality.SD_480P to "480p SD",
            DownloadQuality.AUDIO_HD to "Audio",
        )
    }
    val probedByQuality = remember(probeResult) {
        probeResult?.options?.associateBy { it.quality }.orEmpty()
    }
    val visibleQuickChips = remember(quickQualityChips, probeResult, probedByQuality) {
        if (probeResult != null && probedByQuality.isNotEmpty()) {
            quickQualityChips.filter { (q, _) -> probedByQuality[q]?.available == true }
                .ifEmpty { quickQualityChips.filter { (q, _) -> q.maxHeight <= 1080 || q.audioOnly } }
        } else {
            quickQualityChips.filter { (q, _) -> q.maxHeight <= 1080 || q.audioOnly }
        }
    }
    LaunchedEffect(visibleQuickChips, probeResult) {
        val visibleQualities = visibleQuickChips.map { it.first }
        if (selectedQuality !in visibleQualities) {
            selectedQuality = probeResult?.recommendedQuality?.takeIf { it in visibleQualities }
                ?: visibleQualities.firstOrNull { !it.audioOnly }
                ?: DownloadQuality.FULL_HD_1080P
        }
    }

    Surface(
        color = YtSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = linkText,
                    onValueChange = {
                        linkText = it
                        inlineError = null
                        inlineStatus = null
                    },
                    placeholder = {
                        Text(
                            text = "Paste any link (TikTok, YouTube, IG, FB, MP4)...",
                            color = YtTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            tint = YtRed,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = {
                        if (linkText.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    linkText = ""
                                    inlineError = null
                                    inlineStatus = null
                                    probeResult = null
                                    previewMeta = null
                                    isAutoBestHd = true
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = "Clear link",
                                    tint = YtTextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val clip = readClipboardSafely()
                                    if (clip.isNotBlank()) {
                                        linkText = clip
                                        inlineError = null
                                        inlineStatus = null
                                    } else {
                                        inlineError = "Clipboard is empty — paste or type any video link."
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentPaste,
                                    contentDescription = "Paste link",
                                    tint = YtTextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Go,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onGo = { if (onWatchUrl != null) playInApp() else submitLink() },
                    ),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YtRed,
                        unfocusedBorderColor = YtSurfaceVariant,
                        focusedContainerColor = Color(0xFF141414),
                        unfocusedContainerColor = Color(0xFF141414),
                        focusedTextColor = YtTextPrimary,
                        unfocusedTextColor = YtTextPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(inputTestTag),
                )
                if (onWatchUrl == null) {
                    Button(
                        onClick = { submitLink() },
                        colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag(buttonTestTag),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Download link",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (hasValidPreviewUrl) selectedQuality.badge else "Download",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (onOpenOptions != null) {
                    Surface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            focusManager.clearFocus()
                            resolveValidatedLink()?.let(onOpenOptions)
                        },
                        color = YtSurfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = "More Quality & Audio Options",
                                tint = YtTextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (onWatchUrl != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { playInApp() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF0F0F0F),
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("${buttonTestTag}_play"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play in StreamTube",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Play in App",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                    Button(
                        onClick = { submitLink() },
                        colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag(buttonTestTag),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Download link",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (hasValidPreviewUrl) "Save ${selectedQuality.badge}" else "Download",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (hasValidPreviewUrl) {
                val maxH = maxOf(probeResult?.maxNativeHeight ?: 0, previewMeta?.maxNativeHeight ?: 0)
                val resTag = when {
                    maxH >= 2160 -> "4K 2160p MP4"
                    maxH >= 1440 -> "2K 1440p MP4"
                    maxH >= 1080 -> "1080p HD MP4"
                    maxH >= 720 -> "720p HD MP4"
                    else -> "MP4 HD Ready"
                }
                val detectedTitle = previewMeta?.title?.takeIf { it.isNotBlank() }
                    ?: "$detectedPlatform Video"
                val detectedThumb = previewMeta?.thumbnailUrl?.takeIf { it.startsWith("http") }.orEmpty()
                val detectedDuration = previewMeta?.durationText?.takeIf { it.isNotBlank() }.orEmpty()
                val selectedSizeHint = probedByQuality[selectedQuality]?.estimatedBytes
                    ?.takeIf { it > 0L }
                    ?: previewMeta?.availableSizeHintBytes?.takeIf { it > 0L }

                // Smart Video Link Preview Card (tap to play directly in StreamTube)
                Surface(
                    color = Color(0xFF14181F),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, EarningsGreenBright.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                        .let { mod ->
                            if (onWatchUrl != null) mod.clickable { playInApp() } else mod
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 54.dp, height = 38.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF1F2630)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (detectedThumb.isNotBlank()) {
                                AsyncImage(
                                    model = detectedThumb,
                                    contentDescription = detectedTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.PlayCircleOutline,
                                    contentDescription = null,
                                    tint = EarningsGreenBright,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = detectedTitle,
                                color = YtTextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Surface(
                                    color = EarningsGreenBright.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(5.dp),
                                ) {
                                    Text(
                                        text = if (isDetecting) "$detectedPlatform • Scanning HD..." else "$detectedPlatform • $resTag",
                                        color = EarningsGreenBright,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                                if (detectedDuration.isNotBlank()) {
                                    Text(
                                        text = YouTubeMetadataFetcher.formatHumanDurationLabel(detectedDuration),
                                        color = TaraGold,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                if (selectedSizeHint != null && selectedSizeHint > 0L) {
                                    Text(
                                        text = "• ${OfflineDownloadManager.formatBytes(selectedSizeHint)}",
                                        color = TaraGold,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                        if (isDetecting) {
                            CircularProgressIndicator(
                                color = EarningsGreenBright,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                // Auto HD + 4K / 2K / 1080p / 720p / 480p + HD Audio Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = {
                            isAutoBestHd = true
                            selectedQuality = probeResult?.recommendedQuality
                                ?: previewMeta?.let { meta ->
                                    when {
                                        meta.maxNativeHeight >= 2160 -> DownloadQuality.ULTRA_HD_4K
                                        meta.maxNativeHeight >= 1440 -> DownloadQuality.QHD_1440P
                                        meta.maxNativeHeight >= 1080 || meta.hasHdSource -> DownloadQuality.FULL_HD_1080P
                                        meta.maxNativeHeight >= 720 -> DownloadQuality.HD_720P
                                        else -> DownloadQuality.FULL_HD_1080P
                                    }
                                }
                                ?: DownloadQuality.FULL_HD_1080P
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        color = if (isAutoBestHd) EarningsGreenBright.copy(alpha = 0.20f) else YtSurfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .border(
                                width = if (isAutoBestHd) 1.2.dp else 1.dp,
                                color = if (isAutoBestHd) EarningsGreenBright else Color.Transparent,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .testTag("${buttonTestTag}_quality_auto_hd"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = EarningsGreenBright,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "Auto HD MP4",
                                color = if (isAutoBestHd) Color.White else YtTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (isAutoBestHd) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }

                    visibleQuickChips.forEach { (quality, shortLabel) ->
                        val isSelected = !isAutoBestHd && selectedQuality == quality
                        val probedOpt = probedByQuality[quality]
                        val sizeHint = probedOpt?.estimatedBytes
                            ?.takeIf { it > 0L }
                            ?.let { " • ${OfflineDownloadManager.formatBytes(it)}" }
                            .orEmpty()
                        val isBest = probedOpt?.isNativeBest == true
                        Surface(
                            onClick = {
                                isAutoBestHd = false
                                selectedQuality = quality
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            color = if (isSelected) YtRed.copy(alpha = 0.22f) else YtSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .border(
                                    width = if (isSelected) 1.2.dp else 1.dp,
                                    color = when {
                                        isSelected -> YtRed
                                        isBest -> TaraGold.copy(alpha = 0.6f)
                                        else -> Color.Transparent
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .testTag("${buttonTestTag}_quality_${quality.name.lowercase()}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "$shortLabel$sizeHint",
                                    color = if (isSelected) Color.White else YtTextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                )
                                if (isBest) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "HD",
                                        color = TaraGold,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "YouTube • TikTok • Instagram • Facebook • Auto Real HD MP4",
                    color = YtTextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            if (!inlineError.isNullOrBlank()) {
                Text(
                    text = inlineError.orEmpty(),
                    color = Color(0xFFFFB74D),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            } else if (!inlineStatus.isNullOrBlank()) {
                Text(
                    text = inlineStatus.orEmpty(),
                    color = EarningsGreenBright,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun TwoColumnVideoRow(
    rowVideos: List<VideoPost>,
    rowStartIndex: Int,
    headerItemsCount: Int = 0,
    thumbnailGate: com.example.ui.components.ProgressiveThumbnailGate,
    listState: androidx.compose.foundation.lazy.LazyListState,
    likedIds: Set<String>,
    subscribedIds: Set<String>,
    channelById: Map<String, ChannelProfile>,
    onVideoClick: (VideoPost) -> Unit,
    onChannelClick: (String) -> Unit,
    onMoreVideoClick: (VideoPost) -> Unit,
    onDownloadVideoClick: ((VideoPost) -> Unit)? = null,
    onLikeVideoClick: ((VideoPost) -> Unit)? = null,
    onShareVideoClick: ((VideoPost) -> Unit)? = null,
    onSubscribeVideoClick: ((VideoPost) -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        rowVideos.forEachIndexed { colOffset, video ->
            val cardIdx = rowStartIndex + colOffset
            val ch = channelById[video.channelId] ?: channelById[video.ownerId]
            val isSub = video.channelId in subscribedIds ||
                (video.ownerId.isNotBlank() && video.ownerId in subscribedIds) ||
                (ch != null && (ch.id in subscribedIds || ch.ownerId in subscribedIds))
            val canLoad = thumbnailGate.canLoadThumbnail(cardIdx)
            val settledCb = remember(cardIdx, thumbnailGate, headerItemsCount) {
                {
                    val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    val mappedLast = com.example.ui.components.computeMappedLastVideoIndex(
                        lastLazyIndex = lastVis,
                        headerItemsCount = headerItemsCount,
                        itemsPerRow = 2,
                    )
                    thumbnailGate.markSettled(cardIdx, mappedLast)
                }
            }
            StableVideoFeedCard(
                video = video,
                onVideoClick = onVideoClick,
                onChannelClick = onChannelClick,
                onMoreClick = onMoreVideoClick,
                compactGrid = true,
                onDownloadClick = onDownloadVideoClick,
                isLiked = video.id in likedIds,
                isSubscribed = isSub,
                channelSubscribersCount = ch?.subscribersCount,
                onLikeClick = onLikeVideoClick,
                onShareClick = onShareVideoClick,
                onSubscribeClick = onSubscribeVideoClick,
                onOpenSponsoredAd = onOpenSponsoredAd,
                loadThumbnail = canLoad,
                onThumbnailSettled = settledCb,
                modifier = Modifier.weight(1f),
            )
        }
        if (rowVideos.size == 1) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ShortsShelfSection(
    shorts: List<VideoPost>,
    onShortClick: (VideoPost) -> Unit,
    onOpenSponsoredAd: (() -> Unit)? = null,
    isOnline: Boolean = true,
) {
    val fastFling = rememberFastSmoothFlingBehavior()
    val shortsListState = rememberLazyListState()
    var visibleShortsCount by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableIntStateOf(com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE)
    }
    val visibleShorts = remember(shorts, visibleShortsCount) {
        shorts.take(visibleShortsCount)
    }
    LaunchedEffect(shortsListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index, visibleShorts.size, shorts.size) {
        val lastIdx = shortsListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (visibleShorts.size < shorts.size && lastIdx >= (visibleShorts.size - 2).coerceAtLeast(0)) {
            visibleShortsCount += com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE
        }
    }
    val shortsThumbGate = rememberProgressiveThumbnailGate(
        listState = shortsListState,
        totalItems = visibleShorts.size,
        initialBatchSize = com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE,
        stepBatchSize = com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE,
        batchIntervalMs = 320L,
        isOnline = isOnline,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(YtRed),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Whatshot,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Shorts",
                color = YtTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        LazyRow(
            state = shortsListState,
            flingBehavior = fastFling,
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(visibleShorts.size, key = { idx -> visibleShorts[idx].id }, contentType = { "short_shelf_card" }) { idx ->
                val shortVideo = visibleShorts[idx]
                val clickCb = remember(shortVideo, onShortClick) { { onShortClick(shortVideo) } }
                val canLoad = shortsThumbGate.canLoadThumbnail(idx)
                val settledCb = remember(idx, shortsThumbGate) {
                    {
                        val lastVis = shortsListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        shortsThumbGate.markSettled(idx, lastVis)
                    }
                }
                ShortShelfCard(
                    video = shortVideo,
                    onClick = clickCb,
                    onOpenSponsoredAd = onOpenSponsoredAd,
                    loadThumbnail = canLoad,
                    onThumbnailSettled = settledCb,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun EmptyFeedPrompt(
    onPublishClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(YtSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayCircleOutline,
                contentDescription = null,
                tint = YtRed,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Publish Your First YouTube Link",
            color = YtTextPrimary,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Paste any YouTube Video or Shorts link to publish and play directly inside StreamTube.",
            color = YtTextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onPublishClick,
            colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.testTag("empty_publish_button"),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Publish YouTube Link", fontWeight = FontWeight.SemiBold)
        }
    }
}


@Composable
private fun OfflineHomeLockedDashboard(
    downloadedItems: List<DownloadedVideoItem>,
    downloadsCount: Int,
    onPlayDownloadedOffline: ((DownloadedVideoItem) -> Unit)?,
    onDownloadsFolderClick: (() -> Unit)?,
    onOpenTvChannels: (() -> Unit)?,
    onRetryConnectivity: () -> Unit,
) {
    val offlineReady = remember(downloadedItems) {
        downloadedItems.filter { it.hasLocalVideoFile }
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_no_internet_state"),
        contentPadding = PaddingValues(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "offline_top_banner") {
            Surface(
                color = YtSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(18.dp)),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF272727)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = "No internet",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Text(
                        text = "No internet",
                        color = YtTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Check your connection. Turn on working mobile data or Wi-Fi to browse online videos & Live TV, or open saved Downloads below.",
                        color = YtTextSecondary,
                        fontSize = 12.5.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        lineHeight = 17.sp,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onRetryConnectivity,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0F0F0F)),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("offline_home_retry_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (onOpenTvChannels != null) {
                            Button(
                                onClick = onOpenTvChannels,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF143022), contentColor = EarningsGreenBright),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("offline_home_livetv_button"),
                            ) {
                                com.example.ui.components.LiveTvBrandIcon(
                                    selected = true,
                                    size = 16.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Live TV", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (onDownloadsFolderClick != null) {
                        Surface(
                            onClick = onDownloadsFolderClick,
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("offline_home_downloads_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = TaraGold, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (downloadsCount > 0) "Downloads ($downloadsCount)" else "Open Downloads",
                                    color = YtTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (offlineReady.isNotEmpty()) {
            item(key = "offline_saved_header") {
                Text(
                    text = "Offline Saved Videos & TV (${offlineReady.size})",
                    color = EarningsGreenBright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(offlineReady, key = { "offline_home_${it.videoId}" }) { item ->
                Surface(
                    onClick = { onPlayDownloadedOffline?.invoke(item) },
                    color = YtSurface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, EarningsGreenBright.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 64.dp, height = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF143022)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play offline",
                                tint = EarningsGreenBright,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = item.title.ifBlank { "Saved Offline Video" },
                                color = YtTextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${item.channelName.ifBlank { "Offline" }} • ${item.qualityLabel} • Ready Offline",
                                color = EarningsGreenBright,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoInternetEmptyState(
    downloadsCount: Int,
    onDownloadsFolderClick: (() -> Unit)?,
    onRetryConnectivity: () -> Unit,
) {
    OfflineHomeLockedDashboard(
        downloadedItems = emptyList(),
        downloadsCount = downloadsCount,
        onPlayDownloadedOffline = null,
        onDownloadsFolderClick = onDownloadsFolderClick,
        onOpenTvChannels = null,
        onRetryConnectivity = onRetryConnectivity,
    )
}

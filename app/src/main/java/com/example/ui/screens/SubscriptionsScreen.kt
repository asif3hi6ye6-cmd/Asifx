package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ads.AdScheduleController
import com.example.data.model.ChannelProfile
import com.example.data.model.LibraryEntryType
import com.example.data.model.UserLibraryEntry
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.offline.DownloadedVideoItem
import com.example.data.tv.ChannelStreamHealth
import com.example.data.tv.TvChannelItem
import com.example.data.tv.TvCountry
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.LiveTvBrandIcon
import com.example.ui.components.LiveTvTabHubContent
import com.example.ui.components.PrefetchVideoThumbnailsEffect
import com.example.ui.components.SponsoredAdFeedCard
import com.example.ui.components.StableVideoFeedCard
import com.example.ui.components.YouTubeLoadingFeedSkeleton
import com.example.ui.components.YouTubeTopBar
import com.example.ui.components.rememberFastSmoothFlingBehavior
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtBlueAccent
import com.example.ui.theme.YtChipSelectedBg
import com.example.ui.theme.YtChipSelectedText
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.example.ui.viewmodel.UiState

private val SUB_FILTERS = listOf("All", "Today", "Videos", "Shorts", "Live", "Podcasts")

@Composable
fun SubscriptionsScreen(
    videosState: UiState<List<VideoPost>>,
    channelsState: UiState<List<ChannelProfile>>,
    libraryEntries: List<UserLibraryEntry>,
    unreadNotificationsCount: Int,
    onVideoClick: (VideoPost) -> Unit,
    onChannelClick: (String) -> Unit,
    onMoreVideoClick: (VideoPost) -> Unit,
    onSearchClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onDownloadVideoClick: ((VideoPost) -> Unit)? = null,
    downloadsCount: Int = 0,
    activeDownloadsCount: Int = 0,
    onDownloadsFolderClick: (() -> Unit)? = null,
    isOnline: Boolean = true,
    hasDataConnection: Boolean = true,
    onRetryConnectivity: () -> Unit = {},
    onLikeVideoClick: ((VideoPost) -> Unit)? = null,
    onShareVideoClick: ((VideoPost) -> Unit)? = null,
    onSubscribeVideoClick: ((VideoPost) -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onTriggerLiveTvAd: ((activeWatchSeconds: Long, slotIndex: Int, sessionKey: String) -> Unit)? = null,
    downloadedItems: List<DownloadedVideoItem> = emptyList(),
    liveIptvChannels: List<TvChannelItem> = emptyList(),
    isLoadingIptv: Boolean = false,
    iptvError: String? = null,
    onRefreshIptv: () -> Unit = {},
    customTvLinks: List<TvChannelItem> = emptyList(),
    onWatchTvChannel: (TvChannelItem) -> Unit = {},
    onAddCustomTvLinks: (rawInput: String, optionalName: String, country: TvCountry) -> Int = { _, _, _ -> 0 },
    onRemoveCustomTvLink: (String) -> Unit = {},
    onPlayDownloadedOffline: ((DownloadedVideoItem) -> Unit)? = null,
    isAdOverlayVisible: Boolean = false,
    isViewportActive: Boolean = true,
    channelHealthMap: Map<String, ChannelStreamHealth> = emptyMap(),
    workingUrlSlotMap: Map<String, Int> = emptyMap(),
    isCheckingChannels: Boolean = false,
    onCheckAllTvChannels: () -> Unit = {},
    onChannelHealthUpdated: (String, ChannelStreamHealth) -> Unit = { _, _ -> },
    onDeleteTvChannel: ((TvChannelItem) -> Unit)? = null,
    onOpenTutorial: (() -> Unit)? = null,
    selectedHubMode: Int? = null,
    onSelectedHubModeChange: ((Int) -> Unit)? = null,
    isSyncingChannel: Boolean = false,
    onLinkYouTubeChannel: ((channelUrlOrHandle: String) -> Unit)? = null,
    onSyncChannel: ((ChannelProfile) -> Unit)? = null,
    onOpenInAppVideoUrl: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // 0 = Live TV (default for 4th tab), 1 = Following Creators
    var internalHubMode by remember { mutableIntStateOf(0) }
    val activeHubMode = selectedHubMode ?: internalHubMode
    val setHubMode: (Int) -> Unit = { mode ->
        internalHubMode = mode
        onSelectedHubModeChange?.invoke(mode)
    }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedChannelId by remember { mutableStateOf<String?>(null) }

    val allChannels = (channelsState as? UiState.Success)?.data.orEmpty()
    val allVideos = (videosState as? UiState.Success)?.data.orEmpty()

    val likedIds = remember(libraryEntries) {
        libraryEntries.asSequence()
            .filter { it.parsedType == LibraryEntryType.LIKED }
            .map { it.targetId }
            .toHashSet()
    }
    val channelById = remember(allChannels) {
        com.example.data.model.buildChannelLookupMap(allChannels)
    }
    val subEntries = remember(libraryEntries) {
        libraryEntries.filter { it.parsedType == LibraryEntryType.SUBSCRIPTION }
    }
    val subscribedIds = remember(subEntries) {
        subEntries.asSequence()
            .map { it.targetId }
            .filter { it.isNotBlank() }
            .toHashSet()
    }
    val stripChannels = remember(allChannels, subEntries, subscribedIds) {
        val matched = allChannels.filter { it.id in subscribedIds || it.ownerId in subscribedIds }
        val existingIds = matched.flatMap { listOf(it.id, it.ownerId) }.toHashSet()
        val syntheticSubs = subEntries
            .filter { it.targetId.isNotBlank() && it.targetId !in existingIds }
            .map { entry ->
                ChannelProfile(
                    id = entry.targetId,
                    ownerId = entry.targetId,
                    name = entry.title.ifBlank { "Creator" },
                    avatarUrl = entry.thumbnailUrl,
                )
            }
        val combined = matched + syntheticSubs
        (if (combined.isNotEmpty()) combined else allChannels).distinctBy { it.id }
    }
    val feedVideos = remember(allVideos, selectedChannelId, subscribedIds, selectedFilter) {
        allVideos.asSequence()
            .filter { video ->
                val matchesChannel = when {
                    selectedChannelId != null ->
                        video.channelId == selectedChannelId || video.ownerId == selectedChannelId
                    subscribedIds.isNotEmpty() ->
                        video.channelId in subscribedIds || video.ownerId in subscribedIds
                    else -> true
                }
                val matchesType = when (selectedFilter) {
                    "Videos" -> video.parsedType == VideoType.VIDEO
                    "Shorts" -> video.parsedType == VideoType.SHORT
                    "Live" -> video.parsedType == VideoType.LIVE
                    "Podcasts" -> video.category.equals("Podcasts", ignoreCase = true)
                    else -> true
                }
                matchesChannel && matchesType
            }
            .distinctBy { it.id }
            .toList()
    }

    if (activeHubMode == 0) {
        LiveTvTabHubContent(
            iptvChannels = liveIptvChannels,
            isLoadingPlaylist = isLoadingIptv,
            playlistError = iptvError,
            onRefreshPlaylist = onRefreshIptv,
            customLinks = customTvLinks,
            hasDataConnection = hasDataConnection,
            isOnline = isOnline,
            onWatchChannel = onWatchTvChannel,
            onAddCustomLinks = onAddCustomTvLinks,
            onRemoveCustomLink = onRemoveCustomTvLink,
            onRetryConnectivity = onRetryConnectivity,
            isAdOverlayVisible = isAdOverlayVisible,
            isViewportActive = isViewportActive,
            onOpenSponsoredAd = { onOpenSponsoredAd?.invoke() },
            onTriggerLiveTvAd = onTriggerLiveTvAd,
            onSwitchToFollowing = { setHubMode(1) },
            channelHealthMap = channelHealthMap,
            workingUrlSlotMap = workingUrlSlotMap,
            isCheckingChannels = isCheckingChannels,
            onCheckAllChannels = onCheckAllTvChannels,
            onChannelHealthUpdated = onChannelHealthUpdated,
            onDeleteChannel = onDeleteTvChannel,
            onOpenTutorial = onOpenTutorial,
            channels = allChannels,
            videos = allVideos,
            downloadedItems = downloadedItems,
            isSyncingChannel = isSyncingChannel,
            onLinkYouTubeChannel = onLinkYouTubeChannel,
            onOpenChannel = onChannelClick,
            onSyncChannel = onSyncChannel,
            onVideoClick = onVideoClick,
            onOpenInAppVideoUrl = onOpenInAppVideoUrl,
            onDownloadsFolderClick = onDownloadsFolderClick,
            onPlayDownloadedOffline = onPlayDownloadedOffline,
            modifier = modifier.fillMaxSize(),
        )
        return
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

        // Clean switcher back to Live TV
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = { setHubMode(0) },
                color = YtSurfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("live_tv_mode_pill"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LiveTvBrandIcon(
                        selected = false,
                        size = 16.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Channels",
                        color = YtTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                onClick = { setHubMode(1) },
                color = YtChipSelectedBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("following_mode_pill"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Subscriptions,
                        contentDescription = null,
                        tint = YtChipSelectedText,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Subscriptions",
                        color = YtChipSelectedText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val fastFling = rememberFastSmoothFlingBehavior()

        if (!isOnline) {
            val localOfflineItems = remember(downloadedItems) {
                downloadedItems.filter { it.hasLocalVideoFile }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "subs_offline_notice") {
                    Surface(
                        color = Color(0xFF1E1710),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudOff,
                                contentDescription = "No Internet",
                                tint = Color(0xFFFFB300),
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "No Internet — Offline Mode",
                                    color = YtTextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Turn on working Mobile Data or Wi-Fi and tap Retry, or play saved Downloads below.",
                                    color = YtTextSecondary,
                                    fontSize = 11.5.sp,
                                )
                            }
                            Surface(
                                onClick = onRetryConnectivity,
                                color = YtRed,
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Text("Retry", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                items(localOfflineItems, key = { "subs_offline_${it.videoId}" }) { item ->
                    Surface(
                        onClick = { onPlayDownloadedOffline?.invoke(item) },
                        color = com.example.ui.theme.YtSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play offline",
                                tint = com.example.ui.theme.EarningsGreenBright,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title.ifBlank { "Saved Offline Video" },
                                    color = YtTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${item.channelName.ifBlank { "Offline" }} • ${item.qualityLabel} • Ready Offline",
                                    color = com.example.ui.theme.EarningsGreenBright,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
            return
        }

        // Subscribed Channels Strip matching Screenshot 4
        val stripListState = rememberLazyListState()
        val avatarGate = com.example.ui.components.rememberProgressiveThumbnailGate(
            listState = stripListState,
            totalItems = stripChannels.size,
            initialBatchSize = 10,
            stepBatchSize = 10,
            batchIntervalMs = 260L,
            isOnline = isOnline,
            headerItemsCount = 1,
        )
        LazyRow(
            state = stripListState,
            flingBehavior = fastFling,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item(key = "all_channels_pill", contentType = "all_channels") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { selectedChannelId = null },
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(if (selectedChannelId == null) YtChipSelectedBg else YtSurfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Subscriptions,
                            contentDescription = "All channels",
                            tint = if (selectedChannelId == null) YtChipSelectedText else YtTextPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "All",
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }

            items(stripChannels.size, key = { idx -> stripChannels[idx].id }) { chIdx ->
                val channel = stripChannels[chIdx]
                val isSelected = selectedChannelId == channel.id
                val settledAvatarCb = remember(chIdx, avatarGate) {
                    {
                        val lastVis = stripListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val mappedLast = com.example.ui.components.computeMappedLastVideoIndex(
                            lastLazyIndex = lastVis,
                            headerItemsCount = 1,
                            itemsPerRow = 1,
                        )
                        avatarGate.markSettled(chIdx, mappedLast)
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(62.dp)
                        .clickable {
                            selectedChannelId = if (isSelected) null else channel.id
                        },
                ) {
                    Box {
                        ChannelAvatar(
                            name = channel.name,
                            avatarUrl = channel.avatarUrl,
                            sizeDp = 50,
                            loadAvatar = avatarGate.canLoadThumbnail(chIdx),
                            onAvatarSettled = settledAvatarCb,
                        )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(YtBlueAccent),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = channel.name,
                        color = if (isSelected) Color.White else YtTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Filter Chips Row matching Screenshot 4
        LazyRow(
            flingBehavior = fastFling,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(SUB_FILTERS, key = { it }) { filter ->
                val selected = selectedFilter == filter
                Surface(
                    onClick = { selectedFilter = filter },
                    color = if (selected) YtChipSelectedBg else YtSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = filter,
                        color = if (selected) YtChipSelectedText else YtTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        if (subscribedIds.isEmpty()) {
            Surface(
                color = YtSurfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "Subscribe to channels while watching videos to build your personalized feed. Showing all creator uploads below:",
                    color = YtTextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        val listState = rememberLazyListState()
        val subsThumbGate = com.example.ui.components.rememberProgressiveThumbnailGate(
            listState = listState,
            totalItems = feedVideos.size,
            initialBatchSize = 10,
            stepBatchSize = 10,
            batchIntervalMs = 280L,
            isOnline = isOnline,
        )
        PrefetchVideoThumbnailsEffect(
            listState = listState,
            videos = feedVideos,
            prefetchAheadCount = 1,
            maxAllowedIndex = (subsThumbGate.revealedLimit - 1).coerceAtLeast(0),
            isOnline = isOnline,
        )

        LazyColumn(
            state = listState,
            flingBehavior = fastFling,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            if (videosState is UiState.Loading && feedVideos.isEmpty()) {
                item(key = "subs_loading_skeleton", contentType = "loading_skeleton") {
                    YouTubeLoadingFeedSkeleton()
                }
            } else if (feedVideos.isEmpty()) {
                item(key = "empty_subs_feed", contentType = "empty_msg") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No videos match this filter yet.",
                            color = YtTextSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                feedVideos.forEachIndexed { idx, video ->
                    item(key = video.id, contentType = "video_card") {
                        val ch = channelById[video.channelId] ?: channelById[video.ownerId]
                        val isSub = video.channelId in subscribedIds ||
                            (video.ownerId.isNotBlank() && video.ownerId in subscribedIds) ||
                            (ch != null && (ch.id in subscribedIds || ch.ownerId in subscribedIds))
                        val canLoad = subsThumbGate.canLoadThumbnail(idx)
                        val settledCb = remember(idx, subsThumbGate) {
                            {
                                val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                subsThumbGate.markSettled(idx, lastVis)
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
                            adSlotOffset = idx,
                            onOpenSponsoredAd = onOpenSponsoredAd,
                            loadThumbnail = canLoad,
                            onThumbnailSettled = settledCb,
                        )
                    }
                    if ((idx + 1) % AdScheduleController.INLINE_SCROLL_AD_INTERVAL == 0) {
                        item(key = "subs_scroll_ad_$idx", contentType = "sponsored_feed_ad") {
                            SponsoredAdFeedCard(
                                creativeOffset = idx / AdScheduleController.INLINE_SCROLL_AD_INTERVAL,
                                contextLabel = "Sponsored • Subscriptions Feed",
                                onOpenSponsoredAd = onOpenSponsoredAd,
                            )
                        }
                    }
                }
                item(key = "subs_bottom_owner_ad", contentType = "sponsored_feed_ad") {
                    SponsoredAdFeedCard(
                        creativeOffset = 1,
                        contextLabel = "Sponsored • Subscriptions Bottom",
                        onOpenSponsoredAd = onOpenSponsoredAd,
                    )
                }
            }
        }
    }
}

package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ads.AdScheduleController
import com.example.data.model.ChannelProfile
import com.example.data.model.LibraryEntryType
import com.example.data.model.UserLibraryEntry
import com.example.data.model.VideoPost
import com.example.ui.components.PrefetchVideoThumbnailsEffect
import com.example.ui.components.SponsoredAdFeedCard
import com.example.ui.components.StableVideoFeedCard
import com.example.ui.components.rememberFastSmoothFlingBehavior
import com.example.ui.components.rememberProgressiveThumbnailGate
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.example.ui.viewmodel.PlaylistFilter

@Composable
fun SearchScreen(
    query: String,
    videos: List<VideoPost>,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onVideoClick: (VideoPost) -> Unit,
    onChannelClick: (String) -> Unit,
    onMoreClick: (VideoPost) -> Unit,
    onDownloadClick: ((VideoPost) -> Unit)? = null,
    libraryEntries: List<UserLibraryEntry> = emptyList(),
    channels: List<ChannelProfile> = emptyList(),
    onLikeVideoClick: ((VideoPost) -> Unit)? = null,
    onShareVideoClick: ((VideoPost) -> Unit)? = null,
    onSubscribeVideoClick: ((VideoPost) -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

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

    val results = remember(videos, query) {
        val unique = com.example.data.model.deduplicateVideosByCanonicalLink(videos)
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            unique
        } else {
            val inferredCat = com.example.data.model.CategoryRecommendationEngine.inferCategoryFromQuery(trimmed)
            unique.filter { video ->
                video.title.contains(trimmed, ignoreCase = true) ||
                    video.channelName.contains(trimmed, ignoreCase = true) ||
                    video.category.contains(trimmed, ignoreCase = true) ||
                    video.description.contains(trimmed, ignoreCase = true) ||
                    video.youtubeVideoId.contains(trimmed, ignoreCase = true) ||
                    video.youtubeUrl.contains(trimmed, ignoreCase = true) ||
                    (inferredCat != null &&
                        com.example.data.model.CategoryRecommendationEngine.matchesCategory(video, inferredCat))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YtTextPrimary)
            }
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search SnackLink", color = YtTextSecondary) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = YtTextSecondary) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear", tint = YtTextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = YtSurfaceVariant,
                    unfocusedBorderColor = YtSurfaceVariant,
                    focusedContainerColor = YtSurfaceVariant,
                    unfocusedContainerColor = YtSurfaceVariant,
                    focusedTextColor = YtTextPrimary,
                    unfocusedTextColor = YtTextPrimary,
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
                    .testTag("search_input"),
            )
        }

        val listState = rememberLazyListState()
        val fastFling = rememberFastSmoothFlingBehavior()
        val searchThumbGate = rememberProgressiveThumbnailGate(
            listState = listState,
            totalItems = results.size,
            initialBatchSize = 10,
            stepBatchSize = 10,
            batchIntervalMs = 280L,
        )
        PrefetchVideoThumbnailsEffect(
            listState = listState,
            videos = results,
            prefetchAheadCount = 1,
            maxAllowedIndex = (searchThumbGate.revealedLimit - 1).coerceAtLeast(0),
        )

        LazyColumn(
            state = listState,
            flingBehavior = fastFling,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            if (results.isEmpty()) {
                item(key = "empty_search", contentType = "empty_msg") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("No matching videos found.", color = YtTextSecondary)
                    }
                }
            } else {
                results.forEachIndexed { idx, video ->
                    item(key = video.id, contentType = "video_card") {
                        val ch = channelById[video.channelId] ?: channelById[video.ownerId]
                        val isSub = video.channelId in subscribedIds ||
                            (video.ownerId.isNotBlank() && video.ownerId in subscribedIds) ||
                            (ch != null && (ch.id in subscribedIds || ch.ownerId in subscribedIds))
                        val canLoad = searchThumbGate.canLoadThumbnail(idx)
                        val settledCb = remember(idx, searchThumbGate) {
                            {
                                val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                searchThumbGate.markSettled(idx, lastVis)
                            }
                        }
                        StableVideoFeedCard(
                            video = video,
                            onVideoClick = onVideoClick,
                            onChannelClick = onChannelClick,
                            onMoreClick = onMoreClick,
                            onDownloadClick = onDownloadClick,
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
                    if ((idx + 1) % AdScheduleController.SEARCH_RESULTS_AD_INTERVAL == 0) {
                        item(key = "search_scroll_ad_$idx", contentType = "sponsored_feed_ad") {
                            SponsoredAdFeedCard(
                                creativeOffset = idx / AdScheduleController.SEARCH_RESULTS_AD_INTERVAL,
                                contextLabel = "Sponsored • Search Ad",
                                onOpenSponsoredAd = onOpenSponsoredAd,
                            )
                        }
                    }
                }
                item(key = "search_bottom_owner_ad", contentType = "sponsored_feed_ad") {
                    SponsoredAdFeedCard(
                        creativeOffset = 1,
                        contextLabel = "Sponsored • Search Bottom Ad",
                        onOpenSponsoredAd = onOpenSponsoredAd,
                    )
                }
            }
        }
    }
}

@Composable
fun NotificationsScreen(
    videos: List<VideoPost>,
    onBack: () -> Unit,
    onVideoClick: (VideoPost) -> Unit,
    @Suppress("UNUSED_PARAMETER") onWalletClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val recentNotifications = remember(videos) { videos.distinctBy { it.id }.take(10) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YtTextPrimary)
            }
            Text(
                text = "Notifications",
                color = YtTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        val fastFling = rememberFastSmoothFlingBehavior()
        LazyColumn(
            flingBehavior = fastFling,
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {

            items(recentNotifications, key = { it.id }, contentType = { "notification_video" }) { video ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = YtSurface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onVideoClick(video) },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = null,
                            tint = YtRed,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${video.channelName} published: ${video.title}",
                                color = YtTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${video.viewsCount} views",
                                color = YtTextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    filter: PlaylistFilter,
    currentUserId: String,
    videos: List<VideoPost>,
    libraryEntries: List<UserLibraryEntry>,
    onBack: () -> Unit,
    onVideoClick: (VideoPost) -> Unit,
    onChannelClick: (String) -> Unit,
    onMoreClick: (VideoPost) -> Unit,
    onDownloadClick: ((VideoPost) -> Unit)? = null,
    channels: List<ChannelProfile> = emptyList(),
    onLikeVideoClick: ((VideoPost) -> Unit)? = null,
    onShareVideoClick: ((VideoPost) -> Unit)? = null,
    onSubscribeVideoClick: ((VideoPost) -> Unit)? = null,
    onUnsubscribeChannelClick: ((ChannelProfile) -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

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

    val subscribedChannelsList = remember(filter, libraryEntries, channels, videos) {
        if (filter != PlaylistFilter.SUBSCRIPTIONS) {
            emptyList()
        } else {
            val entries = libraryEntries
                .filter { it.parsedType == LibraryEntryType.SUBSCRIPTION && it.targetId.isNotBlank() }
                .distinctBy { it.targetId }
            entries.map { entry ->
                val resolved = channelById[entry.targetId]
                if (resolved != null) {
                    resolved.copy(subscribersCount = maxOf(resolved.subscribersCount, 1L))
                } else {
                    val sampleVideo = videos.firstOrNull {
                        it.channelId == entry.targetId || it.ownerId == entry.targetId
                    }
                    ChannelProfile(
                        id = entry.targetId,
                        ownerId = sampleVideo?.ownerId?.ifBlank { entry.targetId } ?: entry.targetId,
                        name = entry.title.ifBlank { sampleVideo?.channelName ?: "Creator" },
                        handle = sampleVideo?.channelHandle?.ifBlank { "@creator" } ?: "@creator",
                        avatarUrl = entry.thumbnailUrl.ifBlank { sampleVideo?.channelAvatarUrl.orEmpty() },
                        subscribersCount = 1L,
                        publicChannel = true,
                    )
                }
            }
        }
    }

    val filteredVideos = remember(filter, currentUserId, videos, libraryEntries, subscribedIds, subscribedChannelsList) {
        val unique = videos.distinctBy { it.id }
        val byId = unique.associateBy { it.id }
        fun resolveEntriesAsVideos(type: LibraryEntryType): List<VideoPost> {
            return libraryEntries
                .filter { it.parsedType == type && it.targetId.isNotBlank() }
                .distinctBy { it.targetId }
                .map { entry ->
                    byId[entry.targetId] ?: synthesizeVideoFromLibraryEntry(entry)
                }
        }
        when (filter) {
            PlaylistFilter.YOUR_VIDEOS -> unique.filter { it.ownerId == currentUserId || it.channelId == currentUserId }
            PlaylistFilter.HISTORY -> resolveEntriesAsVideos(LibraryEntryType.HISTORY)
            PlaylistFilter.LIKED -> resolveEntriesAsVideos(LibraryEntryType.LIKED)
            PlaylistFilter.SAVED -> resolveEntriesAsVideos(LibraryEntryType.SAVED)
            PlaylistFilter.WATCH_LATER -> resolveEntriesAsVideos(LibraryEntryType.WATCH_LATER)
            PlaylistFilter.SUBSCRIPTIONS -> {
                val allSubKeys = buildSet {
                    addAll(subscribedIds)
                    subscribedChannelsList.forEach { ch ->
                        if (ch.id.isNotBlank()) add(ch.id)
                        if (ch.ownerId.isNotBlank()) add(ch.ownerId)
                    }
                }
                unique.filter { v ->
                    v.channelId in allSubKeys || (v.ownerId.isNotBlank() && v.ownerId in allSubKeys)
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YtTextPrimary)
            }
            Text(
                text = filter.title,
                color = YtTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        val isEmptyPlaylist = filteredVideos.isEmpty() && subscribedChannelsList.isEmpty()
        if (isEmptyPlaylist) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (filter == PlaylistFilter.SUBSCRIPTIONS) {
                        "No subscribed channels yet. Tap Subscribe on any video or channel."
                    } else {
                        "No videos in ${filter.title} yet."
                    },
                    color = YtTextSecondary,
                )
            }
        } else {
            val listState = rememberLazyListState()
            val fastFling = rememberFastSmoothFlingBehavior()
            val headerItemsCount = if (filter == PlaylistFilter.SUBSCRIPTIONS) subscribedChannelsList.size else 0
            val playlistThumbGate = rememberProgressiveThumbnailGate(
                listState = listState,
                totalItems = filteredVideos.size,
                headerItemsCount = headerItemsCount,
                initialBatchSize = 10,
                stepBatchSize = 10,
                batchIntervalMs = 280L,
            )
            PrefetchVideoThumbnailsEffect(
                listState = listState,
                videos = filteredVideos,
                prefetchAheadCount = 1,
                maxAllowedIndex = (playlistThumbGate.revealedLimit - 1).coerceAtLeast(0),
                headerItemsCount = headerItemsCount,
            )

            LazyColumn(
                state = listState,
                flingBehavior = fastFling,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                if (filter == PlaylistFilter.SUBSCRIPTIONS && subscribedChannelsList.isNotEmpty()) {
                    subscribedChannelsList.forEach { subChannel ->
                        item(key = "sub_channel_${subChannel.id}", contentType = "subscribed_channel_row") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onChannelClick(subChannel.id) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                com.example.ui.components.ChannelAvatar(
                                    name = subChannel.name,
                                    avatarUrl = subChannel.avatarUrl,
                                    sizeDp = 46,
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = subChannel.name,
                                        color = YtTextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${com.example.data.model.EarningsCalculator.formatCompactCount(subChannel.subscribersCount)} subscribers",
                                        color = YtTextSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                                Surface(
                                    onClick = { onUnsubscribeChannelClick?.invoke(subChannel) },
                                    color = YtSurfaceVariant,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("playlist_sub_chip_${subChannel.id}"),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = "Subscribed",
                                            color = YtTextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                filteredVideos.forEachIndexed { idx, video ->
                    item(key = video.id, contentType = "video_card") {
                        val ch = channelById[video.channelId] ?: channelById[video.ownerId]
                        val isSub = video.channelId in subscribedIds ||
                            (video.ownerId.isNotBlank() && video.ownerId in subscribedIds) ||
                            (ch != null && (ch.id in subscribedIds || ch.ownerId in subscribedIds))
                        val canLoad = playlistThumbGate.canLoadThumbnail(idx)
                        val settledCb = remember(idx, playlistThumbGate, headerItemsCount) {
                            {
                                val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                val mappedLast = com.example.ui.components.computeMappedLastVideoIndex(
                                    lastLazyIndex = lastVis,
                                    headerItemsCount = headerItemsCount,
                                    itemsPerRow = 1,
                                )
                                playlistThumbGate.markSettled(idx, mappedLast)
                            }
                        }
                        StableVideoFeedCard(
                            video = video,
                            onVideoClick = onVideoClick,
                            onChannelClick = onChannelClick,
                            onMoreClick = onMoreClick,
                            onDownloadClick = onDownloadClick,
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
                        item(key = "playlist_scroll_ad_$idx", contentType = "sponsored_feed_ad") {
                            SponsoredAdFeedCard(
                                creativeOffset = idx / AdScheduleController.INLINE_SCROLL_AD_INTERVAL,
                                contextLabel = "Sponsored • ${filter.title}",
                                onOpenSponsoredAd = onOpenSponsoredAd,
                            )
                        }
                    }
                }

                item(key = "playlist_bottom_owner_ad", contentType = "sponsored_feed_ad") {
                    SponsoredAdFeedCard(
                        creativeOffset = 2,
                        contextLabel = "Sponsored • ${filter.title}",
                        onOpenSponsoredAd = onOpenSponsoredAd,
                    )
                }
            }
        }
    }
}

internal fun synthesizeVideoFromLibraryEntry(entry: UserLibraryEntry): VideoPost {
    val parsedThumbYt = com.example.data.model.YouTubeLinkParser.parse(entry.thumbnailUrl)
    val ytIdFromThumb = Regex("/vi/([a-zA-Z0-9_\\-]{11})/").find(entry.thumbnailUrl)?.groupValues?.getOrNull(1)
    val ytId = parsedThumbYt?.videoId ?: ytIdFromThumb ?: entry.targetId.removePrefix("inapp_").removePrefix("dl_")
        .takeIf { it.matches(Regex("^[a-zA-Z0-9_\\-]{11}$")) }
    val ytUrl = if (ytId != null) "https://www.youtube.com/watch?v=$ytId" else ""
    return VideoPost(
        id = entry.targetId,
        channelName = entry.subtitle.ifBlank { "Creator" },
        youtubeUrl = ytUrl,
        youtubeVideoId = ytId.orEmpty(),
        thumbnailUrl = entry.thumbnailUrl,
        title = entry.title.ifBlank { "Liked Video" },
        likesCount = if (entry.parsedType == LibraryEntryType.LIKED) 1L else 0L,
        createdAt = entry.updatedAt ?: entry.createdAt,
    )
}


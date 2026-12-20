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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ads.AdScheduleController
import com.example.data.model.ChannelProfile
import com.example.data.model.CommunityPost
import com.example.data.model.EarningsCalculator
import com.example.data.model.LibraryEntryType
import com.example.data.model.UserLibraryEntry
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.offline.DownloadQuality
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.PrefetchVideoThumbnailsEffect
import com.example.ui.components.SponsoredAdFeedCard
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.rememberFastSmoothFlingBehavior
import com.example.ui.components.rememberOptimizedImageRequest
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtChipSelectedBg
import com.example.ui.theme.YtChipSelectedText
import com.example.ui.theme.YtDivider
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.google.firebase.Timestamp

@Composable
fun ChannelScreen(
    currentUserId: String,
    channel: ChannelProfile?,
    videos: List<VideoPost>,
    posts: List<CommunityPost>,
    libraryEntries: List<UserLibraryEntry>,
    onBack: () -> Unit,
    onVideoClick: (VideoPost) -> Unit,
    onMoreVideoClick: (VideoPost) -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenAnalyticsWallet: () -> Unit = {},
    onUpdateChannel: (name: String, handle: String, bio: String, avatarUrl: String?, onDone: () -> Unit) -> Unit,
    onToggleSubscribe: (ChannelProfile) -> Unit,
    onOpenSearch: () -> Unit,
    onCreatePostClick: () -> Unit,
    onLikeVideoClick: (VideoPost) -> Unit = {},
    onShareVideoClick: (VideoPost) -> Unit = {},
    onDownloadVideoClick: ((VideoPost) -> Unit)? = null,
    onQuickDownloadUrl: ((String) -> Unit)? = null,
    onQuickDownloadWithQuality: ((String, DownloadQuality) -> Unit)? = null,
    onQuickDownloadOptionsUrl: ((String) -> Unit)? = null,
    onQuickWatchUrl: ((String) -> Unit)? = null,
    onOpenInAppVideoUrl: ((String) -> Unit)? = null,
    onOpenWebsiteSetup: ((String) -> Unit)? = null,
    isBellEnabled: Boolean = true,
    onBellClick: (ChannelProfile) -> Unit = {},
    initialTab: Int = 0,
    isSyncingChannel: Boolean = false,
    onSyncChannelClick: ((ChannelProfile) -> Unit)? = null,
    onConnectYouTubeChannelClick: (() -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val isOwnChannel = channel == null || channel.ownerId == currentUserId || channel.id == currentUserId
    val channelId = channel?.id ?: currentUserId
    val ownerMatchId = channel?.ownerId?.takeIf { it.isNotBlank() } ?: channelId
    val resolvedChannel = channel ?: ChannelProfile(
        id = channelId,
        ownerId = ownerMatchId,
        name = "SnackLink Creator",
        handle = "@creator",
    )
    val channelVideos = remember(videos, channelId, ownerMatchId) {
        videos.filter {
            it.channelId == channelId || it.ownerId == channelId ||
                it.ownerId == ownerMatchId || it.channelId == ownerMatchId
        }.distinctBy { it.id }
    }
    val channelPosts = remember(posts, channelId, ownerMatchId) {
        posts.filter { it.ownerId == channelId || it.ownerId == ownerMatchId }.distinctBy { it.id }
    }
    val totalChannelViews = remember(channelVideos) {
        channelVideos.sumOf { it.viewsCount }
    }
    val totalChannelLikes = remember(channelVideos) {
        channelVideos.sumOf { it.likesCount }
    }
    val totalChannelShares = remember(channelVideos) {
        channelVideos.sumOf { it.sharesCount }
    }
    val likedVideoIds = remember(libraryEntries) {
        libraryEntries.asSequence()
            .filter { it.parsedType == LibraryEntryType.LIKED }
            .map { it.targetId }
            .toHashSet()
    }
    val isSubscribed = remember(libraryEntries, channelId, channel) {
        libraryEntries.any {
            it.parsedType == LibraryEntryType.SUBSCRIPTION &&
                (it.targetId == channelId || (channel != null && (it.targetId == channel.id || it.targetId == channel.ownerId)))
        }
    }

    var selectedTab by remember(channelId, initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) } // 0=Videos, 1=Shorts, 2=Posts
    var selectedSort by remember { mutableStateOf("Latest") }
    var showEditDialog by remember { mutableStateOf(false) }
    var showInsightsDialog by remember { mutableStateOf(false) }

    val sortedVideos = remember(channelVideos, selectedTab, selectedSort) {
        val typeFiltered = when (selectedTab) {
            0 -> channelVideos.filter { it.parsedType != VideoType.SHORT }
            1 -> channelVideos.filter { it.parsedType == VideoType.SHORT }
            else -> emptyList()
        }
        when (selectedSort) {
            "Popular" -> typeFiltered.sortedByDescending { it.viewsCount }
            "Oldest" -> typeFiltered.sortedBy { it.createdAt ?: Timestamp(0, 0) }
            else -> typeFiltered.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
    }
    val videoRows = remember(sortedVideos) { sortedVideos.chunked(2) }

    if (showEditDialog) {
        com.example.ui.components.EditProfileAndPhotoDialog(
            ownerKey = currentUserId,
            initialName = resolvedChannel.name,
            initialHandle = resolvedChannel.handle,
            initialBio = resolvedChannel.bio,
            initialAvatarUrl = resolvedChannel.avatarUrl,
            dialogTitle = "Edit channel & photo",
            onDismiss = { showEditDialog = false },
            onSave = onUpdateChannel,
        )
    }

    if (showInsightsDialog) {
        val longCount = remember(channelVideos) { channelVideos.count { it.parsedType != VideoType.SHORT } }
        val shortCount = remember(channelVideos) { channelVideos.count { it.parsedType == VideoType.SHORT } }
        AlertDialog(
            onDismissRequest = { showInsightsDialog = false },
            containerColor = YtSurface,
            title = { Text("Channel Insights", color = YtTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = resolvedChannel.name.ifBlank { "StreamTube Creator" },
                        color = YtTextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                    Text(
                        text = "Subscribers: ${EarningsCalculator.formatCompactCount(resolvedChannel.subscribersCount)}",
                        color = YtTextSecondary,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = "Videos: $longCount • Shorts: $shortCount • Posts: ${channelPosts.size}",
                        color = YtTextSecondary,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = "Views: ${EarningsCalculator.formatCompactCount(totalChannelViews)} • Likes: ${EarningsCalculator.formatCompactCount(totalChannelLikes)} • Shares: ${EarningsCalculator.formatCompactCount(totalChannelShares)}",
                        color = YtTextSecondary,
                        fontSize = 13.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showInsightsDialog = false }) {
                    Text("OK", color = YtTextPrimary, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    val listState = rememberLazyListState()
    val fastFling = rememberFastSmoothFlingBehavior()
    var showChannelMenu by remember { mutableStateOf(false) }
    val channelThumbGate = com.example.ui.components.rememberProgressiveThumbnailGate(
        listState = listState,
        totalItems = sortedVideos.size,
        headerItemsCount = 3,
        itemsPerRow = 2,
        initialBatchSize = 10,
        stepBatchSize = 10,
        batchIntervalMs = 280L,
    )
    PrefetchVideoThumbnailsEffect(
        listState = listState,
        videos = sortedVideos,
        thumbWidthPx = 426,
        thumbHeightPx = 240,
        prefetchAheadCount = 1,
        maxAllowedIndex = (channelThumbGate.revealedLimit - 1).coerceAtLeast(0),
        headerItemsCount = 3,
        itemsPerRow = 2,
    )

    LazyColumn(
        state = listState,
        flingBehavior = fastFling,
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        // Top App Bar matching reference (Back | Search | More)
        item(key = "channel_topbar", contentType = "channel_topbar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YtTextPrimary)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isOwnChannel && onOpenSettings != null) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("channel_settings_button"),
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = YtTextPrimary)
                        }
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search", tint = YtTextPrimary)
                    }
                    Box {
                        IconButton(onClick = { showChannelMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = YtTextPrimary)
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = showChannelMenu,
                            onDismissRequest = { showChannelMenu = false },
                            containerColor = YtSurface,
                        ) {
                            if (isOwnChannel && onOpenSettings != null) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text("Settings", color = YtTextPrimary) },
                                    onClick = {
                                        showChannelMenu = false
                                        onOpenSettings()
                                    },
                                )
                            }
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("Channel Insights", color = YtTextPrimary) },
                                onClick = {
                                    showChannelMenu = false
                                    showInsightsDialog = true
                                },
                            )
                            if (isOwnChannel) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text("Community Post", color = YtTextPrimary) },
                                    onClick = {
                                        showChannelMenu = false
                                        onCreatePostClick()
                                    },
                                )
                            }
                            if ((resolvedChannel.youtubeChannelId.isNotBlank() || resolvedChannel.youtubeChannelUrl.isNotBlank()) && onSyncChannelClick != null) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(if (isSyncingChannel) "Syncing..." else "Sync YouTube Videos", color = YtTextPrimary) },
                                    onClick = {
                                        showChannelMenu = false
                                        if (!isSyncingChannel) onSyncChannelClick(resolvedChannel)
                                    },
                                )
                            } else if (isOwnChannel && onConnectYouTubeChannelClick != null) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text("Connect YouTube Channel", color = YtTextPrimary) },
                                    onClick = {
                                        showChannelMenu = false
                                        onConnectYouTubeChannelClick()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Channel Header matching Screenshot 6
        item(key = "channel_header", contentType = "channel_header") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .let { mod ->
                                if (isOwnChannel) {
                                    mod.clickable { showEditDialog = true }
                                } else {
                                    mod
                                }
                            },
                    ) {
                        ChannelAvatar(
                            name = resolvedChannel.name.ifBlank { "Creator" },
                            avatarUrl = resolvedChannel.avatarUrl,
                            sizeDp = 72,
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = resolvedChannel.name.ifBlank { "StreamTube Creator" },
                            color = YtTextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = resolvedChannel.handle.ifBlank { "@creator" },
                            color = YtTextSecondary,
                            fontSize = 11.5.sp,
                        )
                        Text(
                            text = "${EarningsCalculator.formatCompactCount(resolvedChannel.subscribersCount)} subscribers • ${EarningsCalculator.formatCompactCount(totalChannelViews)} views • ${channelVideos.size} videos",
                            color = YtTextSecondary,
                            fontSize = 11.5.sp,
                        )
                        if (resolvedChannel.youtubeChannelId.isNotBlank() || resolvedChannel.youtubeChannelUrl.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                color = EarningsGreenBright.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text(
                                    text = "Auto-Synced YouTube Channel",
                                    color = EarningsGreenBright,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = resolvedChannel.bio.ifBlank { "Official SnackLink Creator Channel" },
                    color = YtTextSecondary,
                    fontSize = 13.sp,
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (isOwnChannel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = { showInsightsDialog = true },
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("channel_analytics_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.BarChart, contentDescription = null, tint = YtTextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Analytics", color = YtTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Surface(
                            onClick = { showEditDialog = true },
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("channel_edit_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null, tint = YtTextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit channel", color = YtTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
                // Subscribe button is never hidden; always show current state and count so any user can subscribe
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val effectiveSubCount = maxOf(resolvedChannel.subscribersCount, if (isSubscribed) 1L else 0L)
                    Surface(
                        onClick = { onToggleSubscribe(resolvedChannel) },
                        color = if (isSubscribed) YtSurfaceVariant else Color.White,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("channel_subscribe_button"),
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isSubscribed) {
                                    "Subscribed (${EarningsCalculator.formatCompactCount(effectiveSubCount)})"
                                } else {
                                    "Subscribe (${EarningsCalculator.formatCompactCount(effectiveSubCount)})"
                                },
                                color = if (isSubscribed) YtTextPrimary else Color.Black,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }
                    }
                    Surface(
                        onClick = { onBellClick(resolvedChannel) },
                        color = if (isSubscribed && isBellEnabled) YtRed.copy(alpha = 0.2f) else YtSurfaceVariant,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("channel_bell_button"),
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
                                    "Turn on Notifications"
                                },
                                tint = if (isSubscribed && isBellEnabled) Color.White else YtTextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        // Tabs: Videos | Shorts | Posts (Screenshot 6)
        item(key = "channel_tabs", contentType = "channel_tabs") {
            Spacer(modifier = Modifier.height(10.dp))
            val longCount = remember(channelVideos) { channelVideos.count { it.parsedType != VideoType.SHORT } }
            val shortCount = remember(channelVideos) { channelVideos.count { it.parsedType == VideoType.SHORT } }
            val tabLabels = remember(longCount, shortCount, channelPosts.size) {
                listOf(
                    if (longCount > 0) "Videos ($longCount)" else "Videos",
                    if (shortCount > 0) "Shorts ($shortCount)" else "Shorts",
                    if (channelPosts.isNotEmpty()) "Posts (${channelPosts.size})" else "Posts",
                )
            }
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = YtBackground,
                contentColor = YtTextPrimary,
                indicator = { tabPositions ->
                    if (selectedTab in tabPositions.indices) {
                        SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = YtTextPrimary,
                        )
                    }
                },
                divider = { HorizontalDivider(color = YtDivider) },
            ) {
                tabLabels.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = label,
                                color = if (selectedTab == idx) YtTextPrimary else YtTextSecondary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        },
                    )
                }
            }

            if (selectedTab != 2) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Latest", "Popular", "Oldest").forEach { sort ->
                        val selected = selectedSort == sort
                        Surface(
                            onClick = { selectedSort = sort },
                            color = if (selected) YtChipSelectedBg else YtSurfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = sort,
                                color = if (selected) YtChipSelectedText else YtTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        if (selectedTab == 2) {
            if (channelPosts.isEmpty()) {
                item {
                    Text(
                        text = "No community posts yet.",
                        color = YtTextSecondary,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                items(channelPosts, key = { it.id }) { post ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = YtSurface),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "${post.channelName} • ${formatRelativeTime(post.createdAt)}",
                                color = YtTextSecondary,
                                fontSize = 12.sp,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(text = post.content, color = YtTextPrimary, fontSize = 14.sp)
                            if (post.linkedYoutubeUrl.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                val openPostLink = onOpenInAppVideoUrl ?: onQuickWatchUrl
                                Surface(
                                    color = Color(0xFF14181F),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .let { mod ->
                                            if (openPostLink != null) {
                                                mod.clickable { openPostLink(post.linkedYoutubeUrl) }
                                            } else {
                                                mod
                                            }
                                        }
                                        .testTag("channel_post_video_link_${post.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = "Play linked video in app",
                                            tint = YtRed,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = post.linkedYoutubeUrl,
                                            color = Color(0xFF3EA6FF),
                                            fontSize = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (videoRows.isEmpty()) {
                item(key = "empty_channel_videos") {
                    val altShortsCount = if (selectedTab == 0) channelVideos.count { it.parsedType == VideoType.SHORT } else 0
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "No published ${if (selectedTab == 1) "Shorts" else "videos"} yet.",
                            color = YtTextSecondary,
                        )
                        if (altShortsCount > 0) {
                            TextButton(
                                onClick = { selectedTab = 1 },
                                contentPadding = PaddingValues(horizontal = 0.dp),
                            ) {
                                Text(
                                    text = "View $altShortsCount uploaded Shorts",
                                    color = Color(0xFF3EA6FF),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            } else {
                videoRows.forEachIndexed { rowIdx, row ->
                    item(
                        key = row.joinToString("_") { it.id },
                        contentType = "channel_video_row",
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEachIndexed { colIdx, video ->
                                val itemIdx = rowIdx * 2 + colIdx
                                val clickCb = remember(video, onVideoClick) { { onVideoClick(video) } }
                                val likeCb = remember(video, onLikeVideoClick) { { onLikeVideoClick(video) } }
                                val shareCb = remember(video, onShareVideoClick) { { onShareVideoClick(video) } }
                                val dlCb = remember(video, onDownloadVideoClick) {
                                    onDownloadVideoClick?.let { cb -> { cb(video) } }
                                }
                                val moreCb = remember(video, onMoreVideoClick) { { onMoreVideoClick(video) } }
                                val canLoad = channelThumbGate.canLoadThumbnail(itemIdx)
                                val settledCb = remember(itemIdx, channelThumbGate) {
                                    {
                                        val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                        val mappedLast = com.example.ui.components.computeMappedLastVideoIndex(
                                            lastLazyIndex = lastVis,
                                            headerItemsCount = 3,
                                            itemsPerRow = 2,
                                        )
                                        channelThumbGate.markSettled(itemIdx, mappedLast)
                                    }
                                }
                                ChannelVideoGridCard(
                                    video = video,
                                    isLiked = video.id in likedVideoIds,
                                    onClick = clickCb,
                                    onLikeClick = likeCb,
                                    onShareClick = shareCb,
                                    onDownloadClick = dlCb,
                                    onMoreClick = moreCb,
                                    onOpenSponsoredAd = onOpenSponsoredAd,
                                    loadThumbnail = canLoad,
                                    onThumbnailSettled = settledCb,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                    if (((rowIdx + 1) * 2) % AdScheduleController.INLINE_SCROLL_AD_INTERVAL == 0) {
                        item(key = "channel_scroll_ad_$rowIdx", contentType = "sponsored_feed_ad") {
                            SponsoredAdFeedCard(
                                creativeOffset = ((rowIdx + 1) * 2 / AdScheduleController.INLINE_SCROLL_AD_INTERVAL) - 1,
                                contextLabel = "Sponsored • Channel Feed",
                                onOpenSponsoredAd = onOpenSponsoredAd,
                            )
                        }
                    }
                }
            }
        }

        item(key = "channel_owner_bottom_ad_$selectedTab", contentType = "sponsored_feed_ad") {
            SponsoredAdFeedCard(
                creativeOffset = selectedTab,
                contextLabel = "Sponsored • Channel Ad",
                onOpenSponsoredAd = onOpenSponsoredAd,
            )
        }
    }
}

@Composable
private fun ChannelVideoGridCard(
    video: VideoPost,
    isLiked: Boolean,
    onClick: () -> Unit,
    onLikeClick: () -> Unit,
    onShareClick: () -> Unit,
    onDownloadClick: (() -> Unit)?,
    onMoreClick: () -> Unit,
    onOpenSponsoredAd: (() -> Unit)? = null,
    loadThumbnail: Boolean = true,
    onThumbnailSettled: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(YtSurfaceVariant),
        ) {
            LaunchedEffect(loadThumbnail, video.id, video.thumbnailUrl) {
                if (loadThumbnail && video.thumbnailUrl.isBlank()) {
                    onThumbnailSettled?.invoke()
                }
            }
            if (loadThumbnail && video.thumbnailUrl.isNotBlank()) {
                val gridThumbRequest = rememberOptimizedImageRequest(
                    data = video.thumbnailUrl,
                    widthPx = 426,
                    heightPx = 240,
                )
                AsyncImage(
                    model = gridThumbRequest,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    onSuccess = { onThumbnailSettled?.invoke() },
                    onError = { onThumbnailSettled?.invoke() },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1C22)),
                )
            }
            val isLive = video.parsedType == VideoType.LIVE || video.durationText.equals("LIVE", ignoreCase = true)
            if (isLive || video.durationText.isNotBlank()) {
                Surface(
                    color = if (isLive) YtRed else Color.Black.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                ) {
                    Text(
                        text = if (isLive) "● LIVE" else video.durationText,
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    color = YtTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = YtTextSecondary, modifier = Modifier.size(13.dp))
                    Text(
                        text = "${EarningsCalculator.formatCompactCount(video.viewsCount)} views",
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                    )
                    Text(
                        text = formatRelativeTime(video.createdAt),
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onLikeClick)
                            .testTag("channel_like_button_${video.id}"),
                    ) {
                        Surface(
                            color = if (isLiked) YtRed.copy(alpha = 0.2f) else YtSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ThumbUp,
                                    contentDescription = "Like video",
                                    tint = if (isLiked) YtRed else YtTextSecondary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = EarningsCalculator.formatCompactCount(video.likesCount),
                                    color = if (isLiked) Color.White else YtTextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onShareClick)
                            .testTag("channel_share_button_${video.id}"),
                    ) {
                        Surface(
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "Share video",
                                    tint = YtTextSecondary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = EarningsCalculator.formatCompactCount(video.sharesCount),
                                    color = YtTextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    if (onDownloadClick != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onDownloadClick)
                                .testTag("channel_download_button_${video.id}"),
                        ) {
                            Surface(
                                color = YtSurfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = "Download video",
                                        tint = YtTextPrimary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = null, tint = YtTextSecondary, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = EarningsCalculator.formatCompactCount(video.commentsCount),
                            color = YtTextSecondary,
                            fontSize = 10.5.sp,
                        )
                    }
                }
            }
            IconButton(onClick = onMoreClick, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = YtTextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

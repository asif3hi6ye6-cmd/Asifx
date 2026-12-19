package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.ChannelProfile
import com.example.data.model.LibraryEntryType
import com.example.data.model.UserLibraryEntry
import com.example.data.model.UserProfile
import com.example.data.model.VideoPost
import com.example.data.offline.DownloadQuality
import com.example.data.offline.DownloadedVideoItem
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.rememberFastSmoothFlingBehavior
import com.example.ui.components.rememberOptimizedImageRequest
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.example.ui.viewmodel.PlaylistFilter

@Composable
fun YouScreen(
    currentUserId: String,
    userProfile: UserProfile?,
    videos: List<VideoPost>,
    libraryEntries: List<UserLibraryEntry>,
    downloadedItems: List<DownloadedVideoItem>,
    onViewChannelClick: () -> Unit,
    onOpenWalletClick: () -> Unit = {},
    onSubmitLinkClick: () -> Unit = onOpenWalletClick,
    onSwitchAccountClick: () -> Unit,
    onOpenPlaylist: (PlaylistFilter) -> Unit,
    onHistoryVideoClick: (VideoPost) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    isSignedIn: Boolean = true,
    effectiveOwnerId: String = currentUserId,
    @Suppress("UNUSED_PARAMETER") myFollowersCount: Long = 0L,
    @Suppress("UNUSED_PARAMETER") onSignUpToEarnClick: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onQuickDownloadUrl: ((String) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onQuickDownloadWithQuality: ((String, DownloadQuality) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onQuickDownloadOptionsUrl: ((String) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onQuickWatchUrl: ((String) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onOpenWebsiteSetup: ((String) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onOpenSponsoredAd: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") linkedYouTubeChannels: List<ChannelProfile> = emptyList(),
    @Suppress("UNUSED_PARAMETER") onOpenChannelClick: ((String) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onSyncYouTubeChannelClick: ((ChannelProfile) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onConnectYouTubeChannelClick: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") isSyncingChannel: Boolean = false,
    onEditProfile: ((name: String, handle: String, bio: String, avatarUrl: String?, onDone: () -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val displayName = userProfile?.displayName?.ifBlank {
        if (isSignedIn) "StreamTube Creator" else "StreamTube Guest"
    } ?: if (isSignedIn) "StreamTube Creator" else "StreamTube Guest"
    val handle = userProfile?.handle?.ifBlank {
        if (isSignedIn) "@creator" else "@guest"
    } ?: if (isSignedIn) "@creator" else "@guest"
    val bio = userProfile?.bio.orEmpty()
    val avatarUrl = userProfile?.photoUrl.orEmpty()
    var showEditProfileDialog by remember { mutableStateOf(false) }

    val resolvedOwnerKey = effectiveOwnerId.ifBlank { currentUserId }
    if (showEditProfileDialog && onEditProfile != null) {
        com.example.ui.components.EditProfileAndPhotoDialog(
            ownerKey = resolvedOwnerKey.ifBlank { com.example.data.offline.LinkedChannelLocalStore.GUEST_OWNER_ID },
            initialName = displayName,
            initialHandle = handle,
            initialBio = bio,
            initialAvatarUrl = avatarUrl,
            dialogTitle = "Edit profile & photo",
            onDismiss = { showEditProfileDialog = false },
            onSave = onEditProfile,
        )
    }

    val historyEntries = remember(libraryEntries) {
        libraryEntries.filter { it.parsedType == LibraryEntryType.HISTORY }.distinctBy { it.id }
    }
    val likedEntries = remember(libraryEntries) {
        libraryEntries.filter { it.parsedType == LibraryEntryType.LIKED }.distinctBy { it.targetId }
    }
    val subscribedEntries = remember(libraryEntries) {
        libraryEntries.filter { it.parsedType == LibraryEntryType.SUBSCRIPTION }.distinctBy { it.targetId }
    }
    val watchLaterEntries = remember(libraryEntries) {
        libraryEntries.filter { it.parsedType == LibraryEntryType.WATCH_LATER }.distinctBy { it.targetId }
    }
    val savedEntries = remember(libraryEntries) {
        libraryEntries.filter { it.parsedType == LibraryEntryType.SAVED }.distinctBy { it.targetId }
    }
    val myVideos = remember(videos, resolvedOwnerKey, currentUserId) {
        if (resolvedOwnerKey.isBlank() && currentUserId.isBlank()) {
            emptyList()
        } else {
            videos.filter { v ->
                (resolvedOwnerKey.isNotBlank() && (v.ownerId == resolvedOwnerKey || v.channelId == resolvedOwnerKey)) ||
                    (currentUserId.isNotBlank() && (v.ownerId == currentUserId || v.channelId == currentUserId))
            }.distinctBy { it.id }
        }
    }
    val videoById = remember(videos) {
        videos.associateBy { it.id }
    }

    val listState = rememberLazyListState()
    val fastFling = rememberFastSmoothFlingBehavior()

    LazyColumn(
        state = listState,
        flingBehavior = fastFling,
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        // Clean Top Bar matching reference ("Accounts v" | Notifications | Search | Settings)
        item(key = "you_topbar", contentType = "you_topbar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    onClick = onSwitchAccountClick,
                    color = YtSurfaceVariant,
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Accounts",
                            color = YtTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = YtTextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenNotifications) {
                        Icon(Icons.Filled.Notifications, contentDescription = "Notifications", tint = YtTextPrimary)
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search", tint = YtTextPrimary)
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("you_settings_button")) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = YtTextPrimary)
                    }
                }
            }
        }

        // Clean User Header + 2-Pill Row matching reference screenshot
        item(key = "you_profile_header", contentType = "you_profile_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .let { mod ->
                            if (onEditProfile != null) {
                                mod.clickable { showEditProfileDialog = true }
                            } else {
                                mod
                            }
                        }
                        .testTag("you_avatar_button"),
                ) {
                    ChannelAvatar(name = displayName, avatarUrl = avatarUrl, sizeDp = 68)
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        color = YtTextPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = handle,
                        color = YtTextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onEditProfile != null) {
                    IconButton(
                        onClick = { showEditProfileDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("you_edit_profile_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Edit Name & Photo",
                            tint = YtTextPrimary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = onViewChannelClick,
                    color = YtSurfaceVariant,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("you_view_channel_button"),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp)) {
                        Text(
                            text = if (isSignedIn) "View channel" else "Create channel",
                            color = YtTextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
                Surface(
                    onClick = onSubmitLinkClick,
                    color = YtSurfaceVariant,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("you_submit_link_button"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = "Submit Link",
                            tint = com.example.ui.theme.YtTextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Submit Link",
                            color = YtTextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // History Section
        item(key = "you_history_section", contentType = "you_history_section") {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenPlaylist(PlaylistFilter.HISTORY) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "History",
                    color = YtTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "All History",
                    tint = YtTextPrimary,
                )
            }

            if (historyEntries.isEmpty()) {
                Text(
                    text = "Videos you watch will appear here.",
                    color = YtTextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            } else {
                LazyRow(
                    flingBehavior = fastFling,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(historyEntries.take(10), key = { it.id }, contentType = { "history_thumb" }) { entry ->
                        val matchedVideo = videoById[entry.targetId]
                        val historyClick = remember(matchedVideo, entry, onHistoryVideoClick) {
                            {
                                val fallback = matchedVideo ?: VideoPost(
                                    id = entry.targetId,
                                    title = entry.title.ifBlank { "Watched Video" },
                                    channelName = entry.subtitle.ifBlank { "Creator" },
                                    thumbnailUrl = entry.thumbnailUrl,
                                )
                                onHistoryVideoClick(fallback)
                            }
                        }
                        val historyThumbReq = rememberOptimizedImageRequest(
                            data = entry.thumbnailUrl,
                            widthPx = 426,
                            heightPx = 240,
                        )
                        Column(
                            modifier = Modifier
                                .width(156.dp)
                                .clickable(onClick = historyClick),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(YtSurfaceVariant),
                            ) {
                                AsyncImage(
                                    model = historyThumbReq,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = entry.title,
                                color = YtTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = entry.subtitle,
                                color = YtTextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Clean Library Section matching reference + Subscribed channels & Liked videos always shown
        item(key = "you_library_section", contentType = "you_library_section") {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Library",
                color = YtTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LibraryRowCard(
                icon = Icons.Filled.ThumbUp,
                title = "Liked videos",
                subtitle = "${likedEntries.size} videos • Private",
                thumbnailUrl = likedEntries.firstOrNull()?.thumbnailUrl.orEmpty(),
                onClick = { onOpenPlaylist(PlaylistFilter.LIKED) },
                modifier = Modifier.testTag("you_liked_videos_row"),
            )
            LibraryRowCard(
                icon = Icons.Filled.Subscriptions,
                title = "Subscribed channels",
                subtitle = "${subscribedEntries.size} subscribed",
                thumbnailUrl = subscribedEntries.firstOrNull()?.thumbnailUrl.orEmpty(),
                onClick = { onOpenPlaylist(PlaylistFilter.SUBSCRIPTIONS) },
                modifier = Modifier.testTag("you_subscribed_channels_row"),
            )
            LibraryRowCard(
                icon = Icons.Filled.WatchLater,
                title = "Watch later",
                subtitle = "${watchLaterEntries.size} videos • Private",
                thumbnailUrl = watchLaterEntries.firstOrNull()?.thumbnailUrl.orEmpty(),
                onClick = { onOpenPlaylist(PlaylistFilter.WATCH_LATER) },
            )
            LibraryRowCard(
                icon = Icons.Filled.PlayArrow,
                title = "Your videos",
                subtitle = "${myVideos.size} videos",
                thumbnailUrl = myVideos.firstOrNull()?.thumbnailUrl.orEmpty(),
                onClick = { onOpenPlaylist(PlaylistFilter.YOUR_VIDEOS) },
            )
            val downloadsCount = maxOf(downloadedItems.size, savedEntries.size)
            val downloadsThumb = remember(downloadedItems, savedEntries) {
                downloadedItems.firstOrNull()?.takeIf { it.hasLocalThumbFile }?.localThumbPath
                    ?: savedEntries.firstOrNull()?.thumbnailUrl.orEmpty()
            }
            LibraryRowCard(
                icon = Icons.Filled.Download,
                title = "Downloads",
                subtitle = "$downloadsCount saved",
                thumbnailUrl = downloadsThumb,
                onClick = { onOpenPlaylist(PlaylistFilter.SAVED) },
                modifier = Modifier.testTag("you_all_downloads_folder"),
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        item(key = "you_bottom_owner_ad", contentType = "sponsored_feed_ad") {
            com.example.ui.components.SponsoredAdFeedCard(
                creativeOffset = 2,
                contextLabel = "Sponsored • Feed Ad",
                onOpenSponsoredAd = onOpenSponsoredAd,
            )
        }
    }
}

@Composable
private fun LibraryRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    thumbnailUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = YtTextPrimary,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(108.dp)
                .height(62.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(YtSurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnailUrl.isNotBlank()) {
                val libraryThumbReq = rememberOptimizedImageRequest(
                    data = thumbnailUrl,
                    widthPx = 320,
                    heightPx = 180,
                )
                AsyncImage(
                    model = libraryThumbReq,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f)),
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = YtTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = YtTextSecondary,
                fontSize = 12.sp,
            )
        }
    }
}

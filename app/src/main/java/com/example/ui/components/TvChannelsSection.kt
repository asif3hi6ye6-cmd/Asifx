package com.example.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.ChannelProfile
import com.example.data.model.EarningsCalculator
import com.example.data.model.VideoPost
import com.example.data.offline.DownloadedVideoItem
import com.example.data.tv.ChannelStreamHealth
import com.example.data.tv.TvChannelItem
import com.example.data.tv.TvCountry
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtChipSelectedBg
import com.example.ui.theme.YtChipSelectedText
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary

private fun looksLikeYouTubeChannelLink(raw: String): Boolean {
    val clean = raw.trim()
    if (clean.isBlank()) return false
    if (clean.startsWith("@") && !clean.contains(" ")) return true
    val lower = clean.lowercase()
    return (lower.contains("youtube.com/") || lower.contains("youtu.be/")) &&
        (
            lower.contains("/@") ||
                lower.contains("/channel/") ||
                lower.contains("/c/") ||
                lower.contains("/user/")
            )
}

private fun looksLikeYouTubeVideoOrShort(raw: String): Boolean {
    val lower = raw.trim().lowercase()
    if (lower.isBlank()) return false
    return lower.contains("youtu.be/") ||
        lower.contains("youtube.com/watch") ||
        lower.contains("youtube.com/shorts/") ||
        lower.contains("youtube.com/live/") ||
        lower.contains("youtube.com/playlist")
}

/**
 * Lightweight, zero-ExoPlayer YouTube Link Channels & Downloads hub.
 * Replaces legacy broken built-in IPTV channels so SnackLink runs smoothly even on low-RAM phones.
 */
@Composable
fun LiveTvTabHubContent(
    @Suppress("UNUSED_PARAMETER") iptvChannels: List<TvChannelItem> = emptyList(),
    @Suppress("UNUSED_PARAMETER") isLoadingPlaylist: Boolean = false,
    @Suppress("UNUSED_PARAMETER") playlistError: String? = null,
    @Suppress("UNUSED_PARAMETER") onRefreshPlaylist: () -> Unit = {},
    customLinks: List<TvChannelItem> = emptyList(),
    @Suppress("UNUSED_PARAMETER") hasDataConnection: Boolean = true,
    isOnline: Boolean = true,
    onWatchChannel: (TvChannelItem) -> Unit = {},
    onAddCustomLinks: (rawInput: String, optionalName: String, country: TvCountry) -> Int = { _, _, _ -> 0 },
    onRemoveCustomLink: (String) -> Unit = {},
    onRetryConnectivity: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") isAdOverlayVisible: Boolean = false,
    @Suppress("UNUSED_PARAMETER") isViewportActive: Boolean = true,
    @Suppress("UNUSED_PARAMETER") onOpenSponsoredAd: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onTriggerLiveTvAd: ((activeWatchSeconds: Long, slotIndex: Int, sessionKey: String) -> Unit)? = null,
    onSwitchToFollowing: (() -> Unit)? = null,
    onCloseOverlay: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") channelHealthMap: Map<String, ChannelStreamHealth> = emptyMap(),
    @Suppress("UNUSED_PARAMETER") workingUrlSlotMap: Map<String, Int> = emptyMap(),
    @Suppress("UNUSED_PARAMETER") isCheckingChannels: Boolean = false,
    @Suppress("UNUSED_PARAMETER") onCheckAllChannels: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onChannelHealthUpdated: (String, ChannelStreamHealth) -> Unit = { _, _ -> },
    @Suppress("UNUSED_PARAMETER") onDeleteChannel: ((TvChannelItem) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onOpenTutorial: (() -> Unit)? = null,
    channels: List<ChannelProfile> = emptyList(),
    videos: List<VideoPost> = emptyList(),
    downloadedItems: List<DownloadedVideoItem> = emptyList(),
    isSyncingChannel: Boolean = false,
    onLinkYouTubeChannel: ((channelUrlOrHandle: String) -> Unit)? = null,
    onOpenChannel: ((String) -> Unit)? = null,
    onSyncChannel: ((ChannelProfile) -> Unit)? = null,
    onVideoClick: ((VideoPost) -> Unit)? = null,
    onOpenInAppVideoUrl: ((String) -> Unit)? = null,
    onDownloadsFolderClick: (() -> Unit)? = null,
    onPlayDownloadedOffline: ((DownloadedVideoItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    var linkInput by remember { mutableStateOf("") }
    var optionalNameInput by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val channelVideoMap = remember(videos) {
        val map = LinkedHashMap<String, MutableList<VideoPost>>()
        videos.forEach { video ->
            if (video.channelId.isNotBlank()) {
                map.getOrPut(video.channelId) { mutableListOf() }.add(video)
            }
            if (video.ownerId.isNotBlank() && video.ownerId != video.channelId) {
                map.getOrPut(video.ownerId) { mutableListOf() }.add(video)
            }
        }
        map
    }

    val displayedChannels = remember(channels, channelVideoMap) {
        channels
            .filter { ch ->
                ch.youtubeChannelId.isNotBlank() ||
                    ch.youtubeChannelUrl.isNotBlank() ||
                    channelVideoMap[ch.id].orEmpty().isNotEmpty()
            }
            .distinctBy { it.id }
            .sortedByDescending { ch ->
                maxOf(ch.videosCount.toInt(), channelVideoMap[ch.id].orEmpty().size)
            }
    }

    val localOfflineItems = remember(downloadedItems) {
        downloadedItems.filter { it.hasLocalVideoFile }
    }

    val handleAddOrOpen = {
        val clean = linkInput.trim()
        if (clean.isBlank()) {
            statusMessage = "Paste a YouTube channel, @handle, or video link first."
        } else {
            focusManager.clearFocus()
            when {
                looksLikeYouTubeChannelLink(clean) && onLinkYouTubeChannel != null -> {
                    statusMessage = "Importing YouTube channel & its videos..."
                    onLinkYouTubeChannel(clean)
                    linkInput = ""
                    optionalNameInput = ""
                }
                looksLikeYouTubeVideoOrShort(clean) -> {
                    val saved = onAddCustomLinks(clean, optionalNameInput.trim(), TvCountry.PAKISTAN)
                    statusMessage = if (saved > 0) {
                        "Saved to Your Links! Opening video..."
                    } else {
                        "Opening video inside SnackLink..."
                    }
                    linkInput = ""
                    optionalNameInput = ""
                    onOpenInAppVideoUrl?.invoke(clean)
                }
                clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true) -> {
                    val saved = onAddCustomLinks(clean, optionalNameInput.trim(), TvCountry.PAKISTAN)
                    statusMessage = if (saved > 0) {
                        "Link saved successfully!"
                    } else {
                        "Could not save link. Check URL format."
                    }
                    if (saved > 0) {
                        linkInput = ""
                        optionalNameInput = ""
                    }
                }
                else -> {
                    val handleCandidate = if (clean.startsWith("@")) clean else "@${clean.replace(" ", "")}"
                    if (onLinkYouTubeChannel != null) {
                        statusMessage = "Searching channel $handleCandidate..."
                        onLinkYouTubeChannel(handleCandidate)
                        linkInput = ""
                        optionalNameInput = ""
                    } else {
                        statusMessage = "Paste a valid YouTube link or @handle."
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
    ) {
        // Clean header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 30.dp, height = 22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(YtRed),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "SnackLink",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "YouTube Channels",
                        color = YtTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Paste link • All videos & Downloads",
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }
            if (onCloseOverlay != null) {
                IconButton(
                    onClick = onCloseOverlay,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = YtTextPrimary,
                    )
                }
            }
        }

        // Mode switcher matching existing SubscriptionsScreen pill style
        if (onSwitchToFollowing != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    onClick = {},
                    color = YtChipSelectedBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("channels_mode_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VideoLibrary,
                            contentDescription = null,
                            tint = YtChipSelectedText,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Channels",
                            color = YtChipSelectedText,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    onClick = onSwitchToFollowing,
                    color = YtSurfaceVariant,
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
                            tint = YtTextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Subscriptions",
                            color = YtTextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!isOnline) {
                item(key = "offline_banner") {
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
                                contentDescription = "Offline",
                                tint = Color(0xFFFFB300),
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Offline mode • Play your saved Downloads below",
                                color = YtTextPrimary,
                                fontSize = 12.5.sp,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onRetryConnectivity,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Retry",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            // 1. Add YouTube Channel / Link card
            item(key = "add_youtube_channel_card") {
                Surface(
                    color = YtSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, YtSurfaceVariant, RoundedCornerShape(16.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(YtRed.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddLink,
                                    contentDescription = null,
                                    tint = YtRed,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Paste YouTube Link to Create Channel",
                                    color = YtTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Channel URL or @handle imports all its videos here",
                                    color = YtTextSecondary,
                                    fontSize = 11.5.sp,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = linkInput,
                            onValueChange = {
                                linkInput = it
                                statusMessage = null
                            },
                            placeholder = {
                                Text(
                                    "https://youtube.com/@channel or video link",
                                    color = YtTextSecondary,
                                    fontSize = 13.sp,
                                )
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = YtTextPrimary,
                                unfocusedTextColor = YtTextPrimary,
                                focusedBorderColor = YtRed,
                                unfocusedBorderColor = YtSurfaceVariant,
                                focusedContainerColor = YtBackground,
                                unfocusedContainerColor = YtBackground,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("yt_channel_link_input"),
                        )

                        if (linkInput.isNotBlank() && !looksLikeYouTubeChannelLink(linkInput)) {
                            OutlinedTextField(
                                value = optionalNameInput,
                                onValueChange = { optionalNameInput = it },
                                placeholder = {
                                    Text("Optional label / name", color = YtTextSecondary, fontSize = 13.sp)
                                },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = YtTextPrimary,
                                    unfocusedTextColor = YtTextPrimary,
                                    focusedBorderColor = YtRed,
                                    unfocusedBorderColor = YtSurfaceVariant,
                                    focusedContainerColor = YtBackground,
                                    unfocusedContainerColor = YtBackground,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { handleAddOrOpen() },
                                enabled = !isSyncingChannel,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YtRed,
                                    contentColor = Color.White,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("add_yt_channel_submit_button"),
                            ) {
                                if (isSyncingChannel) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Adding...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.LiveTv,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (looksLikeYouTubeVideoOrShort(linkInput)) "Save & Play" else "Add Channel",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                            if (onDownloadsFolderClick != null) {
                                OutlinedButton(
                                    onClick = onDownloadsFolderClick,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("channels_open_downloads_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FolderOpen,
                                        contentDescription = "Downloads Folder",
                                        tint = EarningsGreenBright,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Downloads",
                                        color = YtTextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        statusMessage?.let { msg ->
                            Text(
                                text = msg,
                                color = EarningsGreenBright,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // 2. Your YouTube Channels & Videos
            item(key = "linked_channels_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Your YouTube Channels (${displayedChannels.size})",
                        color = YtTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (displayedChannels.isEmpty()) {
                item(key = "empty_channels_hint") {
                    Surface(
                        color = YtSurface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VideoLibrary,
                                contentDescription = null,
                                tint = YtTextSecondary,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = "No YouTube channels linked yet",
                                color = YtTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Paste any YouTube channel link above to create your channel and load all its videos automatically.",
                                color = YtTextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = displayedChannels,
                    key = { "yt_ch_${it.id}" },
                ) { ch ->
                    val chVideos = channelVideoMap[ch.id].orEmpty().distinctBy { it.id }
                    LinkedChannelWithVideosCard(
                        channel = ch,
                        videos = chVideos,
                        isSyncing = isSyncingChannel,
                        onOpenChannel = { onOpenChannel?.invoke(ch.id) },
                        onSyncChannel = { onSyncChannel?.invoke(ch) },
                        onVideoClick = { video -> onVideoClick?.invoke(video) },
                    )
                }
            }

            // 3. Saved Custom Links (only links manually added by the user)
            if (customLinks.isNotEmpty()) {
                item(key = "saved_links_header") {
                    Text(
                        text = "Saved Links (${customLinks.size})",
                        color = YtTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                items(
                    items = customLinks,
                    key = { "saved_link_${it.id}" },
                ) { item ->
                    Surface(
                        color = YtSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (looksLikeYouTubeVideoOrShort(item.primaryStreamUrl) && onOpenInAppVideoUrl != null) {
                                    onOpenInAppVideoUrl(item.primaryStreamUrl)
                                } else {
                                    onWatchChannel(item)
                                }
                            }
                            .testTag("saved_channel_link_${item.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(item.accentHex)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play link",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    color = YtTextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.primaryStreamUrl,
                                    color = YtTextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { onRemoveCustomLink(item.id) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("remove_saved_link_${item.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete link",
                                    tint = YtTextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 4. Downloads Folder Section right inside this tab
            item(key = "downloads_folder_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DownloadDone,
                            contentDescription = null,
                            tint = EarningsGreenBright,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Downloads Folder (${localOfflineItems.size})",
                            color = YtTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (onDownloadsFolderClick != null) {
                        Surface(
                            onClick = onDownloadsFolderClick,
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Open All",
                                    color = YtTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = YtTextPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (localOfflineItems.isEmpty()) {
                item(key = "empty_downloads_folder_card") {
                    Surface(
                        color = YtSurface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = onDownloadsFolderClick != null) {
                                onDownloadsFolderClick?.invoke()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = EarningsGreenBright,
                                modifier = Modifier.size(26.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Your Downloads Folder is ready",
                                    color = YtTextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Downloaded videos appear here so you can watch offline anytime.",
                                    color = YtTextSecondary,
                                    fontSize = 11.5.sp,
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = localOfflineItems.take(8),
                    key = { "offline_dl_${it.videoId}" },
                ) { saved ->
                    Surface(
                        color = YtSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (onPlayDownloadedOffline != null) {
                                    onPlayDownloadedOffline(saved)
                                } else {
                                    onDownloadsFolderClick?.invoke()
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(96.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(YtSurfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (saved.youtubeVideoId.isNotBlank()) {
                                    AsyncImage(
                                        model = "https://img.youtube.com/vi/${saved.youtubeVideoId}/hqdefault.jpg",
                                        contentDescription = saved.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Offline video",
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = saved.title,
                                    color = YtTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${saved.channelName.ifBlank { "Offline" }} • ${saved.durationText.ifBlank { "Saved" }}",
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

            item(key = "channels_bottom_spacer") {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
}

@Composable
private fun LinkedChannelWithVideosCard(
    channel: ChannelProfile,
    videos: List<VideoPost>,
    isSyncing: Boolean,
    onOpenChannel: () -> Unit,
    onSyncChannel: () -> Unit,
    onVideoClick: (VideoPost) -> Unit,
) {
    Surface(
        color = YtSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, YtSurfaceVariant, RoundedCornerShape(14.dp)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenChannel),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChannelAvatar(
                    name = channel.name,
                    avatarUrl = channel.avatarUrl,
                    sizeDp = 44,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        color = YtTextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${EarningsCalculator.formatCompactCount(channel.subscribersCount)} subscribers • ${videos.size} videos",
                        color = YtTextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (channel.youtubeChannelUrl.isNotBlank() || channel.youtubeChannelId.isNotBlank()) {
                    IconButton(
                        onClick = onSyncChannel,
                        enabled = !isSyncing,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = "Sync channel videos",
                            tint = EarningsGreenBright,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Surface(
                    onClick = onOpenChannel,
                    color = YtSurfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Open",
                            color = YtTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (videos.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = videos.take(8),
                        key = { "ch_${channel.id}_vid_${it.id}" },
                    ) { video ->
                        Column(
                            modifier = Modifier
                                .width(150.dp)
                                .clickable { onVideoClick(video) },
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(YtSurfaceVariant),
                            ) {
                                if (video.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = video.thumbnailUrl,
                                        contentDescription = video.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                if (video.durationText.isNotBlank()) {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.8f),
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp),
                                    ) {
                                        Text(
                                            text = video.durationText,
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = video.title,
                                color = YtTextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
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
    channels: List<ChannelProfile> = emptyList(),
    videos: List<VideoPost> = emptyList(),
    downloadedItems: List<DownloadedVideoItem> = emptyList(),
    isSyncingChannel: Boolean = false,
    onLinkYouTubeChannel: ((channelUrlOrHandle: String) -> Unit)? = null,
    onOpenChannel: ((String) -> Unit)? = null,
    onSyncChannel: ((ChannelProfile) -> Unit)? = null,
    onVideoClick: ((VideoPost) -> Unit)? = null,
    onOpenInAppVideoUrl: ((String) -> Unit)? = null,
    onDownloadsFolderClick: (() -> Unit)? = null,
    onPlayDownloadedOffline: ((DownloadedVideoItem) -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LiveTvTabHubContent(
            iptvChannels = iptvChannels,
            isLoadingPlaylist = isLoadingPlaylist,
            playlistError = playlistError,
            onRefreshPlaylist = onRefreshPlaylist,
            customLinks = customLinks,
            hasDataConnection = hasDataConnection,
            isOnline = isOnline,
            onWatchChannel = {
                onDismiss()
                onWatchChannel(it)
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
            channels = channels,
            videos = videos,
            downloadedItems = downloadedItems,
            isSyncingChannel = isSyncingChannel,
            onLinkYouTubeChannel = onLinkYouTubeChannel,
            onOpenChannel = { chId ->
                onDismiss()
                onOpenChannel?.invoke(chId)
            },
            onSyncChannel = onSyncChannel,
            onVideoClick = { video ->
                onDismiss()
                onVideoClick?.invoke(video)
            },
            onOpenInAppVideoUrl = { url ->
                onDismiss()
                onOpenInAppVideoUrl?.invoke(url)
            },
            onDownloadsFolderClick = {
                onDismiss()
                onDownloadsFolderClick?.invoke()
            },
            onPlayDownloadedOffline = { item ->
                onDismiss()
                onPlayDownloadedOffline?.invoke(item)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

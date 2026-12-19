package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.StreamTubeApplication
import com.example.data.model.VideoComment
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.model.YouTubeLinkParser
import com.example.data.network.YouTubeMetadataFetcher
import com.example.data.network.YouTubeVideoMetadata
import com.example.data.offline.DownloadQuality
import com.example.data.offline.DownloadedVideoItem
import com.example.data.offline.MediaDownloadProbeResult
import com.example.data.offline.OfflineDownloadManager
import com.example.data.offline.ProbedQualityOption
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.TaraGold
import com.example.ui.theme.YtBlueAccent
import com.example.ui.theme.YtDivider
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.example.ui.viewmodel.MainTab
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun YouTubeTopBar(
    unreadCount: Int,
    onNotificationsClick: () -> Unit,
    onSearchClick: () -> Unit,
    activeDownloadsCount: Int = 0,
    onDownloadsClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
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
                    contentDescription = "StreamTube",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "StreamTube",
                color = YtTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onDownloadsClick != null) {
                IconButton(
                    onClick = onDownloadsClick,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("top_downloads_button"),
                ) {
                    Box {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = "Downloads Folder",
                            tint = if (activeDownloadsCount > 0) YtBlueAccent else YtTextPrimary,
                        )
                        if (activeDownloadsCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(YtRed)
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = if (activeDownloadsCount > 9) "9+" else activeDownloadsCount.toString(),
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = onNotificationsClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("notifications_button"),
            ) {
                Box {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = "Notifications",
                        tint = YtTextPrimary,
                    )
                    if (unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(RoundedCornerShape(8.dp))
                                .background(YtRed)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = if (unreadCount > 9) "9+" else unreadCount.toString(),
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onSearchClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("search_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Search",
                    tint = YtTextPrimary,
                )
            }
        }
    }
}

@Composable
fun StreamTubeBottomBar(
    currentTab: MainTab,
    userAvatarUrl: String,
    userName: String,
    onTabSelected: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color(0xFF0F0F0F),
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(58.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceAround,
                ) {
                BottomNavItem(
                    label = "Home",
                    icon = if (currentTab == MainTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                    selected = currentTab == MainTab.HOME,
                    onClick = { onTabSelected(MainTab.HOME) },
                    modifier = Modifier.weight(1f).testTag("nav_home"),
                )
                BottomNavItem(
                    label = "Shorts",
                    icon = if (currentTab == MainTab.SHORTS) Icons.Filled.Whatshot else Icons.Outlined.Whatshot,
                    selected = currentTab == MainTab.SHORTS,
                    onClick = { onTabSelected(MainTab.SHORTS) },
                    modifier = Modifier.weight(1f).testTag("nav_shorts"),
                )
                // Center + Publish YouTube link button matching screenshot
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clickable { onTabSelected(MainTab.PUBLISH) }
                        .testTag("nav_publish"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(YtSurfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Publish YouTube Link",
                            tint = YtTextPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clickable { onTabSelected(MainTab.LIVE_TV) }
                        .testTag("nav_live_tv"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    LiveTvBrandIcon(
                        selected = currentTab == MainTab.LIVE_TV,
                        size = 23.dp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Live TV",
                        color = if (currentTab == MainTab.LIVE_TV) YtTextPrimary else YtTextSecondary,
                        fontSize = 10.sp,
                        fontWeight = if (currentTab == MainTab.LIVE_TV) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
                BottomNavItem(
                    label = "You",
                    icon = if (currentTab == MainTab.YOU) Icons.Filled.Person else Icons.Outlined.Person,
                    selected = currentTab == MainTab.YOU,
                    onClick = { onTabSelected(MainTab.YOU) },
                    modifier = Modifier.weight(1f).testTag("nav_you"),
                )
                }
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) YtTextPrimary else YtTextSecondary,
            modifier = Modifier.size(23.dp),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) YtTextPrimary else YtTextSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
fun StreamTubeNavRail(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationRail(
        containerColor = Color(0xFF0F0F0F),
        contentColor = YtTextPrimary,
        windowInsets = WindowInsets(0),
        modifier = modifier,
    ) {
        NavigationRailItem(
            selected = currentTab == MainTab.HOME,
            onClick = { onTabSelected(MainTab.HOME) },
            icon = { Icon(Icons.Filled.Home, contentDescription = "Home") },
            label = { Text("Home", fontSize = 11.sp) },
        )
        NavigationRailItem(
            selected = currentTab == MainTab.SHORTS,
            onClick = { onTabSelected(MainTab.SHORTS) },
            icon = { Icon(Icons.Filled.Whatshot, contentDescription = "Shorts") },
            label = { Text("Shorts", fontSize = 11.sp) },
        )
        NavigationRailItem(
            selected = currentTab == MainTab.PUBLISH,
            onClick = { onTabSelected(MainTab.PUBLISH) },
            icon = { Icon(Icons.Filled.Add, contentDescription = "Publish") },
            label = { Text("Publish", fontSize = 11.sp) },
        )
        NavigationRailItem(
            selected = currentTab == MainTab.LIVE_TV,
            onClick = { onTabSelected(MainTab.LIVE_TV) },
            icon = {
                LiveTvBrandIcon(
                    selected = currentTab == MainTab.LIVE_TV,
                    size = 22.dp,
                )
            },
            label = { Text("Live TV", fontSize = 11.sp) },
        )
        NavigationRailItem(
            selected = currentTab == MainTab.YOU,
            onClick = { onTabSelected(MainTab.YOU) },
            icon = { Icon(Icons.Filled.Person, contentDescription = "You") },
            label = { Text("You", fontSize = 11.sp) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsSheet(
    video: VideoPost,
    isOwner: Boolean,
    isWatchLater: Boolean,
    isSaved: Boolean,
    onDismiss: () -> Unit,
    onSaveWatchLater: () -> Unit,
    onSaveDownloads: () -> Unit,
    onShare: () -> Unit,
    onOpenChannel: () -> Unit,
    onDelete: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = YtSurface,
        contentColor = YtTextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = video.title,
                color = YtTextPrimary,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            HorizontalDivider(color = YtDivider)
            SheetOptionRow(
                icon = Icons.Filled.WatchLater,
                iconTint = YtTextPrimary,
                label = if (isWatchLater) "Remove from Watch later" else "Save to Watch later",
                onClick = {
                    onSaveWatchLater()
                    onDismiss()
                },
            )
            SheetOptionRow(
                icon = Icons.Filled.Download,
                iconTint = YtTextPrimary,
                label = if (isSaved) "Manage Download" else "Download (Full HD / Audio)",
                onClick = {
                    onSaveDownloads()
                    onDismiss()
                },
            )
            SheetOptionRow(
                icon = Icons.Filled.Share,
                iconTint = YtTextPrimary,
                label = "Share YouTube link",
                onClick = {
                    onShare()
                    onDismiss()
                },
            )
            SheetOptionRow(
                icon = Icons.Filled.AccountCircle,
                iconTint = YtTextPrimary,
                label = "Go to ${video.channelName}",
                onClick = {
                    onOpenChannel()
                    onDismiss()
                },
            )
            if (isOwner) {
                SheetOptionRow(
                    icon = Icons.Filled.DeleteOutline,
                    iconTint = Color(0xFFFF5252),
                    label = "Delete published video",
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun SheetOptionRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Text(text = label, color = YtTextPrimary, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsBottomSheet(
    comments: List<VideoComment>,
    onDismiss: () -> Unit,
    onSendComment: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var commentText by remember { mutableStateOf("") }
    val uniqueComments = remember(comments) { comments.distinctBy { it.id } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = YtSurface,
        contentColor = YtTextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .navigationBarsPadding(),
        ) {
            Text(
                text = "Comments (${uniqueComments.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = YtTextPrimary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider(color = YtDivider)

            val commentsFling = rememberFastSmoothFlingBehavior()
            LazyColumn(
                flingBehavior = commentsFling,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (uniqueComments.isEmpty()) {
                    item {
                        Text(
                            text = "No comments yet. Start the conversation!",
                            color = YtTextSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    items(uniqueComments, key = { it.id }, contentType = { "comment" }) { comment ->
                        Row(verticalAlignment = Alignment.Top) {
                            ChannelAvatar(
                                name = comment.authorName,
                                avatarUrl = comment.authorAvatarUrl,
                                sizeDp = 32,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${comment.authorName} • ${formatRelativeTime(comment.createdAt)}",
                                    color = YtTextSecondary,
                                    fontSize = 12.sp,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = comment.text,
                                    color = YtTextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = YtDivider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = commentText,
                    onValueChange = { commentText = it },
                    placeholder = { Text("Add a comment...", color = YtTextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YtTextSecondary,
                        unfocusedBorderColor = YtSurfaceVariant,
                        focusedTextColor = YtTextPrimary,
                        unfocusedTextColor = YtTextPrimary,
                        focusedContainerColor = YtSurfaceVariant,
                        unfocusedContainerColor = YtSurfaceVariant,
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("comment_input"),
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val trimmed = commentText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSendComment(trimmed)
                            commentText = ""
                        }
                    },
                    modifier = Modifier.testTag("send_comment_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Post comment",
                        tint = if (commentText.isNotBlank()) YtRed else YtTextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
fun YouTubeOfflineBottomBar(
    isOnline: Boolean,
    onRetryConnectivity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hasGoneOffline by remember { mutableStateOf(!isOnline) }
    var showBackOnline by remember { mutableStateOf(false) }

    LaunchedEffect(isOnline) {
        if (!isOnline) {
            hasGoneOffline = true
            showBackOnline = false
        } else if (hasGoneOffline) {
            showBackOnline = true
            delay(2200L)
            showBackOnline = false
            hasGoneOffline = false
        }
    }

    val visible = !isOnline || showBackOnline
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
        modifier = modifier.fillMaxWidth(),
    ) {
        val barColor = if (!isOnline) Color(0xFF212121) else Color(0xFF2BA640)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(barColor)
                .clickable(enabled = !isOnline, onClick = onRetryConnectivity)
                .padding(horizontal = 12.dp)
                .testTag("youtube_bottom_offline_bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = if (!isOnline) Icons.Filled.CloudOff else Icons.Filled.Wifi,
                contentDescription = if (!isOnline) "No connection" else "Back online",
                tint = Color.White,
                modifier = Modifier.size(12.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (!isOnline) "No connection" else "Back online",
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SnapTubeQualityOptionRow(
    quality: DownloadQuality,
    probedOption: ProbedQualityOption?,
    isSelected: Boolean,
    isYouTubeSource: Boolean = true,
    onSelect: () -> Unit,
) {
    val available = probedOption?.available ?: true
    val isNativeBest = probedOption?.isNativeBest == true
    val estBytes = probedOption?.estimatedBytes ?: -1L
    val rowTitle = if (!isYouTubeSource) {
        when (quality) {
            DownloadQuality.ULTRA_HD_4K -> "4K Ultra HD MP4 (2160p)"
            DownloadQuality.QHD_1440P -> "2K QHD MP4 (1440p)"
            DownloadQuality.FULL_HD_1080P -> "Full HD 1080p MP4"
            DownloadQuality.HD_720P -> "HD 720p MP4"
            DownloadQuality.AUDIO_HD -> "Audio Only (MP3 / M4A)"
            else -> quality.label
        }
    } else {
        quality.label
    }
    val badgeInfo: Pair<String, Color>? = if (!isYouTubeSource) {
        when (quality) {
            DownloadQuality.ULTRA_HD_4K -> "4K UHD" to Color(0xFFFFB300)
            DownloadQuality.QHD_1440P -> "2K QHD" to Color(0xFF3EA6FF)
            DownloadQuality.FULL_HD_1080P -> "MP4 HD" to EarningsGreenBright
            DownloadQuality.HD_720P -> "MP4" to YtTextPrimary
            DownloadQuality.AUDIO_HD -> "AUDIO" to EarningsGreenBright
            else -> null
        }
    } else {
        when {
            isNativeBest -> "NATIVE BEST" to Color(0xFF2BA640)
            quality == DownloadQuality.ULTRA_HD_4K -> "4K UHD" to Color(0xFFFFB300)
            quality == DownloadQuality.QHD_1440P -> "2K QHD" to Color(0xFF3EA6FF)
            quality == DownloadQuality.FULL_HD_1080P -> "FULL HD" to YtRed
            quality == DownloadQuality.AUDIO_HD -> "SONG / MP3" to EarningsGreenBright
            else -> null
        }
    }

    val subInfo = buildString {
        if (estBytes > 0L) {
            append(OfflineDownloadManager.formatBytes(estBytes))
        }
        if (!isYouTubeSource) {
            if (!quality.audioOnly && isNativeBest) {
                if (isNotEmpty()) append(" • ")
                append("Source Original HD MP4")
            } else if (quality == DownloadQuality.HD_720P) {
                if (isNotEmpty()) append(" • ")
                append("Compact MP4")
            }
        } else if (probedOption != null && !probedOption.available && probedOption.resolutionText.isNotBlank()) {
            if (isNotEmpty()) append(" • ")
            append(probedOption.resolutionText)
        } else if (isNativeBest) {
            if (isNotEmpty()) append(" • ")
            append("Source Original HD")
        }
    }

    Surface(
        onClick = onSelect,
        color = if (isSelected) YtSurfaceVariant else Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                RadioButton(
                    selected = isSelected,
                    onClick = onSelect,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = YtRed,
                        unselectedColor = YtTextSecondary,
                    ),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = rowTitle,
                        color = if (available) YtTextPrimary else YtTextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subInfo.isNotBlank()) {
                        Text(
                            text = subInfo,
                            color = if (isNativeBest) EarningsGreenBright else YtTextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (badgeInfo != null) {
                val (badgeText, badgeColor) = badgeInfo
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = if (quality == DownloadQuality.AUDIO_HD || isNativeBest) {
                        badgeColor.copy(alpha = 0.16f)
                    } else {
                        badgeColor.copy(alpha = 0.2f)
                    },
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQualityBottomSheet(
    video: VideoPost,
    existingDownload: DownloadedVideoItem?,
    onDismiss: () -> Unit,
    onStartDownload: (DownloadQuality) -> Unit,
    onRemoveDownload: () -> Unit,
    onOpenDownloadsFolder: () -> Unit,
    onProbeQualities: (suspend (url: String, ytId: String) -> MediaDownloadProbeResult?)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onOpenWebsiteSetup: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    var selectedQuality by remember(video.id) { mutableStateOf(DownloadQuality.FULL_HD_1080P) }
    var userManuallyPicked by remember(video.id) { mutableStateOf(false) }
    var probeResult by remember(video.id) { mutableStateOf<MediaDownloadProbeResult?>(null) }
    var isProbing by remember(video.id) { mutableStateOf(true) }

    LaunchedEffect(video.id, video.youtubeUrl) {
        isProbing = true
        val probed = runCatching {
            onProbeQualities?.invoke(video.youtubeUrl, video.youtubeVideoId)
                ?: (context.applicationContext as? StreamTubeApplication)
                    ?.offlineDownloadManager
                    ?.probeAvailableQualities(video.youtubeUrl, video.youtubeVideoId)
        }.getOrNull()
        probeResult = probed
        if (probed != null && !userManuallyPicked) {
            selectedQuality = probed.recommendedQuality
        }
        isProbing = false
    }

    val probedByQuality = remember(probeResult) {
        probeResult?.options?.associateBy { it.quality }.orEmpty()
    }

    val isYouTubeSource = remember(probeResult, video.youtubeUrl, video.youtubeVideoId) {
        probeResult?.isYouTubeSource
            ?: (YouTubeLinkParser.parse(video.youtubeUrl) != null || YouTubeLinkParser.parse(video.youtubeVideoId) != null)
    }
    val displayQualities = remember(probeResult, isYouTubeSource) {
        val probedAvailable = probeResult?.options?.filter { it.available }?.map { it.quality }.orEmpty()
        when {
            probedAvailable.isNotEmpty() -> probedAvailable
            isYouTubeSource -> listOf(
                DownloadQuality.FULL_HD_1080P,
                DownloadQuality.HD_720P,
                DownloadQuality.SD_480P,
                DownloadQuality.AUDIO_HD,
            )
            else -> listOf(
                DownloadQuality.FULL_HD_1080P,
                DownloadQuality.HD_720P,
                DownloadQuality.AUDIO_HD,
            )
        }
    }
    LaunchedEffect(displayQualities, probeResult) {
        if (selectedQuality !in displayQualities) {
            selectedQuality = probeResult?.recommendedQuality?.takeIf { it in displayQualities }
                ?: displayQualities.firstOrNull { !it.audioOnly }
                ?: DownloadQuality.FULL_HD_1080P
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = YtSurface,
        contentColor = YtTextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.HighQuality,
                        contentDescription = null,
                        tint = YtRed,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (existingDownload != null) "Downloaded" else "Download Quality",
                        color = YtTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                probeResult?.let { res ->
                    if (!isYouTubeSource || res.maxNativeHeight > 0) {
                        Surface(
                            color = Color(0xFF17261B),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = when {
                                    res.maxNativeHeight >= 2160 -> "Max 4K (2160p)"
                                    res.maxNativeHeight > 0 -> "Max ${res.maxNativeHeight}p HD"
                                    else -> "HD MP4"
                                },
                                color = EarningsGreenBright,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            if (isProbing) {
                Text(
                    text = "Checking available formats...",
                    color = YtTextSecondary,
                    fontSize = 11.sp,
                )
            }

            Text(
                text = video.title,
                color = YtTextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            displayQualities.forEach { quality ->
                SnapTubeQualityOptionRow(
                    quality = quality,
                    probedOption = probedByQuality[quality],
                    isSelected = selectedQuality == quality,
                    isYouTubeSource = isYouTubeSource,
                    onSelect = {
                        userManuallyPicked = true
                        selectedQuality = quality
                    },
                )
            }

            val downloadActionLabel = if (!isYouTubeSource && !selectedQuality.audioOnly) {
                if (existingDownload != null) "Re-download MP4 (${selectedQuality.badge})" else "Download MP4 (${selectedQuality.badge})"
            } else {
                if (existingDownload != null) "Re-download (${selectedQuality.badge})" else "Download (${selectedQuality.badge})"
            }

            Button(
                onClick = {
                    onStartDownload(selectedQuality)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("confirm_download_button"),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = downloadActionLabel,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (existingDownload != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenDownloadsFolder()
                        },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Open Folder", color = YtTextPrimary)
                    }
                    OutlinedButton(
                        onClick = {
                            onRemoveDownload()
                            onDismiss()
                        },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Delete", color = Color(0xFFFF6B6B))
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareReceiverDownloadSheet(
    sharedUrl: String,
    onDismiss: () -> Unit,
    onDownloadNow: (video: VideoPost, quality: DownloadQuality) -> Unit,
    onPublishToProfile: (
        canonicalUrl: String,
        title: String,
        thumbnailUrl: String,
        durationText: String,
        category: String,
        videoType: VideoType,
    ) -> Unit,
    onProbeQualities: (suspend (url: String, ytId: String) -> MediaDownloadProbeResult?)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onOpenWebsiteSetup: ((String) -> Unit)? = null,
    onWatchInApp: ((VideoPost) -> Unit)? = null,
) {
    val context = LocalContext.current
    val parsedYouTube = remember(sharedUrl) { YouTubeLinkParser.parse(sharedUrl) }
    val cleanInputUrl = remember(sharedUrl) { com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(sharedUrl) }
    var fetchedMeta by remember(sharedUrl) { mutableStateOf<YouTubeVideoMetadata?>(null) }
    var probeResult by remember(sharedUrl) { mutableStateOf<MediaDownloadProbeResult?>(null) }
    var isFetching by remember(sharedUrl) { mutableStateOf(true) }
    var loadStatusError by remember(sharedUrl) { mutableStateOf<String?>(null) }
    var retryNonce by remember(sharedUrl) { mutableIntStateOf(0) }
    var selectedQuality by remember(sharedUrl) { mutableStateOf(DownloadQuality.FULL_HD_1080P) }
    var userManuallyPicked by remember(sharedUrl) { mutableStateOf(false) }

    LaunchedEffect(sharedUrl, retryNonce) {
        isFetching = true
        loadStatusError = null
        val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
        if (offlineMgr != null && retryNonce > 0) {
            offlineMgr.refreshNetworkState()
        }
        val isOnlineNow = offlineMgr?.hasWorkingInternet() ?: true
        if (parsedYouTube == null && !com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl(cleanInputUrl)) {
            loadStatusError = "Please share or paste a valid video link (YouTube, TikTok, Instagram, Facebook, etc.)."
            isFetching = false
            return@LaunchedEffect
        }
        if (!isOnlineNow) {
            loadStatusError = "No working internet connection. Turn on working data or Wi-Fi and tap Retry."
            isFetching = false
            return@LaunchedEffect
        }

        val forceRefresh = retryNonce > 0
        if (parsedYouTube != null) {
            coroutineScope {
                val metaJob = launch {
                    val meta = withTimeoutOrNull(6500L) {
                        YouTubeMetadataFetcher.fetchDownloadMetadata(
                            urlOrText = sharedUrl,
                            fallbackType = if (parsedYouTube.isShortsUrl) VideoType.SHORT else VideoType.VIDEO,
                            forceRefresh = forceRefresh,
                        )
                    }
                    if (meta != null) fetchedMeta = meta
                }
                val probeJob = launch {
                    val probed = runCatching {
                        withTimeoutOrNull(7500L) {
                            onProbeQualities?.invoke(parsedYouTube.canonicalUrl, parsedYouTube.videoId)
                                ?: offlineMgr?.probeAvailableQualities(parsedYouTube.canonicalUrl, parsedYouTube.videoId)
                        }
                    }.getOrNull()
                    if (probed != null) {
                        probeResult = probed
                        if (!userManuallyPicked) {
                            selectedQuality = probed.recommendedQuality
                        }
                    }
                }
                metaJob.join()
                probeJob.join()
            }
        } else {
            val resolvedMeta = withTimeoutOrNull(7200L) {
                YouTubeMetadataFetcher.fetchDownloadMetadata(
                    urlOrText = sharedUrl,
                    fallbackType = VideoType.VIDEO,
                    forceRefresh = forceRefresh,
                )
            }
            if (resolvedMeta != null) {
                fetchedMeta = resolvedMeta
            }
            val probeTarget = resolvedMeta?.resolvedCanonicalUrl?.ifBlank { null } ?: cleanInputUrl
            val probeYtId = YouTubeLinkParser.parse(probeTarget)?.videoId
                ?: resolvedMeta?.videoId?.takeIf { YouTubeLinkParser.parse(it) != null }
                .orEmpty()
            val probed = runCatching {
                withTimeoutOrNull(6000L) {
                    onProbeQualities?.invoke(probeTarget, probeYtId)
                        ?: offlineMgr?.probeAvailableQualities(probeTarget, probeYtId)
                }
            }.getOrNull()
            if (probed != null) {
                probeResult = probed
                if (!userManuallyPicked) {
                    selectedQuality = probed.recommendedQuality
                }
            }
            if (resolvedMeta == null || !resolvedMeta.fetchedFromYouTube) {
                loadStatusError = "Preview info is limited on this link — you can tap Retry or Download directly."
            }
        }
        isFetching = false
    }

    val resolvedUrl = fetchedMeta?.resolvedCanonicalUrl?.ifBlank { null }
        ?: parsedYouTube?.canonicalUrl
        ?: cleanInputUrl
    val resolvedPlatform = fetchedMeta?.platformLabel?.ifBlank { null }
        ?: com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(resolvedUrl)
    val resolvedYouTube = remember(resolvedUrl) { YouTubeLinkParser.parse(resolvedUrl) }
    val isPublishableYouTube = resolvedYouTube != null
    val isPublishableLink = isPublishableYouTube
    val isYouTubeSource = remember(probeResult, resolvedYouTube) {
        probeResult?.isYouTubeSource ?: (resolvedYouTube != null)
    }
    val displayQualities = remember(probeResult, isYouTubeSource) {
        val probedAvailable = probeResult?.options?.filter { it.available }?.map { it.quality }.orEmpty()
        when {
            probedAvailable.isNotEmpty() -> probedAvailable
            isYouTubeSource -> listOf(
                DownloadQuality.FULL_HD_1080P,
                DownloadQuality.HD_720P,
                DownloadQuality.SD_480P,
                DownloadQuality.AUDIO_HD,
            )
            else -> listOf(
                DownloadQuality.FULL_HD_1080P,
                DownloadQuality.HD_720P,
                DownloadQuality.AUDIO_HD,
            )
        }
    }
    LaunchedEffect(displayQualities, probeResult) {
        if (selectedQuality !in displayQualities) {
            selectedQuality = probeResult?.recommendedQuality?.takeIf { it in displayQualities }
                ?: displayQualities.firstOrNull { !it.audioOnly }
                ?: DownloadQuality.FULL_HD_1080P
        }
    }
    val resolvedId = fetchedMeta?.videoId?.ifBlank { null }
        ?: resolvedYouTube?.videoId
        ?: com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId(resolvedUrl)
    val resolvedTitle = fetchedMeta?.title?.ifBlank { null } ?: "$resolvedPlatform Video"
    val resolvedThumb = fetchedMeta?.thumbnailUrl?.ifBlank { null } ?: resolvedYouTube?.thumbnailUrl.orEmpty()
    val resolvedDuration = fetchedMeta?.durationText?.ifBlank { null }.orEmpty()
    val resolvedAuthor = fetchedMeta?.authorName?.ifBlank { null } ?: "$resolvedPlatform Creator"
    val resolvedCategory = fetchedMeta?.category?.ifBlank { null } ?: "Downloads"
    val probedByQuality = remember(probeResult) {
        probeResult?.options?.associateBy { it.quality }.orEmpty()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = YtSurface,
        contentColor = YtTextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = null,
                        tint = YtRed,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Quick Download & Save",
                        color = YtTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    probeResult?.let { res ->
                        if (!isYouTubeSource || res.maxNativeHeight > 0) {
                            Surface(
                                color = Color(0xFF17261B),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = when {
                                        res.maxNativeHeight >= 2160 -> "4K 2160p"
                                        res.maxNativeHeight >= 1440 -> "2K 1440p"
                                        res.maxNativeHeight > 0 -> "${res.maxNativeHeight}p HD"
                                        else -> "HD MP4"
                                    },
                                    color = EarningsGreenBright,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    Surface(
                        color = if (isPublishableYouTube) YtRed.copy(alpha = 0.2f) else Color(0xFF17261B),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = resolvedPlatform,
                            color = if (isPublishableYouTube) YtRed else EarningsGreenBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            if (isFetching) {
                Text(
                    text = "Loading $resolvedPlatform formats...",
                    color = YtTextSecondary,
                    fontSize = 11.sp,
                )
            } else if (!loadStatusError.isNullOrBlank()) {
                Surface(
                    color = Color(0xFF2D1B0E),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = loadStatusError.orEmpty(),
                            color = Color(0xFFFFCC80),
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            onClick = { retryNonce += 1 },
                            color = YtRed,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("share_sheet_retry_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Retry",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Retry",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            } else if (fetchedMeta?.fetchedFromYouTube == true) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = EarningsGreenBright,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "$resolvedPlatform link loaded • Choose quality below",
                        color = EarningsGreenBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF141414))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 86.dp, height = 52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(YtSurfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (resolvedThumb.startsWith("http")) {
                        AsyncImage(
                            model = resolvedThumb,
                            contentDescription = resolvedTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = YtTextSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = resolvedTitle,
                        color = YtTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$resolvedAuthor • $resolvedDuration",
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            displayQualities.forEach { quality ->
                SnapTubeQualityOptionRow(
                    quality = quality,
                    probedOption = probedByQuality[quality],
                    isSelected = selectedQuality == quality,
                    isYouTubeSource = isYouTubeSource,
                    onSelect = {
                        userManuallyPicked = true
                        selectedQuality = quality
                    },
                )
            }

            val shareConfirmLabel = if (!isYouTubeSource && !selectedQuality.audioOnly) {
                "Download MP4 (${selectedQuality.badge})"
            } else {
                "Download to Storage (${selectedQuality.badge})"
            }

            val buildResolvedPost = {
                val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
                val existingMatch = offlineMgr?.findExistingDownload(
                    videoId = resolvedId,
                    youtubeVideoId = resolvedId,
                    youtubeUrl = resolvedUrl,
                )
                val targetPostId = existingMatch?.videoId?.takeIf { it.isNotBlank() }
                    ?: resolvedId.ifBlank { "shared_${sharedUrl.hashCode().toUInt()}" }
                VideoPost(
                    id = targetPostId,
                    channelName = resolvedAuthor,
                    youtubeUrl = resolvedUrl,
                    youtubeVideoId = resolvedId,
                    thumbnailUrl = resolvedThumb,
                    title = resolvedTitle,
                    category = resolvedCategory,
                    durationText = resolvedDuration,
                    videoType = if (resolvedYouTube?.isShortsUrl == true) VideoType.SHORT.name else VideoType.VIDEO.name,
                )
            }

            if (onWatchInApp != null) {
                Button(
                    onClick = {
                        onWatchInApp(buildResolvedPost())
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0F0F0F)),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("share_sheet_watch_in_app_button"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Play in StreamTube App",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Button(
                onClick = {
                    onDownloadNow(buildResolvedPost(), selectedQuality)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("share_sheet_download_button"),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = shareConfirmLabel,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (isPublishableLink) {
                OutlinedButton(
                    onClick = {
                        val vType = if (resolvedYouTube?.isShortsUrl == true) VideoType.SHORT else VideoType.VIDEO
                        onPublishToProfile(
                            resolvedUrl,
                            resolvedTitle,
                            resolvedThumb,
                            resolvedDuration,
                            resolvedCategory,
                            vType,
                        )
                        onDismiss()
                    },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("share_sheet_publish_button"),
                ) {
                    Text("Publish to My Profile", color = YtTextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
fun LinkYouTubeChannelDialog(
    isSyncing: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onLinkChannel: (channelUrlOrHandle: String, creatorAdUrl: String, creatorAdTitle: String) -> Unit,
    @Suppress("UNUSED_PARAMETER") savedDefaultCreatorAdUrl: String = "",
    @Suppress("UNUSED_PARAMETER") savedDefaultCreatorAdTitle: String = "",
) {
    val clipboard = LocalClipboardManager.current
    var channelInput by remember { mutableStateOf("") }
    val parsedPreview = remember(channelInput) {
        if (channelInput.isBlank()) null else YouTubeLinkParser.parseChannel(channelInput)
    }

    AlertDialog(
        onDismissRequest = { if (!isSyncing) onDismiss() },
        containerColor = YtSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Public,
                    contentDescription = null,
                    tint = EarningsGreenBright,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Connect YouTube Channel",
                    color = YtTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste a YouTube @handle or channel link to import videos & Shorts automatically.",
                    color = YtTextSecondary,
                    fontSize = 12.5.sp,
                )
                OutlinedTextField(
                    value = channelInput,
                    onValueChange = {
                        channelInput = it
                        if (!errorMessage.isNullOrBlank()) onClearError()
                    },
                    placeholder = { Text("youtube.com/@channel or @handle", color = YtTextSecondary) },
                    singleLine = true,
                    enabled = !isSyncing,
                    trailingIcon = {
                        if (channelInput.isNotEmpty()) {
                            IconButton(
                                onClick = { channelInput = "" },
                                enabled = !isSyncing,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = "Clear channel link",
                                    tint = YtTextSecondary,
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val pasted = clipboard.getText()?.text.orEmpty().trim()
                                    if (pasted.isNotBlank()) {
                                        channelInput = pasted
                                        if (!errorMessage.isNullOrBlank()) onClearError()
                                    }
                                },
                                enabled = !isSyncing,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentPaste,
                                    contentDescription = "Paste channel link",
                                    tint = YtTextSecondary,
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EarningsGreenBright,
                        unfocusedBorderColor = YtSurfaceVariant,
                        focusedTextColor = YtTextPrimary,
                        unfocusedTextColor = YtTextPrimary,
                        focusedContainerColor = YtSurfaceVariant,
                        unfocusedContainerColor = YtSurfaceVariant,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_youtube_channel_input"),
                )
                if (parsedPreview != null) {
                    Surface(
                        color = EarningsGreenBright.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, EarningsGreenBright.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = EarningsGreenBright,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Ready: ${parsedPreview.canonicalUrl}",
                                color = EarningsGreenBright,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else if (channelInput.isNotBlank()) {
                    Text(
                        text = "Enter a valid channel handle (@name) or youtube.com/channel/UC... URL",
                        color = Color(0xFFFFB74D),
                        fontSize = 11.5.sp,
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFFF6B6B),
                        fontSize = 12.sp,
                    )
                }
                if (isSyncing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = EarningsGreenBright,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Importing channel, subscribers & videos...",
                            color = YtTextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = channelInput.trim()
                    if (clean.isNotBlank()) {
                        onLinkChannel(clean, "", "")
                    }
                },
                enabled = !isSyncing && parsedPreview != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = YtRed,
                    contentColor = Color.White,
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("link_youtube_channel_confirm_button"),
            ) {
                Text(
                    text = if (isSyncing) "Syncing..." else "Connect & Sync",
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSyncing,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel", color = YtTextSecondary)
            }
        },
    )
}

@Composable
fun EditProfileAndPhotoDialog(
    ownerKey: String,
    initialName: String,
    initialHandle: String,
    initialBio: String,
    initialAvatarUrl: String,
    dialogTitle: String = "Edit profile & photo",
    onDismiss: () -> Unit,
    onSave: (name: String, handle: String, bio: String, avatarUrl: String?, onDone: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editName by remember(initialName) { mutableStateOf(initialName) }
    var editHandle by remember(initialHandle) { mutableStateOf(initialHandle) }
    var editBio by remember(initialBio) { mutableStateOf(initialBio) }
    var editAvatarUrl by remember(initialAvatarUrl) { mutableStateOf(initialAvatarUrl) }
    var avatarWasModified by remember { mutableStateOf(false) }
    var isSavingPhoto by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            isSavingPhoto = true
            errorMessage = null
            scope.launch {
                val savedPath = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.example.data.offline.AvatarStorageHelper.savePickedAvatarToInternalStorage(
                        context = context,
                        sourceUri = uri,
                        ownerKey = ownerKey,
                    )
                }
                isSavingPhoto = false
                if (!savedPath.isNullOrBlank()) {
                    editAvatarUrl = savedPath
                    avatarWasModified = true
                } else {
                    errorMessage = "Could not load selected photo. Please try another image."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YtSurface,
        title = {
            Text(
                text = dialogTitle,
                color = YtTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }
                        .testTag("edit_profile_avatar_preview"),
                ) {
                    ChannelAvatar(
                        name = editName.ifBlank { "Creator" },
                        avatarUrl = editAvatarUrl,
                        sizeDp = 78,
                    )
                    if (isSavingPhoto) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !isSavingPhoto,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("edit_profile_pick_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = "Choose photo from device files",
                            tint = YtTextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Choose Photo",
                            color = YtTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (editAvatarUrl.isNotBlank()) {
                        TextButton(
                            onClick = {
                                editAvatarUrl = ""
                                avatarWasModified = true
                            },
                            enabled = !isSavingPhoto,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("edit_profile_remove_photo_button"),
                        ) {
                            Text("Remove", color = Color(0xFFFF8A80), fontSize = 12.5.sp)
                        }
                    }
                }

                OutlinedTextField(
                    value = editName,
                    onValueChange = {
                        editName = it
                        errorMessage = null
                    },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_profile_name_input"),
                )
                OutlinedTextField(
                    value = editHandle,
                    onValueChange = {
                        editHandle = it
                        errorMessage = null
                    },
                    label = { Text("Handle (@name)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_profile_handle_input"),
                )
                OutlinedTextField(
                    value = editBio,
                    onValueChange = { editBio = it },
                    label = { Text("Bio / Description") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_profile_bio_input"),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = Color(0xFFFF8A80),
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalized = com.example.data.offline.AvatarStorageHelper
                        .validateAndNormalizeProfileInput(editName, editHandle, editBio)
                    if (normalized == null) {
                        errorMessage = "Please enter your name."
                    } else {
                        val (cleanName, cleanHandle, cleanBio) = normalized
                        val passedAvatar = if (avatarWasModified) editAvatarUrl else null
                        if (avatarWasModified && editAvatarUrl.isBlank()) {
                            com.example.data.offline.AvatarStorageHelper.clearSavedAvatarFiles(context, ownerKey)
                        }
                        onSave(cleanName, cleanHandle, cleanBio, passedAvatar) {
                            onDismiss()
                        }
                    }
                },
                enabled = !isSavingPhoto,
                colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("edit_profile_save_button"),
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("edit_profile_cancel_button"),
            ) {
                Text("Cancel", color = YtTextSecondary)
            }
        },
    )
}

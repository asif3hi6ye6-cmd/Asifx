package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.model.YouTubeLinkParser
import com.example.data.offline.ActiveDownloadProgress
import com.example.data.offline.DownloadQuality
import com.example.data.offline.DownloadedVideoItem
import com.example.data.offline.OfflineDownloadManager
import com.example.ui.components.rememberFastSmoothFlingBehavior
import com.example.ui.components.rememberOptimizedImageRequest
import com.example.ui.components.rememberProgressiveThumbnailGate
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.TaraGold
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtBlueAccent
import com.example.ui.theme.YtChipSelectedBg
import com.example.ui.theme.YtChipSelectedText
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

private enum class DownloadsFilterMode(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
}

@Composable
fun DownloadsFolderScreen(
    downloads: List<DownloadedVideoItem>,
    activeDownloads: List<ActiveDownloadProgress> = emptyList(),
    allVideos: List<VideoPost>,
    isOnline: Boolean,
    onBack: () -> Unit,
    onPlayDownloaded: (VideoPost) -> Unit,
    onOpenInDeviceStorage: (DownloadedVideoItem) -> Unit = {},
    onDeleteDownload: (DownloadedVideoItem) -> Unit,
    activeDownloadsFlow: StateFlow<List<ActiveDownloadProgress>>? = null,
    onQuickDownloadUrl: ((String) -> Unit)? = null,
    onQuickDownloadWithQuality: ((String, DownloadQuality) -> Unit)? = null,
    onQuickDownloadOptionsUrl: ((String) -> Unit)? = null,
    onQuickWatchUrl: ((String) -> Unit)? = null,
    onOpenWebsiteSetup: ((String) -> Unit)? = null,
    onDismissDownloadSlot: ((String) -> Unit)? = null,
    onPauseDownload: ((String) -> Unit)? = null,
    onResumeDownload: ((String) -> Unit)? = null,
    onPauseAllDownloads: (() -> Unit)? = null,
    onResumeAllDownloads: (() -> Unit)? = null,
    onOpenDownloadingItem: ((ActiveDownloadProgress) -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val observedActive by (activeDownloadsFlow ?: remember { MutableStateFlow(emptyList()) })
        .collectAsStateWithLifecycle()
    val uniqueActiveDownloads = remember(activeDownloadsFlow, observedActive, activeDownloads) {
        (if (activeDownloadsFlow != null) observedActive else activeDownloads)
            .distinctBy { it.videoId }
    }
    val uniqueDownloads = remember(downloads) { downloads.distinctBy { it.videoId } }

    var isDownloadingExpanded by rememberSaveable { mutableStateOf(true) }
    var showPasteLinkBar by rememberSaveable { mutableStateOf(false) }
    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showFilterChips by rememberSaveable { mutableStateOf(false) }
    var filterMode by rememberSaveable { mutableStateOf(DownloadsFilterMode.ALL) }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    val filteredDownloads = remember(uniqueDownloads, searchQuery, filterMode) {
        val q = searchQuery.trim().lowercase()
        uniqueDownloads.filter { item ->
            val isAudioItem = item.qualityLabel.contains("Audio", ignoreCase = true) ||
                item.localVideoPath.endsWith(".m4a", ignoreCase = true) ||
                item.localVideoPath.endsWith(".mp3", ignoreCase = true)
            val matchesFilter = when (filterMode) {
                DownloadsFilterMode.ALL -> true
                DownloadsFilterMode.VIDEOS -> !isAudioItem
                DownloadsFilterMode.AUDIO -> isAudioItem
            }
            val matchesQuery = q.isBlank() ||
                item.title.lowercase().contains(q) ||
                item.channelName.lowercase().contains(q) ||
                item.qualityLabel.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    val videoById = remember(allVideos) { allVideos.associateBy { it.id } }
    val resolvedDownloadRows = remember(filteredDownloads, videoById) {
        filteredDownloads.map { item ->
            val ytThumb = if (item.youtubeVideoId.isNotBlank() && YouTubeLinkParser.parse(item.youtubeUrl) != null) {
                "https://img.youtube.com/vi/${item.youtubeVideoId}/hqdefault.jpg"
            } else {
                ""
            }
            val matchedVideo = videoById[item.videoId] ?: VideoPost(
                id = item.videoId,
                channelId = item.channelId,
                channelName = item.channelName,
                channelHandle = "@${item.channelName.replace(" ", "").lowercase()}",
                youtubeUrl = item.youtubeUrl,
                youtubeVideoId = item.youtubeVideoId,
                thumbnailUrl = ytThumb,
                title = item.title,
                category = "Downloads",
                durationText = item.durationText,
                videoType = VideoType.VIDEO.name,
            )
            val thumbModel: Any? = when {
                item.hasLocalThumbFile -> File(item.localThumbPath)
                ytThumb.isNotBlank() -> ytThumb
                else -> null
            }
            Triple(item, matchedVideo, thumbModel)
        }
    }

    val listState = rememberLazyListState()
    val fastFling = rememberFastSmoothFlingBehavior()
    val downloadsThumbGate = rememberProgressiveThumbnailGate(
        listState = listState,
        totalItems = resolvedDownloadRows.size,
        headerItemsCount = 2 + (if (uniqueActiveDownloads.isNotEmpty() && isDownloadingExpanded) uniqueActiveDownloads.size else 0),
        initialBatchSize = 10,
        stepBatchSize = 10,
        batchIntervalMs = 240L,
        isOnline = isOnline,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
    ) {
        // Clean Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("downloads_back_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YtTextPrimary)
                }
                Text(
                    text = "Downloads",
                    color = YtTextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (onQuickDownloadUrl != null) {
                    IconButton(
                        onClick = { showPasteLinkBar = !showPasteLinkBar },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("downloads_toggle_paste_link"),
                    ) {
                        Icon(
                            imageVector = if (showPasteLinkBar) Icons.Filled.Close else Icons.Filled.AddLink,
                            contentDescription = "Paste link to download",
                            tint = if (showPasteLinkBar) YtBlueAccent else YtTextPrimary,
                        )
                    }
                }
                Surface(
                    color = if (isOnline) YtSurfaceVariant else Color(0xFF2D2212),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(end = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isOnline) Icons.Filled.Wifi else Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = if (isOnline) EarningsGreenBright else TaraGold,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isOnline) "Online" else "Offline",
                            color = if (isOnline) EarningsGreenBright else TaraGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            flingBehavior = fastFling,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onQuickDownloadUrl != null && showPasteLinkBar) {
                item(key = "quick_downloader_card", contentType = "quick_downloader") {
                    QuickVideoLinkDownloaderBar(
                        onDownloadLink = onQuickDownloadUrl,
                        onDownloadWithQuality = onQuickDownloadWithQuality,
                        onOpenOptions = onQuickDownloadOptionsUrl,
                        onWatchUrl = onQuickWatchUrl,
                        onOpenWebsiteSetup = null,
                        inputTestTag = "downloads_quick_download_input",
                        buttonTestTag = "downloads_quick_download_button",
                    )
                }
            }

            // Section 1: Downloading (N) queue (matching screenshot top card + expandable 6+ queue)
            if (uniqueActiveDownloads.isNotEmpty()) {
                val runningCount = uniqueActiveDownloads.count { !it.isCompleted && !it.isFailed && !it.isPaused }
                val pausedOrFailedCount = uniqueActiveDownloads.count { (it.isPaused || it.isFailed) && !it.isCompleted }
                val leadItem = uniqueActiveDownloads.firstOrNull { !it.isCompleted && !it.isPaused && !it.isFailed }
                    ?: uniqueActiveDownloads.first()

                item(key = "downloading_section_header", contentType = "downloading_header") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isDownloadingExpanded = !isDownloadingExpanded }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Downloading (${uniqueActiveDownloads.size})",
                                color = YtTextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (runningCount > 0 && onPauseAllDownloads != null) {
                                    Surface(
                                        onClick = onPauseAllDownloads,
                                        color = YtSurfaceVariant,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.testTag("downloads_pause_all_button"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Pause,
                                                contentDescription = "Pause all downloads",
                                                tint = YtTextPrimary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Pause All",
                                                color = YtTextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                } else if (pausedOrFailedCount > 0 && onResumeAllDownloads != null) {
                                    Surface(
                                        onClick = onResumeAllDownloads,
                                        color = YtBlueAccent.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.testTag("downloads_resume_all_button"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.PlayArrow,
                                                contentDescription = "Resume all downloads",
                                                tint = YtBlueAccent,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Resume All",
                                                color = YtBlueAccent,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                }

                                IconButton(
                                    onClick = { isDownloadingExpanded = !isDownloadingExpanded },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("downloading_expand_toggle"),
                                ) {
                                    Icon(
                                        imageVector = if (isDownloadingExpanded) {
                                            Icons.Filled.KeyboardArrowDown
                                        } else {
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight
                                        },
                                        contentDescription = if (isDownloadingExpanded) "Collapse queue" else "Expand queue",
                                        tint = YtTextSecondary,
                                    )
                                }
                            }
                        }

                        // Collapsed preview row matching screenshot aesthetic
                        if (!isDownloadingExpanded) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(YtSurface)
                                    .clickable { isDownloadingExpanded = true }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Layered folder-stack thumbnail matching screenshot
                                Box(modifier = Modifier.size(width = 78.dp, height = 56.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 66.dp, height = 50.dp)
                                            .align(Alignment.BottomStart)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF1E1E1E)),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(width = 68.dp, height = 50.dp)
                                            .align(Alignment.TopEnd)
                                            .offset(x = (-2).dp, y = 2.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(YtSurfaceVariant),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val previewThumb = leadItem.thumbnailUrl.ifBlank {
                                            if (leadItem.youtubeVideoId.isNotBlank() &&
                                                YouTubeLinkParser.parse(leadItem.youtubeUrl) != null
                                            ) {
                                                "https://img.youtube.com/vi/${leadItem.youtubeVideoId}/hqdefault.jpg"
                                            } else ""
                                        }
                                        if (previewThumb.isNotBlank()) {
                                            AsyncImage(
                                                model = rememberOptimizedImageRequest(previewThumb, 240, 135),
                                                contentDescription = leadItem.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.OndemandVideo,
                                                contentDescription = null,
                                                tint = YtTextSecondary,
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = leadItem.title,
                                        color = YtTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { leadItem.progress },
                                        color = if (leadItem.isPaused) TaraGold else YtRed,
                                        trackColor = Color(0xFF282828),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(2.dp)),
                                    )
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Text(
                                        text = if (leadItem.isPaused) {
                                            leadItem.statusText
                                        } else {
                                            "${leadItem.percent}% • ${leadItem.statusText}"
                                        },
                                        color = if (leadItem.isPaused) TaraGold else YtTextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Open queue",
                                    tint = YtTextSecondary,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }

                if (isDownloadingExpanded) {
                    items(
                        items = uniqueActiveDownloads,
                        key = { "active_${it.videoId}" },
                        contentType = { "active_download" },
                    ) { progressItem ->
                        ActiveDownloadingQueueRow(
                            item = progressItem,
                            onPause = { onPauseDownload?.invoke(progressItem.videoId) },
                            onResume = { onResumeDownload?.invoke(progressItem.videoId) },
                            onOpen = onOpenDownloadingItem?.let { cb -> { cb(progressItem) } },
                            onRemove = { onDismissDownloadSlot?.invoke(progressItem.videoId) },
                        )
                    }
                }
            }

            // Section 2: Downloaded header with Filter / Delete / Search icons (matching screenshot)
            item(key = "downloaded_section_header", contentType = "downloaded_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Downloaded",
                                color = YtTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (uniqueDownloads.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "(${filteredDownloads.size})",
                                    color = YtTextSecondary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showFilterChips = !showFilterChips },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("downloaded_filter_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FilterList,
                                    contentDescription = "Filter downloads",
                                    tint = if (filterMode != DownloadsFilterMode.ALL || showFilterChips) {
                                        YtBlueAccent
                                    } else {
                                        YtTextPrimary
                                    },
                                )
                            }

                            IconButton(
                                onClick = {
                                    if (uniqueDownloads.isNotEmpty()) {
                                        showClearAllConfirm = true
                                    }
                                },
                                enabled = uniqueDownloads.isNotEmpty(),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("downloaded_clear_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete downloads",
                                    tint = if (uniqueDownloads.isNotEmpty()) YtTextPrimary else YtTextSecondary.copy(alpha = 0.4f),
                                )
                            }

                            IconButton(
                                onClick = {
                                    showSearchBar = !showSearchBar
                                    if (!showSearchBar) searchQuery = ""
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("downloaded_search_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = "Search downloads",
                                    tint = if (showSearchBar) YtBlueAccent else YtTextPrimary,
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = showFilterChips) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DownloadsFilterMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = filterMode == mode,
                                    onClick = { filterMode = mode },
                                    label = { Text(mode.label, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = YtChipSelectedBg,
                                        selectedLabelColor = YtChipSelectedText,
                                        containerColor = YtSurfaceVariant,
                                        labelColor = YtTextPrimary,
                                    ),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = showSearchBar) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = { Text("Search downloaded videos & songs...", fontSize = 13.sp) },
                            leadingIcon = {
                                Icon(Icons.Filled.Search, contentDescription = null, tint = YtTextSecondary)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = YtTextSecondary)
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = YtBlueAccent,
                                unfocusedBorderColor = YtSurfaceVariant,
                                focusedTextColor = YtTextPrimary,
                                unfocusedTextColor = YtTextPrimary,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 4.dp)
                                .testTag("downloaded_search_input"),
                        )
                    }
                }
            }

            if (resolvedDownloadRows.isEmpty() && uniqueActiveDownloads.isEmpty()) {
                item(contentType = "empty_downloads") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(YtSurface),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                tint = YtTextSecondary,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (searchQuery.isNotBlank() || filterMode != DownloadsFilterMode.ALL) {
                                "No Matching Downloads"
                            } else {
                                "Your Downloads Folder is Empty"
                            },
                            color = YtTextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap Download on any video or song to save in Full HD or HD Audio for offline playback.",
                            color = YtTextSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                resolvedDownloadRows.forEachIndexed { idx, (item, matchedVideo, thumbModel) ->
                    item(
                        key = item.videoId,
                        contentType = "downloaded_item",
                    ) {
                        val playCb = remember(matchedVideo, onPlayDownloaded) { { onPlayDownloaded(matchedVideo) } }
                        val externalCb = remember(item, onOpenInDeviceStorage) { { onOpenInDeviceStorage(item) } }
                        val deleteCb = remember(item, onDeleteDownload) { { onDeleteDownload(item) } }
                        val canLoadThumb = downloadsThumbGate.canLoadThumbnail(idx)
                        val dlHeaderCount = 2 + (if (uniqueActiveDownloads.isNotEmpty() && isDownloadingExpanded) uniqueActiveDownloads.size else 0)
                        val settledDlThumbCb = remember(idx, downloadsThumbGate, dlHeaderCount) {
                            {
                                val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                val mappedLast = com.example.ui.components.computeMappedLastVideoIndex(
                                    lastLazyIndex = lastVis,
                                    headerItemsCount = dlHeaderCount,
                                    itemsPerRow = 1,
                                )
                                downloadsThumbGate.markSettled(idx, mappedLast)
                            }
                        }
                        DownloadedVideoRow(
                            item = item,
                            thumbModel = thumbModel,
                            loadThumbnail = canLoadThumb,
                            onThumbnailSettled = settledDlThumbCb,
                            onPlayClick = playCb,
                            onOpenExternalClick = externalCb,
                            onDeleteClick = deleteCb,
                        )
                    }
                }
            }
        }
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            containerColor = YtSurface,
            titleContentColor = YtTextPrimary,
            textContentColor = YtTextSecondary,
            title = { Text("Delete all downloaded files?") },
            text = { Text("This will remove all ${uniqueDownloads.size} saved videos and songs from your Downloads folder.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearAllConfirm = false
                        uniqueDownloads.forEach { onDeleteDownload(it) }
                    },
                ) {
                    Text("Delete All", color = YtRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) {
                    Text("Cancel", color = YtTextPrimary)
                }
            },
        )
    }
}

@Composable
private fun ActiveDownloadingQueueRow(
    item: ActiveDownloadProgress,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val speedText = OfflineDownloadManager.formatSpeed(item.speedBytesPerSec)
    val thumbModel: Any? = remember(item.thumbnailUrl, item.youtubeVideoId, item.youtubeUrl) {
        when {
            item.thumbnailUrl.isNotBlank() -> item.thumbnailUrl
            item.youtubeVideoId.isNotBlank() && YouTubeLinkParser.parse(item.youtubeUrl) != null ->
                "https://img.youtube.com/vi/${item.youtubeVideoId}/hqdefault.jpg"
            else -> null
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = YtSurface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .let { mod ->
                if (onOpen != null) mod.clickable(onClick = onOpen) else mod
            }
            .testTag("downloading_row_${item.videoId}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(76.dp)
                    .aspectRatio(16f / 11f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(YtSurfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbModel != null) {
                    AsyncImage(
                        model = rememberOptimizedImageRequest(thumbModel, 240, 165),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.OndemandVideo,
                        contentDescription = null,
                        tint = YtTextSecondary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(3.dp),
                ) {
                    Text(
                        text = item.qualityLabel,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = item.title,
                    color = YtTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { item.progress },
                    color = when {
                        item.isCompleted -> EarningsGreenBright
                        item.isFailed -> Color(0xFFFF6B6B)
                        item.isPaused -> TaraGold
                        else -> YtRed
                    },
                    trackColor = Color(0xFF282828),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                )
                Text(
                    text = when {
                        item.isFailed -> "Failed • ${item.statusText}"
                        item.isPaused -> buildString {
                            append(item.statusText)
                            if (item.downloadedBytes > 0L) {
                                append(" • ${item.percent}%")
                            }
                        }
                        item.isCompleted -> item.statusText
                        else -> buildString {
                            append("${item.percent}%")
                            if (speedText.isNotBlank()) append(" • $speedText")
                            if (item.totalBytes > 0L) {
                                append(" • ${OfflineDownloadManager.formatBytes(item.downloadedBytes)}/${OfflineDownloadManager.formatBytes(item.totalBytes)}")
                            }
                        }
                    },
                    color = when {
                        item.isFailed -> Color(0xFFFF8A80)
                        item.isPaused -> TaraGold
                        item.isCompleted -> EarningsGreenBright
                        else -> YtTextSecondary
                    },
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!item.isCompleted) {
                if (item.isPaused || item.isFailed) {
                    IconButton(
                        onClick = onResume,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("resume_download_${item.videoId}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Resume download",
                            tint = YtBlueAccent,
                        )
                    }
                } else {
                    IconButton(
                        onClick = onPause,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("pause_download_${item.videoId}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Pause,
                            contentDescription = "Pause download",
                            tint = YtTextPrimary,
                        )
                    }
                }
            }

            if (onOpen != null) {
                IconButton(
                    onClick = onOpen,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_downloading_${item.videoId}"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open video",
                        tint = YtTextSecondary,
                    )
                }
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("remove_downloading_${item.videoId}"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Cancel download",
                    tint = YtTextSecondary,
                )
            }
        }
    }
}

@Composable
private fun DownloadedVideoRow(
    item: DownloadedVideoItem,
    thumbModel: Any?,
    loadThumbnail: Boolean = true,
    onThumbnailSettled: (() -> Unit)? = null,
    onPlayClick: () -> Unit,
    onOpenExternalClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val sizeText = remember(item.sizeBytes) {
        if (item.sizeBytes > 0L) OfflineDownloadManager.formatBytes(item.sizeBytes) else ""
    }
    val metaLine = remember(item.durationText, sizeText, item.qualityLabel) {
        buildString {
            val dur = item.durationText.takeIf { it.isNotBlank() && it != "0:00" }
            if (dur != null) {
                append(dur)
                if (sizeText.isNotBlank()) append("  |  ")
            } else if (item.qualityLabel.isNotBlank()) {
                append(item.qualityLabel)
                if (sizeText.isNotBlank()) append("  |  ")
            }
            append(sizeText)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onPlayClick)
            .padding(vertical = 6.dp)
            .testTag("downloaded_row_${item.videoId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(126.dp)
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(10.dp))
                .background(YtSurfaceVariant),
        ) {
            var thumbSettledEmitted by remember(item.videoId, thumbModel) { mutableStateOf(false) }
            LaunchedEffect(loadThumbnail, thumbModel, item.videoId) {
                if (loadThumbnail && thumbModel == null && !thumbSettledEmitted) {
                    thumbSettledEmitted = true
                    onThumbnailSettled?.invoke()
                }
            }
            if (loadThumbnail && thumbModel != null) {
                val dlThumbRequest = rememberOptimizedImageRequest(
                    data = thumbModel,
                    widthPx = 380,
                    heightPx = 240,
                )
                AsyncImage(
                    model = dlThumbRequest,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    onSuccess = {
                        if (!thumbSettledEmitted) {
                            thumbSettledEmitted = true
                            onThumbnailSettled?.invoke()
                        }
                    },
                    onError = {
                        if (!thumbSettledEmitted) {
                            thumbSettledEmitted = true
                            onThumbnailSettled?.invoke()
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.OndemandVideo,
                        contentDescription = item.title,
                        tint = YtTextSecondary,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            Surface(
                color = if (item.hasLocalVideoFile) Color(0xFF1B5E20).copy(alpha = 0.88f) else YtRed.copy(alpha = 0.88f),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp),
            ) {
                Text(
                    text = item.qualityLabel,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = YtTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.OndemandVideo,
                    contentDescription = null,
                    tint = YtTextSecondary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = metaLine.ifBlank { item.storageLabel },
                    color = YtTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("download_menu_${item.videoId}"),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More options",
                    tint = YtTextSecondary,
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.background(YtSurface),
            ) {
                DropdownMenuItem(
                    text = { Text("Play", color = YtTextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = YtTextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onPlayClick()
                    },
                )
                if (item.publicUriString.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Open in Storage", color = YtTextPrimary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = YtTextPrimary) },
                        onClick = {
                            menuExpanded = false
                            onOpenExternalClick()
                        },
                        modifier = Modifier.testTag("open_storage_${item.videoId}"),
                    )
                }
                HorizontalDivider(color = YtSurfaceVariant)
                DropdownMenuItem(
                    text = { Text("Delete", color = Color(0xFFFF8A80)) },
                    leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = Color(0xFFFF8A80)) },
                    onClick = {
                        menuExpanded = false
                        onDeleteClick()
                    },
                    modifier = Modifier.testTag("delete_download_${item.videoId}"),
                )
            }
        }
    }
}

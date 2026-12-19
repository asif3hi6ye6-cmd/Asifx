package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.offline.ActiveDownloadProgress
import com.example.data.offline.DownloadedVideoItem
import com.example.data.offline.OfflineDownloadManager
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.YtDivider
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@Composable
fun LiveDownloadBottomStrip(
    activeDownloads: List<ActiveDownloadProgress> = emptyList(),
    onExpandWindow: () -> Unit,
    onOpenAllDownloadsFolder: () -> Unit,
    activeDownloadsFlow: StateFlow<List<ActiveDownloadProgress>>? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onDismissSlot: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val observedDownloads by (activeDownloadsFlow ?: remember { MutableStateFlow(emptyList()) })
        .collectAsStateWithLifecycle()
    val resolvedDownloads = remember(activeDownloadsFlow, observedDownloads, activeDownloads) {
        (if (activeDownloadsFlow != null) observedDownloads else activeDownloads)
            .distinctBy { it.videoId }
    }

    AnimatedVisibility(
        visible = resolvedDownloads.isNotEmpty(),
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier,
    ) {
        val runningCount = resolvedDownloads.count { !it.isCompleted && !it.isFailed }
        val failedCount = resolvedDownloads.count { it.isFailed }
        val allCompleted = runningCount == 0 && failedCount == 0 && resolvedDownloads.isNotEmpty()
        val onlyFailed = runningCount == 0 && failedCount > 0

        Card(
            colors = CardDefaults.cardColors(containerColor = YtSurface),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        colors = when {
                            allCompleted -> listOf(EarningsGreenBright.copy(alpha = 0.7f), YtDivider)
                            onlyFailed -> listOf(Color(0xFFFF6B6B).copy(alpha = 0.75f), YtDivider)
                            else -> listOf(YtRed.copy(alpha = 0.75f), YtDivider)
                        },
                    ),
                    shape = RoundedCornerShape(16.dp),
                )
                .clickable(onClick = onExpandWindow)
                .testTag("live_download_progress_banner"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        allCompleted -> EarningsGreenBright.copy(alpha = 0.16f)
                                        onlyFailed -> Color(0xFFFF6B6B).copy(alpha = 0.18f)
                                        else -> YtRed.copy(alpha = 0.18f)
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = when {
                                    allCompleted -> Icons.Filled.CheckCircle
                                    onlyFailed -> Icons.Filled.ErrorOutline
                                    else -> Icons.Filled.Download
                                },
                                contentDescription = null,
                                tint = when {
                                    allCompleted -> EarningsGreenBright
                                    onlyFailed -> Color(0xFFFF6B6B)
                                    else -> YtRed
                                },
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = when {
                                    allCompleted -> "Download Complete (100%)"
                                    onlyFailed -> "Download Interrupted"
                                    else -> "Downloading $runningCount/${OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS} • Fast Mode"
                                },
                                color = YtTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            onClick = onOpenAllDownloadsFolder,
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("strip_all_downloads_folder_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Folder,
                                    contentDescription = "All Downloads Folder",
                                    tint = EarningsGreenBright,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "All Folder",
                                    color = YtTextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        IconButton(
                            onClick = onExpandWindow,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("toggle_download_window_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowUp,
                                contentDescription = "Open Download Window",
                                tint = YtTextPrimary,
                            )
                        }
                    }
                }

                resolvedDownloads.take(3).forEachIndexed { idx, item ->
                    key(item.videoId) {
                        CompactSlotProgressRow(
                            slotNumber = idx + 1,
                            item = item,
                            onDismissItem = onDismissSlot,
                        )
                    }
                }
                if (resolvedDownloads.size > 3) {
                    Text(
                        text = "+${resolvedDownloads.size - 3} more active — tap to view all ${resolvedDownloads.size}",
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactSlotProgressRow(
    slotNumber: Int,
    item: ActiveDownloadProgress,
    onDismissItem: ((String) -> Unit)? = null,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = item.progress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "slot_progress_$slotNumber",
    )
    val speedText = OfflineDownloadManager.formatSpeed(item.speedBytesPerSec)
    val bytesText = buildString {
        if (item.isFailed) {
            append(item.statusText)
        } else if (item.downloadedBytes > 0L) {
            append(OfflineDownloadManager.formatBytes(item.downloadedBytes))
            if (item.totalBytes > 0L) {
                append(" / ")
                append(OfflineDownloadManager.formatBytes(item.totalBytes))
            }
        } else {
            append(item.statusText)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = when {
                        item.isFailed -> Icons.Filled.ErrorOutline
                        item.isAudioOnly -> Icons.Filled.MusicNote
                        else -> Icons.Filled.VideoFile
                    },
                    contentDescription = null,
                    tint = when {
                        item.isCompleted -> EarningsGreenBright
                        item.isFailed -> Color(0xFFFF6B6B)
                        else -> YtTextSecondary
                    },
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "$slotNumber. ${item.title}",
                    color = YtTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (item.isFailed) {
                        "Failed"
                    } else {
                        buildString {
                            if (speedText.isNotBlank() && !item.isCompleted) {
                                append("$speedText • ")
                            }
                            append("${item.percent}%")
                        }
                    },
                    color = when {
                        item.isCompleted -> EarningsGreenBright
                        item.isFailed -> Color(0xFFFF6B6B)
                        else -> Color.White
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (item.isFailed && onDismissItem != null) {
                    IconButton(
                        onClick = { onDismissItem(item.videoId) },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Dismiss failed download",
                            tint = YtTextSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }

        LinearProgressIndicator(
            progress = { animatedProgress },
            color = when {
                item.isCompleted -> EarningsGreenBright
                item.isFailed -> Color(0xFFFF6B6B)
                else -> YtRed
            },
            trackColor = Color(0xFF242424),
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${item.qualityLabel} • $bytesText",
                color = if (item.isFailed) Color(0xFFFFAB91) else YtTextSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (item.isFailed) "Tap ×" else "${item.percent}/100%",
                color = when {
                    item.isCompleted -> EarningsGreenBright
                    item.isFailed -> Color(0xFFFF6B6B)
                    else -> YtTextSecondary
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadWindowBottomSheet(
    activeDownloads: List<ActiveDownloadProgress> = emptyList(),
    recentDownloads: List<DownloadedVideoItem>,
    onDismiss: () -> Unit,
    onOpenAllDownloadsFolder: () -> Unit,
    onPlayDownloaded: (DownloadedVideoItem) -> Unit,
    onOpenInDeviceStorage: (DownloadedVideoItem) -> Unit,
    activeDownloadsFlow: StateFlow<List<ActiveDownloadProgress>>? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onDismissSlot: ((String) -> Unit)? = null,
) {
    val observedDownloads by (activeDownloadsFlow ?: remember { MutableStateFlow(emptyList()) })
        .collectAsStateWithLifecycle()
    val resolvedDownloads = remember(activeDownloadsFlow, observedDownloads, activeDownloads) {
        (if (activeDownloadsFlow != null) observedDownloads else activeDownloads)
            .distinctBy { it.videoId }
    }
    val uniqueRecentDownloads = remember(recentDownloads) {
        recentDownloads.distinctBy { it.videoId }
    }
    val runningCount = resolvedDownloads.count { !it.isCompleted && !it.isFailed }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = YtSurface,
        contentColor = YtTextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = null,
                        tint = YtRed,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Download Window",
                            color = YtTextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Max ${OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS} at once • $runningCount/${OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS} active",
                            color = YtTextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }

                Button(
                    onClick = {
                        onDismiss()
                        onOpenAllDownloadsFolder()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("window_open_all_folder_button"),
                ) {
                    Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("All Folder", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (resolvedDownloads.isNotEmpty()) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                ) {
                    itemsIndexed(resolvedDownloads, key = { _, item -> item.videoId }) { index, item ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = YtSurfaceVariant),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.padding(12.dp)) {
                                CompactSlotProgressRow(
                                    slotNumber = index + 1,
                                    item = item,
                                    onDismissItem = onDismissSlot,
                                )
                            }
                        }
                    }
                }
            } else {
                Surface(
                    color = YtSurfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No active downloads right now. Tap Download on any Short or Video (up to ${OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS} together).",
                        color = YtTextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (uniqueRecentDownloads.isNotEmpty()) {
                Text(
                    text = "Saved in All Downloads (${uniqueRecentDownloads.size})",
                    color = YtTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )

                uniqueRecentDownloads.take(4).forEach { saved ->
                    Surface(
                        color = YtSurfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onDismiss()
                                onPlayDownloaded(saved)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play",
                                tint = EarningsGreenBright,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = saved.title,
                                    color = YtTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${saved.qualityLabel} • ${saved.storageLabel}",
                                    color = EarningsGreenBright,
                                    fontSize = 11.sp,
                                )
                            }
                            if (saved.publicUriString.isNotBlank()) {
                                IconButton(
                                    onClick = { onOpenInDeviceStorage(saved) },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = "Open in Device Storage",
                                        tint = YtTextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onOpenAllDownloadsFolder()
                },
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = YtTextPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open All Downloads Folder", color = YtTextPrimary, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

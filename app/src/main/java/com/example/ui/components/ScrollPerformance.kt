package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.data.model.VideoPost

/**
 * Standard Android spline-based fling behavior scaled by display density so
 * vertical feeds and horizontal shelves scroll smoothly without premature cancellation.
 */
@Composable
fun rememberFastSmoothFlingBehavior(): FlingBehavior = ScrollableDefaults.flingBehavior()

fun buildOptimizedImageRequest(
    context: Context,
    data: Any?,
    widthPx: Int,
    heightPx: Int,
    bitmapConfig: Bitmap.Config = Bitmap.Config.RGB_565,
): ImageRequest {
    val isLowRam = com.example.DevicePerformanceTier.isLowRamDevice(context)
    val isUltraLowRam = com.example.DevicePerformanceTier.isUltraLowRamDevice(context)
    val maxW = if (isUltraLowRam) 280 else 480
    val maxH = if (isUltraLowRam) 200 else 520
    val cappedW = widthPx.coerceAtMost(maxW)
    val cappedH = heightPx.coerceAtMost(maxH)
    val targetW = if (isUltraLowRam) cappedW.coerceAtMost(256) else if (isLowRam && cappedW > 360) (cappedW * 4) / 5 else cappedW
    val targetH = if (isUltraLowRam) cappedH.coerceAtMost(180) else if (isLowRam && cappedH > 280) (cappedH * 4) / 5 else cappedH
    return ImageRequest.Builder(context)
        .data(data)
        .size(targetW.coerceAtLeast(64), targetH.coerceAtLeast(64))
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .bitmapConfig(bitmapConfig)
        .allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isUltraLowRam)
        .crossfade(false)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .networkCachePolicy(CachePolicy.ENABLED)
        .build()
}

@Composable
fun rememberOptimizedImageRequest(
    data: Any?,
    widthPx: Int,
    heightPx: Int,
    bitmapConfig: Bitmap.Config = Bitmap.Config.RGB_565,
): ImageRequest {
    val context = LocalContext.current
    return remember(context, data, widthPx, heightPx, bitmapConfig) {
        buildOptimizedImageRequest(context, data, widthPx, heightPx, bitmapConfig)
    }
}

/**
 * Maps a LazyColumn/LazyRow visible item index (which may include headers or multi-column rows)
 * into the last visible video index in the underlying flat video list.
 */
fun computeMappedLastVideoIndex(
    lastLazyIndex: Int,
    headerItemsCount: Int = 0,
    itemsPerRow: Int = 1,
): Int {
    val safeHeaders = headerItemsCount.coerceAtLeast(0)
    val safePerRow = itemsPerRow.coerceAtLeast(1)
    val dataRowIndex = (lastLazyIndex - safeHeaders).coerceAtLeast(0)
    return ((dataRowIndex + 1) * safePerRow - 1).coerceAtLeast(0)
}

/**
 * Incremental thumbnail reveal controller: opens initial visible batch smoothly
 * and steps quickly with viewport so thumbnails never stall one-by-one.
 */
fun computeNextProgressiveLimit(
    currentLimit: Int,
    lastVisibleIndex: Int,
    totalItems: Int,
    batchSize: Int = 10,
): Int {
    if (totalItems <= 0) return 0
    val safeBatch = batchSize.coerceAtLeast(1)
    val viewportCeiling = (lastVisibleIndex + safeBatch).coerceAtLeast(safeBatch)
    return if (currentLimit < viewportCeiling) {
        (currentLimit + safeBatch).coerceAtMost(viewportCeiling).coerceAtMost(totalItems)
    } else {
        currentLimit.coerceAtMost(totalItems)
    }
}

fun computeBatchAlignedCeiling(
    lastVisibleIndex: Int,
    totalItems: Int,
    batchSize: Int = 10,
): Int {
    if (totalItems <= 0) return 0
    val safeBatch = batchSize.coerceAtLeast(1)
    val safeLast = lastVisibleIndex.coerceAtLeast(0)
    val batchNumber = (safeLast / safeBatch) + 1
    return (batchNumber * safeBatch).coerceAtMost(totalItems)
}

class ProgressiveThumbnailGate(
    initialLimit: Int,
    totalItems: Int,
    private val stepBatchSize: Int,
) {
    private var itemCount: Int = totalItems.coerceAtLeast(0)
    private val baseInitialLimit: Int = initialLimit.coerceAtLeast(1)

    var revealedLimit by mutableIntStateOf(initialLimit.coerceIn(0, itemCount))
        private set

    var settledRevision by mutableIntStateOf(0)
        private set

    private val settledIndices = HashSet<Int>()

    fun updateTotalItems(newTotal: Int) {
        val safeTotal = newTotal.coerceAtLeast(0)
        itemCount = safeTotal
        if (safeTotal == 0) {
            revealedLimit = 0
            settledIndices.clear()
        } else {
            settledIndices.removeAll { it >= safeTotal }
            if (revealedLimit == 0) {
                revealedLimit = baseInitialLimit.coerceAtMost(safeTotal)
            } else if (revealedLimit > safeTotal) {
                revealedLimit = safeTotal
            }
        }
    }

    fun canLoadThumbnail(index: Int): Boolean = index in 0 until revealedLimit

    fun settledCountInActiveBatch(): Int = settledIndices.count { it in 0 until revealedLimit }

    fun isActiveBatchSettled(): Boolean {
        if (revealedLimit <= 0 || revealedLimit >= itemCount) return true
        val threshold = (revealedLimit - 1).coerceAtLeast(1)
        return settledCountInActiveBatch() >= threshold
    }

    fun advanceNextBatch(): Boolean {
        if (itemCount <= 0 || revealedLimit >= itemCount) return false
        val next = (revealedLimit + stepBatchSize).coerceAtMost(itemCount)
        if (next == revealedLimit) return false
        revealedLimit = next
        settledRevision += 1
        return true
    }

    fun markSettled(index: Int, lastVisibleIndex: Int) {
        if (itemCount <= 0 || index < 0) return
        val effectiveLastVisible = maxOf(index, lastVisibleIndex)
        if (settledIndices.add(index)) {
            settledRevision += 1
            val ceiling = computeBatchAlignedCeiling(
                lastVisibleIndex = (effectiveLastVisible + stepBatchSize).coerceAtMost((itemCount - 1).coerceAtLeast(0)),
                totalItems = itemCount,
                batchSize = stepBatchSize,
            )
            if (isActiveBatchSettled() && revealedLimit < ceiling) {
                revealedLimit = (revealedLimit + stepBatchSize).coerceAtMost(ceiling).coerceAtMost(itemCount)
            }
        }
    }

    fun stepTowardViewport(lastVisibleIndex: Int) {
        if (itemCount <= 0) return
        revealedLimit = computeNextProgressiveLimit(
            currentLimit = revealedLimit,
            lastVisibleIndex = lastVisibleIndex,
            totalItems = itemCount,
            batchSize = stepBatchSize,
        )
        settledRevision += 1
    }
}

@Composable
fun rememberProgressiveThumbnailGate(
    listState: LazyListState,
    totalItems: Int,
    initialBatchSize: Int = 10,
    stepBatchSize: Int = 10,
    batchIntervalMs: Long = 280L,
    isOnline: Boolean = true,
    headerItemsCount: Int = 0,
    itemsPerRow: Int = 1,
): ProgressiveThumbnailGate {
    val context = LocalContext.current
    val isLowRam = remember(context) { com.example.DevicePerformanceTier.isLowRamDevice(context) }
    val isUltraLowRam = remember(context) { com.example.DevicePerformanceTier.isUltraLowRamDevice(context) }
    val effectiveInitialBatch = remember(initialBatchSize, isLowRam, isUltraLowRam) {
        com.example.DevicePerformanceTier.progressiveBatchSizeForTier(
            isLowRam = isLowRam,
            isUltraLowRam = isUltraLowRam,
            requestedBatch = initialBatchSize,
        )
    }
    val effectiveStepBatch = remember(stepBatchSize, isLowRam, isUltraLowRam) {
        com.example.DevicePerformanceTier.progressiveBatchSizeForTier(
            isLowRam = isLowRam,
            isUltraLowRam = isUltraLowRam,
            requestedBatch = stepBatchSize,
        )
    }
    val effectiveIntervalMs = remember(batchIntervalMs, isLowRam, isUltraLowRam) {
        com.example.DevicePerformanceTier.progressiveIntervalMsForTier(
            isLowRam = isLowRam,
            isUltraLowRam = isUltraLowRam,
            requestedMs = batchIntervalMs,
        )
    }

    val gate = remember(effectiveInitialBatch, effectiveStepBatch) {
        ProgressiveThumbnailGate(
            initialLimit = effectiveInitialBatch.coerceAtMost(totalItems.coerceAtLeast(0)),
            totalItems = totalItems,
            stepBatchSize = effectiveStepBatch,
        )
    }
    gate.updateTotalItems(totalItems)
    val lastVisibleVideoIndex by remember(listState, headerItemsCount, itemsPerRow) {
        derivedStateOf {
            val lastLazyIdx = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            computeMappedLastVideoIndex(
                lastLazyIndex = lastLazyIdx,
                headerItemsCount = headerItemsCount,
                itemsPerRow = itemsPerRow,
            )
        }
    }
    LaunchedEffect(
        gate,
        lastVisibleVideoIndex,
        listState.isScrollInProgress,
        totalItems,
        isOnline,
        isUltraLowRam,
        effectiveStepBatch,
        effectiveInitialBatch,
        effectiveIntervalMs,
        gate.settledRevision,
        gate.revealedLimit,
    ) {
        if (totalItems <= 0) return@LaunchedEffect
        val targetCeiling = computeBatchAlignedCeiling(
            lastVisibleIndex = (lastVisibleVideoIndex + effectiveStepBatch).coerceAtMost((totalItems - 1).coerceAtLeast(0)),
            totalItems = totalItems,
            batchSize = effectiveStepBatch,
        ).coerceAtLeast(effectiveInitialBatch.coerceAtMost(totalItems.coerceAtLeast(0)))
        if (gate.revealedLimit >= targetCeiling) return@LaunchedEffect

        if (gate.isActiveBatchSettled()) {
            if (listState.isScrollInProgress) {
                kotlinx.coroutines.delay(if (isUltraLowRam) 240L else 100L)
            } else if (isUltraLowRam) {
                kotlinx.coroutines.delay(140L)
            }
            gate.advanceNextBatch()
        } else if (isOnline) {
            // Wait gently so weak/1GB RAM phones cache thumbnails smoothly in small waves without stalling.
            val stallWaitMs = maxOf(1_800L, effectiveIntervalMs * 5L)
            kotlinx.coroutines.delay(stallWaitMs)
            if (gate.revealedLimit < targetCeiling) {
                gate.advanceNextBatch()
            }
        }
    }
    return gate
}

/**
 * Prefetches at most 1 upcoming video thumbnail strictly within the active progressive budget
 * so weak connections and 1GB RAM devices are never flooded with parallel image downloads.
 */
@Composable
fun PrefetchVideoThumbnailsEffect(
    listState: LazyListState,
    videos: List<VideoPost>,
    thumbWidthPx: Int = 640,
    thumbHeightPx: Int = 360,
    prefetchAheadCount: Int = 1,
    maxAllowedIndex: Int = videos.lastIndex,
    isOnline: Boolean = true,
    headerItemsCount: Int = 0,
    itemsPerRow: Int = 1,
) {
    val context = LocalContext.current
    val isUltraLowRam = remember(context) { com.example.DevicePerformanceTier.isUltraLowRamDevice(context) }
    val effectiveAheadCount = if (isUltraLowRam) 0 else prefetchAheadCount.coerceIn(0, 1)
    val lastVisibleVideoIndex by remember(listState, headerItemsCount, itemsPerRow) {
        derivedStateOf {
            val lastLazyIdx = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            computeMappedLastVideoIndex(
                lastLazyIndex = lastLazyIdx,
                headerItemsCount = headerItemsCount,
                itemsPerRow = itemsPerRow,
            )
        }
    }

    val prefetchedUrls = remember(thumbWidthPx, thumbHeightPx) { HashSet<String>() }

    LaunchedEffect(lastVisibleVideoIndex, videos, thumbWidthPx, thumbHeightPx, maxAllowedIndex, isOnline, effectiveAheadCount) {
        if (!isOnline || effectiveAheadCount <= 0 || videos.isEmpty() || maxAllowedIndex < 0) return@LaunchedEffect
        kotlinx.coroutines.delay(150L)
        if (prefetchedUrls.size > 120) {
            prefetchedUrls.clear()
        }
        val loader = context.imageLoader
        val start = lastVisibleVideoIndex.coerceIn(0, videos.lastIndex)
        val ceiling = minOf(maxAllowedIndex, videos.lastIndex)
        val end = (start + effectiveAheadCount).coerceAtMost(ceiling)
        for (i in start..end) {
            val url = videos[i].thumbnailUrl
            if (url.isNotBlank() && prefetchedUrls.add(url)) {
                loader.enqueue(buildOptimizedImageRequest(context, url, thumbWidthPx, thumbHeightPx))
            }
        }
    }
}

/**
 * Stable per-item wrapper that memoizes all action closures per video ID so Compose
 * skips unchanged feed cards during fast scrolling and like/subscribe state updates.
 */
@Composable
fun StableVideoFeedCard(
    video: VideoPost,
    onVideoClick: (VideoPost) -> Unit,
    onChannelClick: (String) -> Unit,
    onMoreClick: (VideoPost) -> Unit,
    onDownloadClick: ((VideoPost) -> Unit)? = null,
    isLiked: Boolean = false,
    isSubscribed: Boolean = false,
    channelSubscribersCount: Long? = null,
    onLikeClick: ((VideoPost) -> Unit)? = null,
    onShareClick: ((VideoPost) -> Unit)? = null,
    onSubscribeClick: ((VideoPost) -> Unit)? = null,
    compactGrid: Boolean = false,
    adSlotOffset: Int = 0,
    onOpenSponsoredAd: (() -> Unit)? = null,
    loadThumbnail: Boolean = true,
    onThumbnailSettled: (() -> Unit)? = null,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
) {
    val latestVideo by androidx.compose.runtime.rememberUpdatedState(video)
    val latestOnVideoClick by androidx.compose.runtime.rememberUpdatedState(onVideoClick)
    val latestOnChannelClick by androidx.compose.runtime.rememberUpdatedState(onChannelClick)
    val latestOnMoreClick by androidx.compose.runtime.rememberUpdatedState(onMoreClick)
    val latestOnDownloadClick by androidx.compose.runtime.rememberUpdatedState(onDownloadClick)
    val latestOnLikeClick by androidx.compose.runtime.rememberUpdatedState(onLikeClick)
    val latestOnShareClick by androidx.compose.runtime.rememberUpdatedState(onShareClick)
    val latestOnSubscribeClick by androidx.compose.runtime.rememberUpdatedState(onSubscribeClick)

    val clickCb = remember(video.id) { { latestOnVideoClick(latestVideo) } }
    val channelCb = remember(video.channelId) { { latestOnChannelClick(latestVideo.channelId) } }
    val moreCb = remember(video.id) { { latestOnMoreClick(latestVideo) } }
    val downloadCb: (() -> Unit)? = remember(video.id, onDownloadClick != null) {
        if (onDownloadClick != null) {
            { latestOnDownloadClick?.invoke(latestVideo) }
        } else {
            null
        }
    }
    val likeCb: (() -> Unit)? = remember(video.id, onLikeClick != null) {
        if (onLikeClick != null) {
            { latestOnLikeClick?.invoke(latestVideo) }
        } else {
            null
        }
    }
    val shareCb: (() -> Unit)? = remember(video.id, onShareClick != null) {
        if (onShareClick != null) {
            { latestOnShareClick?.invoke(latestVideo) }
        } else {
            null
        }
    }
    val subscribeCb: (() -> Unit)? = remember(video.id, onSubscribeClick != null) {
        if (onSubscribeClick != null) {
            { latestOnSubscribeClick?.invoke(latestVideo) }
        } else {
            null
        }
    }

    YouTubeVideoCard(
        video = video,
        onClick = clickCb,
        onChannelClick = channelCb,
        onMoreClick = moreCb,
        compactGrid = compactGrid,
        onDownloadClick = downloadCb,
        isLiked = isLiked,
        isSubscribed = isSubscribed,
        channelSubscribersCount = channelSubscribersCount,
        onLikeClick = likeCb,
        onShareClick = shareCb,
        onSubscribeClick = subscribeCb,
        adSlotOffset = adSlotOffset,
        onOpenSponsoredAd = onOpenSponsoredAd,
        loadThumbnail = loadThumbnail,
        onThumbnailSettled = onThumbnailSettled,
        modifier = modifier,
    )
}

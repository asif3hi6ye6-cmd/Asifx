package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.EarningsCalculator
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.google.firebase.Timestamp
import java.util.concurrent.TimeUnit

private val SHORT_CARD_SCRIM_BRUSH = Brush.verticalGradient(
    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
    startY = 180f,
)

@Composable
fun ChannelAvatar(
    name: String,
    avatarUrl: String,
    sizeDp: Int = 36,
    loadAvatar: Boolean = true,
    onAvatarSettled: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "S"
    var avatarSettledEmitted by remember(name, avatarUrl) { mutableStateOf(false) }
    LaunchedEffect(loadAvatar, avatarUrl, onAvatarSettled) {
        if (loadAvatar && avatarUrl.isBlank() && !avatarSettledEmitted) {
            avatarSettledEmitted = true
            onAvatarSettled?.invoke()
        }
    }
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color(0xFF455A64)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (sizeDp * 0.42f).sp,
        )
        if (loadAvatar && avatarUrl.isNotBlank()) {
            val avatarRequest = rememberOptimizedImageRequest(
                data = avatarUrl,
                widthPx = 128,
                heightPx = 128,
            )
            AsyncImage(
                model = avatarRequest,
                contentDescription = "$name avatar",
                contentScale = ContentScale.Crop,
                onSuccess = {
                    if (!avatarSettledEmitted) {
                        avatarSettledEmitted = true
                        onAvatarSettled?.invoke()
                    }
                },
                onError = {
                    if (!avatarSettledEmitted) {
                        avatarSettledEmitted = true
                        onAvatarSettled?.invoke()
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun YouTubeVideoCard(
    video: VideoPost,
    onClick: () -> Unit,
    onChannelClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    compactGrid: Boolean = false,
    onDownloadClick: (() -> Unit)? = null,
    isLiked: Boolean = false,
    isSubscribed: Boolean = false,
    channelSubscribersCount: Long? = null,
    onLikeClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    onSubscribeClick: (() -> Unit)? = null,
    adSlotOffset: Int = 0,
    onOpenSponsoredAd: (() -> Unit)? = null,
    loadThumbnail: Boolean = true,
    onThumbnailSettled: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("video_card_${video.id}"),
    ) {
        var isThumbLoading by remember(video.id, video.thumbnailUrl) {
            mutableStateOf(video.thumbnailUrl.isNotBlank())
        }
        LaunchedEffect(loadThumbnail, video.id, video.thumbnailUrl) {
            if (loadThumbnail && video.thumbnailUrl.isBlank()) {
                isThumbLoading = false
                onThumbnailSettled?.invoke()
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(if (compactGrid) Modifier.clip(RoundedCornerShape(10.dp)) else Modifier)
                .background(YtSurfaceVariant),
        ) {
            if (loadThumbnail && video.thumbnailUrl.isNotBlank()) {
                val thumbRequest = rememberOptimizedImageRequest(
                    data = video.thumbnailUrl,
                    widthPx = if (compactGrid) 426 else 640,
                    heightPx = if (compactGrid) 240 else 360,
                )
                AsyncImage(
                    model = thumbRequest,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    onLoading = { isThumbLoading = true },
                    onSuccess = {
                        isThumbLoading = false
                        onThumbnailSettled?.invoke()
                    },
                    onError = {
                        isThumbLoading = false
                        onThumbnailSettled?.invoke()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (!loadThumbnail || isThumbLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1C22)),
                )
            }

            // Duration or LIVE badge (only shown once real duration or LIVE status is known)
            val isLive = video.parsedType == VideoType.LIVE || video.durationText.equals("LIVE", ignoreCase = true)
            if (isLive || video.durationText.isNotBlank()) {
                Surface(
                    color = if (isLive) YtRed else Color.Black.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                ) {
                    Text(
                        text = if (isLive) "● LIVE" else video.durationText,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (compactGrid) 4.dp else 12.dp,
                    end = 4.dp,
                    top = 10.dp,
                    bottom = if (onLikeClick != null || onShareClick != null || onSubscribeClick != null) 8.dp else 14.dp,
                ),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    color = YtTextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    fontSize = if (compactGrid) 14.sp else 15.sp,
                    lineHeight = if (compactGrid) 18.sp else 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                val viewsAndTimeLine = remember(video.id, video.viewsCount, video.createdAt?.seconds) {
                    val viewsStr = "${EarningsCalculator.formatCompactCount(video.viewsCount)} views"
                    val timeStr = formatRelativeTime(video.createdAt)
                    "$viewsStr • $timeStr"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = video.channelName,
                        color = YtTextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable(onClick = onChannelClick)
                            .padding(vertical = 2.dp),
                    )
                    Text(
                        text = " • $viewsAndTimeLine",
                        color = YtTextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onDownloadClick != null) {
                IconButton(
                    onClick = onDownloadClick,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("card_download_${video.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = "Download",
                        tint = YtTextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More options",
                    tint = YtTextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (onLikeClick != null || onShareClick != null || onSubscribeClick != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (compactGrid) 4.dp else 12.dp,
                        end = if (compactGrid) 4.dp else 12.dp,
                        bottom = 6.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onLikeClick != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onLikeClick)
                            .testTag("card_like_${video.id}"),
                    ) {
                        Surface(
                            color = if (isLiked) YtRed.copy(alpha = 0.2f) else YtSurfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                    contentDescription = "Like",
                                    tint = if (isLiked) YtRed else YtTextPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = EarningsCalculator.formatCompactCount(video.likesCount),
                                    color = if (isLiked) Color.White else YtTextPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
                if (onShareClick != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onShareClick)
                            .testTag("card_share_${video.id}"),
                    ) {
                        Surface(
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "Share",
                                    tint = YtTextPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = EarningsCalculator.formatCompactCount(video.sharesCount),
                                    color = YtTextPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
                if (onSubscribeClick != null) {
                    val resolvedSubsCount = (channelSubscribersCount ?: if (isSubscribed) 1L else 0L).coerceAtLeast(0L)
                    val subsLabel = " • ${EarningsCalculator.formatCompactCount(resolvedSubsCount)}"
                    Surface(
                        onClick = onSubscribeClick,
                        color = if (isSubscribed) YtSurfaceVariant else Color.White,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("card_subscribe_${video.id}"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = if (isSubscribed) "Subscribed$subsLabel" else "Subscribe$subsLabel",
                                color = if (isSubscribed) YtTextPrimary else Color.Black,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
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
fun ShortShelfCard(
    video: VideoPost,
    onClick: () -> Unit,
    adSlotOffset: Int = 0,
    onOpenSponsoredAd: (() -> Unit)? = null,
    loadThumbnail: Boolean = true,
    onThumbnailSettled: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var isShortThumbLoading by remember(video.id, video.thumbnailUrl) {
        mutableStateOf(video.thumbnailUrl.isNotBlank())
    }
    LaunchedEffect(loadThumbnail, video.id, video.thumbnailUrl) {
        if (loadThumbnail && video.thumbnailUrl.isBlank()) {
            isShortThumbLoading = false
            onThumbnailSettled?.invoke()
        }
    }
    Box(
        modifier = modifier
            .width(142.dp)
            .height(236.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(YtSurfaceVariant)
            .clickable(onClick = onClick)
            .testTag("short_card_${video.id}"),
    ) {
        if (loadThumbnail && video.thumbnailUrl.isNotBlank()) {
            val shortThumbRequest = rememberOptimizedImageRequest(
                data = video.thumbnailUrl,
                widthPx = 320,
                heightPx = 520,
            )
            AsyncImage(
                model = shortThumbRequest,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                onLoading = { isShortThumbLoading = true },
                onSuccess = {
                    isShortThumbLoading = false
                    onThumbnailSettled?.invoke()
                },
                onError = {
                    isShortThumbLoading = false
                    onThumbnailSettled?.invoke()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!loadThumbnail || isShortThumbLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A1C22)),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SHORT_CARD_SCRIM_BRUSH),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp),
        ) {
            Text(
                text = video.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp,
            )
            Spacer(modifier = Modifier.height(3.dp))
            val shortViewsText = remember(video.id, video.viewsCount) {
                "${EarningsCalculator.formatCompactCount(video.viewsCount)} views"
            }
            Text(
                text = shortViewsText,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
            )
        }
    }
}

private val SKELETON_CARD_COLOR = Color(0xFF232323)

@Composable
fun YouTubeLoadingFeedSkeleton(
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "yt_skeleton_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.50f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "yt_pulse_alpha",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("youtube_loading_skeleton"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = pulseAlpha },
        ) {
            repeat(3) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(SKELETON_CARD_COLOR),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(SKELETON_CARD_COLOR),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.88f)
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(SKELETON_CARD_COLOR),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.56f)
                                    .height(11.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(SKELETON_CARD_COLOR),
                            )
                        }
                    }
                }
            }
        }
        PremiumCircularLoadingOrb(
            sizeDp = 40,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 74.dp),
        )
        BottomGrowingLoadingStrip(
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

fun formatRelativeTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "Just now"
    val diffMs = (System.currentTimeMillis() - (timestamp.seconds * 1000L)).coerceAtLeast(0L)
    val mins = TimeUnit.MILLISECONDS.toMinutes(diffMs)
    val hours = TimeUnit.MILLISECONDS.toHours(diffMs)
    val days = TimeUnit.MILLISECONDS.toDays(diffMs)
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "${mins}m ago"
        hours < 24 -> "${hours}h ago"
        days < 7 -> "${days}d ago"
        days < 30 -> "${days / 7}w ago"
        else -> "${days / 30}mo ago"
    }
}

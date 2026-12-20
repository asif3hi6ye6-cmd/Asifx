package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.CategoryRecommendationEngine
import com.example.data.model.ParsedYouTubeLink
import com.example.data.model.SocialMediaLinkHelper
import com.example.data.model.VideoType
import com.example.data.model.YouTubeLinkParser
import com.example.data.network.YouTubeMetadataFetcher
import com.example.ui.components.YouTubeWebPlayer
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.TaraGold
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtChipSelectedBg
import com.example.ui.theme.YtChipSelectedText
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary

import kotlinx.coroutines.withTimeoutOrNull

private val PUBLISH_CATEGORIES = CategoryRecommendationEngine.PUBLISH_CATEGORIES

enum class PublishMode(val label: String) {
    LONG_VIDEO("Long Video"),
    SHORT_VIDEO("Short Video"),
    CHANNEL_SYNC("Channel"),
    LIVE("Live"),
    POST("Post"),
}

@Composable
fun PublishLinkScreen(
    isPublishing: Boolean,
    initialMode: PublishMode = PublishMode.LONG_VIDEO,
    onClose: () -> Unit,
    onPublishVideo: (
        youtubeUrl: String,
        title: String,
        description: String,
        category: String,
        duration: String,
        type: VideoType,
        thumbnailUrl: String,
        creatorAdUrl: String,
        creatorAdTitle: String,
    ) -> Unit,
    onPublishCommunityPost: (content: String, linkedUrl: String) -> Unit,
    onLinkYouTubeChannel: ((channelUrlOrHandle: String, creatorAdUrl: String, creatorAdTitle: String) -> Unit)? = null,
    isOnline: Boolean = true,
    onRetryConnectivity: () -> Unit = {},
    publishError: String? = null,
    onClearPublishError: () -> Unit = {},
    onQuickDownloadUrl: ((String) -> Unit)? = null,
    onOpenWebsiteSetup: ((String) -> Unit)? = null,
    onOpenTvChannels: (() -> Unit)? = null,
    onOpenInAppVideoUrl: ((String) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") savedDefaultCreatorAdUrl: String = "",
    @Suppress("UNUSED_PARAMETER") savedDefaultCreatorAdTitle: String = "",
    existingVideoKeys: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = !isPublishing, onBack = onClose)

    val context = LocalContext.current

    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }

    // Separate link inputs per mode so Long Video & Short Video never mix
    var longUrl by remember { mutableStateOf("") }
    var shortUrl by remember { mutableStateOf("") }
    var liveUrl by remember { mutableStateOf("") }

    var title by remember { mutableStateOf("") }
    var durationText by remember { mutableStateOf("") }
    var category by remember(initialMode) {
        mutableStateOf(
            when (initialMode) {
                PublishMode.LIVE -> "Live"
                PublishMode.SHORT_VIDEO -> "Mixes"
                else -> "Music"
            }
        )
    }
    var description by remember { mutableStateOf("") }
    var authorHint by remember { mutableStateOf("") }
    var resolvedThumbnailUrl by remember { mutableStateOf("") }
    var resolvedCanonicalUrl by remember { mutableStateOf("") }
    var resolvedLiveLink by remember { mutableStateOf<ParsedYouTubeLink?>(null) }

    var userEditedTitle by remember { mutableStateOf(false) }
    var userEditedDuration by remember { mutableStateOf(false) }
    var userEditedCategory by remember { mutableStateOf(false) }
    var userEditedDesc by remember { mutableStateOf(false) }

    var isFetchingMeta by remember { mutableStateOf(false) }
    var previewLivePlayer by remember { mutableStateOf(false) }
    var showOptionalDetails by remember { mutableStateOf(false) }

    // Community Post & Channel Sync fields
    var postContent by remember { mutableStateOf("") }
    var postLinkedUrl by remember { mutableStateOf("") }
    var channelSyncUrl by remember { mutableStateOf("") }

    val activeUrl = when (selectedMode) {
        PublishMode.LONG_VIDEO -> longUrl
        PublishMode.SHORT_VIDEO -> shortUrl
        PublishMode.CHANNEL_SYNC -> channelSyncUrl
        PublishMode.LIVE -> liveUrl
        PublishMode.POST -> postLinkedUrl
    }

    val activeVideoType = when (selectedMode) {
        PublishMode.SHORT_VIDEO -> VideoType.SHORT
        PublishMode.LIVE -> VideoType.LIVE
        else -> VideoType.VIDEO
    }

    val directParsedLink = remember(activeUrl) {
        YouTubeLinkParser.parse(activeUrl)
    }
    val parsedChannelSyncPreview = remember(channelSyncUrl) {
        if (channelSyncUrl.isBlank()) null else YouTubeLinkParser.parseChannel(channelSyncUrl)
    }
    val effectiveParsedLink = directParsedLink ?: resolvedLiveLink
    val cleanActiveHttpUrl = remember(activeUrl) {
        SocialMediaLinkHelper.extractOrCleanUrl(activeUrl)
    }
    val isValidGeneralHttp = remember(cleanActiveHttpUrl) {
        SocialMediaLinkHelper.isValidHttpUrl(cleanActiveHttpUrl)
    }

    LaunchedEffect(activeUrl) {
        resolvedLiveLink = null
        userEditedTitle = false
        userEditedDuration = false
        userEditedCategory = false
        userEditedDesc = false
        onClearPublishError()
    }

    LaunchedEffect(selectedMode) {
        onClearPublishError()
        if (!userEditedCategory && selectedMode != PublishMode.POST && selectedMode != PublishMode.CHANNEL_SYNC) {
            category = when (selectedMode) {
                PublishMode.LIVE -> "Live"
                PublishMode.SHORT_VIDEO -> "Mixes"
                else -> "Music"
            }
        }
    }

    // Auto-resolve Live channel/handle links & fetch Title, Timer/Duration, Category, and Thumbnail
    LaunchedEffect(activeUrl, selectedMode) {
        if (selectedMode == PublishMode.POST || selectedMode == PublishMode.CHANNEL_SYNC) return@LaunchedEffect
        val trimmed = activeUrl.trim()
        if (trimmed.isEmpty()) {
            if (!userEditedTitle) title = ""
            if (!userEditedDuration) durationText = ""
            if (!userEditedDesc) description = ""
            authorHint = ""
            resolvedThumbnailUrl = ""
            resolvedCanonicalUrl = ""
            resolvedLiveLink = null
            previewLivePlayer = false
            isFetchingMeta = false
            return@LaunchedEffect
        }

        val immediate = directParsedLink
        if (immediate != null) {
            isFetchingMeta = true
            previewLivePlayer = false
            resolvedCanonicalUrl = immediate.canonicalUrl
            resolvedThumbnailUrl = immediate.thumbnailUrl
            val fetched = withTimeoutOrNull(5200L) {
                YouTubeMetadataFetcher.fetch(immediate.canonicalUrl, activeVideoType)
            }
            if (fetched != null) {
                if (!userEditedTitle) title = fetched.title
                if (!userEditedDuration) durationText = fetched.durationText
                if (!userEditedCategory) category = fetched.category
                if (!userEditedDesc) description = fetched.keywords
                authorHint = fetched.authorName
                if (fetched.thumbnailUrl.startsWith("http")) {
                    resolvedThumbnailUrl = fetched.thumbnailUrl
                }
                if (fetched.resolvedCanonicalUrl.isNotBlank()) {
                    resolvedCanonicalUrl = fetched.resolvedCanonicalUrl
                }
            } else {
                if (!userEditedTitle) {
                    title = when (activeVideoType) {
                        VideoType.SHORT -> "YouTube Short (${immediate.videoId})"
                        VideoType.LIVE -> "YouTube Live (${immediate.videoId})"
                        VideoType.VIDEO -> "YouTube Video (${immediate.videoId})"
                    }
                }
                if (!userEditedDuration) {
                    durationText = if (activeVideoType == VideoType.LIVE) "LIVE" else ""
                }
            }
            isFetchingMeta = false
        } else if (YouTubeLinkParser.looksLikeYouTubeUrl(trimmed)) {
            isFetchingMeta = true
            previewLivePlayer = false
            val resolved = withTimeoutOrNull(5500L) {
                YouTubeMetadataFetcher.resolveYouTubeLink(trimmed, activeVideoType)
            }
            if (resolved != null) {
                val (link, fetched) = resolved
                resolvedLiveLink = link
                resolvedCanonicalUrl = fetched.resolvedCanonicalUrl.ifBlank { link.canonicalUrl }
                resolvedThumbnailUrl = fetched.thumbnailUrl.ifBlank { link.thumbnailUrl }
                if (!userEditedTitle) title = fetched.title
                if (!userEditedDuration) durationText = fetched.durationText
                if (!userEditedCategory) category = fetched.category
                if (!userEditedDesc) description = fetched.keywords
                authorHint = fetched.authorName
            }
            isFetchingMeta = false
        } else if (SocialMediaLinkHelper.isValidHttpUrl(SocialMediaLinkHelper.extractOrCleanUrl(trimmed))) {
            val cleanHttp = SocialMediaLinkHelper.extractOrCleanUrl(trimmed)
            isFetchingMeta = true
            previewLivePlayer = false
            resolvedLiveLink = null
            resolvedCanonicalUrl = cleanHttp
            resolvedThumbnailUrl = SocialMediaLinkHelper.fallbackThumbnailUrl(cleanHttp)
            val fetched = withTimeoutOrNull(5200L) {
                YouTubeMetadataFetcher.fetchDownloadMetadata(cleanHttp, activeVideoType)
            }
            if (fetched != null) {
                if (!userEditedTitle) {
                    title = fetched.title.ifBlank { "${SocialMediaLinkHelper.detectPlatformLabel(cleanHttp)} Link" }
                }
                if (!userEditedDuration) {
                    durationText = fetched.durationText.ifBlank {
                        if (activeVideoType == VideoType.LIVE) "LIVE" else ""
                    }
                }
                if (!userEditedCategory) category = fetched.category
                if (!userEditedDesc) description = fetched.keywords
                authorHint = fetched.authorName.ifBlank { SocialMediaLinkHelper.detectPlatformLabel(cleanHttp) }
                if (fetched.thumbnailUrl.startsWith("http")) {
                    resolvedThumbnailUrl = fetched.thumbnailUrl
                }
                if (fetched.resolvedCanonicalUrl.isNotBlank()) {
                    resolvedCanonicalUrl = fetched.resolvedCanonicalUrl
                }
            } else {
                if (!userEditedTitle) {
                    title = "${SocialMediaLinkHelper.detectPlatformLabel(cleanHttp)} Link"
                }
                if (!userEditedDuration) {
                    durationText = if (activeVideoType == VideoType.LIVE) "LIVE" else ""
                }
                authorHint = SocialMediaLinkHelper.detectPlatformLabel(cleanHttp)
            }
            isFetchingMeta = false
        } else {
            resolvedLiveLink = null
            if (!userEditedTitle) title = ""
            if (!userEditedDuration) durationText = ""
            if (!userEditedDesc) description = ""
            authorHint = ""
            resolvedThumbnailUrl = ""
            resolvedCanonicalUrl = ""
            previewLivePlayer = false
            isFetchingMeta = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxSize(),
        ) {
            // Clean YouTube-style header matching Screenshot 3
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onClose,
                        enabled = !isPublishing,
                        modifier = Modifier.testTag("publish_close_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = YtTextPrimary)
                    }
                    Text(
                        text = when (selectedMode) {
                            PublishMode.LONG_VIDEO -> "Publish Video Link"
                            PublishMode.SHORT_VIDEO -> "Publish Short Link"
                            PublishMode.CHANNEL_SYNC -> "Connect YouTube Channel"
                            PublishMode.LIVE -> "Publish Live Link"
                            PublishMode.POST -> "Create Community Post"
                        },
                        color = YtTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        color = YtSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(
                            text = "Public",
                            color = EarningsGreenBright,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!isOnline) {
                    Surface(
                        color = Color(0xFF2D1B0E),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFFFFB300).copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "No Internet — Turn on data or Wi-Fi to fetch & publish online links",
                                color = YtTextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                onClick = onRetryConnectivity,
                                color = YtSurfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "Retry",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
                // Creator Link & Sponsor Info Banner
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF17261B)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, EarningsGreenBright.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            tint = EarningsGreenBright,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Paste a YouTube, video, or blog link — title & real duration load automatically.",
                            color = EarningsGreenBright,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                if (selectedMode == PublishMode.CHANNEL_SYNC && onLinkYouTubeChannel != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = YtSurface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, EarningsGreenBright.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Connect YouTube Channel",
                                color = YtTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Paste a YouTube @handle or channel link to import and sync videos & Shorts automatically.",
                                color = YtTextSecondary,
                                fontSize = 12.sp,
                            )
                            OutlinedTextField(
                                value = channelSyncUrl,
                                onValueChange = {
                                    channelSyncUrl = it
                                    onClearPublishError()
                                },
                                label = { Text("YouTube Channel Link or @handle") },
                                placeholder = { Text("https://youtube.com/@channel or @handle") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Link, contentDescription = null, tint = EarningsGreenBright)
                                },
                                trailingIcon = {
                                    if (channelSyncUrl.isNotEmpty()) {
                                        IconButton(onClick = { channelSyncUrl = "" }) {
                                            Icon(Icons.Filled.Clear, contentDescription = "Clear channel link", tint = YtTextSecondary)
                                        }
                                    } else {
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                                                if (clip.isNotBlank()) channelSyncUrl = clip
                                            },
                                        ) {
                                            Icon(Icons.Filled.ContentPaste, contentDescription = "Paste channel link", tint = TaraGold)
                                        }
                                    }
                                },
                                singleLine = true,
                                colors = darkFieldColors(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("publish_channel_sync_url_input"),
                            )
                            if (parsedChannelSyncPreview != null) {
                                Surface(
                                    color = EarningsGreenBright.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EarningsGreenBright, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Channel Ready: ${parsedChannelSyncPreview.canonicalUrl}",
                                            color = EarningsGreenBright,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            } else if (channelSyncUrl.isNotBlank()) {
                                Text(
                                    text = "Enter a valid YouTube @handle or youtube.com/channel/... URL",
                                    color = Color(0xFFFFB74D),
                                    fontSize = 11.5.sp,
                                )
                            }

                            if (!publishError.isNullOrBlank()) {
                                Surface(
                                    color = Color(0xFF3A1212),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, YtRed.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
                                ) {
                                    Text(
                                        text = publishError,
                                        color = Color(0xFFFFB4AB),
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    onLinkYouTubeChannel(
                                        channelSyncUrl.trim(),
                                        "",
                                        "",
                                    )
                                },
                                enabled = !isPublishing && parsedChannelSyncPreview != null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YtRed,
                                    contentColor = Color.White,
                                    disabledContainerColor = YtSurfaceVariant,
                                    disabledContentColor = YtTextSecondary,
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("publish_channel_sync_submit_button"),
                            ) {
                                if (isPublishing) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Connecting & Syncing...", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Filled.Publish, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Connect Channel & Auto-Sync", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else if (selectedMode == PublishMode.POST) {
                    OutlinedTextField(
                        value = postContent,
                        onValueChange = { postContent = it },
                        label = { Text("Share an update with your subscribers") },
                        minLines = 4,
                        maxLines = 8,
                        colors = darkFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = postLinkedUrl,
                        onValueChange = { postLinkedUrl = it },
                        label = { Text("Optional YouTube Link") },
                        leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                        singleLine = true,
                        colors = darkFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val cleanPostLink = SocialMediaLinkHelper.extractOrCleanUrl(postLinkedUrl)
                    if (onOpenInAppVideoUrl != null && SocialMediaLinkHelper.isValidHttpUrl(cleanPostLink)) {
                        OutlinedButton(
                            onClick = { onOpenInAppVideoUrl(cleanPostLink) },
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("publish_post_play_link_button"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = YtTextPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play Link in SnackLink", color = YtTextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Button(
                        onClick = { onPublishCommunityPost(postContent, postLinkedUrl) },
                        enabled = postContent.isNotBlank() && !isPublishing,
                        colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                    ) {
                        Text("Publish Post", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    // Single Focused Video Link Card for Selected Mode (Long Video OR Short Video OR Live)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = YtSurface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = if (selectedMode == PublishMode.SHORT_VIDEO) YtRed.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(16.dp),
                            ),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (selectedMode == PublishMode.SHORT_VIDEO) Icons.Filled.Whatshot else Icons.Filled.OndemandVideo,
                                        contentDescription = null,
                                        tint = YtRed,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = when (selectedMode) {
                                            PublishMode.SHORT_VIDEO -> "Short Video Link (9:16)"
                                            PublishMode.LIVE -> "Live Stream Link"
                                            else -> "Long Video Link (16:9)"
                                        },
                                        color = YtTextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Surface(
                                    color = if (selectedMode == PublishMode.SHORT_VIDEO) YtRed.copy(alpha = 0.18f) else YtSurfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = when (selectedMode) {
                                            PublishMode.SHORT_VIDEO -> "1 Short Only"
                                            PublishMode.LIVE -> "1 Live Only"
                                            else -> "1 Video Only"
                                        },
                                        color = if (selectedMode == PublishMode.SHORT_VIDEO) YtRed else YtTextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = activeUrl,
                                onValueChange = { newValue ->
                                    when (selectedMode) {
                                        PublishMode.LONG_VIDEO -> longUrl = newValue
                                        PublishMode.SHORT_VIDEO -> shortUrl = newValue
                                        PublishMode.LIVE -> liveUrl = newValue
                                        PublishMode.CHANNEL_SYNC -> channelSyncUrl = newValue
                                        PublishMode.POST -> Unit
                                    }
                                },
                                label = {
                                    Text(
                                        when (selectedMode) {
                                            PublishMode.SHORT_VIDEO -> "Paste Short or Video Link"
                                            PublishMode.LIVE -> "Paste Live Stream Link"
                                            else -> "Paste Video, YouTube, or Blog Link"
                                        }
                                    )
                                },
                                placeholder = {
                                    Text(
                                        when (selectedMode) {
                                            PublishMode.SHORT_VIDEO -> "https://youtube.com/shorts/... or https://..."
                                            PublishMode.LIVE -> "https://youtube.com/live/... or https://..."
                                            else -> "https://youtube.com/watch?v=... or https://..."
                                        }
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Link,
                                        contentDescription = null,
                                        tint = YtRed,
                                    )
                                },
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (effectiveParsedLink != null || isValidGeneralHttp) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = "Valid link",
                                                tint = EarningsGreenBright,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        if (activeUrl.isNotEmpty()) {
                                            IconButton(
                                                onClick = {
                                                    when (selectedMode) {
                                                        PublishMode.LONG_VIDEO -> longUrl = ""
                                                        PublishMode.SHORT_VIDEO -> shortUrl = ""
                                                        PublishMode.LIVE -> liveUrl = ""
                                                        PublishMode.CHANNEL_SYNC -> channelSyncUrl = ""
                                                        PublishMode.POST -> Unit
                                                    }
                                                },
                                            ) {
                                                Icon(Icons.Filled.Clear, contentDescription = "Clear link", tint = YtTextSecondary)
                                            }
                                        } else {
                                            IconButton(
                                                onClick = {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                                                    if (clip.isNotBlank()) {
                                                        when (selectedMode) {
                                                            PublishMode.LONG_VIDEO -> longUrl = clip
                                                            PublishMode.SHORT_VIDEO -> shortUrl = clip
                                                            PublishMode.LIVE -> liveUrl = clip
                                                            PublishMode.CHANNEL_SYNC -> channelSyncUrl = clip
                                                            PublishMode.POST -> Unit
                                                        }
                                                    }
                                                },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ContentPaste,
                                                    contentDescription = "Paste link",
                                                    tint = TaraGold,
                                                )
                                            }
                                        }
                                    }
                                },
                                singleLine = true,
                                colors = darkFieldColors(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(
                                        when (selectedMode) {
                                            PublishMode.SHORT_VIDEO -> "short_youtube_url_input"
                                            PublishMode.LIVE -> "live_youtube_url_input"
                                            else -> "long_youtube_url_input"
                                        }
                                    ),
                            )

                            if (isFetchingMeta) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    LinearProgressIndicator(
                                        color = YtRed,
                                        trackColor = YtSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                                    )
                                    Text(
                                        text = "Checking video title & exact minutes...",
                                        color = YtTextSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                            }

                            if (activeUrl.isNotBlank() && effectiveParsedLink == null && !YouTubeLinkParser.looksLikeYouTubeUrl(activeUrl) && !isValidGeneralHttp) {
                                Text(
                                    text = "Please paste a valid http/https YouTube, video, or blog link.",
                                    color = Color(0xFFFFB74D),
                                    fontSize = 12.sp,
                                )
                            }

                            // Auto-fetched Preview Card (Title + Real Duration + Playable Preview)
                            if (effectiveParsedLink != null || isValidGeneralHttp) {
                                val displayTitle = title.ifBlank {
                                    when (selectedMode) {
                                        PublishMode.SHORT_VIDEO -> "Short Video Link"
                                        PublishMode.LIVE -> "Live Stream"
                                        else -> "Shared Video / Link"
                                    }
                                }
                                val displayDuration = if (isFetchingMeta && durationText.isBlank()) {
                                    "Checking..."
                                } else {
                                    durationText.ifBlank {
                                        if (selectedMode == PublishMode.LIVE) "LIVE" else ""
                                    }
                                }
                                val humanDurationLabel = when {
                                    isFetchingMeta && durationText.isBlank() -> "Detecting video duration..."
                                    displayDuration.isBlank() -> "Duration detects on play"
                                    else -> "Time: ${YouTubeMetadataFetcher.formatHumanDurationLabel(displayDuration)}"
                                }
                                val effectivePreviewThumb = resolvedThumbnailUrl.ifBlank { effectiveParsedLink?.thumbnailUrl.orEmpty() }
                                val effectivePreviewUrl = resolvedCanonicalUrl.ifBlank { effectiveParsedLink?.canonicalUrl ?: cleanActiveHttpUrl }
                                val updateDurationFromPreview: (Double) -> Unit = { durSec ->
                                    if (durSec > 1.0 && !userEditedDuration) {
                                        val formatted = YouTubeMetadataFetcher.formatDurationSeconds(
                                            kotlin.math.round(durSec).toLong().coerceAtLeast(1L),
                                        )
                                        if (formatted.isNotBlank()) {
                                            durationText = formatted
                                        }
                                    }
                                }

                                if (selectedMode == PublishMode.SHORT_VIDEO) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(170.dp)
                                                .aspectRatio(9f / 16f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.Black),
                                        ) {
                                            if (previewLivePlayer) {
                                                YouTubeWebPlayer(
                                                    youtubeVideoId = effectiveParsedLink?.videoId.orEmpty(),
                                                    youtubeUrl = effectivePreviewUrl,
                                                    showOpenExternalChip = false,
                                                    onPlaybackProgress = { _, durSec, _, _ ->
                                                        updateDurationFromPreview(durSec)
                                                    },
                                                    onOpenInAppVideoUrl = onOpenInAppVideoUrl,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else {
                                                if (effectivePreviewThumb.isNotBlank()) {
                                                    AsyncImage(
                                                        model = effectivePreviewThumb,
                                                        contentDescription = displayTitle,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Black.copy(alpha = 0.28f))
                                                        .clickable { previewLivePlayer = true },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Surface(color = YtRed, shape = RoundedCornerShape(20.dp)) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                                            Spacer(modifier = Modifier.width(3.dp))
                                                            Text("Preview", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                        }
                                                    }
                                                }
                                                if (displayDuration.isNotBlank() && displayDuration != "Checking...") {
                                                    TimerBadge(
                                                        duration = displayDuration,
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .padding(8.dp),
                                                    )
                                                }
                                            }
                                        }
                                        if (previewLivePlayer) {
                                            OutlinedButton(onClick = { previewLivePlayer = false }) {
                                                Text("Show Thumbnail", fontSize = 11.sp)
                                            }
                                        }
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.Black),
                                        ) {
                                            if (previewLivePlayer) {
                                                YouTubeWebPlayer(
                                                    youtubeVideoId = effectiveParsedLink?.videoId.orEmpty(),
                                                    youtubeUrl = effectivePreviewUrl,
                                                    onPlaybackProgress = { _, durSec, _, _ ->
                                                        updateDurationFromPreview(durSec)
                                                    },
                                                    onOpenInAppVideoUrl = onOpenInAppVideoUrl,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else {
                                                if (effectivePreviewThumb.isNotBlank()) {
                                                    AsyncImage(
                                                        model = effectivePreviewThumb,
                                                        contentDescription = displayTitle,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Black.copy(alpha = 0.28f))
                                                        .clickable { previewLivePlayer = true },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Surface(color = YtRed, shape = RoundedCornerShape(24.dp)) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text("Test Play Here", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                        }
                                                    }
                                                }
                                                if (displayDuration.isNotBlank() && displayDuration != "Checking...") {
                                                    TimerBadge(
                                                        duration = displayDuration,
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .padding(8.dp),
                                                    )
                                                }
                                            }
                                        }
                                        if (previewLivePlayer) {
                                            OutlinedButton(onClick = { previewLivePlayer = false }) {
                                                Text("Show Thumbnail", fontSize = 11.sp)
                                            }
                                        }
                                        if (onQuickDownloadUrl != null) {
                                            Button(
                                                onClick = { onQuickDownloadUrl(effectivePreviewUrl) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = EarningsGreenBright,
                                                    contentColor = Color.Black,
                                                ),
                                                shape = RoundedCornerShape(20.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("publish_download_youtube_button"),
                                            ) {
                                                Text(
                                                    text = "Download YouTube Video (Up to 4K)",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                )
                                            }
                                        }
                                    }
                                }

                                // Auto-filled Title & Timer Summary Row
                                Surface(
                                    color = Color(0xFF141414),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = displayTitle,
                                            color = YtTextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.testTag("publish_video_duration_label"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Schedule,
                                                    contentDescription = "Video duration",
                                                    tint = EarningsGreenBright,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = humanDurationLabel,
                                                    color = EarningsGreenBright,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                            Text(
                                                text = "• $category",
                                                color = YtTextSecondary,
                                                fontSize = 12.sp,
                                            )
                                            if (authorHint.isNotBlank()) {
                                                Text(
                                                    text = "• $authorHint",
                                                    color = YtTextSecondary,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }

                                // Public Category Picker (Music, Movies, Dramas, Gaming, Comedy, etc.)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Category • $category",
                                        color = YtTextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(PUBLISH_CATEGORIES, key = { it }) { cat ->
                                            val isSelected = category == cat
                                            Surface(
                                                onClick = {
                                                    userEditedCategory = true
                                                    category = cat
                                                },
                                                color = if (isSelected) YtChipSelectedBg else YtSurfaceVariant,
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.testTag("publish_category_chip_$cat"),
                                            ) {
                                                Text(
                                                    text = cat,
                                                    color = if (isSelected) YtChipSelectedText else YtTextPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                // Optional Edit Details Toggle (keeps screen ultra-clean by default!)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showOptionalDetails = !showOptionalDetails }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = null,
                                            tint = YtTextSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Edit title, timer or keywords (optional)",
                                            color = YtTextSecondary,
                                            fontSize = 13.sp,
                                        )
                                    }
                                    Icon(
                                        imageVector = if (showOptionalDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                        contentDescription = null,
                                        tint = YtTextSecondary,
                                    )
                                }

                                AnimatedVisibility(visible = showOptionalDetails) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = title,
                                            onValueChange = {
                                                userEditedTitle = true
                                                title = it
                                            },
                                            label = { Text("Title (Auto-loaded)") },
                                            singleLine = true,
                                            colors = darkFieldColors(),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("video_title_input"),
                                        )
                                        OutlinedTextField(
                                            value = durationText,
                                            onValueChange = {
                                                userEditedDuration = true
                                                durationText = it
                                            },
                                            label = { Text("Timer / Duration (Auto-loaded)") },
                                            singleLine = true,
                                            colors = darkFieldColors(),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        OutlinedTextField(
                                            value = description,
                                            onValueChange = {
                                                userEditedDesc = true
                                                description = it
                                            },
                                            label = { Text("Search keywords / Description (Optional)") },
                                            minLines = 2,
                                            maxLines = 4,
                                            colors = darkFieldColors(),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }

                            if (!publishError.isNullOrBlank()) {
                                Surface(
                                    color = Color(0xFF3A1212),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, YtRed.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                        .testTag("publish_error_banner"),
                                ) {
                                    Text(
                                        text = publishError,
                                        color = Color(0xFFFFB4AB),
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }

                            if ((effectiveParsedLink != null || isValidGeneralHttp) && durationText.isNotBlank()) {
                                Surface(
                                    color = Color(0xFF122319),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, EarningsGreenBright.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Schedule,
                                            contentDescription = null,
                                            tint = EarningsGreenBright,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Video Duration: ${YouTubeMetadataFetcher.formatHumanDurationLabel(durationText)}",
                                            color = EarningsGreenBright,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }

                            val candidateLinkForDupCheck = resolvedCanonicalUrl
                                .ifBlank { cleanActiveHttpUrl.ifBlank { activeUrl } }
                            val isDuplicateLink = remember(candidateLinkForDupCheck, existingVideoKeys) {
                                candidateLinkForDupCheck.isNotBlank() &&
                                    existingVideoKeys.isNotEmpty() &&
                                    SocialMediaLinkHelper.canonicalUniqueVideoKey(candidateLinkForDupCheck) in existingVideoKeys
                            }
                            if (isDuplicateLink) {
                                Surface(
                                    color = Color(0xFF3A280A),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, Color(0xFFFFB300).copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                        .testTag("publish_duplicate_warning_banner"),
                                ) {
                                    Text(
                                        text = "Duplicate link blocked: This video link is already added. Only 1 link per video is allowed.",
                                        color = Color(0xFFFFE082),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    onPublishVideo(
                                        candidateLinkForDupCheck,
                                        title,
                                        description,
                                        category,
                                        durationText,
                                        activeVideoType,
                                        resolvedThumbnailUrl,
                                        "",
                                        "",
                                    )
                                },
                                enabled = !isDuplicateLink && (effectiveParsedLink != null ||
                                    YouTubeLinkParser.looksLikeYouTubeUrl(activeUrl) ||
                                    isValidGeneralHttp) && !isPublishing,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YtRed,
                                    contentColor = Color.White,
                                    disabledContainerColor = YtSurfaceVariant,
                                    disabledContentColor = YtTextSecondary,
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("publish_submit_button"),
                            ) {
                                if (isPublishing) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Publishing...", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Filled.Publish, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = when (selectedMode) {
                                            PublishMode.SHORT_VIDEO -> "Publish Short Video"
                                            PublishMode.LIVE -> "Publish Live Stream"
                                            else -> "Publish Long Video"
                                        },
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            // Bottom Mode Pill Switcher ("Long Video | Short Video | Live | Post")
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A0A0A))
                    .navigationBarsPadding()
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(PublishMode.entries, key = { it.name }) { mode ->
                    val selected = selectedMode == mode
                    Surface(
                        onClick = { if (!isPublishing) selectedMode = mode },
                        color = if (selected) YtSurfaceVariant else Color.Transparent,
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Text(
                            text = mode.label,
                            color = if (selected) Color.White else YtTextSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimerBadge(
    duration: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color.Black.copy(alpha = 0.85f),
        shape = RoundedCornerShape(4.dp),
        modifier = modifier,
    ) {
        Text(
            text = duration,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun darkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = YtTextSecondary,
    unfocusedBorderColor = YtSurfaceVariant,
    focusedTextColor = YtTextPrimary,
    unfocusedTextColor = YtTextPrimary,
    focusedLabelColor = YtTextSecondary,
    unfocusedLabelColor = YtTextSecondary,
    focusedContainerColor = Color(0xFF121212),
    unfocusedContainerColor = Color(0xFF121212),
)

package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.DevicePerformanceTier
import com.example.StreamTubeApplication
import com.example.data.model.ChannelProfile
import com.example.data.model.EarningsCalculator
import com.example.data.model.SocialMediaLinkHelper
import com.example.data.model.UserProfile
import com.example.data.offline.DownloadQuality
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.rememberFastSmoothFlingBehavior
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.TaraGold
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtDivider
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary

@Composable
fun SettingsScreen(
    userProfile: UserProfile?,
    onBack: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenWalletPayouts: () -> Unit = {},
    onSwitchAccount: () -> Unit,
    onClearHistory: () -> Unit,
    onUpdatePreferences: (
        language: String,
        quality: String,
        autoplay: Boolean,
        dataSaver: Boolean,
        notifications: Boolean,
    ) -> Unit,
    onNotify: (String) -> Unit,
    isSignedIn: Boolean = true,
    mySubscribersCount: Long = 0L,
    linkedYouTubeChannels: List<ChannelProfile> = emptyList(),
    isSyncingChannel: Boolean = false,
    onConnectYouTubeChannelClick: (() -> Unit)? = null,
    onSyncYouTubeChannelClick: ((ChannelProfile) -> Unit)? = null,
    onOpenChannelClick: ((String) -> Unit)? = null,
    onQuickDownloadUrl: ((String) -> Unit)? = null,
    onQuickDownloadWithQuality: ((String, DownloadQuality) -> Unit)? = null,
    onOpenQuickDownloader: ((String) -> Unit)? = null,
    onQuickWatchUrl: ((String) -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null,
    onOpenTutorial: (() -> Unit)? = null,
    onOpenLiveTv: (() -> Unit)? = null,
    onOpenSponsoredAd: (() -> Unit)? = null,
    onOpenCommunityPost: (() -> Unit)? = null,
    onOpenLikedVideos: (() -> Unit)? = null,
    onOpenSubscribedChannels: (() -> Unit)? = null,
    savedDefaultCreatorAdUrl: String = "",
    savedDefaultCreatorAdTitle: String = "",
    onSaveDefaultCreatorAd: ((adUrl: String, adTitle: String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val isLowRam = remember(context) { DevicePerformanceTier.isLowRamDevice(context) }
    val isUltraLowRam = remember(context) { DevicePerformanceTier.isUltraLowRamDevice(context) }
    var language by remember(userProfile) { mutableStateOf(userProfile?.preferredLanguage ?: "English") }
    var quality by remember(userProfile) { mutableStateOf(userProfile?.preferredQuality ?: "Auto") }
    var autoplay by remember(userProfile) { mutableStateOf(userProfile?.autoplayEnabled ?: true) }
    var dataSaver by remember(userProfile) { mutableStateOf(userProfile?.dataSaverEnabled ?: false) }
    var notifications by remember(userProfile) { mutableStateOf(userProfile?.notificationsEnabled ?: true) }

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showQuickLinkDialog by remember { mutableStateOf(false) }
    var linkDraft by remember { mutableStateOf("") }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            containerColor = YtSurface,
            title = { Text("Choose Language", color = YtTextPrimary) },
            text = {
                Column {
                    listOf("English", "Urdu").forEach { lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    language = lang
                                    onUpdatePreferences(lang, quality, autoplay, dataSaver, notifications)
                                    showLanguageDialog = false
                                }
                                .padding(vertical = 12.dp),
                        ) {
                            Text(
                                text = if (lang == "Urdu") "اردو (Urdu)" else "English",
                                color = YtTextPrimary,
                                fontWeight = if (language == lang) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text("Close", color = YtTextSecondary)
                }
            },
        )
    }

    if (showQualityDialog) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            containerColor = YtSurface,
            title = { Text("Video Quality Preference", color = YtTextPrimary) },
            text = {
                Column {
                    listOf("Auto", "4K (2160p)", "2K (1440p)", "1080p", "720p", "480p").forEach { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    quality = q
                                    onUpdatePreferences(language, q, autoplay, dataSaver, notifications)
                                    showQualityDialog = false
                                }
                                .padding(vertical = 12.dp),
                        ) {
                            Text(
                                text = when (q) {
                                    "4K (2160p)" -> "4K Ultra HD (2160p)"
                                    "2K (1440p)" -> "2K QHD (1440p)"
                                    "1080p" -> "1080p Full HD"
                                    else -> q
                                },
                                color = YtTextPrimary,
                                fontWeight = if (quality == q) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) {
                    Text("Close", color = YtTextSecondary)
                }
            },
        )
    }

    if (showQuickLinkDialog) {
        AlertDialog(
            onDismissRequest = { showQuickLinkDialog = false },
            containerColor = YtSurface,
            title = { Text("Download From Video Link", color = YtTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a YouTube, TikTok, Instagram, Facebook or video URL to download or play inside app.",
                        color = YtTextSecondary,
                        fontSize = 12.sp,
                    )
                    OutlinedTextField(
                        value = linkDraft,
                        onValueChange = { linkDraft = it },
                        placeholder = { Text("https://youtube.com/watch?v=... or any link", color = YtTextSecondary, fontSize = 13.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = YtRed,
                            unfocusedBorderColor = YtSurfaceVariant,
                            focusedTextColor = YtTextPrimary,
                            unfocusedTextColor = YtTextPrimary,
                            focusedContainerColor = YtBackground,
                            unfocusedContainerColor = YtBackground,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    val cleaned = SocialMediaLinkHelper.extractOrCleanUrl(clipText)
                                    if (cleaned.isNotBlank()) {
                                        linkDraft = cleaned
                                    } else {
                                        onNotify("Clipboard is empty")
                                    }
                                },
                            ) {
                                Icon(Icons.Filled.ContentPaste, contentDescription = "Paste", tint = YtTextPrimary)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_link_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = SocialMediaLinkHelper.extractOrCleanUrl(linkDraft)
                        if (SocialMediaLinkHelper.isValidHttpUrl(cleaned)) {
                            showQuickLinkDialog = false
                            linkDraft = ""
                            onOpenQuickDownloader?.invoke(cleaned)
                        } else {
                            onNotify("Please paste a valid video link")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                    modifier = Modifier.testTag("settings_link_download_confirm"),
                ) {
                    Text("Choose Quality")
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuickLinkDialog = false }) {
                    Text("Cancel", color = YtTextSecondary)
                }
            },
        )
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
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YtTextPrimary)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Settings & App Tools",
                color = YtTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        val fastFling = rememberFastSmoothFlingBehavior()
        LazyColumn(
            flingBehavior = fastFling,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            @Suppress("UNUSED_EXPRESSION")
            mySubscribersCount

            // 1. YouTube Channel Sync & Creator Tools (Moved cleanly out of Profile/Channel into Settings)
            if (onConnectYouTubeChannelClick != null || linkedYouTubeChannels.isNotEmpty() || onOpenCommunityPost != null) {
                item(key = "settings_channel_tools") {
                    SettingsSectionHeader("YouTube Sync & Creator Tools")
                    if (onConnectYouTubeChannelClick != null) {
                        SettingsItemRow(
                            icon = Icons.Filled.Public,
                            title = if (linkedYouTubeChannels.isEmpty()) "Connect / Import YouTube Channel" else "Add Another YouTube Channel",
                            subtitle = "Bring your YouTube subscribers, videos & Shorts automatically",
                            onClick = onConnectYouTubeChannelClick,
                            modifier = Modifier.testTag("settings_connect_youtube_button"),
                        )
                    }
                    linkedYouTubeChannels.forEach { ytCh ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(YtSurface)
                                .clickable { onOpenChannelClick?.invoke(ytCh.id) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ChannelAvatar(name = ytCh.name, avatarUrl = ytCh.avatarUrl, sizeDp = 40)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ytCh.name,
                                    color = YtTextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${EarningsCalculator.formatCompactCount(ytCh.subscribersCount)} subscribers • ${ytCh.videosCount} videos",
                                    color = YtTextSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                            if (onSyncYouTubeChannelClick != null) {
                                IconButton(
                                    onClick = { if (!isSyncingChannel) onSyncYouTubeChannelClick(ytCh) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Sync YouTube channel",
                                        tint = EarningsGreenBright,
                                    )
                                }
                            }
                        }
                    }
                    if (onOpenCommunityPost != null) {
                        SettingsItemRow(
                            icon = Icons.Filled.Groups,
                            title = "Create Community Post or Upload",
                            subtitle = "Publish links, videos, Shorts or posts",
                            onClick = onOpenCommunityPost,
                        )
                    }
                }
            }

            if (onSaveDefaultCreatorAd != null) {
                item(key = "settings_creator_ad_setup") {
                    var creatorAdUrlDraft by remember(savedDefaultCreatorAdUrl) {
                        mutableStateOf(savedDefaultCreatorAdUrl)
                    }
                    var creatorAdTitleDraft by remember(savedDefaultCreatorAdTitle) {
                        mutableStateOf(savedDefaultCreatorAdTitle)
                    }
                    val cleanedDraftUrl = remember(creatorAdUrlDraft) {
                        SocialMediaLinkHelper.extractOrCleanUrl(creatorAdUrlDraft).take(300)
                    }
                    val isDraftValid = remember(creatorAdUrlDraft, cleanedDraftUrl) {
                        creatorAdUrlDraft.isBlank() ||
                            com.example.ads.AdScheduleController.isSafeWebNavigationUrl(cleanedDraftUrl)
                    }
                    val isSavedActive = savedDefaultCreatorAdUrl.isNotBlank() &&
                        com.example.ads.AdScheduleController.isSafeWebNavigationUrl(savedDefaultCreatorAdUrl)

                    HorizontalDivider(color = YtDivider, modifier = Modifier.padding(vertical = 8.dp))
                    SettingsSectionHeader("Creator Ad Link (One-Time Setup)")
                    Card(
                        colors = CardDefaults.cardColors(containerColor = YtSurface),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSavedActive) EarningsGreenBright.copy(alpha = 0.45f) else YtSurfaceVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isSavedActive) Icons.Filled.CheckCircle else Icons.Filled.Link,
                                        contentDescription = null,
                                        tint = if (isSavedActive) EarningsGreenBright else TaraGold,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "One-Time Sponsor / Adsterra Link",
                                        color = YtTextPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Surface(
                                    color = if (isSavedActive) EarningsGreenBright.copy(alpha = 0.16f) else YtSurfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = if (isSavedActive) "Active" else "Not Set",
                                        color = if (isSavedActive) EarningsGreenBright else YtTextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            Text(
                                text = "Save your Sponsor or Adsterra link once here. It automatically runs inside every video, Short, and synced YouTube channel you publish without pasting it again.",
                                color = YtTextSecondary,
                                fontSize = 12.sp,
                            )
                            OutlinedTextField(
                                value = creatorAdUrlDraft,
                                onValueChange = { creatorAdUrlDraft = it },
                                label = { Text("Your Sponsor / Adsterra URL") },
                                placeholder = { Text("https://your-sponsor-or-adsterra-link.com", fontSize = 12.5.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = EarningsGreenBright,
                                    unfocusedBorderColor = YtSurfaceVariant,
                                    focusedTextColor = YtTextPrimary,
                                    unfocusedTextColor = YtTextPrimary,
                                    focusedContainerColor = YtBackground,
                                    unfocusedContainerColor = YtBackground,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                trailingIcon = {
                                    if (creatorAdUrlDraft.isNotEmpty()) {
                                        IconButton(
                                            onClick = { creatorAdUrlDraft = "" },
                                            modifier = Modifier.size(48.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Clear,
                                                contentDescription = "Clear ad link",
                                                tint = YtTextSecondary,
                                            )
                                        }
                                    } else {
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                                val cleaned = SocialMediaLinkHelper.extractOrCleanUrl(clipText)
                                                if (cleaned.isNotBlank()) {
                                                    creatorAdUrlDraft = cleaned
                                                } else {
                                                    onNotify("Clipboard is empty")
                                                }
                                            },
                                            modifier = Modifier.size(48.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentPaste,
                                                contentDescription = "Paste ad link",
                                                tint = TaraGold,
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_creator_ad_url_input"),
                            )
                            if (creatorAdUrlDraft.isNotBlank() && !isDraftValid) {
                                Text(
                                    text = "Please enter a valid http/https sponsor or Adsterra link.",
                                    color = Color(0xFFFFB74D),
                                    fontSize = 11.5.sp,
                                )
                            } else if (creatorAdUrlDraft.isNotBlank()) {
                                OutlinedTextField(
                                    value = creatorAdTitleDraft,
                                    onValueChange = { creatorAdTitleDraft = it },
                                    label = { Text("Sponsor Label (Optional)") },
                                    placeholder = { Text("e.g. My Sponsor Offer", fontSize = 12.5.sp) },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = TaraGold,
                                        unfocusedBorderColor = YtSurfaceVariant,
                                        focusedTextColor = YtTextPrimary,
                                        unfocusedTextColor = YtTextPrimary,
                                        focusedContainerColor = YtBackground,
                                        unfocusedContainerColor = YtBackground,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_creator_ad_title_input"),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = {
                                        if (creatorAdUrlDraft.isBlank()) {
                                            onSaveDefaultCreatorAd("", "")
                                        } else if (isDraftValid) {
                                            onSaveDefaultCreatorAd(cleanedDraftUrl, creatorAdTitleDraft.trim())
                                        } else {
                                            onNotify("Please enter a valid http/https link.")
                                        }
                                    },
                                    enabled = creatorAdUrlDraft.isNotBlank() && isDraftValid,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EarningsGreenBright,
                                        contentColor = Color.Black,
                                        disabledContainerColor = YtSurfaceVariant,
                                        disabledContentColor = YtTextSecondary,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_creator_ad_save_button"),
                                ) {
                                    Text(
                                        text = if (isSavedActive) "Update Ad Link" else "Save Ad Link",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    )
                                }
                                if (isSavedActive) {
                                    TextButton(
                                        onClick = {
                                            creatorAdUrlDraft = ""
                                            creatorAdTitleDraft = ""
                                            onSaveDefaultCreatorAd("", "")
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_creator_ad_clear_button"),
                                    ) {
                                        Text("Remove", color = Color(0xFFFF8A80), fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. All-Platform Link Downloader & Library Tools (Moved cleanly out of Profile/Channel into Settings)
            item(key = "settings_downloader_tools") {
                HorizontalDivider(color = YtDivider, modifier = Modifier.padding(vertical = 8.dp))
                SettingsSectionHeader("Video Link Downloader & Library")
                if (onQuickDownloadUrl != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Paste Any Link (4K / HD / Audio / In-App Play)",
                            color = YtTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        QuickVideoLinkDownloaderBar(
                            onDownloadLink = onQuickDownloadUrl,
                            onDownloadWithQuality = onQuickDownloadWithQuality,
                            onOpenOptions = onOpenQuickDownloader,
                            onWatchUrl = onQuickWatchUrl,
                            onOpenWebsiteSetup = null,
                            inputTestTag = "settings_social_download_input",
                            buttonTestTag = "settings_social_download_button",
                        )
                    }
                }
                if (onOpenQuickDownloader != null) {
                    SettingsItemRow(
                        icon = Icons.Filled.Link,
                        title = "Download from video link (Dialog)",
                        subtitle = "Choose 4K, 2K, 1080p, 720p or Audio",
                        onClick = { showQuickLinkDialog = true },
                        modifier = Modifier.testTag("settings_paste_link_download"),
                    )
                }
                if (onOpenDownloads != null) {
                    SettingsItemRow(
                        icon = Icons.Filled.Download,
                        title = "Downloads",
                        subtitle = "Open saved offline videos & audio",
                        onClick = onOpenDownloads,
                        modifier = Modifier.testTag("settings_open_downloads_row"),
                    )
                }
                if (onOpenSubscribedChannels != null) {
                    SettingsItemRow(
                        icon = Icons.Filled.VideoLibrary,
                        title = "Subscribed channels",
                        subtitle = "View & manage all your subscribed creators",
                        onClick = onOpenSubscribedChannels,
                    )
                }
                if (onOpenLikedVideos != null) {
                    SettingsItemRow(
                        icon = Icons.Filled.Whatshot,
                        title = "Liked videos",
                        subtitle = "View every video & Short you liked",
                        onClick = onOpenLikedVideos,
                    )
                }
                SettingsItemRow(
                    icon = Icons.Filled.History,
                    title = "Manage all history",
                    subtitle = "Tap to clear watch history",
                    onClick = onClearHistory,
                )
            }

            // 4. Live TV, Offers & Performance (1GB / 2GB RAM Smooth Mode)
            item(key = "settings_tv_ads_performance") {
                HorizontalDivider(color = YtDivider, modifier = Modifier.padding(vertical = 8.dp))
                SettingsSectionHeader("Live TV, Offers & RAM Performance")
                if (onOpenLiveTv != null) {
                    SettingsItemRow(
                        icon = Icons.Filled.LiveTv,
                        title = "Live TV Hub & Custom Stream Links",
                        subtitle = "Open Pakistan, India, USA channels & M3U links",
                        onClick = onOpenLiveTv,
                    )
                }
                if (onOpenSponsoredAd != null) {
                    SettingsItemRow(
                        icon = Icons.Filled.PlayCircleOutline,
                        title = "Live Sponsored Offer Preview",
                        subtitle = "Test or open active partner offers",
                        onClick = onOpenSponsoredAd,
                    )
                }
                if (onOpenTutorial != null) {
                    SettingsItemRow(
                        icon = Icons.AutoMirrored.Filled.HelpOutline,
                        title = "App Tutorial & Live TV Guide",
                        subtitle = "Learn Live TV stream lock, Live Ads & 4K downloads",
                        onClick = onOpenTutorial,
                        modifier = Modifier.testTag("settings_open_tutorial_row"),
                    )
                }
                SettingsItemRow(
                    icon = Icons.Filled.CleaningServices,
                    title = "Free RAM & Clear Image Cache",
                    subtitle = when {
                        isUltraLowRam -> "1GB RAM Smooth Mode Active • Tap to free memory"
                        isLowRam -> "2GB RAM Smooth Mode Active • Tap to free memory"
                        else -> "Clear cached thumbnails & background WebViews"
                    },
                    onClick = {
                        (context.applicationContext as? StreamTubeApplication)?.clearRuntimeCaches()
                        onNotify("Memory & image cache cleared smoothly!")
                    },
                    modifier = Modifier.testTag("settings_clear_ram_cache_row"),
                )
            }

            // 5. Account, Playback & App Preferences
            item(key = "settings_account_playback") {
                HorizontalDivider(color = YtDivider, modifier = Modifier.padding(vertical = 8.dp))
                SettingsSectionHeader("Account & Playback")
                SettingsItemRow(
                    icon = Icons.Filled.SwitchAccount,
                    title = if (isSignedIn) "Switch or manage account" else "Log in or sign up (Optional)",
                    subtitle = if (isSignedIn) {
                        userProfile?.handle ?: "@creator"
                    } else {
                        "Using app without login — tap to sign in anytime"
                    },
                    onClick = onSwitchAccount,
                )
                SettingsItemRow(
                    icon = Icons.Filled.Language,
                    title = "Languages",
                    subtitle = language,
                    onClick = { showLanguageDialog = true },
                )
                SettingsToggleRow(
                    icon = Icons.Filled.Notifications,
                    title = "Notifications",
                    subtitle = "New videos, comments & channel updates",
                    checked = notifications,
                    onCheckedChange = {
                        notifications = it
                        onUpdatePreferences(language, quality, autoplay, dataSaver, it)
                    },
                )
                SettingsItemRow(
                    icon = Icons.Filled.Hd,
                    title = "Quality",
                    subtitle = quality,
                    onClick = { showQualityDialog = true },
                )
                SettingsToggleRow(
                    icon = Icons.Filled.PlayCircleOutline,
                    title = "Playback",
                    subtitle = "Autoplay next video",
                    checked = autoplay,
                    onCheckedChange = {
                        autoplay = it
                        onUpdatePreferences(language, quality, it, dataSaver, notifications)
                    },
                )
                SettingsToggleRow(
                    icon = Icons.Filled.DataSaverOn,
                    title = "Data saving",
                    subtitle = "Reduce thumbnail & stream bandwidth",
                    checked = dataSaver,
                    onCheckedChange = {
                        dataSaver = it
                        onUpdatePreferences(language, quality, autoplay, it, notifications)
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = YtTextPrimary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun SettingsItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = YtTextPrimary, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = YtTextPrimary, fontSize = 15.sp)
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, color = YtTextSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = YtTextPrimary, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = YtTextPrimary, fontSize = 15.sp)
            Text(text = subtitle, color = YtTextSecondary, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

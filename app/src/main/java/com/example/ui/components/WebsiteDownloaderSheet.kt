package com.example.ui.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.SocialMediaLinkHelper
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtChipSelectedBg
import com.example.ui.theme.YtChipSelectedText
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import org.json.JSONObject

private data class DownloaderWebsitePreset(
    val id: String,
    val label: String,
    val url: String,
    val subtitle: String,
)

private val WEBSITE_DOWNLOADER_PRESETS = listOf(
    DownloaderWebsitePreset(
        id = "tikwm",
        label = "TikWM (TikTok)",
        url = "https://www.tikwm.com/",
        subtitle = "TikTok HD MP4 & MP3",
    ),
    DownloaderWebsitePreset(
        id = "snaptik",
        label = "SnapTik",
        url = "https://snaptik.app/",
        subtitle = "TikTok No Watermark",
    ),
    DownloaderWebsitePreset(
        id = "ssstik",
        label = "SSSTik",
        url = "https://ssstik.io/",
        subtitle = "TikTok Video & Audio",
    ),
    DownloaderWebsitePreset(
        id = "cobalt",
        label = "Cobalt (All Social)",
        url = "https://cobalt.tools/",
        subtitle = "TikTok, IG, FB, X, YT, Reddit",
    ),
    DownloaderWebsitePreset(
        id = "saveig",
        label = "SaveIG (Insta)",
        url = "https://saveig.app/en",
        subtitle = "Instagram Reels & Videos",
    ),
    DownloaderWebsitePreset(
        id = "fdown",
        label = "FDown (Facebook)",
        url = "https://fdown.net/",
        subtitle = "Facebook Videos & Reels",
    ),
    DownloaderWebsitePreset(
        id = "custom",
        label = "Custom Website",
        url = "",
        subtitle = "Set your own downloader URL",
    ),
)

private const val WEBSITE_PREFS = "website_downloader_setup_prefs"
private const val KEY_CUSTOM_WEBSITE_URL = "custom_website_url"
private const val KEY_LAST_PRESET_ID = "last_preset_id"

private fun isLikelyCapturedStreamUrl(url: String): Boolean {
    val lower = url.lowercase()
    if (!lower.startsWith("http")) return false
    val pathOnly = lower.substringBefore('?').substringBefore('#')
    if (lower.contains("asiafilm.org") ||
        lower.contains("doubleclick.net") ||
        lower.contains("googlesyndication") ||
        lower.contains("google-analytics") ||
        lower.contains("googletagmanager") ||
        pathOnly.endsWith(".js") ||
        pathOnly.endsWith(".css") ||
        pathOnly.endsWith(".png") ||
        pathOnly.endsWith(".jpg") ||
        pathOnly.endsWith(".jpeg") ||
        pathOnly.endsWith(".webp") ||
        pathOnly.endsWith(".svg") ||
        pathOnly.endsWith(".gif") ||
        pathOnly.endsWith(".ico") ||
        pathOnly.endsWith(".woff") ||
        pathOnly.endsWith(".woff2")
    ) {
        return false
    }
    if (pathOnly.endsWith(".mp4") ||
        pathOnly.endsWith(".m4a") ||
        pathOnly.endsWith(".mp3") ||
        pathOnly.endsWith(".webm") ||
        pathOnly.endsWith(".mov")
    ) {
        return true
    }
    return lower.contains("mime_type=video") ||
        lower.contains("mime=video") ||
        lower.contains("video_mp4") ||
        lower.contains("videoplayback") ||
        lower.contains("download=1") ||
        lower.contains("tikwm.com/video/media") ||
        (lower.contains("snaptik") && lower.contains("token=")) ||
        lower.contains("tikcdn") ||
        lower.contains("rapidcdn") ||
        lower.contains("snapcdn") ||
        lower.contains("sc-cdn.net") ||
        lower.contains("kwimgs.com") ||
        lower.contains("kwaicdn.com") ||
        lower.contains("yximgs.com") ||
        lower.contains("v.redd.it") ||
        lower.contains("video.twimg.com") ||
        lower.contains("ext_tw_video") ||
        lower.contains("cdn-telegram.org/file") ||
        (lower.contains("fbcdn.net") && (lower.contains("/o1/v/") || lower.contains("mp4") || lower.contains("efg="))) ||
        (lower.contains("cdninstagram.com") && (lower.contains("/o1/v/") || lower.contains("mp4") || lower.contains("efg="))) ||
        (lower.contains("tiktokcdn") && (lower.contains("mime_type=video") || lower.contains("video")))
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebsiteDownloaderDialog(
    initialSocialUrl: String,
    onDismiss: () -> Unit,
    onMediaCaptured: (
        streamUrl: String,
        title: String,
        sourcePageUrl: String,
        audioOnly: Boolean,
        cookiesHeader: String?,
        userAgent: String?,
        refererUrl: String?,
    ) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(WEBSITE_PREFS, Context.MODE_PRIVATE) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val initialCleanUrl = remember(initialSocialUrl) {
        SocialMediaLinkHelper.extractOrCleanUrl(initialSocialUrl)
    }
    val defaultPresetId = remember(initialCleanUrl, prefs) {
        when {
            SocialMediaLinkHelper.isTikTokUrl(initialCleanUrl) -> "tikwm"
            SocialMediaLinkHelper.isInstagramUrl(initialCleanUrl) -> "saveig"
            SocialMediaLinkHelper.isFacebookUrl(initialCleanUrl) -> "fdown"
            else -> prefs.getString(KEY_LAST_PRESET_ID, null)
                ?.takeIf { id -> WEBSITE_DOWNLOADER_PRESETS.any { it.id == id } }
                ?: "tikwm"
        }
    }

    var socialLinkInput by remember(initialCleanUrl) { mutableStateOf(initialCleanUrl) }
    var selectedPresetId by remember { mutableStateOf(defaultPresetId) }
    var customWebsiteInput by remember {
        mutableStateOf(
            prefs.getString(KEY_CUSTOM_WEBSITE_URL, "https://www.tikwm.com/") ?: "https://www.tikwm.com/"
        )
    }
    var activeWebsiteUrl by remember {
        mutableStateOf(
            if (defaultPresetId == "custom") {
                customWebsiteInput
            } else {
                WEBSITE_DOWNLOADER_PRESETS.firstOrNull { it.id == defaultPresetId }?.url
                    ?: "https://www.tikwm.com/"
            }
        )
    }
    var pageProgress by remember { mutableIntStateOf(0) }
    var capturedStreamUrl by remember { mutableStateOf<String?>(null) }
    var capturedCookies by remember { mutableStateOf<String?>(null) }
    var capturedUa by remember { mutableStateOf<String?>(null) }
    var capturedReferer by remember { mutableStateOf<String?>(null) }
    var capturedAudioOnly by remember { mutableStateOf(false) }
    var captureStatusNote by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val latestSocialLink by rememberUpdatedState(socialLinkInput)
    val latestOnCaptured by rememberUpdatedState(onMediaCaptured)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    fun scanDomForMedia(targetWebView: WebView?, showHintIfEmpty: Boolean = true) {
        val scanJs = """
            (function() {
                var urls = [];
                document.querySelectorAll('video, source, audio').forEach(function(el) {
                    var s = el.currentSrc || el.src || '';
                    if (s && s.indexOf('http') === 0) urls.push(s);
                });
                document.querySelectorAll('a[href]').forEach(function(a) {
                    var h = a.href || '';
                    if (h && h.indexOf('http') === 0 && (a.hasAttribute('download') || h.indexOf('.mp4') >= 0 || h.indexOf('mime=video') >= 0 || h.indexOf('download=1') >= 0 || h.indexOf('token=') >= 0)) {
                        urls.push(h);
                    }
                });
                if (urls.length > 0 && window.AndroidMediaBridge) {
                    window.AndroidMediaBridge.onDomMediaFound(urls[0]);
                    return urls[0];
                }
                return '';
            })();
        """.trimIndent()
        targetWebView?.evaluateJavascript(scanJs) { rawResult ->
            val trimmed = rawResult?.trim('"')?.trim().orEmpty()
            if (showHintIfEmpty && (trimmed.isBlank() || trimmed == "null")) {
                captureStatusNote = "Tap the site's Download / Play button, then tap Capture."
            }
        }
    }

    fun copyAndAutoFill(targetWebView: WebView?, link: String) {
        val clean = SocialMediaLinkHelper.extractOrCleanUrl(link)
        if (clean.isBlank()) return
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Social Link", clean))
        }
        val quoted = JSONObject.quote(clean)
        val js = """
            (function() {
                var target = $quoted;
                var inputs = document.querySelectorAll('input[type="text"], input[type="url"], input[type="search"], input:not([type]), textarea');
                for (var i = 0; i < inputs.length; i++) {
                    var el = inputs[i];
                    if (el.offsetParent !== null) {
                        var nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                        if (nativeSetter && nativeSetter.set) {
                            nativeSetter.set.call(el, target);
                        } else {
                            el.value = target;
                        }
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        break;
                    }
                }
            })();
        """.trimIndent()
        targetWebView?.evaluateJavascript(js, null)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = YtBackground,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(YtSurface)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("website_setup_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Website Setup",
                                tint = YtTextPrimary,
                            )
                        }
                        Column {
                            Text(
                                text = "Website Setup Downloader",
                                color = YtTextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "TikTok & All Social Media Web Capture",
                                color = EarningsGreenBright,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            onClick = { scanDomForMedia(webViewRef) },
                            color = YtSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .testTag("website_setup_capture_button"),
                        ) {
                            Text(
                                text = "Capture",
                                color = EarningsGreenBright,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                if (webViewRef?.canGoBack() == true) {
                                    webViewRef?.goBack()
                                }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = YtTextPrimary,
                            )
                        }
                        IconButton(
                            onClick = { webViewRef?.reload() },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload",
                                tint = YtTextPrimary,
                            )
                        }
                    }
                }

                // Social / TikTok Link Copy & Auto-Fill Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(YtSurface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = socialLinkInput,
                            onValueChange = { socialLinkInput = it },
                            placeholder = {
                                Text(
                                    text = "Paste TikTok, IG, FB, SnackVideo or social link...",
                                    color = YtTextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                )
                            },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                                        if (clip.isNotBlank()) {
                                            socialLinkInput = SocialMediaLinkHelper.extractOrCleanUrl(clip)
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Paste Link",
                                        tint = YtTextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = YtRed,
                                unfocusedBorderColor = YtSurfaceVariant,
                                focusedContainerColor = Color(0xFF141414),
                                unfocusedContainerColor = Color(0xFF141414),
                                focusedTextColor = YtTextPrimary,
                                unfocusedTextColor = YtTextPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("website_setup_social_input"),
                        )
                        Button(
                            onClick = { copyAndAutoFill(webViewRef, socialLinkInput) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YtRed,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("website_setup_autofill_button"),
                        ) {
                            Text("Auto-Fill", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Website Presets Row
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(WEBSITE_DOWNLOADER_PRESETS, key = { it.id }) { preset ->
                            val isSelected = selectedPresetId == preset.id
                            Surface(
                                onClick = {
                                    selectedPresetId = preset.id
                                    prefs.edit().putString(KEY_LAST_PRESET_ID, preset.id).apply()
                                    if (preset.id != "custom") {
                                        activeWebsiteUrl = preset.url
                                        capturedStreamUrl = null
                                        webViewRef?.loadUrl(preset.url)
                                    } else {
                                        val cleanCustom = SocialMediaLinkHelper.extractOrCleanUrl(customWebsiteInput)
                                        if (SocialMediaLinkHelper.isValidHttpUrl(cleanCustom)) {
                                            activeWebsiteUrl = cleanCustom
                                            capturedStreamUrl = null
                                            webViewRef?.loadUrl(cleanCustom)
                                        }
                                    }
                                },
                                color = if (isSelected) YtChipSelectedBg else YtSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("website_preset_${preset.id}"),
                            ) {
                                Text(
                                    text = preset.label,
                                    color = if (isSelected) YtChipSelectedText else YtTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    if (selectedPresetId == "custom") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = customWebsiteInput,
                                onValueChange = { customWebsiteInput = it },
                                placeholder = { Text("https://downloader-website.com/", fontSize = 12.sp) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Language,
                                        contentDescription = null,
                                        tint = EarningsGreenBright,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = EarningsGreenBright,
                                    unfocusedBorderColor = YtSurfaceVariant,
                                    focusedContainerColor = Color(0xFF141414),
                                    unfocusedContainerColor = Color(0xFF141414),
                                    focusedTextColor = YtTextPrimary,
                                    unfocusedTextColor = YtTextPrimary,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("website_setup_custom_url_input"),
                            )
                            Button(
                                onClick = {
                                    val cleanSite = SocialMediaLinkHelper.extractOrCleanUrl(customWebsiteInput)
                                    if (SocialMediaLinkHelper.isValidHttpUrl(cleanSite)) {
                                        customWebsiteInput = cleanSite
                                        activeWebsiteUrl = cleanSite
                                        capturedStreamUrl = null
                                        prefs.edit().putString(KEY_CUSTOM_WEBSITE_URL, cleanSite).apply()
                                        webViewRef?.loadUrl(cleanSite)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EarningsGreenBright,
                                    contentColor = Color.Black,
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("website_setup_load_custom_button"),
                            ) {
                                Text("Go", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (pageProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        color = YtRed,
                        trackColor = YtSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                }

                // Captured Stream Ready Bar
                val readyUrl = capturedStreamUrl
                if (!readyUrl.isNullOrBlank()) {
                    Surface(
                        color = Color(0xFF142819),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, EarningsGreenBright.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = EarningsGreenBright,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Media stream captured! Tap Save to download to phone.",
                                    color = EarningsGreenBright,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val platform = SocialMediaLinkHelper.detectPlatformLabel(
                                        latestSocialLink.ifBlank { readyUrl }
                                    )
                                    latestOnCaptured(
                                        readyUrl,
                                        "$platform Video",
                                        latestSocialLink.ifBlank { activeWebsiteUrl },
                                        capturedAudioOnly,
                                        capturedCookies,
                                        capturedUa,
                                        capturedReferer ?: activeWebsiteUrl,
                                    )
                                    latestOnDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EarningsGreenBright,
                                    contentColor = Color.Black,
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(44.dp)
                                    .testTag("website_setup_save_captured_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (!captureStatusNote.isNullOrBlank() && readyUrl.isNullOrBlank()) {
                    Surface(
                        color = Color(0xFF2D1B0E),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = captureStatusNote.orEmpty(),
                            color = Color(0xFFFFCC80),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                // Embedded Browser WebView
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            runCatching {
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                }
                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun onDomMediaFound(foundUrl: String?) {
                                            val clean = foundUrl?.trim().orEmpty()
                                            if (!clean.startsWith("http") || !isLikelyCapturedStreamUrl(clean)) return
                                            val cookies = runCatching {
                                                CookieManager.getInstance().getCookie(clean)
                                            }.getOrNull()
                                            val isAudio = clean.substringBefore('?').endsWith(".mp3", true) ||
                                                clean.substringBefore('?').endsWith(".m4a", true)
                                            mainHandler.post {
                                                if (capturedStreamUrl.isNullOrBlank()) {
                                                    capturedStreamUrl = clean
                                                    capturedCookies = cookies
                                                    capturedUa = settings.userAgentString
                                                    capturedReferer = activeWebsiteUrl
                                                    capturedAudioOnly = isAudio
                                                    captureStatusNote = null
                                                }
                                            }
                                        }
                                    },
                                    "AndroidMediaBridge",
                                )
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        pageProgress = newProgress
                                    }
                                }
                                setDownloadListener { downloadUrl, ua, contentDisposition, mimeType, _ ->
                                    if (!downloadUrl.isNullOrBlank() && downloadUrl.startsWith("http")) {
                                        val isAudio = (mimeType?.contains("audio", true) == true) ||
                                            (contentDisposition?.contains(".mp3", true) == true) ||
                                            (contentDisposition?.contains(".m4a", true) == true) ||
                                            downloadUrl.substringBefore('?').endsWith(".mp3", true) ||
                                            downloadUrl.substringBefore('?').endsWith(".m4a", true)
                                        val cookies = runCatching {
                                            CookieManager.getInstance().getCookie(downloadUrl)
                                        }.getOrNull()
                                        val platform = SocialMediaLinkHelper.detectPlatformLabel(
                                            latestSocialLink.ifBlank { downloadUrl }
                                        )
                                        mainHandler.post {
                                            latestOnCaptured(
                                                downloadUrl,
                                                "$platform Video",
                                                latestSocialLink.ifBlank { activeWebsiteUrl },
                                                isAudio,
                                                cookies,
                                                ua,
                                                activeWebsiteUrl,
                                            )
                                            latestOnDismiss()
                                        }
                                    } else {
                                        mainHandler.post {
                                            captureStatusNote = "This site used a temporary blob link. Try TikWM / SaveIG / FDown or tap Capture."
                                            scanDomForMedia(this)
                                        }
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val uri = request?.url ?: return false
                                        val scheme = uri.scheme?.lowercase().orEmpty()
                                        if (scheme != "http" && scheme != "https") {
                                            return true
                                        }
                                        val u = uri.toString()
                                        if (isLikelyCapturedStreamUrl(u)) {
                                            val cookies = runCatching {
                                                CookieManager.getInstance().getCookie(u)
                                            }.getOrNull()
                                            val ua = view?.settings?.userAgentString
                                            val isAudio = u.substringBefore('?').endsWith(".mp3", true) ||
                                                u.substringBefore('?').endsWith(".m4a", true)
                                            mainHandler.post {
                                                capturedStreamUrl = u
                                                capturedCookies = cookies
                                                capturedUa = ua
                                                capturedReferer = activeWebsiteUrl
                                                capturedAudioOnly = isAudio
                                            }
                                            return true
                                        }
                                        return false
                                    }

                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): WebResourceResponse? {
                                        val u = request?.url?.toString().orEmpty()
                                        if (isLikelyCapturedStreamUrl(u)) {
                                            val cookies = runCatching {
                                                CookieManager.getInstance().getCookie(u)
                                            }.getOrNull()
                                            val isAudio = u.substringBefore('?').endsWith(".mp3", true) ||
                                                u.substringBefore('?').endsWith(".m4a", true)
                                            mainHandler.post {
                                                capturedStreamUrl = u
                                                capturedCookies = cookies
                                                capturedUa = request?.requestHeaders?.get("User-Agent")
                                                capturedReferer = request?.requestHeaders?.get("Referer") ?: activeWebsiteUrl
                                                capturedAudioOnly = isAudio
                                            }
                                        }
                                        return super.shouldInterceptRequest(view, request)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        if (!url.isNullOrBlank()) {
                                            activeWebsiteUrl = url
                                        }
                                        val clean = SocialMediaLinkHelper.extractOrCleanUrl(latestSocialLink)
                                        if (clean.isNotBlank()) {
                                            copyAndAutoFill(view, clean)
                                        }
                                        mainHandler.postDelayed({ scanDomForMedia(view, showHintIfEmpty = false) }, 1400L)
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: android.webkit.RenderProcessGoneDetail?,
                                    ): Boolean {
                                        runCatching {
                                            view?.stopLoading()
                                            (view?.parent as? android.view.ViewGroup)?.removeView(view)
                                            view?.removeAllViews()
                                            view?.destroy()
                                        }
                                        mainHandler.post {
                                            webViewRef = null
                                            captureStatusNote = "Embedded browser restarted due to low memory. Tap a downloader site to retry."
                                        }
                                        return true
                                    }
                                }
                                webViewRef = this
                                loadUrl(activeWebsiteUrl)
                            }
                            }.getOrElse {
                                captureStatusNote = "Embedded browser unavailable right now."
                                android.view.View(ctx)
                            }
                        },
                    )
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }
}

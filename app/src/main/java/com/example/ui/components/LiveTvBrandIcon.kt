package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ads.AdPreloadManager
import com.example.ads.AdScheduleController
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import java.net.URI

/**
 * Clean Live TV broadcast emblem:
 * glossy crimson-emerald squircle with bold centered Play prism and live broadcast arc.
 */
@Composable
fun LiveTvBrandIcon(
    selected: Boolean = true,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val corner = w * 0.28f

        val bgBrush = if (selected) {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF0A8F4E),
                    Color(0xFFE50914),
                    Color(0xFFFF6D00),
                ),
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF343844),
                    Color(0xFF1F222B),
                ),
            )
        }

        drawRoundRect(
            brush = bgBrush,
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(corner, corner),
        )

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (selected) 0.28f else 0.12f),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = h * 0.55f,
            ),
            topLeft = Offset(w * 0.04f, h * 0.04f),
            size = Size(w * 0.92f, h * 0.5f),
            cornerRadius = CornerRadius(corner * 0.85f, corner * 0.85f),
        )

        if (!selected) {
            drawRoundRect(
                color = Color(0xFF8E93A4).copy(alpha = 0.6f),
                topLeft = Offset(w * 0.03f, h * 0.03f),
                size = Size(w * 0.94f, h * 0.94f),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = w * 0.055f),
            )
        }

        val playPath = Path().apply {
            moveTo(w * 0.37f, h * 0.27f)
            lineTo(w * 0.72f, h * 0.50f)
            lineTo(w * 0.37f, h * 0.73f)
            close()
        }
        drawPath(
            path = playPath,
            color = if (selected) Color.White else Color(0xFFD6DAE6),
        )

        drawArc(
            color = if (selected) Color(0xFFFFEA00) else Color(0xFF2ECC71),
            startAngle = -55f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(w * 0.56f, h * 0.16f),
            size = Size(w * 0.26f, h * 0.26f),
            style = Stroke(width = (w * 0.08f).coerceAtLeast(1.5f), cap = StrokeCap.Round),
        )
    }
}

/**
 * Blocks external third-party ad networks inside embedded WebViews so only our app's Sponsored Ads run.
 */
object LiveTvWebAdBlocker {
    private val BLOCKED_AD_DOMAINS = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "imasdk.googleapis.com",
        "pagead2.googlesyndication.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "criteo.com",
        "criteo.net",
        "taboola.com",
        "outbrain.com",
        "popads.net",
        "popcash.net",
        "adnxs.com",
        "moatads.com",
        "scorecardresearch.com",
        "amazon-adsystem.com",
        "applovin.com",
        "unityads.unity3d.com",
        "adcolony.com",
        "ads-twitter.com",
    )

    fun isThirdPartyAdRequest(rawUrl: String): Boolean {
        val clean = rawUrl.trim().lowercase()
        if (clean.isBlank()) return false
        val host = runCatching { URI(clean).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.isBlank()) return false
        if (host.contains("asiafilm.org")) return false
        return BLOCKED_AD_DOMAINS.any { domain ->
            host == domain || host.endsWith(".$domain")
        }
    }

    const val COSMETIC_CLEANUP_JS: String = """
        (function() {
            try {
                var styleId = 'st-livetv-ad-clean';
                if (!document.getElementById(styleId)) {
                    var s = document.createElement('style');
                    s.id = styleId;
                    s.innerHTML = 'html, body { overflow: auto !important; position: static !important; } .adsbygoogle, [id^="google_ads"], [class*="ad-banner"], [class*="popup-modal"], .cookie-banner, [id*="onetrust"], [class*="onetrust"], .fc-consent-root, [class*="consent-modal"], [class*="login-wall"], [class*="paywall"], [class*="modal-backdrop"], [class*="app-banner"], [class*="open-in-app"], [id*="open-in-app"], [class*="smartbanner"] { display: none !important; visibility: hidden !important; pointer-events: none !important; }';
                    (document.head || document.documentElement).appendChild(s);
                }
                var dismissSelectors = ['button[id*="accept" i]', 'button[class*="accept" i]', 'button[aria-label*="Close" i]', '[class*="cookie"] button', '[class*="consent"] button'];
                for (var i = 0; i < dismissSelectors.length; i++) {
                    var btn = document.querySelector(dismissSelectors[i]);
                    if (btn && btn.offsetParent !== null) {
                        try { btn.click(); } catch (e) {}
                    }
                }
            } catch (e) {}
        })();
    """

    const val IN_APP_STAY_JS: String = """
        (function() {
            try {
                if (window.__stLiveTvInAppLocked) return;
                window.__stLiveTvInAppLocked = true;
                window.open = function(u) {
                    if (u && typeof u === 'string' && /^https?:\/\//i.test(u.trim())) {
                        window.location.href = u.trim();
                    }
                    return window;
                };
                document.addEventListener('click', function(ev) {
                    var el = ev.target;
                    while (el && el.tagName !== 'A') {
                        el = el.parentElement;
                    }
                    if (!el) return;
                    var href = (el.getAttribute('href') || '').trim();
                    if (!href) return;
                    var lower = href.toLowerCase();
                    if (/^(intent:|market:|hotstar:|zee5:|sonyliv:|jiotv:|pluto:|vnd\.youtube:)/i.test(lower) ||
                        lower.indexOf('play.google.com/store') !== -1 ||
                        lower.indexOf('apps.apple.com') !== -1) {
                        ev.preventDefault();
                        ev.stopPropagation();
                        return false;
                    }
                    if (el.getAttribute('target') === '_blank') {
                        el.setAttribute('target', '_self');
                    }
                }, true);
            } catch (e) {}
        })();
    """

    const val AUTO_PLAY_VIDEO_JS: String = """
        (function() {
            try {
                function kickVideos() {
                    var vids = document.querySelectorAll('video');
                    for (var i = 0; i < vids.length; i++) {
                        try {
                            vids[i].setAttribute('playsinline', 'true');
                            vids[i].setAttribute('webkit-playsinline', 'true');
                            if (vids[i].paused) {
                                var p = vids[i].play();
                                if (p && p.catch) {
                                    p.catch(function() {
                                        try { vids[i].muted = true; vids[i].play(); } catch (e) {}
                                    });
                                }
                            }
                        } catch (e) {}
                    }
                    var btns = document.querySelectorAll('.vjs-big-play-button, [class*="play-btn"], button[aria-label*="Play" i], button[title*="Play" i]');
                    for (var j = 0; j < btns.length && j < 2; j++) {
                        try {
                            if (btns[j].offsetParent !== null) {
                                btns[j].click();
                            }
                        } catch (e) {}
                    }
                }
                kickVideos();
                setTimeout(kickVideos, 900);
                setTimeout(kickVideos, 2400);
            } catch (e) {}
        })();
    """
}

/**
 * Instant (0ms), crisp broadcast-grade static channel logo emblem.
 * Renders colorful monogram + signal arc without waiting for external PNGs or spinning loaders.
 */
@Composable
fun TvChannelStaticBrandLogo(
    channelName: String,
    shortTag: String,
    category: String,
    countryColorHex: Long,
    accentHex: Long,
    isCompact: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val accent = remember(accentHex) { Color(accentHex) }
    val countryColor = remember(countryColorHex) { Color(countryColorHex) }
    val emblemTag = remember(channelName, shortTag) {
        val clean = shortTag.trim().uppercase()
        if (clean.isNotBlank()) clean.take(6) else channelName.take(4).uppercase()
    }
    val categoryBadge = remember(category) {
        when {
            category.contains("News", ignoreCase = true) -> "NEWS"
            category.contains("Drama", ignoreCase = true) -> "DRAMA"
            category.contains("Movie", ignoreCase = true) -> "MOVIES"
            category.contains("Sport", ignoreCase = true) -> "SPORTS"
            category.contains("Music", ignoreCase = true) -> "MUSIC"
            category.contains("Relig", ignoreCase = true) -> "FAITH"
            category.contains("Kid", ignoreCase = true) -> "KIDS"
            else -> "TV HD"
        }
    }

    Box(
        modifier = modifier
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.72f),
                        countryColor.copy(alpha = 0.42f),
                        Color(0xFF0C1018),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                color = Color.White.copy(alpha = 0.08f),
                radius = minOf(w, h) * 0.42f,
                center = Offset(w * 0.5f, h * 0.5f),
            )
            drawArc(
                color = Color(0xFFFFD54F).copy(alpha = 0.72f),
                startAngle = -52f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = Offset(w * 0.68f, h * 0.14f),
                size = Size(w * 0.22f, h * 0.22f),
                style = Stroke(width = 2.2f, cap = StrokeCap.Round),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Surface(
                color = Color(0xCC0D1119),
                shape = RoundedCornerShape(7.dp),
                border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = emblemTag,
                    color = Color.White,
                    fontSize = if (isCompact) 10.5.sp else 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Text(
                text = categoryBadge,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = if (isCompact) 7.sp else 8.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Zero-lag live in-app Sponsored Ad strip for Live TV screens.
 * Runs a compact live Adsterra WebView preview when online & within RAM/dock budget,
 * and opens the full interactive in-app ad on tap while rewarding +Rs. 0.25.
 */
@Composable
fun LiveTvInAppSponsoredBar(
    creativeOffset: Int = 0,
    onOpenSponsoredAd: () -> Unit,
    isOnline: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val catalog = AdScheduleController.DEFAULT_AD_CREATIVES
    if (!AdScheduleController.ADS_ENABLED || catalog.isEmpty()) return

    val context = androidx.compose.ui.platform.LocalContext.current
    val isLowRamDevice = remember(context) { com.example.DevicePerformanceTier.isLowRamDevice(context) }
    val isTopLiveAdActive = LocalTopLiveAdActive.current
    val isBottomDockActive = LocalBottomLiveDockActive.current
    val runLivePreview = shouldRunInlineStripWebView(
        isOnline = isOnline,
        isBottomDockActive = isBottomDockActive,
        isTopLiveAdActive = isTopLiveAdActive,
        isLowRamDevice = isLowRamDevice,
    )

    val rotationTick by AdPreloadManager.rotationTickFlow.collectAsStateWithLifecycle()
    val preloadedMap by AdPreloadManager.preloadedAdsFlow.collectAsStateWithLifecycle()
    val isAdMuted by AdPreloadManager.isAdMutedFlow.collectAsStateWithLifecycle()
    val resolvedIdx = (((creativeOffset + rotationTick) % catalog.size) + catalog.size) % catalog.size
    val creative = catalog[resolvedIdx]
    val preloaded = preloadedMap[creative.destinationUrl]
    val variant = remember(creative.id, creativeOffset, rotationTick, preloaded) {
        AdPreloadManager.resolveAdVariantStyle(
            slotOffset = creativeOffset,
            tick = rotationTick,
            creative = creative,
            preloaded = preloaded,
        )
    }
    val targetLaunchUrl = remember(creative, preloaded) {
        AdPreloadManager.resolvePreferredLaunchUrl(preloaded, creative)
    }
    val accent = remember(variant.accentHex) { Color(variant.accentHex) }

    var isDismissed by remember { mutableStateOf(false) }
    if (isDismissed) return

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF0E1320),
                        Color(0xFF171E30),
                    ),
                ),
            )
            .testTag("livetv_our_sponsored_ad_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (runLivePreview) {
                CompactLiveAdWebPreview(
                    adUrl = if (creativeOffset % 2 == 0) {
                        AdScheduleController.ADSTERRA_DIRECT_LINK_1
                    } else {
                        AdScheduleController.ADSTERRA_DIRECT_LINK_2
                    },
                    accentColor = accent,
                    isOnline = isOnline,
                    onOpenFullAd = {},
                    modifier = Modifier
                        .size(width = 76.dp, height = 44.dp),
                )
            } else {
                Surface(
                    color = Color(0xFFFFC107),
                    shape = RoundedCornerShape(5.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0A8F4E)),
                        )
                        Text(
                            text = "LIVE AD",
                            color = Color.Black,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (runLivePreview) {
                        Surface(
                            color = Color(0xFFFFC107),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = "LIVE AD",
                                color = Color.Black,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        text = variant.headline,
                        color = YtTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${variant.categoryTag} • Muted",
                    color = EarningsGreenBright,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { isDismissed = true }
                    .testTag("livetv_sponsored_ad_close"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Filled.Close,
                    contentDescription = "Close Ad",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

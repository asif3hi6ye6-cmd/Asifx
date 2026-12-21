package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.ads.AdCreative
import com.example.ads.AdPreloadManager
import com.example.ads.AdScheduleController
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import java.net.URI
import kotlinx.coroutines.delay

import com.example.ads.AdCreativeType

val LocalAdRotationTick = compositionLocalOf { 0 }
val LocalTopLiveAdActive = compositionLocalOf { false }
val LocalBottomLiveDockActive = compositionLocalOf { false }

fun shouldRunBottomLiveAdWebView(
    isLowRamDevice: Boolean,
    isTopLiveAdActive: Boolean,
): Boolean = !isLowRamDevice || !isTopLiveAdActive

fun shouldRunInlineStripWebView(
    isOnline: Boolean,
    isBottomDockActive: Boolean,
    isTopLiveAdActive: Boolean,
    isLowRamDevice: Boolean,
): Boolean = isOnline && !isBottomDockActive && shouldRunBottomLiveAdWebView(isLowRamDevice, isTopLiveAdActive)

fun liveAdWebMountDelayMsForTier(isLowRamDevice: Boolean): Long =
    if (isLowRamDevice) 1_600L else 0L

fun resolveNextCyclingAdUrl(currentUrl: String): String {
    val clean = currentUrl.trim()
    return if (clean == AdScheduleController.ADSTERRA_DIRECT_LINK_1) {
        AdScheduleController.ADSTERRA_DIRECT_LINK_2
    } else {
        AdScheduleController.ADSTERRA_DIRECT_LINK_1
    }
}

fun resolveChromeLaunchUri(rawUrl: String): Pair<String, Boolean> {
    val clean = rawUrl.trim()
    if (clean.isBlank()) return "" to false
    val lower = clean.lowercase()
    if (lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("market://")) {
        return clean to true
    }
    if (lower.startsWith("intent://")) {
        val fallbackMatch = Regex("""S\.browser_fallback_url=([^;]+)""").find(clean)?.groupValues?.getOrNull(1)
        if (!fallbackMatch.isNullOrBlank()) {
            val decoded = runCatching { java.net.URLDecoder.decode(fallbackMatch, "UTF-8") }.getOrDefault("")
            if (decoded.startsWith("https://", true) || decoded.startsWith("http://", true)) {
                return decoded to true
            }
        }
        val pkgMatch = Regex("""package=([A-Za-z0-9_.]+)""").find(clean)?.groupValues?.getOrNull(1)
        if (!pkgMatch.isNullOrBlank()) {
            return "market://details?id=$pkgMatch" to true
        }
    }
    return "" to false
}

fun openAdUrlInGoogleChrome(context: Context, rawUrl: String): Boolean {
    val (resolved, launchable) = resolveChromeLaunchUri(rawUrl)
    val finalUrl = if (launchable) resolved else AdScheduleController.ADSTERRA_DIRECT_LINK_1
    AdPreloadManager.notifyExternalBrowserLaunch()
    if (AdScheduleController.isSafeWebNavigationUrl(finalUrl)) {
        AdPreloadManager.notifyAdTappedForReward(finalUrl)
    }
    val parsedUri = runCatching { Uri.parse(finalUrl) }.getOrNull() ?: return false
    val chromePackages = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
    )
    if (!finalUrl.startsWith("market://", ignoreCase = true)) {
        for (pkg in chromePackages) {
            val chromeIntent = Intent(Intent.ACTION_VIEW, parsedUri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(chromeIntent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
    }
    val fallbackIntent = Intent(Intent.ACTION_VIEW, parsedUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(fallbackIntent)
        true
    }.getOrDefault(false)
}

fun handleAdDownloadAction(
    context: Context,
    rawUrl: String,
    @Suppress("UNUSED_PARAMETER") userAgent: String = "",
): Boolean {
    val (resolved, launchable) = resolveChromeLaunchUri(rawUrl)
    val target = if (launchable) resolved else AdScheduleController.ADSTERRA_DIRECT_LINK_2
    return openAdUrlInGoogleChrome(context, target)
}

private val AD_WEB_US_HEADERS = mapOf("Accept-Language" to "en-US,en;q=0.9")

private fun fallbackAdDrawableRes(type: AdCreativeType, offerStep: Int = 0): Int = when (type) {
    AdCreativeType.GAME -> R.drawable.img_ad_gaming
    AdCreativeType.SHOPPING -> R.drawable.img_ad_shopping
    AdCreativeType.VIDEO -> R.drawable.img_ad_streaming
    AdCreativeType.APP -> R.drawable.img_ad_apps
    AdCreativeType.WEB_OFFER -> when (((offerStep % 4) + 4) % 4) {
        0 -> R.drawable.img_ad_apps
        1 -> R.drawable.img_ad_gaming
        2 -> R.drawable.img_ad_shopping
        else -> R.drawable.img_ad_streaming
    }
}

@Composable
private fun AdBannerImageMedia(
    liveImageUrl: String,
    creativeType: AdCreativeType,
    contentDescription: String,
    offerStep: Int = 0,
    refererUrl: String = "",
    widthPx: Int = 640,
    heightPx: Int = 360,
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val fallbackResId = remember(creativeType, offerStep) { fallbackAdDrawableRes(creativeType, offerStep) }
    val cleanLiveUrl = remember(liveImageUrl) {
        liveImageUrl.trim().takeIf { AdPreloadManager.isUsableAdImageUrl(it) }.orEmpty()
    }
    var liveLoadFailed by remember(cleanLiveUrl) { mutableStateOf(false) }

    Box(modifier = modifier) {
        Image(
            painter = painterResource(id = fallbackResId),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )
        if (cleanLiveUrl.isNotBlank() && !liveLoadFailed) {
            val request = remember(cleanLiveUrl, widthPx, heightPx, refererUrl) {
                AdPreloadManager.buildAdImageRequest(
                    context = context,
                    imageUrl = cleanLiveUrl,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    refererUrl = refererUrl,
                )
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onError = { liveLoadFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun verifyAdWebViewRenderedContent(
    webView: WebView?,
    onResult: (Boolean) -> Unit,
) {
    if (webView == null) {
        onResult(false)
        return
    }
    val probeJs = """
        (function() {
          try {
            var b = document.body;
            if (!b) return 'EMPTY';
            var imgs = document.querySelectorAll('img');
            var hasLoadedImg = false;
            for (var i = 0; i < imgs.length; i++) {
              var im = imgs[i];
              if (im.complete && im.naturalWidth >= 48 && im.naturalHeight >= 32) {
                hasLoadedImg = true;
                break;
              }
            }
            if (hasLoadedImg) return 'MEDIA';
            var vids = document.querySelectorAll('video');
            for (var v = 0; v < vids.length; v++) {
              if (vids[v].readyState >= 2 && vids[v].offsetWidth >= 48 && vids[v].offsetHeight >= 32) {
                return 'MEDIA';
              }
            }
            var canvases = document.querySelectorAll('canvas, iframe, svg');
            for (var c = 0; c < canvases.length; c++) {
              var r = canvases[c].getBoundingClientRect ? canvases[c].getBoundingClientRect() : null;
              if (r && r.width >= 64 && r.height >= 40) {
                return 'MEDIA';
              }
            }
            return 'TEXT_ONLY';
          } catch (e) { return 'EMPTY'; }
        })();
    """.trimIndent()
    runCatching {
        webView.evaluateJavascript(probeJs) { result ->
            val hasMedia = result != null && result.contains("MEDIA", ignoreCase = true)
            onResult(hasMedia)
        }
    }.onFailure { onResult(false) }
}

private fun extractDisplayDomain(rawUrl: String): String = runCatching {
    URI(rawUrl.trim()).host?.removePrefix("www.").orEmpty()
}.getOrDefault("")

private fun iconForAdCategory(type: AdCreativeType) = when (type) {
    AdCreativeType.GAME -> Icons.Filled.SportsEsports
    AdCreativeType.SHOPPING -> Icons.Filled.ShoppingBag
    AdCreativeType.APP -> Icons.Filled.Apps
    AdCreativeType.VIDEO -> Icons.Filled.PlayCircle
    AdCreativeType.WEB_OFFER -> Icons.Filled.Public
}

@Composable
private fun InAppRichAdShowcaseCard(
    offerStep: Int,
    creative: AdCreative?,
    activeUrl: String,
    compact: Boolean = false,
    onOpenInChrome: () -> Unit,
    onDownloadClick: () -> Unit,
    onNextOffer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotationTick by AdPreloadManager.rotationTickFlow.collectAsStateWithLifecycle()
    val preloadedMap by AdPreloadManager.preloadedAdsFlow.collectAsStateWithLifecycle()
    val effectiveTick = rotationTick + offerStep
    val fallbackCreative = creative ?: AdScheduleController.DEFAULT_AD_CREATIVES[
        ((effectiveTick % AdScheduleController.DEFAULT_AD_CREATIVES.size) + AdScheduleController.DEFAULT_AD_CREATIVES.size) %
            AdScheduleController.DEFAULT_AD_CREATIVES.size
    ]
    val preloaded = preloadedMap[activeUrl]
    val isCreatorCard = fallbackCreative.promoBadge == "CREATOR AD"
    val variant = remember(fallbackCreative.id, effectiveTick, preloaded, isCreatorCard) {
        val basePreset = AdPreloadManager.resolvePresetForStep(effectiveTick)
        val liveTitle = preloaded?.resolvedTitle?.takeIf {
            it.length >= 4 && !it.startsWith("http", true) && it != fallbackCreative.title
        }
        val liveSub = preloaded?.resolvedSubtitle?.takeIf {
            it.length >= 4 && !it.startsWith("http", true) && it != fallbackCreative.subtitle
        }
        if (isCreatorCard) {
            basePreset.copy(
                headline = fallbackCreative.title.ifBlank { liveTitle ?: basePreset.headline },
                subline = fallbackCreative.subtitle.ifBlank { liveSub ?: basePreset.subline },
                badgeLabel = "CREATOR AD",
                categoryTag = fallbackCreative.advertiserName.ifBlank { "Creator Sponsor" },
            )
        } else {
            basePreset.copy(
                headline = liveTitle ?: basePreset.headline,
                subline = liveSub ?: basePreset.subline,
            )
        }
    }
    val accent = remember(variant.accentHex) { Color(variant.accentHex) }
    val bgBrush = remember(variant.gradientStartHex, variant.gradientMidHex) {
        Brush.linearGradient(
            colors = listOf(
                Color(variant.gradientStartHex),
                Color(variant.gradientMidHex),
                Color(0xFF0A0D14),
            ),
        )
    }
    val domainHost = remember(activeUrl) { extractDisplayDomain(activeUrl).ifBlank { "asiafilm.org" } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush),
    ) {
        val poster = preloaded?.resolvedImageUrl.orEmpty()
        AdBannerImageMedia(
            liveImageUrl = poster,
            creativeType = fallbackCreative.type,
            contentDescription = variant.headline,
            offerStep = effectiveTick,
            refererUrl = preloaded?.resolvedUrl.orEmpty(),
            widthPx = if (compact) 640 else 800,
            heightPx = if (compact) 360 else 450,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.14f),
                            Color.Black.copy(alpha = 0.36f),
                            Color.Black.copy(alpha = 0.80f),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 14.dp else 20.dp, vertical = if (compact) 12.dp else 22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    color = Color(0xFFFFB300),
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = variant.badgeLabel,
                        color = Color.Black,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, EarningsGreenBright.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = if (isCreatorCard) "CREATOR SPONSOR" else "SPONSORED",
                        color = EarningsGreenBright,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Surface(
                    color = accent.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                    modifier = Modifier.size(if (compact) 46.dp else 64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = iconForAdCategory(fallbackCreative.type),
                            contentDescription = variant.categoryTag,
                            tint = accent,
                            modifier = Modifier.size(if (compact) 24.dp else 34.dp),
                        )
                    }
                }
                Text(
                    text = variant.headline,
                    color = Color.White,
                    fontSize = if (compact) 16.sp else 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${variant.categoryTag} • ${variant.subline}",
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = if (compact) 11.5.sp else 13.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Muted In-App Ad • $domainHost",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}



private fun applyAdWebViewMuteState(webView: WebView, @Suppress("UNUSED_PARAMETER") muted: Boolean = true) {
    runCatching {
        webView.isSoundEffectsEnabled = false
        val script = """
            (function() {
              try {
                window.__stAdMuted = true;
                function forceMuteElement(el) {
                  if (!el) return;
                  try {
                    el.muted = true;
                    el.defaultMuted = true;
                    el.volume = 0;
                    if (el.setAttribute) el.setAttribute('muted', '');
                  } catch (e) {}
                }
                function syncMedia(root) {
                  if (!root || !root.querySelectorAll) return;
                  var list = root.querySelectorAll('video, audio');
                  for (var i = 0; i < list.length; i++) {
                    forceMuteElement(list[i]);
                  }
                  var all = root.querySelectorAll('*');
                  for (var j = 0; j < all.length; j++) {
                    if (all[j].shadowRoot) { syncMedia(all[j].shadowRoot); }
                  }
                  var frames = root.querySelectorAll('iframe');
                  for (var k = 0; k < frames.length; k++) {
                    try {
                      if (frames[k].contentDocument) { syncMedia(frames[k].contentDocument); }
                    } catch (e) {}
                  }
                }
                syncMedia(document);
                if (window.__stAudioCtxs) {
                  window.__stAudioCtxs.forEach(function(ctx) {
                    try {
                      if (ctx && ctx.state !== 'closed' && ctx.suspend) ctx.suspend();
                    } catch (e) {}
                  });
                }
                if (!window.__stMuteHooked) {
                  window.__stMuteHooked = true;
                  window.__stAudioCtxs = window.__stAudioCtxs || [];
                  try {
                    if (window.HTMLMediaElement && Object.defineProperty) {
                      Object.defineProperty(HTMLMediaElement.prototype, 'muted', {
                        configurable: true,
                        get: function() { return true; },
                        set: function() {}
                      });
                      Object.defineProperty(HTMLMediaElement.prototype, 'volume', {
                        configurable: true,
                        get: function() { return 0; },
                        set: function() {}
                      });
                    }
                  } catch (e) {}
                  if (window.Audio && !window.Audio.__stWrapped) {
                    var OrigAudio = window.Audio;
                    var WrappedAudio = function(src) {
                      var a = new OrigAudio(src);
                      forceMuteElement(a);
                      return a;
                    };
                    WrappedAudio.prototype = OrigAudio.prototype;
                    WrappedAudio.__stWrapped = true;
                    window.Audio = WrappedAudio;
                  }
                  var OrigCtx = window.AudioContext || window.webkitAudioContext;
                  if (OrigCtx && !OrigCtx.__stWrapped) {
                    var WrappedCtx = function() {
                      var instance = new OrigCtx();
                      window.__stAudioCtxs.push(instance);
                      try { if (instance.suspend) instance.suspend(); } catch (e) {}
                      return instance;
                    };
                    WrappedCtx.prototype = OrigCtx.prototype;
                    WrappedCtx.__stWrapped = true;
                    if (window.AudioContext) window.AudioContext = WrappedCtx;
                    if (window.webkitAudioContext) window.webkitAudioContext = WrappedCtx;
                  }
                  if (window.AudioContext && AudioContext.prototype && !AudioContext.prototype.__stGainHooked) {
                    AudioContext.prototype.__stGainHooked = true;
                    var origCreateGain = AudioContext.prototype.createGain;
                    if (origCreateGain) {
                      AudioContext.prototype.createGain = function() {
                        var g = origCreateGain.apply(this, arguments);
                        try {
                          if (g && g.gain) {
                            g.gain.value = 0;
                            if (g.gain.setValueAtTime) g.gain.setValueAtTime(0, 0);
                          }
                        } catch (e) {}
                        return g;
                      };
                    }
                  }
                  var origPlay = HTMLMediaElement.prototype.play;
                  HTMLMediaElement.prototype.play = function() {
                    forceMuteElement(this);
                    return origPlay.apply(this, arguments);
                  };
                  var obs = new MutationObserver(function() {
                    syncMedia(document);
                  });
                  if (document.documentElement) {
                    obs.observe(document.documentElement, { childList: true, subtree: true });
                  }
                  if (!window.__stMuteInterval) {
                    window.__stMuteInterval = setInterval(function() {
                      syncMedia(document);
                      if (window.__stAudioCtxs) {
                        window.__stAudioCtxs.forEach(function(ctx) {
                          try { if (ctx && ctx.state === 'running' && ctx.suspend) ctx.suspend(); } catch (e) {}
                        });
                      }
                    }, 350);
                  }
                }
              } catch (e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }
}

private fun routeAdPopupWindowInSameWebView(
    parentView: WebView?,
    resultMsg: Message?,
    isUserGesture: Boolean,
    onNavigated: (String) -> Unit,
): Boolean {
    if (parentView == null) return false
    val hitUrl = parentView.hitTestResult?.extra?.trim().orEmpty()
    if (hitUrl.isNotBlank() && AdScheduleController.isSafeWebNavigationUrl(hitUrl)) {
        if (isUserGesture) {
            AdPreloadManager.notifyAdTappedForReward(hitUrl)
        }
        onNavigated(hitUrl)
        parentView.loadUrl(hitUrl)
        return false
    }
    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
    val tempWebView = runCatching {
        WebView(parentView.context.applicationContext).apply {
            settings.javaScriptEnabled = true
            webViewClient = object : WebViewClient() {
                private var handled = false
                private fun forwardUrl(rawUrl: String?) {
                    val target = rawUrl?.trim().orEmpty()
                    if (handled || target.isBlank() || target == "about:blank") return
                    if (AdScheduleController.isSafeWebNavigationUrl(target)) {
                        handled = true
                        if (isUserGesture) {
                            AdPreloadManager.notifyAdTappedForReward(target)
                        }
                        onNavigated(target)
                        parentView.post { parentView.loadUrl(target) }
                    }
                    post {
                        runCatching {
                            stopLoading()
                            removeAllViews()
                            destroy()
                        }
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    forwardUrl(request?.url?.toString())
                    return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    forwardUrl(url)
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: android.webkit.RenderProcessGoneDetail?,
                ): Boolean {
                    runCatching {
                        view?.stopLoading()
                        (view?.parent as? ViewGroup)?.removeView(view)
                        view?.removeAllViews()
                        view?.destroy()
                    }
                    return true
                }
            }
        }
    }.getOrNull() ?: return false
    transport.webView = tempWebView
    resultMsg.sendToTarget()
    return true
}

/**
 * Pre-warms real WebViews for the 2 high-revenue Adsterra Direct Links on the main thread
 * while the user browses so full-screen auto-popup ads appear already loaded with minimal wait.
 */
@SuppressLint("SetJavaScriptEnabled")
object AdWebViewWarmPool {
    private val pool = java.util.concurrent.ConcurrentHashMap<String, WebView>()
    private val progressMap = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    fun warmUp(context: Context) {
        val appCtx = context.applicationContext
        if (com.example.DevicePerformanceTier.isLowRamDevice(appCtx)) return
        mainHandler.post {
            val primaryUrl = AdScheduleController.DEFAULT_AD_URLS.firstOrNull().orEmpty()
            if (primaryUrl.isNotBlank() && !pool.containsKey(primaryUrl) && AdScheduleController.isValidConfiguredAdUrl(primaryUrl)) {
                runCatching {
                    val wv = createConfiguredAdWebView(appCtx)
                    progressMap[primaryUrl] = 10
                    wv.webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progressMap[primaryUrl] = newProgress
                            if (view != null && (newProgress == 15 || newProgress == 35 || newProgress == 70 || newProgress == 100)) {
                                applyAdWebViewMuteState(view, true)
                            }
                        }
                    }
                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val target = request?.url?.toString().orEmpty()
                            return !AdScheduleController.isSafeWebNavigationUrl(target)
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            view?.let { applyAdWebViewMuteState(it, true) }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            view?.let { applyAdWebViewMuteState(it, true) }
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: android.webkit.RenderProcessGoneDetail?,
                        ): Boolean {
                            pool.remove(primaryUrl)
                            progressMap.remove(primaryUrl)
                            runCatching {
                                (view?.parent as? ViewGroup)?.removeView(view)
                                view?.removeAllViews()
                                view?.destroy()
                            }
                            return true
                        }
                    }
                    wv.loadUrl(primaryUrl, AD_WEB_US_HEADERS)
                    pool[primaryUrl] = wv
                }
            }
        }
    }

    fun clearPool() {
        val task = Runnable {
            val entries = pool.values.toList()
            pool.clear()
            progressMap.clear()
            entries.forEach { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.clearHistory()
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            task.run()
        } else {
            mainHandler.post(task)
        }
    }

    internal fun acquireOrCreate(
        context: Context,
        targetUrl: String,
    ): Pair<WebView?, Int> {
        val pooled = pool.remove(targetUrl)
        val initialProgress = progressMap.remove(targetUrl) ?: 15
        if (pooled != null) {
            runCatching { (pooled.parent as? ViewGroup)?.removeView(pooled) }
            return pooled to initialProgress
        }
        val fresh = runCatching {
            createConfiguredAdWebView(context.applicationContext).apply {
                loadUrl(targetUrl, AD_WEB_US_HEADERS)
            }
        }.getOrNull()
        return fresh to 15
    }

    private fun createConfiguredAdWebView(context: Context): WebView {
        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.parseColor("#0E1118"))
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadsImagesAutomatically = true
                blockNetworkImage = false
                loadWithOverviewMode = true
                useWideViewPort = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(true)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                val defaultUa = userAgentString.orEmpty()
                if (defaultUa.contains("; wv)")) {
                    userAgentString = defaultUa.replace("; wv)", ")")
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: android.webkit.RenderProcessGoneDetail?,
                ): Boolean {
                    runCatching {
                        view?.stopLoading()
                        (view?.parent as? ViewGroup)?.removeView(view)
                        view?.removeAllViews()
                        view?.destroy()
                    }
                    return true
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                runCatching { setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true) }
            }
            isSoundEffectsEnabled = false
            applyAdWebViewMuteState(this, true)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SponsoredAdOverlayDialog(
    adUrl: String,
    creative: AdCreative? = null,
    allowCreatorAdUrl: Boolean = false,
    onDismiss: () -> Unit,
) {
    if (!AdScheduleController.ADS_ENABLED) {
        onDismiss()
        return
    }
    val resolvedCreative = remember(adUrl, creative) {
        creative ?: AdScheduleController(initialGraceDownloads = 0).resolveCreativeForUrl(adUrl)
    }
    val isCreatorAd = allowCreatorAdUrl || resolvedCreative?.promoBadge == "CREATOR AD"
    val safeUrl = remember(adUrl, resolvedCreative, isCreatorAd) {
        val validator: (String) -> Boolean = if (isCreatorAd) {
            { AdScheduleController.isSafeWebNavigationUrl(it) }
        } else {
            { AdScheduleController.isValidConfiguredAdUrl(it) }
        }
        adUrl.trim().takeIf(validator)
            ?: resolvedCreative?.destinationUrl?.takeIf(validator)
            .orEmpty()
    }
    if (safeUrl.isBlank()) {
        onDismiss()
        return
    }

    key(safeUrl) {
        var skipCountdown by remember(safeUrl) {
            mutableIntStateOf(AdScheduleController.FULLSCREEN_AD_COUNTDOWN_SECONDS)
        }
        LaunchedEffect(safeUrl) {
            while (skipCountdown > 0) {
                delay(1_000L)
                skipCountdown = (skipCountdown - 1).coerceAtLeast(0)
            }
        }
        val canClose = AdScheduleController.canCutVideoAd(skipCountdown)
        val accentColor = remember(resolvedCreative?.accentColorHex) {
            Color(resolvedCreative?.accentColorHex ?: 0xFF3EA6FFL)
        }

        var currentWebUrl by remember(safeUrl) { mutableStateOf(safeUrl) }
        val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
        val (initialWebView, initialProgress) = remember(safeUrl) {
            AdWebViewWarmPool.acquireOrCreate(appContext, safeUrl)
        }
        var isPageLoading by remember(safeUrl) { mutableStateOf(initialWebView != null && initialProgress < 65) }
        var loadError by remember(safeUrl) { mutableStateOf(initialWebView == null) }
        var isWebContentBlank by remember(safeUrl) { mutableStateOf(true) }
        var offerStep by remember(safeUrl) { mutableIntStateOf(0) }
        var webProgress by remember(safeUrl) { mutableIntStateOf(initialProgress) }
        var webViewRef by remember(safeUrl) { mutableStateOf<WebView?>(initialWebView) }

        LaunchedEffect(webViewRef) {
            while (webViewRef != null) {
                webViewRef?.let { wv -> applyAdWebViewMuteState(wv, true) }
                delay(400L)
            }
        }

        LaunchedEffect(safeUrl, isPageLoading) {
            if (isPageLoading) {
                delay(2_200L)
                verifyAdWebViewRenderedContent(webViewRef) { hasContent ->
                    isWebContentBlank = !hasContent
                }
                delay(2_300L)
                isPageLoading = false
                verifyAdWebViewRenderedContent(webViewRef) { hasContent ->
                    isWebContentBlank = !hasContent
                }
            }
        }

        DisposableEffect(safeUrl) {
            onDispose {
                webViewRef?.let { wv ->
                    runCatching {
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.clearHistory()
                        wv.removeAllViews()
                        wv.destroy()
                    }
                }
                webViewRef = null
                if (!com.example.DevicePerformanceTier.isLowRamDevice(appContext)) {
                    AdWebViewWarmPool.warmUp(appContext)
                }
            }
        }

        val activeExternalUrl = remember(currentWebUrl, safeUrl) {
            currentWebUrl.takeIf { AdScheduleController.isSafeWebNavigationUrl(it) } ?: safeUrl
        }
        val domainHost = remember(activeExternalUrl) { extractDisplayDomain(activeExternalUrl) }

    Dialog(
        onDismissRequest = { if (canClose) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = canClose,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler(enabled = true) {
            if (canClose) {
                onDismiss()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0C10))
                .testTag("sponsored_ad_dialog"),
        ) {
            // Top bar: strictly muted label + single clean Close button
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF10131A))
                    .statusBarsPadding(),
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
                        Surface(
                            color = Color(0xFFFFB300),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = if (isCreatorAd) "CREATOR AD" else "AD",
                                color = Color.Black,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (isCreatorAd) {
                                    "${resolvedCreative?.title?.ifBlank { "Creator Sponsor" } ?: "Creator Sponsor"} • Muted"
                                } else {
                                    "Sponsored • Muted"
                                },
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = domainHost.ifBlank { "asiafilm.org" },
                                color = YtTextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        onClick = { if (canClose) onDismiss() },
                        enabled = canClose,
                        color = if (canClose) Color.White else Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .border(
                                width = 1.dp,
                                color = if (canClose) Color.White else Color.White.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(22.dp),
                            )
                            .testTag("close_ad_dialog_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (canClose) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close Ad",
                                    tint = Color.Black,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = if (canClose) "Close" else "Close in ${skipCountdown}s",
                                color = if (canClose) Color.Black else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { (webProgress / 100f).coerceIn(0.08f, 1f) },
                    color = accentColor,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }

            // Embedded sandboxed WebView loading strictly inside the app (never opens Chrome on accidental taps)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .background(Color(0xFF0E1118)),
            ) {
                if (initialWebView != null && !loadError) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        initialWebView.apply {
                            isSoundEffectsEnabled = false
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    webProgress = newProgress.coerceIn(0, 100)
                                    if (view != null && (newProgress == 15 || newProgress == 30 || newProgress == 70 || newProgress == 100)) {
                                        applyAdWebViewMuteState(view, true)
                                    }
                                    if (newProgress >= 60) {
                                        isPageLoading = false
                                    }
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?,
                                ): Boolean {
                                    return routeAdPopupWindowInSameWebView(
                                        parentView = view,
                                        resultMsg = resultMsg,
                                        isUserGesture = false,
                                        onNavigated = { currentWebUrl = it },
                                    )
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                private var dialogFailoverCount = 0

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val targetUrl = request?.url?.toString()?.trim().orEmpty()
                                    if (request?.hasGesture() == true) {
                                        // Ignore accidental taps inside the ad so user stays in-app and is never sent to Chrome
                                        return true
                                    }
                                    if (!AdScheduleController.isSafeWebNavigationUrl(targetUrl)) {
                                        return true
                                    }
                                    currentWebUrl = targetUrl
                                    return false
                                }

                                override fun onLoadResource(view: WebView?, url: String?) {
                                    view?.let { applyAdWebViewMuteState(it, true) }
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                        currentWebUrl = url
                                    }
                                    isPageLoading = true
                                    loadError = false
                                    view?.let { applyAdWebViewMuteState(it, true) }
                                }

                                override fun onPageCommitVisible(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                        currentWebUrl = url
                                    }
                                    isPageLoading = false
                                    loadError = false
                                    view?.let { applyAdWebViewMuteState(it, true) }
                                    verifyAdWebViewRenderedContent(view) { hasContent ->
                                        isWebContentBlank = !hasContent
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                        currentWebUrl = url
                                    }
                                    isPageLoading = false
                                    loadError = false
                                    view?.let { applyAdWebViewMuteState(it, true) }
                                    verifyAdWebViewRenderedContent(view) { hasContent ->
                                        isWebContentBlank = !hasContent
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?,
                                ) {
                                    if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                                        isPageLoading = false
                                        loadError = true
                                        isWebContentBlank = true
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?,
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        val code = error?.errorCode ?: 0
                                        if (code != ERROR_UNKNOWN && code != ERROR_UNSUPPORTED_SCHEME) {
                                            if (!isCreatorAd && dialogFailoverCount < 2) {
                                                dialogFailoverCount += 1
                                                val fallback = resolveNextCyclingAdUrl(currentWebUrl)
                                                currentWebUrl = fallback
                                                loadError = false
                                                isPageLoading = true
                                                view?.post { view.loadUrl(fallback) }
                                            } else {
                                                isPageLoading = false
                                                loadError = true
                                                isWebContentBlank = true
                                            }
                                        }
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: android.webkit.RenderProcessGoneDetail?,
                                ): Boolean {
                                    isPageLoading = false
                                    loadError = true
                                    isWebContentBlank = true
                                    runCatching {
                                        (view?.parent as? ViewGroup)?.removeView(view)
                                        view?.destroy()
                                    }
                                    webViewRef = null
                                    return true
                                }
                            }
                            setDownloadListener { _, _, _, _, _ -> }
                            if (url.isNullOrBlank() || url == "about:blank") {
                                loadUrl(safeUrl)
                            } else {
                                applyAdWebViewMuteState(this, true)
                            }
                            webViewRef = this
                        }
                    },
                    onRelease = { wv ->
                        runCatching {
                            wv.stopLoading()
                            wv.loadUrl("about:blank")
                            wv.clearHistory()
                            wv.removeAllViews()
                            wv.destroy()
                        }
                    },
                )
                }

                if (isWebContentBlank || loadError) {
                    InAppRichAdShowcaseCard(
                        offerStep = offerStep,
                        creative = resolvedCreative,
                        activeUrl = activeExternalUrl,
                        compact = false,
                        onOpenInChrome = {},
                        onDownloadClick = {},
                        onNextOffer = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (isPageLoading) {
                    LinearProgressIndicator(
                        progress = { (webProgress / 100f).coerceIn(0.08f, 1f) },
                        color = Color(0xFFFFB300),
                        trackColor = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                    )
                }
            }
        }
    }
    }
}

fun shouldUseNonBlockingLiveAdOverlay(
    hasActiveTvChannel: Boolean,
    isLiveTvTabActive: Boolean,
    isLiveVideoPlayingInForeground: Boolean,
): Boolean = hasActiveTvChannel || isLiveTvTabActive || isLiveVideoPlayingInForeground

fun shouldShowUpperTvChannelAd(
    isBottomAdDockVisible: Boolean,
): Boolean = !isBottomAdDockVisible

/**
 * Non-blocking Live Ads dock anchored below active Live TV / Live Video streams so
 * live playback continues uninterrupted while ads load and stay interactive inside the app.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveStreamingAdDock(
    adUrl: String,
    creative: AdCreative? = null,
    allowCreatorAdUrl: Boolean = false,
    onDismiss: () -> Unit,
    startExpanded: Boolean = false,
    halfScreenMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (!AdScheduleController.ADS_ENABLED) {
        onDismiss()
        return
    }
    val resolvedCreative = remember(adUrl, creative) {
        creative ?: AdScheduleController(initialGraceDownloads = 0).resolveCreativeForUrl(adUrl)
    }
    val isCreatorAd = allowCreatorAdUrl || resolvedCreative?.promoBadge == "CREATOR AD"
    val safeUrl = remember(adUrl, resolvedCreative, isCreatorAd) {
        val validator: (String) -> Boolean = if (isCreatorAd) {
            { AdScheduleController.isSafeWebNavigationUrl(it) }
        } else {
            { AdScheduleController.isValidConfiguredAdUrl(it) }
        }
        adUrl.trim().takeIf(validator)
            ?: resolvedCreative?.destinationUrl?.takeIf(validator)
            .orEmpty()
    }
    if (safeUrl.isBlank()) {
        onDismiss()
        return
    }

    key(safeUrl) {
        val canClose = true
        val accentColor = remember(resolvedCreative?.accentColorHex) {
            Color(resolvedCreative?.accentColorHex ?: 0xFF3EA6FFL)
        }
        var currentWebUrl by remember(safeUrl) { mutableStateOf(safeUrl) }
        val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
        val (initialWebView, initialProgress) = remember(safeUrl) {
            AdWebViewWarmPool.acquireOrCreate(appContext, safeUrl)
        }
        var isPageLoading by remember(safeUrl) { mutableStateOf(initialWebView != null && initialProgress < 65) }
        var loadError by remember(safeUrl) { mutableStateOf(initialWebView == null) }
        var isWebContentBlank by remember(safeUrl) { mutableStateOf(true) }
        var dockOfferStep by remember(safeUrl) { mutableIntStateOf(0) }
        var webProgress by remember(safeUrl) { mutableIntStateOf(initialProgress) }
        var webViewRef by remember(safeUrl) { mutableStateOf<WebView?>(initialWebView) }

        LaunchedEffect(webViewRef) {
            while (webViewRef != null) {
                webViewRef?.let { wv -> applyAdWebViewMuteState(wv, true) }
                delay(400L)
            }
        }

        LaunchedEffect(safeUrl, isPageLoading) {
            if (isPageLoading) {
                delay(2_200L)
                verifyAdWebViewRenderedContent(webViewRef) { hasContent ->
                    isWebContentBlank = !hasContent
                }
                delay(2_300L)
                isPageLoading = false
                verifyAdWebViewRenderedContent(webViewRef) { hasContent ->
                    isWebContentBlank = !hasContent
                }
            }
        }

        DisposableEffect(safeUrl) {
            onDispose {
                webViewRef?.let { wv ->
                    runCatching {
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.clearHistory()
                        wv.removeAllViews()
                        wv.destroy()
                    }
                }
                webViewRef = null
                if (!com.example.DevicePerformanceTier.isLowRamDevice(appContext)) {
                    AdWebViewWarmPool.warmUp(appContext)
                }
            }
        }

        BackHandler(enabled = true) {
            onDismiss()
        }

        val activeExternalUrl = remember(currentWebUrl, safeUrl) {
            currentWebUrl.takeIf { AdScheduleController.isSafeWebNavigationUrl(it) } ?: safeUrl
        }
        val domainHost = remember(activeExternalUrl) { extractDisplayDomain(activeExternalUrl) }

        val useHalfScreenDock = halfScreenMode || startExpanded
        Surface(
            color = Color(0xFA0E121B),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
            shadowElevation = 14.dp,
            modifier = modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .then(
                    if (useHalfScreenDock) {
                        Modifier.fillMaxHeight(0.48f)
                    } else {
                        Modifier
                    }
                )
                .navigationBarsPadding()
                .testTag("live_streaming_ad_dock"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (useHalfScreenDock) Modifier.fillMaxHeight() else Modifier),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF131824))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            color = Color(0xFFE50914),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = if (isCreatorAd) "CREATOR AD" else "LIVE AD",
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isCreatorAd) {
                                    "${resolvedCreative?.title?.ifBlank { "Creator Sponsor" } ?: "Creator Sponsor"} • Muted"
                                } else {
                                    "Stream Stays Live • Muted"
                                },
                                color = EarningsGreenBright,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = domainHost.ifBlank { "asiafilm.org" },
                                color = YtTextSecondary,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        onClick = onDismiss,
                        enabled = canClose,
                        color = Color.White,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_ad_close_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Live Ad",
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Close",
                                color = Color.Black,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { (webProgress / 100f).coerceIn(0.08f, 1f) },
                    color = accentColor,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (useHalfScreenDock) {
                                Modifier.weight(1f)
                            } else {
                                Modifier.height(230.dp)
                            }
                        )
                        .background(Color(0xFF0A0D14)),
                ) {
                    if (initialWebView != null && !loadError) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            initialWebView.apply {
                                isSoundEffectsEnabled = false
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        webProgress = newProgress.coerceIn(0, 100)
                                        if (view != null && (newProgress == 15 || newProgress == 30 || newProgress == 70 || newProgress == 100)) {
                                            applyAdWebViewMuteState(view, true)
                                        }
                                        if (newProgress >= 60) {
                                            isPageLoading = false
                                        }
                                    }

                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: Message?,
                                    ): Boolean {
                                        return routeAdPopupWindowInSameWebView(
                                            parentView = view,
                                            resultMsg = resultMsg,
                                            isUserGesture = false,
                                            onNavigated = { currentWebUrl = it },
                                        )
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    private var dockFailoverCount = 0

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val targetUrl = request?.url?.toString()?.trim().orEmpty()
                                        if (request?.hasGesture() == true) {
                                            // Prevent accidental taps inside bottom ad from jumping to Google Chrome
                                            return true
                                        }
                                        if (!AdScheduleController.isSafeWebNavigationUrl(targetUrl)) {
                                            return true
                                        }
                                        currentWebUrl = targetUrl
                                        return false
                                    }

                                    override fun onLoadResource(view: WebView?, url: String?) {
                                        view?.let { applyAdWebViewMuteState(it, true) }
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                            currentWebUrl = url
                                        }
                                        isPageLoading = true
                                        loadError = false
                                        view?.let { applyAdWebViewMuteState(it, true) }
                                    }

                                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                                        if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                            currentWebUrl = url
                                        }
                                        isPageLoading = false
                                        loadError = false
                                        view?.let { applyAdWebViewMuteState(it, true) }
                                        verifyAdWebViewRenderedContent(view) { hasContent ->
                                            isWebContentBlank = !hasContent
                                        }
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                            currentWebUrl = url
                                        }
                                        isPageLoading = false
                                        loadError = false
                                        view?.let { applyAdWebViewMuteState(it, true) }
                                        verifyAdWebViewRenderedContent(view) { hasContent ->
                                            isWebContentBlank = !hasContent
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?,
                                    ) {
                                        if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                                            isPageLoading = false
                                            loadError = true
                                            isWebContentBlank = true
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?,
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            val code = error?.errorCode ?: 0
                                            if (code != ERROR_UNKNOWN && code != ERROR_UNSUPPORTED_SCHEME) {
                                                if (!isCreatorAd && dockFailoverCount < 2) {
                                                    dockFailoverCount += 1
                                                    val nextLink = resolveNextCyclingAdUrl(currentWebUrl)
                                                    currentWebUrl = nextLink
                                                    loadError = false
                                                    isPageLoading = true
                                                    view?.post { view.loadUrl(nextLink) }
                                                } else {
                                                    isPageLoading = false
                                                    loadError = true
                                                    isWebContentBlank = true
                                                }
                                            }
                                        }
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: android.webkit.RenderProcessGoneDetail?,
                                    ): Boolean {
                                        isPageLoading = false
                                        loadError = true
                                        isWebContentBlank = true
                                        runCatching {
                                            (view?.parent as? ViewGroup)?.removeView(view)
                                            view?.destroy()
                                        }
                                        webViewRef = null
                                        return true
                                    }
                                }
                                setDownloadListener { _, _, _, _, _ -> }
                                if (url.isNullOrBlank() || url == "about:blank") {
                                    loadUrl(safeUrl)
                                } else {
                                    applyAdWebViewMuteState(this, true)
                                }
                                webViewRef = this
                            }
                        },
                        onRelease = { wv ->
                            runCatching {
                                wv.stopLoading()
                                wv.loadUrl("about:blank")
                                wv.clearHistory()
                                wv.removeAllViews()
                                wv.destroy()
                            }
                        },
                    )
                    }

                    if (isWebContentBlank || loadError) {
                        InAppRichAdShowcaseCard(
                            offerStep = dockOfferStep,
                            creative = resolvedCreative,
                            activeUrl = activeExternalUrl,
                            compact = true,
                            onOpenInChrome = {},
                            onDownloadClick = {},
                            onNextOffer = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * YouTube-style In-Player Ad Overlay rendered strictly inside the 16:9 / Fullscreen video stage
 * while playback is paused for the ad, featuring a 5-second Skip countdown, safe CTA, and Close control.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeStyleInPlayerAdOverlay(
    adUrl: String,
    creative: AdCreative? = null,
    allowCreatorAdUrl: Boolean = false,
    isFullscreen: Boolean = false,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!AdScheduleController.ADS_ENABLED) {
        onDismiss()
        return
    }
    val resolvedCreative = remember(adUrl, creative) {
        creative ?: AdScheduleController(initialGraceDownloads = 0).resolveCreativeForUrl(adUrl)
    }
    val isCreatorAd = allowCreatorAdUrl || resolvedCreative?.promoBadge == "CREATOR AD"
    val safeUrl = remember(adUrl, resolvedCreative, isCreatorAd) {
        val validator: (String) -> Boolean = if (isCreatorAd) {
            { AdScheduleController.isSafeWebNavigationUrl(it) }
        } else {
            { AdScheduleController.isValidConfiguredAdUrl(it) }
        }
        adUrl.trim().takeIf(validator)
            ?: resolvedCreative?.destinationUrl?.takeIf(validator)
            .orEmpty()
    }
    if (safeUrl.isBlank()) {
        onDismiss()
        return
    }

    key(safeUrl) {
        val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
        val (initialWebView, initialProgress) = remember(safeUrl) {
            AdWebViewWarmPool.acquireOrCreate(appContext, safeUrl)
        }
        var currentWebUrl by remember(safeUrl) { mutableStateOf(safeUrl) }
        var isPageLoading by remember(safeUrl) { mutableStateOf(initialWebView != null && initialProgress < 65) }
        var loadError by remember(safeUrl) { mutableStateOf(initialWebView == null) }
        var isWebContentBlank by remember(safeUrl) { mutableStateOf(true) }
        var webProgress by remember(safeUrl) { mutableIntStateOf(initialProgress) }
        var webViewRef by remember(safeUrl) { mutableStateOf<WebView?>(initialWebView) }
        var skipCountdown by remember(safeUrl) {
            mutableIntStateOf(AdScheduleController.FULLSCREEN_AD_COUNTDOWN_SECONDS)
        }
        val canCutAd = AdScheduleController.canCutVideoAd(skipCountdown)

        BackHandler(enabled = !canCutAd) {
            // Keep video ad active until the 5-second countdown reaches zero.
        }

        LaunchedEffect(safeUrl) {
            while (skipCountdown > 0) {
                delay(1_000L)
                skipCountdown = (skipCountdown - 1).coerceAtLeast(0)
            }
        }

        LaunchedEffect(webViewRef) {
            while (webViewRef != null) {
                webViewRef?.let { wv -> applyAdWebViewMuteState(wv, true) }
                delay(400L)
            }
        }

        LaunchedEffect(safeUrl, isPageLoading) {
            if (isPageLoading) {
                delay(2_000L)
                verifyAdWebViewRenderedContent(webViewRef) { hasContent ->
                    isWebContentBlank = !hasContent
                }
                delay(2_200L)
                isPageLoading = false
                verifyAdWebViewRenderedContent(webViewRef) { hasContent ->
                    isWebContentBlank = !hasContent
                }
            }
        }

        DisposableEffect(safeUrl) {
            onDispose {
                webViewRef?.let { wv ->
                    runCatching {
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.clearHistory()
                        wv.removeAllViews()
                        wv.destroy()
                    }
                }
                webViewRef = null
                if (!com.example.DevicePerformanceTier.isLowRamDevice(appContext)) {
                    AdWebViewWarmPool.warmUp(appContext)
                }
            }
        }

        val activeExternalUrl = remember(currentWebUrl, safeUrl) {
            currentWebUrl.takeIf { AdScheduleController.isSafeWebNavigationUrl(it) } ?: safeUrl
        }
        val domainHost = remember(activeExternalUrl) { extractDisplayDomain(activeExternalUrl) }
        val adHeadline = remember(resolvedCreative, domainHost, isCreatorAd) {
            resolvedCreative?.title?.takeIf { it.isNotBlank() }
                ?: if (isCreatorAd) "Creator Sponsor Offer" else domainHost.ifBlank { "Sponsored Offer" }
        }

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF0A0C10))
                .testTag("in_player_ad_overlay"),
        ) {
            if (initialWebView != null && !loadError) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        initialWebView.apply {
                            isSoundEffectsEnabled = false
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    webProgress = newProgress.coerceIn(0, 100)
                                    if (view != null && (newProgress == 15 || newProgress == 30 || newProgress == 70 || newProgress == 100)) {
                                        applyAdWebViewMuteState(view, true)
                                    }
                                    if (newProgress >= 60) {
                                        isPageLoading = false
                                    }
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?,
                                ): Boolean {
                                    return routeAdPopupWindowInSameWebView(
                                        parentView = view,
                                        resultMsg = resultMsg,
                                        isUserGesture = false,
                                        onNavigated = { currentWebUrl = it },
                                    )
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                private var inPlayerFailoverCount = 0

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val targetUrl = request?.url?.toString()?.trim().orEmpty()
                                    if (request?.hasGesture() == true) {
                                        // Prevent accidental taps inside player WebView from jumping to Chrome
                                        return true
                                    }
                                    if (!AdScheduleController.isSafeWebNavigationUrl(targetUrl)) {
                                        return true
                                    }
                                    currentWebUrl = targetUrl
                                    return false
                                }

                                override fun onLoadResource(view: WebView?, url: String?) {
                                    view?.let { applyAdWebViewMuteState(it, true) }
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                        currentWebUrl = url
                                    }
                                    isPageLoading = true
                                    loadError = false
                                    view?.let { applyAdWebViewMuteState(it, true) }
                                }

                                override fun onPageCommitVisible(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                        currentWebUrl = url
                                    }
                                    isPageLoading = false
                                    loadError = false
                                    view?.let { applyAdWebViewMuteState(it, true) }
                                    verifyAdWebViewRenderedContent(view) { hasContent ->
                                        isWebContentBlank = !hasContent
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank() && AdScheduleController.isSafeWebNavigationUrl(url)) {
                                        currentWebUrl = url
                                    }
                                    isPageLoading = false
                                    loadError = false
                                    view?.let { applyAdWebViewMuteState(it, true) }
                                    verifyAdWebViewRenderedContent(view) { hasContent ->
                                        isWebContentBlank = !hasContent
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?,
                                ) {
                                    if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                                        isPageLoading = false
                                        loadError = true
                                        isWebContentBlank = true
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?,
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        val code = error?.errorCode ?: 0
                                        if (code != ERROR_UNKNOWN && code != ERROR_UNSUPPORTED_SCHEME) {
                                            if (!isCreatorAd && inPlayerFailoverCount < 2) {
                                                inPlayerFailoverCount += 1
                                                val fallback = resolveNextCyclingAdUrl(currentWebUrl)
                                                currentWebUrl = fallback
                                                loadError = false
                                                isPageLoading = true
                                                view?.post { view.loadUrl(fallback) }
                                            } else {
                                                isPageLoading = false
                                                loadError = true
                                                isWebContentBlank = true
                                            }
                                        }
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: android.webkit.RenderProcessGoneDetail?,
                                ): Boolean {
                                    isPageLoading = false
                                    loadError = true
                                    isWebContentBlank = true
                                    runCatching {
                                        (view?.parent as? ViewGroup)?.removeView(view)
                                        view?.destroy()
                                    }
                                    webViewRef = null
                                    return true
                                }
                            }
                            setDownloadListener { _, _, _, _, _ -> }
                            if (url.isNullOrBlank() || url == "about:blank") {
                                loadUrl(safeUrl)
                            } else {
                                applyAdWebViewMuteState(this, true)
                            }
                            webViewRef = this
                        }
                    },
                    onRelease = { wv ->
                        runCatching {
                            wv.stopLoading()
                            wv.loadUrl("about:blank")
                            wv.clearHistory()
                            wv.removeAllViews()
                            wv.destroy()
                        }
                    },
                )
            }

            if (isWebContentBlank || loadError) {
                InAppRichAdShowcaseCard(
                    offerStep = 0,
                    creative = resolvedCreative,
                    activeUrl = activeExternalUrl,
                    compact = !isFullscreen,
                    onOpenInChrome = {},
                    onDownloadClick = {},
                    onNextOffer = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Bottom gradient scrim so YouTube-style Ad controls read sharply over any creative
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isFullscreen) 110.dp else 88.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f)),
                        ),
                    ),
            )

            // Top-right close button (locked during 5-second countdown, then unlocks)
            Surface(
                onClick = { if (canCutAd) onDismiss() },
                enabled = canCutAd,
                color = if (canCutAd) Color.Black.copy(alpha = 0.78f) else Color.Black.copy(alpha = 0.54f),
                shape = CircleShape,
                border = BorderStroke(
                    1.dp,
                    if (canCutAd) Color.White.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.24f),
                ),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(48.dp)
                    .testTag("in_player_close_ad_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (canCutAd) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close Ad",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Text(
                            text = "${skipCountdown}s",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // Bottom YouTube-style CTA + Skip countdown + Yellow progress bar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    color = Color(0xFFFFCA28),
                                    shape = RoundedCornerShape(4.dp),
                                ) {
                                    Text(
                                        text = if (isCreatorAd) "CREATOR AD" else "AD",
                                        color = Color.Black,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    )
                                }
                                Text(
                                    text = domainHost.ifBlank { "Sponsor" },
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = adHeadline,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Surface(
                            onClick = { openAdUrlInGoogleChrome(appContext, activeExternalUrl) },
                            color = Color(0xFF3EA6FF),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("in_player_ad_cta_button"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = resolvedCreative?.ctaLabel?.ifBlank { "Visit Offer" } ?: "Visit Offer",
                                    color = Color.Black,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        onClick = { if (canCutAd) onDismiss() },
                        enabled = canCutAd,
                        color = if (canCutAd) Color.Black.copy(alpha = 0.86f) else Color.Black.copy(alpha = 0.68f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            1.dp,
                            if (canCutAd) Color.White else Color.White.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("in_player_skip_ad_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = if (!canCutAd) "Skip in ${skipCountdown}s" else "Skip Ad",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (canCutAd) {
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = "Skip Ad",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                val totalCountdownSeconds =
                    AdScheduleController.FULLSCREEN_AD_COUNTDOWN_SECONDS.coerceAtLeast(1).toFloat()
                val countdownProgress =
                    ((totalCountdownSeconds - skipCountdown) / totalCountdownSeconds).coerceIn(0.05f, 1f)
                LinearProgressIndicator(
                    progress = {
                        if (isPageLoading) {
                            maxOf(countdownProgress, (webProgress / 100f).coerceIn(0.05f, 0.5f))
                        } else {
                            countdownProgress
                        }
                    },
                    color = Color(0xFFFFCA28),
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun CompactLiveAdWebPreview(
    adUrl: String,
    accentColor: Color,
    isOnline: Boolean,
    onOpenFullAd: () -> Unit,
    modifier: Modifier = Modifier,
    creativeType: AdCreativeType = AdCreativeType.WEB_OFFER,
    fallbackImageUrl: String = "",
    refererUrl: String = "",
    offerStep: Int = 0,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isLowRamDevice = remember(context) { com.example.DevicePerformanceTier.isLowRamDevice(context) }
    var allowWebMount by remember(isLowRamDevice) { mutableStateOf(!isLowRamDevice) }
    var retryNonce by remember { mutableIntStateOf(0) }
    val safeUrl = remember(adUrl) {
        adUrl.trim().takeIf { AdScheduleController.isValidConfiguredAdUrl(it) }
            ?: AdScheduleController.ADSTERRA_DIRECT_LINK_1
    }
    var activeUrl by remember(safeUrl) { mutableStateOf(safeUrl) }
    var isLoading by remember(activeUrl) { mutableStateOf(true) }
    var hasError by remember(activeUrl) { mutableStateOf(false) }
    var isBlankWebContent by remember(activeUrl) { mutableStateOf(true) }
    var webProgress by remember(activeUrl) { mutableIntStateOf(15) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val isAdMuted by AdPreloadManager.isAdMutedFlow.collectAsStateWithLifecycle()
    val latestOpenFullAd by rememberUpdatedState(onOpenFullAd)

    LaunchedEffect(isLowRamDevice) {
        if (isLowRamDevice && !allowWebMount) {
            delay(liveAdWebMountDelayMsForTier(isLowRamDevice = true))
            allowWebMount = true
        }
    }

    // Un-stall initial loading indicator cleanly and verify DOM isn't blank
    LaunchedEffect(activeUrl, isOnline) {
        if (isOnline && isLoading) {
            delay(2_200L)
            verifyAdWebViewRenderedContent(webViewRef) { hasContent ->
                isBlankWebContent = !hasContent
            }
            delay(1_300L)
            isLoading = false
        }
    }

    // Auto-recover transient ad preview drops cleanly so bottom live ads keep running
    LaunchedEffect(hasError, isOnline) {
        if (hasError && isOnline) {
            delay(3_500L)
            val rotated = resolveNextCyclingAdUrl(activeUrl)
            activeUrl = rotated
            hasError = false
            isLoading = true
            retryNonce += 1
        }
    }

    // Continuously rotate between configured Adsterra Direct Links automatically without needing taps
    LaunchedEffect(safeUrl, isOnline) {
        activeUrl = safeUrl
        while (isOnline && AdScheduleController.FOREVER_ADS_ENABLED) {
            delay(24_000L)
            val next = resolveNextCyclingAdUrl(activeUrl)
            activeUrl = next
            hasError = false
            isLoading = true
            webViewRef?.loadUrl(next)
        }
    }

    LaunchedEffect(webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        while (true) {
            applyAdWebViewMuteState(wv, true)
            delay(400L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.clearHistory()
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xFF0E1118))
            .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(9.dp)),
    ) {
        if (isOnline && allowWebMount && !hasError) {
            key(retryNonce) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    runCatching {
                    WebView(ctx.applicationContext).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(android.graphics.Color.parseColor("#0E1118"))
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            runCatching { setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true) }
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            loadsImagesAutomatically = true
                            blockNetworkImage = false
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            allowFileAccess = false
                            allowContentAccess = false
                            javaScriptCanOpenWindowsAutomatically = false
                            setSupportMultipleWindows(true)
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            mediaPlaybackRequiresUserGesture = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                            val defaultUa = userAgentString.orEmpty()
                            if (defaultUa.contains("; wv)")) {
                                userAgentString = defaultUa.replace("; wv)", ")")
                            }
                        }
                        isSoundEffectsEnabled = false
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                webProgress = newProgress.coerceIn(0, 100)
                                if (view != null && (newProgress == 35 || newProgress == 100)) {
                                    applyAdWebViewMuteState(view, true)
                                }
                                if (newProgress >= 40) {
                                    isLoading = false
                                }
                            }

                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message?,
                            ): Boolean {
                                return routeAdPopupWindowInSameWebView(
                                    parentView = view,
                                    resultMsg = resultMsg,
                                    isUserGesture = isUserGesture,
                                    onNavigated = { activeUrl = it },
                                )
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            private var compactFailoverCount = 0

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val target = request?.url?.toString()?.trim().orEmpty()
                                if (!AdScheduleController.isSafeWebNavigationUrl(target)) return true
                                if (request?.hasGesture() == true) {
                                    return true
                                }
                                return false
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                isLoading = true
                                hasError = false
                                view?.let { applyAdWebViewMuteState(it, true) }
                            }

                            override fun onLoadResource(view: WebView?, url: String?) {
                                view?.let { applyAdWebViewMuteState(it, true) }
                            }

                            override fun onPageCommitVisible(view: WebView?, url: String?) {
                                isLoading = false
                                hasError = false
                                view?.let { applyAdWebViewMuteState(it, true) }
                                verifyAdWebViewRenderedContent(view) { hasContent ->
                                    isBlankWebContent = !hasContent
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                                hasError = false
                                view?.let { applyAdWebViewMuteState(it, true) }
                                verifyAdWebViewRenderedContent(view) { hasContent ->
                                    isBlankWebContent = !hasContent
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: WebResourceResponse?,
                            ) {
                                if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                                    isLoading = false
                                    hasError = true
                                    isBlankWebContent = true
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    val code = error?.errorCode ?: 0
                                    if (code != ERROR_UNKNOWN && code != ERROR_UNSUPPORTED_SCHEME) {
                                        if (compactFailoverCount < 2) {
                                            compactFailoverCount += 1
                                            val fallback = resolveNextCyclingAdUrl(activeUrl)
                                            activeUrl = fallback
                                            hasError = false
                                            isLoading = true
                                            view?.post { view.loadUrl(fallback) }
                                        } else {
                                            isLoading = false
                                            hasError = true
                                            isBlankWebContent = true
                                        }
                                    }
                                }
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: android.webkit.RenderProcessGoneDetail?,
                            ): Boolean {
                                isLoading = false
                                hasError = true
                                isBlankWebContent = true
                                runCatching {
                                    (view?.parent as? ViewGroup)?.removeView(view)
                                    view?.destroy()
                                }
                                webViewRef = null
                                return true
                            }
                        }
                        loadUrl(activeUrl, AD_WEB_US_HEADERS)
                        webViewRef = this
                    }
                    }.getOrElse {
                        hasError = true
                        isLoading = false
                        isBlankWebContent = true
                        android.view.View(ctx).apply {
                            setBackgroundColor(android.graphics.Color.parseColor("#0E1118"))
                        }
                    }
                },
                onRelease = { view ->
                    webViewRef = null
                    (view as? WebView)?.let { wv ->
                        runCatching {
                            wv.stopLoading()
                            wv.loadUrl("about:blank")
                            wv.clearHistory()
                            wv.removeAllViews()
                            wv.destroy()
                        }
                    }
                },
            )
            }
        }
        if (!isOnline || !allowWebMount || hasError || isBlankWebContent) {
            Box(
                modifier = Modifier.fillMaxSize(),
            ) {
                AdBannerImageMedia(
                    liveImageUrl = fallbackImageUrl,
                    creativeType = creativeType,
                    contentDescription = "Live Ad Preview",
                    offerStep = offerStep,
                    refererUrl = refererUrl,
                    widthPx = 320,
                    heightPx = 180,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                            ),
                        ),
                )
                Surface(
                    color = Color(0xFFFFB300),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp),
                ) {
                    Text(
                        text = "LIVE AD",
                        color = Color.Black,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
        }

        if (isLoading && isOnline && webProgress < 60) {
            LinearProgressIndicator(
                progress = { (webProgress / 100f).coerceIn(0.15f, 1f) },
                color = Color(0xFFFFB300),
                trackColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * Non-blocking Top Live Startup Ad banner that appears automatically right at app open,
 * continuously runs Adsterra Direct Links inside a muted in-app WebView without pausing feeds,
 * and allows Mute / Next / Full / Close cleanly.
 */
@Composable
fun TopStartupLiveAdDock(
    isOnline: Boolean,
    onOpenFullAd: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val catalog = AdScheduleController.DEFAULT_AD_CREATIVES
    if (!AdScheduleController.ADS_ENABLED || catalog.isEmpty()) return

    val rotationTick by AdPreloadManager.rotationTickFlow.collectAsStateWithLifecycle()
    val preloadedMap by AdPreloadManager.preloadedAdsFlow.collectAsStateWithLifecycle()
    val activeCreative = catalog[((rotationTick % catalog.size) + catalog.size) % catalog.size]
    val preloaded = preloadedMap[activeCreative.destinationUrl]
    val variant = remember(activeCreative.id, rotationTick, preloaded) {
        AdPreloadManager.resolveAdVariantStyle(
            slotOffset = 0,
            tick = rotationTick,
            creative = activeCreative,
            preloaded = preloaded,
        )
    }
    val accent = remember(variant.accentHex) { Color(variant.accentHex) }

    val cycleTransition = rememberInfiniteTransition(label = "top_live_ad_progress")
    val liveProgress by cycleTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = AdScheduleController.AD_ROTATION_TICK_MS.toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "top_live_ad_bar",
    )

    Surface(
        color = Color(0xFF10141E),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("top_live_ad_dock"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompactLiveAdWebPreview(
                    adUrl = activeCreative.destinationUrl,
                    accentColor = accent,
                    isOnline = isOnline,
                    onOpenFullAd = {},
                    creativeType = activeCreative.type,
                    fallbackImageUrl = preloaded?.resolvedImageUrl.orEmpty(),
                    refererUrl = preloaded?.resolvedUrl.orEmpty(),
                    offerStep = rotationTick,
                    modifier = Modifier
                        .width(104.dp)
                        .height(58.dp),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Surface(
                            color = Color(0xFFFFB300),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = "LIVE AD",
                                color = Color.Black,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        Text(
                            text = "Muted Auto Ad",
                            color = EarningsGreenBright,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = variant.headline,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${variant.categoryTag} • In-App Sponsored",
                        color = YtTextSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("top_live_ad_close_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Ad",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            LinearProgressIndicator(
                progress = { liveProgress.coerceIn(0.04f, 1f) },
                color = accent,
                trackColor = Color.White.copy(alpha = 0.08f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
    }
}

@Composable
fun SponsoredAdStripBanner(
    onOpenSponsoredAd: () -> Unit,
    creative: AdCreative? = null,
    initialCreativeOffset: Int = 0,
    onOpenSponsoredAdOutsideChrome: (() -> Unit)? = null,
    enableLiveWebView: Boolean = true,
    isOnline: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val catalog = AdScheduleController.DEFAULT_AD_CREATIVES
    if (!AdScheduleController.ADS_ENABLED || (creative == null && catalog.isEmpty())) {
        return
    }
    var isDismissed by remember(initialCreativeOffset) { mutableStateOf(false) }
    if (isDismissed) return

    val context = androidx.compose.ui.platform.LocalContext.current
    val isLowRamDevice = remember(context) { com.example.DevicePerformanceTier.isLowRamDevice(context) }
    val isTopLiveAdActive = LocalTopLiveAdActive.current
    val isBottomDockActive = LocalBottomLiveDockActive.current
    val runLiveWebInStrip = enableLiveWebView && shouldRunInlineStripWebView(
        isOnline = isOnline,
        isBottomDockActive = isBottomDockActive,
        isTopLiveAdActive = isTopLiveAdActive,
        isLowRamDevice = isLowRamDevice,
    )

    val rotationTick by AdPreloadManager.rotationTickFlow.collectAsStateWithLifecycle()
    val preloadedMap by AdPreloadManager.preloadedAdsFlow.collectAsStateWithLifecycle()

    val effectiveRotationStep = rotationTick
    val resolvedIdx = if (catalog.isNotEmpty()) {
        (((initialCreativeOffset + effectiveRotationStep) % catalog.size) + catalog.size) % catalog.size
    } else {
        0
    }
    val activeCreative = creative ?: catalog[resolvedIdx]
    val preloaded = preloadedMap[activeCreative.destinationUrl]
    val variant = remember(activeCreative.id, initialCreativeOffset, effectiveRotationStep, preloaded) {
        AdPreloadManager.resolveAdVariantStyle(
            slotOffset = initialCreativeOffset,
            tick = effectiveRotationStep,
            creative = activeCreative,
            preloaded = preloaded,
        )
    }
    val accent = remember(variant.accentHex) { Color(variant.accentHex) }
    val liveProgress = remember(effectiveRotationStep) { 0.65f }

    val cornerRadius = 12.dp
    Surface(
        color = YtSurfaceVariant,
        shape = RoundedCornerShape(cornerRadius),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(cornerRadius))
            .clip(RoundedCornerShape(cornerRadius))
            .testTag("sponsored_ad_banner_strip"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (runLiveWebInStrip) {
                    CompactLiveAdWebPreview(
                        adUrl = activeCreative.destinationUrl,
                        accentColor = accent,
                        isOnline = isOnline,
                        onOpenFullAd = {
                            AdPreloadManager.notifyAdTappedForReward(activeCreative.destinationUrl)
                            onOpenSponsoredAd()
                        },
                        creativeType = activeCreative.type,
                        fallbackImageUrl = preloaded?.resolvedImageUrl.orEmpty(),
                        refererUrl = preloaded?.resolvedUrl.orEmpty(),
                        offerStep = initialCreativeOffset + effectiveRotationStep,
                        modifier = Modifier
                            .width(114.dp)
                            .height(62.dp),
                    )
                }

                AnimatedContent(
                    targetState = activeCreative to variant,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 6 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 6 })
                    },
                    label = "sponsored_strip_rotation",
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            AdPreloadManager.notifyAdTappedForReward(activeCreative.destinationUrl)
                            onOpenSponsoredAd()
                        },
                ) { (shownCreative, shownVariant) ->
                    val shownAccent = Color(shownVariant.accentHex)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (!runLiveWebInStrip) {
                            Box(
                                modifier = Modifier
                                    .width(76.dp)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, shownAccent.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                            ) {
                                AdBannerImageMedia(
                                    liveImageUrl = preloadedMap[shownCreative.destinationUrl]?.resolvedImageUrl.orEmpty(),
                                    creativeType = shownCreative.type,
                                    contentDescription = shownVariant.headline,
                                    offerStep = initialCreativeOffset + effectiveRotationStep,
                                    refererUrl = preloadedMap[shownCreative.destinationUrl]?.resolvedUrl.orEmpty(),
                                    widthPx = 280,
                                    heightPx = 170,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = Color(0xFFFFB300),
                                    shape = RoundedCornerShape(4.dp),
                                ) {
                                    Text(
                                        text = "LIVE AD",
                                        color = Color.Black,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = shownVariant.headline,
                                    color = YtTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "${shownVariant.categoryTag} • Playing Offer",
                                color = EarningsGreenBright,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Surface(
                    onClick = {
                        AdPreloadManager.notifyAdTappedForReward(activeCreative.destinationUrl)
                        onOpenSponsoredAd()
                    },
                    color = accent.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                    modifier = Modifier.heightIn(min = 34.dp),
                ) {
                    Text(
                        text = activeCreative.ctaLabel,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { isDismissed = true }
                        .testTag("sponsored_strip_close_btn"),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = CircleShape,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Ad",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            LinearProgressIndicator(
                progress = { liveProgress.coerceIn(0.05f, 1f) },
                color = accent,
                trackColor = Color.White.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
    }
}

/**
 * Zero-lag lightweight stub kept for binary/source compatibility;
 * feed cards render in pure hardware-accelerated Compose so scrolling never mounts heavy Chromium WebViews.
 */
object InlineAdWebViewPool {
    fun warmUp(context: Context) = Unit
    fun clearPool() = Unit
}

@Composable
fun SponsoredAdFeedCard(
    creativeOffset: Int = 0,
    contextLabel: String = "Sponsored • Active Ad",
    onOpenSponsoredAd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val catalog = AdScheduleController.DEFAULT_AD_CREATIVES
    if (!AdScheduleController.ADS_ENABLED || catalog.isEmpty()) return

    var isDismissed by remember(creativeOffset) { mutableStateOf(false) }
    if (isDismissed) return

    val rotationTick by AdPreloadManager.rotationTickFlow.collectAsStateWithLifecycle()
    val preloadedMap by AdPreloadManager.preloadedAdsFlow.collectAsStateWithLifecycle()

    val resolvedIdx = (((creativeOffset + rotationTick) % catalog.size) + catalog.size) % catalog.size
    val shownCreative = catalog[resolvedIdx]
    val preloaded = preloadedMap[shownCreative.destinationUrl]
    val variant = remember(shownCreative.id, creativeOffset, rotationTick, preloaded) {
        AdPreloadManager.resolveAdVariantStyle(
            slotOffset = creativeOffset,
            tick = rotationTick,
            creative = shownCreative,
            preloaded = preloaded,
        )
    }
    val targetLaunchUrl = remember(shownCreative, preloaded) {
        AdPreloadManager.resolvePreferredLaunchUrl(preloaded, shownCreative)
    }

    val accent = remember(variant.accentHex) { Color(variant.accentHex) }
    val cardGradient = remember(variant.gradientStartHex, variant.gradientMidHex, accent) {
        Brush.linearGradient(
            colors = listOf(
                Color(variant.gradientStartHex),
                Color(variant.gradientMidHex),
                Color(0xFF0E121A),
            ),
        )
    }
    val domainLabel = remember(preloaded?.resolvedDomain, targetLaunchUrl) {
        val liveDom = extractDisplayDomain(targetLaunchUrl)
        (liveDom.ifBlank { preloaded?.resolvedDomain.orEmpty() }.ifBlank { "asiafilm.org" }).uppercase()
    }
    val resolvedPosterUrl = preloaded?.resolvedImageUrl.orEmpty()

    val dotPulseAlpha = 0.9f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(YtBackground)
            .padding(bottom = 8.dp)
            .testTag("sponsored_feed_ad_card_$creativeOffset"),
    ) {
        // Pure Compose 16:9 Sponsored Card (zero WebViews inside LazyColumn -> silky-smooth 120 FPS scroll)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(cardGradient)
                .then(
                    if (onOpenSponsoredAd != null) {
                        Modifier.clickable {
                            AdPreloadManager.notifyAdTappedForReward(targetLaunchUrl)
                            onOpenSponsoredAd()
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            AdBannerImageMedia(
                liveImageUrl = resolvedPosterUrl,
                creativeType = shownCreative.type,
                contentDescription = variant.headline,
                offerStep = creativeOffset + rotationTick,
                refererUrl = preloaded?.resolvedUrl.orEmpty(),
                widthPx = 800,
                heightPx = 450,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.16f),
                                Color.Black.copy(alpha = 0.36f),
                                Color.Black.copy(alpha = 0.80f),
                            ),
                        ),
                    ),
            )

            AnimatedContent(
                targetState = shownCreative to variant,
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 12 }) togetherWith
                        (fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 12 })
                },
                label = "sponsored_feed_card_rotation_$creativeOffset",
                modifier = Modifier.fillMaxSize(),
            ) { (activeCreative, activeVariant) ->
                val activeAccent = Color(activeVariant.accentHex)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(end = 56.dp),
                    ) {
                        Surface(
                            color = Color(0xFFFFB300),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = activeVariant.badgeLabel,
                                color = Color.Black,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        Surface(
                            color = Color.Black.copy(alpha = 0.48f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, EarningsGreenBright.copy(alpha = 0.5f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(EarningsGreenBright.copy(alpha = dotPulseAlpha)),
                                )
                                Text(
                                    text = "LIVE AD • PLAYING",
                                    color = EarningsGreenBright,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = activeVariant.headline,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${activeVariant.categoryTag} • ${activeVariant.subline}",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Playing Live Offer • $contextLabel",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (onOpenSponsoredAd != null) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        AdPreloadManager.notifyAdTappedForReward(targetLaunchUrl)
                                        onOpenSponsoredAd()
                                    }
                                    .testTag("sponsored_feed_open_btn_$creativeOffset"),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Surface(
                                    color = activeAccent.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, activeAccent.copy(alpha = 0.75f)),
                                ) {
                                    Text(
                                        text = activeCreative.ctaLabel.ifBlank { "Open Ad" },
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Top-right 48dp Close (X) button only
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clickable { isDismissed = true }
                    .testTag("sponsored_feed_ad_close_btn_$creativeOffset"),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = CircleShape,
                    modifier = Modifier.size(30.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close Ad",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(Color.White.copy(alpha = 0.14f))
                    .align(Alignment.BottomCenter),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .fillMaxHeight()
                        .background(accent),
                )
            }
        }

        // Metadata row below the 16:9 ad banner (non-clickable to prevent accidental jumps)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = Color(0xFF191E28),
                shape = CircleShape,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Public,
                        contentDescription = "Sponsored Ad",
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = variant.headline,
                    color = YtTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(1.dp, YtTextSecondary.copy(alpha = 0.65f)),
                    ) {
                        Text(
                            text = "AD",
                            color = YtTextSecondary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                    Text(
                        text = "$domainLabel • ${variant.categoryTag}",
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun ThumbnailSponsoredAdBadge(
    slotOffset: Int = 0,
    compact: Boolean = false,
    onOpenSponsoredAdFallback: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val catalog = AdScheduleController.DEFAULT_AD_CREATIVES
    if (!AdScheduleController.ADS_ENABLED || catalog.isEmpty()) return
    val tick by AdPreloadManager.rotationTickFlow.collectAsStateWithLifecycle()
    val resolvedIdx = (((slotOffset + tick) % catalog.size) + catalog.size) % catalog.size
    val creative = catalog[resolvedIdx]
    val latestUrl by rememberUpdatedState(creative.destinationUrl)
    val latestOpenInApp by rememberUpdatedState(onOpenSponsoredAdFallback)
    val accent = remember(creative.accentColorHex) { Color(creative.accentColorHex) }

    Surface(
        onClick = {
            AdPreloadManager.notifyAdTappedForReward(latestUrl)
            latestOpenInApp?.invoke()
        },
        color = Color.Black.copy(alpha = 0.80f),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .testTag("thumbnail_ad_badge_$slotOffset"),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 4.dp else 5.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Surface(
                color = Color(0xFFFFB300),
                shape = RoundedCornerShape(4.dp),
            ) {
                Text(
                    text = "AD",
                    color = Color.Black,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            Text(
                text = if (compact) "Sponsored" else "${creative.advertiserName} • Ad",
                color = Color.White,
                fontSize = if (compact) 10.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.Filled.Public,
                contentDescription = "View Sponsored Ad",
                tint = accent,
                modifier = Modifier.size(if (compact) 11.dp else 13.dp),
            )
        }
    }
}

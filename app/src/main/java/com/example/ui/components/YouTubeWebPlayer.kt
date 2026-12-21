package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.text.style.TextAlign
import com.example.StreamTubeApplication
import com.example.data.model.SocialMediaLinkHelper
import com.example.data.model.YouTubeLinkParser
import com.example.data.offline.OfflineDownloadManager
import com.example.ui.theme.YtRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

object YouTubeInAppNavigationGuard {
    sealed interface GuardDecision {
        data object AllowEmbed : GuardDecision
        data class StayInAppVideo(val videoId: String, val canonicalUrl: String) : GuardDecision
        data object BlockExternal : GuardDecision
    }

    fun evaluate(rawUrl: String, isMainFrame: Boolean): GuardDecision {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.equals("about:blank", ignoreCase = true)) {
            return GuardDecision.AllowEmbed
        }
        val lower = trimmed.lowercase()
        if (lower.startsWith("intent://") ||
            lower.startsWith("vnd.youtube:") ||
            lower.startsWith("market://") ||
            !(lower.startsWith("http://") || lower.startsWith("https://"))
        ) {
            return GuardDecision.BlockExternal
        }

        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
        val host = uri?.host?.lowercase().orEmpty()
        val path = uri?.path?.lowercase().orEmpty()
        if (host.isBlank()) return GuardDecision.BlockExternal

        val isAppOriginHost = host == "com.aistudio.streamtube.k7m9qx" ||
            host.startsWith("com.aistudio.streamtube")
        if (isAppOriginHost) {
            return GuardDecision.AllowEmbed
        }

        val isYtHost = host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" ||
            host.endsWith(".youtube-nocookie.com") ||
            host == "youtu.be"

        val isEmbedSafePath = isYtHost && (
            path.startsWith("/embed/") ||
                path.startsWith("/iframe_api") ||
                path.startsWith("/s/player") ||
                path.startsWith("/youtubei/") ||
                path.startsWith("/api/") ||
                path.startsWith("/generate_204") ||
                path.startsWith("/error_204") ||
                path.startsWith("/ptracking")
            )
        if (isEmbedSafePath) {
            return GuardDecision.AllowEmbed
        }

        val parsedYt = YouTubeLinkParser.parse(trimmed)
        if (parsedYt != null) {
            return GuardDecision.StayInAppVideo(
                videoId = parsedYt.videoId,
                canonicalUrl = parsedYt.canonicalUrl,
            )
        }

        if (isYtHost) {
            return if (isMainFrame) GuardDecision.BlockExternal else GuardDecision.AllowEmbed
        }

        if (!isMainFrame && (
                host.endsWith("googlevideo.com") ||
                    host.endsWith("ytimg.com") ||
                    host.endsWith("ggpht.com") ||
                    host.endsWith("gstatic.com") ||
                    host.endsWith("googleapis.com") ||
                    host.endsWith("googleusercontent.com") ||
                    host.endsWith("google.com")
                )
        ) {
            return GuardDecision.AllowEmbed
        }

        return GuardDecision.BlockExternal
    }
}

object YouTubeWebPlayerPool {
    private const val MAX_POOL_SIZE = 3
    private val pool = ArrayDeque<WebView>(MAX_POOL_SIZE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val baseClient = object : WebViewClient() {
        override fun onRenderProcessGone(
            view: WebView?,
            detail: android.webkit.RenderProcessGoneDetail?,
        ): Boolean {
            if (view != null) {
                pool.remove(view)
                runCatching {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.removeAllViews()
                    view.destroy()
                }
            }
            return true
        }
    }
    private var warmUpScheduled = false

    fun warmUp(context: Context) {
        val appContext = context.applicationContext
        if (com.example.DevicePerformanceTier.isLowRamDevice(appContext)) return
        val schedule = Runnable {
            if (warmUpScheduled || pool.size >= 1) return@Runnable
            warmUpScheduled = true
            Looper.myQueue().addIdleHandler {
                if (pool.size < 1) {
                    runCatching {
                        val wv = createConfiguredWebView(appContext)
                        wv.webViewClient = baseClient
                        val appOrigin = YouTubeLinkParser.buildAppOrigin(appContext.packageName)
                        // Prime Chromium DNS/TLS & YouTube embed cache using app origin (never spoof youtube.com)
                        wv.loadDataWithBaseURL(
                            appOrigin,
                            "<!DOCTYPE html><html><head><link rel='preconnect' href='https://www.youtube.com'/><link rel='preconnect' href='https://www.youtube-nocookie.com'/><link rel='preconnect' href='https://i.ytimg.com'/><link rel='dns-prefetch' href='https://googlevideo.com'/></head><body></body></html>",
                            "text/html",
                            "utf-8",
                            "$appOrigin/",
                        )
                        pool.addLast(wv)
                    }
                }
                false
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            schedule.run()
        } else {
            mainHandler.post(schedule)
        }
    }

    fun acquire(context: Context): WebView? {
        val pooled = if (pool.isEmpty()) null else pool.removeLast()
        if (pooled != null) {
            val ok = runCatching {
                (pooled.parent as? ViewGroup)?.removeView(pooled)
                (pooled.context as? MutableContextWrapper)?.baseContext = context
                pooled.onResume()
                pooled.resumeTimers()
            }.isSuccess
            if (ok) return pooled
            runCatching { pooled.destroy() }
        }
        return runCatching { createConfiguredWebView(context) }.getOrNull()
    }

    fun recycle(wv: WebView?) {
        if (wv == null) return
        val maxSize = com.example.DevicePerformanceTier.youtubeWebViewPoolSizeForTier(
            isLowRam = com.example.DevicePerformanceTier.isLowRamDevice(wv.context),
            totalMemBytes = com.example.DevicePerformanceTier.totalMemoryBytes(wv.context),
        )
        runCatching {
            wv.onPause()
            wv.stopLoading()
            wv.removeJavascriptInterface("StreamTubeBridge")
            wv.webChromeClient = null
            wv.webViewClient = baseClient
            wv.tag = null
            wv.clearHistory()
            wv.loadUrl("about:blank")
            (wv.parent as? ViewGroup)?.removeView(wv)
            (wv.context as? MutableContextWrapper)?.baseContext = wv.context.applicationContext
        }
        if (pool.size < maxSize) {
            pool.addLast(wv)
        } else {
            mainHandler.post {
                runCatching {
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
        }
    }

    fun clearPool() {
        val clearTask = Runnable {
            while (pool.isNotEmpty()) {
                val wv = pool.removeFirst()
                runCatching {
                    wv.stopLoading()
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
            warmUpScheduled = false
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            clearTask.run()
        } else {
            mainHandler.post(clearTask)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(context: Context): WebView {
        return WebView(MutableContextWrapper(context)).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.BLACK)
            setLayerType(View.LAYER_TYPE_NONE, null)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mediaPlaybackRequiresUserGesture = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                com.example.DevicePerformanceTier.isLowRamDevice(context)
            ) {
                runCatching { setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true) }
            }
            runCatching {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(this, true)
            }
        }
    }
}

class VideoPlaybackController {
    internal var onPlayPause: (() -> Unit)? = null
    internal var onPlayOnly: (() -> Unit)? = null
    internal var onPauseOnly: (() -> Unit)? = null
    internal var onSeekToSeconds: ((Double) -> Unit)? = null

    fun togglePlayPause() {
        onPlayPause?.invoke()
    }

    fun play() {
        onPlayOnly?.invoke()
    }

    fun pause() {
        onPauseOnly?.invoke()
    }

    fun seekToSeconds(seconds: Double) {
        onSeekToSeconds?.invoke(seconds.coerceAtLeast(0.0))
    }
}

private fun formatPlayerMillis(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", mins, secs)
    }
}

class SwipeMinimizeFrameLayout(context: Context) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downLocalY = 0f
    private var lastRawY = 0f
    private var isDraggingDown = false
    private var velocityTracker: VelocityTracker? = null

    var isSwipeEnabled: Boolean = false
    var onDragDelta: ((Float) -> Unit)? = null
    var onDragEnd: ((velocityY: Float) -> Unit)? = null
    var onDragCancel: (() -> Unit)? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!isSwipeEnabled) {
            if (isDraggingDown) {
                isDraggingDown = false
                velocityTracker?.recycle()
                velocityTracker = null
            }
            return super.dispatchTouchEvent(ev)
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                downX = ev.rawX
                downY = ev.rawY
                downLocalY = ev.y
                lastRawY = ev.rawY
                isDraggingDown = false
                return super.dispatchTouchEvent(ev)
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                if (!isDraggingDown) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    val inBottomSeekZone = height > 0 && downLocalY > height * 0.86f
                    val minVerticalSlop = if (inBottomSeekZone) touchSlop * 1.4f else touchSlop * 0.65f
                    val axisRatio = if (inBottomSeekZone) 1.35f else 1.15f
                    if (dy > minVerticalSlop && dy > kotlin.math.abs(dx) * axisRatio) {
                        isDraggingDown = true
                        lastRawY = ev.rawY
                        parent?.requestDisallowInterceptTouchEvent(true)
                        val cancelEvent = MotionEvent.obtain(ev).apply {
                            action = MotionEvent.ACTION_CANCEL
                        }
                        super.dispatchTouchEvent(cancelEvent)
                        cancelEvent.recycle()
                        onDragDelta?.invoke((dy * 0.5f).coerceAtLeast(1f))
                        return true
                    }
                    return super.dispatchTouchEvent(ev)
                } else {
                    val curRawY = ev.rawY
                    val delta = curRawY - lastRawY
                    lastRawY = curRawY
                    onDragDelta?.invoke(delta)
                    return true
                }
            }

            MotionEvent.ACTION_UP -> {
                if (isDraggingDown) {
                    velocityTracker?.addMovement(ev)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vy = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null
                    isDraggingDown = false
                    onDragEnd?.invoke(vy)
                    return true
                }
                velocityTracker?.recycle()
                velocityTracker = null
                return super.dispatchTouchEvent(ev)
            }

            MotionEvent.ACTION_CANCEL -> {
                if (isDraggingDown) {
                    velocityTracker?.recycle()
                    velocityTracker = null
                    isDraggingDown = false
                    onDragCancel?.invoke()
                    return true
                }
                velocityTracker?.recycle()
                velocityTracker = null
                return super.dispatchTouchEvent(ev)
            }

            else -> return super.dispatchTouchEvent(ev)
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = isDraggingDown

    override fun performClick(): Boolean = super.performClick()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeWebPlayer(
    youtubeVideoId: String,
    youtubeUrl: String,
    modifier: Modifier = Modifier,
    showOpenExternalChip: Boolean = false,
    isFullscreen: Boolean = false,
    pauseForAudioMode: Boolean = false,
    keepPlayingOnResume: Boolean = true,
    isPreloadingOnly: Boolean = false,
    loopPlayback: Boolean = false,
    playbackController: VideoPlaybackController? = null,
    onSwitchToAudioMode: (() -> Unit)? = null,
    onDownloadClick: (() -> Unit)? = null,
    onToggleFullscreen: (() -> Unit)? = null,
    onFullscreenChanged: ((Boolean) -> Unit)? = null,
    onPlaybackProgress: ((currentSec: Double, durationSec: Double, isPlaying: Boolean, isEnded: Boolean) -> Unit)? = null,
    enableSwipeMinimize: Boolean = false,
    onSwipeDragDelta: ((Float) -> Unit)? = null,
    onSwipeDragEnd: ((Float) -> Unit)? = null,
    onSwipeDragCancel: (() -> Unit)? = null,
    onOpenInAppVideoUrl: ((String) -> Unit)? = null,
) {
    @Suppress("UNUSED_EXPRESSION")
    showOpenExternalChip
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var frameRef by remember { mutableStateOf<SwipeMinimizeFrameLayout?>(null) }
    var customView by remember { mutableStateOf<View?>(null) }
    val latestCallback = rememberUpdatedState(onPlaybackProgress)
    val latestFullscreenChanged = rememberUpdatedState(onFullscreenChanged)
    val latestKeepPlayingOnResume = rememberUpdatedState(keepPlayingOnResume)
    val latestPreloadingOnly = rememberUpdatedState(isPreloadingOnly)
    val latestSwipeEnabled = rememberUpdatedState(enableSwipeMinimize)
    val latestSwipeDelta = rememberUpdatedState(onSwipeDragDelta)
    val latestSwipeEnd = rememberUpdatedState(onSwipeDragEnd)
    val latestSwipeCancel = rememberUpdatedState(onSwipeDragCancel)
    val latestOpenInAppVideoUrl = rememberUpdatedState(onOpenInAppVideoUrl)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val initialYtId = remember(youtubeVideoId, youtubeUrl) {
        YouTubeLinkParser.parse(youtubeUrl)?.videoId
            ?: youtubeVideoId.takeIf {
                it.isNotBlank() &&
                    !it.startsWith("soc_") &&
                    (youtubeUrl.isBlank() || YouTubeLinkParser.parse(it) != null)
            }.orEmpty()
    }
    var overrideYtId by remember(initialYtId, youtubeUrl) { mutableStateOf<String?>(null) }
    val resolvedYtId = overrideYtId ?: initialYtId
    val latestResolvedYtId = rememberUpdatedState(resolvedYtId)

    var embedErrorCode by remember(resolvedYtId, youtubeUrl) { mutableStateOf<Int?>(null) }
    var playerReloadNonce by remember(resolvedYtId, youtubeUrl) { mutableStateOf(0) }
    var directEmbedStage by remember(resolvedYtId, youtubeUrl, playerReloadNonce) { mutableStateOf(0) }
    var lastTriggeredErrorStage by remember(resolvedYtId, youtubeUrl, playerReloadNonce) { mutableStateOf(-1) }
    var inAppStreamFallback by remember(resolvedYtId, youtubeUrl) {
        mutableStateOf<OfflineDownloadManager.PlayableAudioStream?>(null)
    }
    var isResolvingFallback by remember(resolvedYtId, youtubeUrl) { mutableStateOf(false) }

    val appOrigin = remember(context) { YouTubeLinkParser.buildAppOrigin(context.packageName) }
    val refererHeader = remember(appOrigin) { mapOf("Referer" to "$appOrigin/") }
    val playerTag = remember(resolvedYtId, youtubeUrl, playerReloadNonce) {
        "yt_${resolvedYtId}_${youtubeUrl.hashCode()}_$playerReloadNonce"
    }

    LaunchedEffect(embedErrorCode, resolvedYtId, youtubeUrl, isPreloadingOnly) {
        val shouldResolveDirect = !isPreloadingOnly &&
            (embedErrorCode != null || resolvedYtId.isBlank())
        if (!shouldResolveDirect || inAppStreamFallback != null) return@LaunchedEffect
        val offlineMgr = (context.applicationContext as? StreamTubeApplication)?.offlineDownloadManager
            ?: return@LaunchedEffect
        isResolvingFallback = true
        val resolved = runCatching {
            offlineMgr.resolvePlayableVideoStream(
                videoId = resolvedYtId,
                youtubeVideoId = resolvedYtId,
                youtubeUrl = youtubeUrl,
                maxHeight = 720,
            )
        }.getOrNull()
        if (resolved != null) {
            inAppStreamFallback = resolved
            embedErrorCode = null
        }
        isResolvingFallback = false
    }

    DisposableEffect(playbackController, webViewRef, resolvedYtId) {
        if (playbackController != null && resolvedYtId.isNotBlank()) {
            playbackController.onPlayPause = {
                webViewRef?.evaluateJavascript(
                    "try{if(player&&typeof player.getPlayerState==='function'){if(player.getPlayerState()===1){player.pauseVideo();}else{player.playVideo();}}}catch(e){}",
                    null,
                )
            }
            playbackController.onPlayOnly = {
                webViewRef?.evaluateJavascript(
                    "try{if(player&&typeof player.playVideo==='function'){player.playVideo();}}catch(e){}",
                    null,
                )
            }
            playbackController.onPauseOnly = {
                webViewRef?.evaluateJavascript(
                    "try{if(player&&typeof player.pauseVideo==='function'){player.pauseVideo();}}catch(e){}",
                    null,
                )
            }
            playbackController.onSeekToSeconds = { sec ->
                val clamped = sec.coerceAtLeast(0.0)
                webViewRef?.evaluateJavascript(
                    "try{if(player&&typeof player.seekTo==='function'){player.seekTo($clamped,true);if(typeof reportState==='function'){reportState(player.getPlayerState()===1,false);}}}catch(e){}",
                    null,
                )
            }
        }
        onDispose {
            if (playbackController != null) {
                playbackController.onPlayPause = null
                playbackController.onPlayOnly = null
                playbackController.onPauseOnly = null
                playbackController.onSeekToSeconds = null
            }
        }
    }

    LaunchedEffect(pauseForAudioMode, isPreloadingOnly, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (pauseForAudioMode) {
            runCatching {
                wv.evaluateJavascript(
                    "try{if(player&&typeof player.pauseVideo==='function'){player.pauseVideo();}}catch(e){}",
                    null,
                )
                wv.onPause()
            }
        } else {
            runCatching {
                wv.onResume()
                wv.resumeTimers()
                if (!isPreloadingOnly) {
                    wv.evaluateJavascript(
                        "try{if(typeof __stSetPreloadMode==='function'){__stSetPreloadMode(false);}if(typeof activateFromPreload==='function'){activateFromPreload();}}catch(e){}",
                        null,
                    )
                } else {
                    wv.evaluateJavascript(
                        "try{if(typeof __stSetPreloadMode==='function'){__stSetPreloadMode(true);}}catch(e){}",
                        null,
                    )
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runCatching { webViewRef?.onPause() }
                Lifecycle.Event.ON_RESUME -> if (!pauseForAudioMode && !latestPreloadingOnly.value) {
                    runCatching {
                        val wv = webViewRef ?: return@runCatching
                        wv.onResume()
                        wv.resumeTimers()
                        if (latestKeepPlayingOnResume.value) {
                            mainHandler.postDelayed({
                                runCatching {
                                    wv.evaluateJavascript(
                                        "try{if(player&&typeof player.playVideo==='function'&&typeof player.getPlayerState==='function'){var st=player.getPlayerState();if(st!==1){player.playVideo();}}}catch(e){}",
                                        null,
                                    )
                                }
                            }, 220L)
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clipToBounds()
            .background(Color.Black),
    ) {
        val activeFallbackStream = inAppStreamFallback
        if (activeFallbackStream != null && !isPreloadingOnly) {
            val streamHeaders = remember(activeFallbackStream) {
                buildMap {
                    if (activeFallbackStream.userAgent.isNotBlank()) {
                        put("User-Agent", activeFallbackStream.userAgent)
                    }
                    if (!activeFallbackStream.cookiesHeader.isNullOrBlank()) {
                        put("Cookie", activeFallbackStream.cookiesHeader)
                    }
                    if (!activeFallbackStream.refererUrl.isNullOrBlank()) {
                        put("Referer", activeFallbackStream.refererUrl)
                    }
                }
            }
            val localFilePath = if (activeFallbackStream.isLocalFile && activeFallbackStream.uri.startsWith("file://")) {
                activeFallbackStream.uri.toUri().path.orEmpty()
            } else {
                ""
            }
            OfflineVideoPlayer(
                localVideoPath = localFilePath,
                publicUriString = if (localFilePath.isBlank()) activeFallbackStream.uri else "",
                qualityLabel = activeFallbackStream.sourceLabel,
                badgeText = activeFallbackStream.sourceLabel,
                directStreamHeaders = streamHeaders,
                loopPlayback = loopPlayback,
                isFullscreen = isFullscreen,
                playbackController = playbackController,
                onSwitchToAudioMode = onSwitchToAudioMode,
                onToggleFullscreen = onToggleFullscreen,
                onProgressUpdate = { posMs, durMs, playing ->
                    latestCallback.value?.invoke(
                        posMs / 1000.0,
                        durMs / 1000.0,
                        playing,
                        false,
                    )
                },
                onPlaybackCompleted = {
                    latestCallback.value?.invoke(0.0, 0.0, false, true)
                },
                enableSwipeMinimize = enableSwipeMinimize,
                onSwipeDragDelta = onSwipeDragDelta,
                onSwipeDragEnd = onSwipeDragEnd,
                onSwipeDragCancel = onSwipeDragCancel,
                onRetryYouTubePlayer = if (resolvedYtId.isNotBlank()) {
                    {
                        inAppStreamFallback = null
                        embedErrorCode = null
                        playerReloadNonce += 1
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (resolvedYtId.isBlank()) {
            val platformLabel = remember(youtubeUrl) {
                SocialMediaLinkHelper.detectPlatformLabel(youtubeUrl)
            }
            Box(
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (isResolvingFallback) {
                        PremiumCircularLoadingOrb(sizeDp = 42)
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                Text(
                    text = if (isResolvingFallback) "Loading $platformLabel Video In-App..." else "$platformLabel Ready In-App",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Play Audio in app or Download MP4 to watch offline.",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onDownloadClick != null) {
                        Surface(
                            onClick = onDownloadClick,
                            color = YtRed,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("stage_download_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download 4K MP4",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Download 4K MP4",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    if (onSwitchToAudioMode != null) {
                        Surface(
                            onClick = onSwitchToAudioMode,
                            color = if (onDownloadClick == null) YtRed else Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Headphones,
                                    contentDescription = "Play Audio",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Play Audio",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
                }
                if (isResolvingFallback) {
                    BottomGrowingLoadingStrip(
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        } else {
            var hasFirstPlaybackSignal by remember(resolvedYtId, playerReloadNonce) { mutableStateOf(false) }
            LaunchedEffect(resolvedYtId, playerReloadNonce, isPreloadingOnly) {
                if (!isPreloadingOnly && !hasFirstPlaybackSignal) {
                    delay(2_200L)
                    hasFirstPlaybackSignal = true
                }
            }
            val initialAutoplay = remember(resolvedYtId, youtubeUrl, playerReloadNonce) { !isPreloadingOnly }
            val primaryEmbedUrl = remember(resolvedYtId, initialAutoplay, loopPlayback, appOrigin) {
                YouTubeLinkParser.buildDirectEmbedUrl(
                    videoId = resolvedYtId,
                    autoplay = initialAutoplay,
                    muted = !initialAutoplay,
                    loop = loopPlayback,
                    useNoCookie = false,
                    appOrigin = appOrigin,
                )
            }

            fun advanceEmbedRecoveryStage(wv: WebView?, errCode: Int) {
                if (lastTriggeredErrorStage >= directEmbedStage) return
                lastTriggeredErrorStage = directEmbedStage
                if (directEmbedStage == 0) {
                    directEmbedStage = 1
                    val nocookieUrl = YouTubeLinkParser.buildDirectEmbedUrl(
                        videoId = latestResolvedYtId.value,
                        autoplay = !latestPreloadingOnly.value,
                        muted = latestPreloadingOnly.value,
                        loop = loopPlayback,
                        useNoCookie = true,
                        appOrigin = appOrigin,
                    )
                    wv?.loadUrl(nocookieUrl, refererHeader)
                } else {
                    embedErrorCode = errCode
                }
            }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val container = SwipeMinimizeFrameLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        isSwipeEnabled = latestSwipeEnabled.value
                        onDragDelta = { delta -> latestSwipeDelta.value?.invoke(delta) }
                        onDragEnd = { vy -> latestSwipeEnd.value?.invoke(vy) }
                        onDragCancel = { latestSwipeCancel.value?.invoke() }
                    }
                    val wv = YouTubeWebPlayerPool.acquire(ctx)?.apply {
                        fun handleInAppNavigationUrl(rawUrl: String?, isMainFrame: Boolean): Boolean {
                            val targetUrl = rawUrl?.trim().orEmpty()
                            val decision = YouTubeInAppNavigationGuard.evaluate(
                                rawUrl = targetUrl,
                                isMainFrame = isMainFrame,
                            )
                            return when (decision) {
                                YouTubeInAppNavigationGuard.GuardDecision.AllowEmbed -> false
                                is YouTubeInAppNavigationGuard.GuardDecision.StayInAppVideo -> {
                                    // Never restart/hijack if the link points to the current video or came from a subframe
                                    if (isMainFrame && decision.videoId != latestResolvedYtId.value) {
                                        mainHandler.post {
                                            val cb = latestOpenInAppVideoUrl.value
                                            if (cb != null) {
                                                cb(decision.canonicalUrl)
                                            } else {
                                                overrideYtId = decision.videoId
                                            }
                                        }
                                    }
                                    true
                                }
                                YouTubeInAppNavigationGuard.GuardDecision.BlockExternal -> true
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message?,
                            ): Boolean {
                                val hitUrl = view?.hitTestResult?.extra?.trim().orEmpty()
                                if (hitUrl.isNotBlank()) {
                                    handleInAppNavigationUrl(hitUrl, isMainFrame = true)
                                    return false
                                }
                                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                val tempWebView = runCatching {
                                    WebView(ctx).apply {
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                v: WebView?,
                                                req: WebResourceRequest?,
                                            ): Boolean {
                                                handleInAppNavigationUrl(req?.url?.toString(), isMainFrame = true)
                                                runCatching { destroy() }
                                                return true
                                            }

                                            override fun onPageStarted(
                                                v: WebView?,
                                                url: String?,
                                                favicon: android.graphics.Bitmap?,
                                            ) {
                                                handleInAppNavigationUrl(url, isMainFrame = true)
                                                runCatching { destroy() }
                                            }

                                            override fun onRenderProcessGone(
                                                v: WebView?,
                                                detail: android.webkit.RenderProcessGoneDetail?,
                                            ): Boolean {
                                                runCatching {
                                                    v?.stopLoading()
                                                    (v?.parent as? ViewGroup)?.removeView(v)
                                                    v?.removeAllViews()
                                                    v?.destroy()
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

                            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                if (view != null) {
                                    customView?.let { existing -> container.removeView(existing) }
                                    customView = view
                                    container.addView(
                                        view,
                                        FrameLayout.LayoutParams(
                                            FrameLayout.LayoutParams.MATCH_PARENT,
                                            FrameLayout.LayoutParams.MATCH_PARENT,
                                            Gravity.CENTER,
                                        ),
                                    )
                                    latestFullscreenChanged.value?.invoke(true)
                                }
                            }

                            override fun onHideCustomView() {
                                customView?.let { container.removeView(it) }
                                customView = null
                                latestFullscreenChanged.value?.invoke(false)
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean = handleInAppNavigationUrl(
                                rawUrl = request?.url?.toString(),
                                isMainFrame = request?.isForMainFrame == true,
                            )

                            override fun onPageCommitVisible(view: WebView?, url: String?) {
                                super.onPageCommitVisible(view, url)
                                mainHandler.postDelayed({ hasFirstPlaybackSignal = true }, 250L)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                val currentUrl = url.orEmpty()
                                if (currentUrl.contains("/embed/")) {
                                    val preloadFlag = latestPreloadingOnly.value
                                    val bridgeControllerJs = buildDirectEmbedControllerJs(preloadFlag)
                                    view?.evaluateJavascript(bridgeControllerJs, null)
                                }
                                mainHandler.postDelayed({ hasFirstPlaybackSignal = true }, 150L)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: android.webkit.WebResourceError?,
                            ) {
                                super.onReceivedError(view, request, error)
                                if (request?.isForMainFrame == true &&
                                    request.url?.toString()?.contains("/embed/") == true
                                ) {
                                    mainHandler.post {
                                        advanceEmbedRecoveryStage(view, error?.errorCode ?: 154)
                                    }
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: android.webkit.WebResourceResponse?,
                            ) {
                                super.onReceivedHttpError(view, request, errorResponse)
                                val status = errorResponse?.statusCode ?: 0
                                if (request?.isForMainFrame == true &&
                                    status >= 400 &&
                                    request.url?.toString()?.contains("/embed/") == true
                                ) {
                                    mainHandler.post {
                                        advanceEmbedRecoveryStage(view, status)
                                    }
                                }
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: android.webkit.RenderProcessGoneDetail?,
                            ): Boolean {
                                runCatching {
                                    (view?.parent as? ViewGroup)?.removeView(view)
                                    view?.destroy()
                                }
                                webViewRef = null
                                return true
                            }
                        }
                        removeJavascriptInterface("StreamTubeBridge")
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onPlaybackProgress(
                                    currentSec: Double,
                                    durationSec: Double,
                                    isPlaying: Boolean,
                                    isEnded: Boolean,
                                ) {
                                    if (latestPreloadingOnly.value) return
                                    mainHandler.post {
                                        if (!latestPreloadingOnly.value) {
                                            hasFirstPlaybackSignal = true
                                            if (isPlaying) embedErrorCode = null
                                            latestCallback.value?.invoke(currentSec, durationSec, isPlaying, isEnded)
                                        }
                                    }
                                }

                                @JavascriptInterface
                                fun onFallbackToDirectEmbed(code: Int) {
                                    mainHandler.post {
                                        advanceEmbedRecoveryStage(webViewRef, code)
                                    }
                                }

                                @JavascriptInterface
                                fun onDirectEmbedError(code: Int) {
                                    mainHandler.post {
                                        advanceEmbedRecoveryStage(webViewRef, code)
                                    }
                                }

                                @JavascriptInterface
                                fun onPlaybackError(code: Int) {
                                    mainHandler.post {
                                        embedErrorCode = code
                                    }
                                }
                            },
                            "StreamTubeBridge",
                        )
                        tag = playerTag
                        if (!latestPreloadingOnly.value) {
                            onResume()
                            resumeTimers()
                        }
                        loadUrl(primaryEmbedUrl, refererHeader)
                    }
                    if (wv == null) {
                        mainHandler.post { embedErrorCode = -1 }
                    }
                    webViewRef = wv
                    frameRef = container
                    if (wv != null) {
                        container.addView(
                            wv,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                Gravity.CENTER,
                            ),
                        )
                    }
                    container
                },
                update = { frame ->
                    frame.isSwipeEnabled = latestSwipeEnabled.value
                    frame.onDragDelta = { delta -> latestSwipeDelta.value?.invoke(delta) }
                    frame.onDragEnd = { vy -> latestSwipeEnd.value?.invoke(vy) }
                    frame.onDragCancel = { latestSwipeCancel.value?.invoke() }
                    val wv = frame.getChildAt(0) as? WebView
                    if (wv != null && wv.tag != playerTag) {
                        customView?.let {
                            frame.removeView(it)
                            customView = null
                            latestFullscreenChanged.value?.invoke(false)
                        }
                        wv.tag = playerTag
                        directEmbedStage = 0
                        lastTriggeredErrorStage = -1
                        wv.loadUrl(primaryEmbedUrl, refererHeader)
                    }
                },
                onRelease = { frame ->
                    mainHandler.removeCallbacksAndMessages(null)
                    customView?.let { frame.removeView(it) }
                    customView = null
                    val wv = (frame.getChildAt(0) as? WebView) ?: webViewRef
                    frame.removeAllViews()
                    YouTubeWebPlayerPool.recycle(wv)
                    if (webViewRef === wv) webViewRef = null
                    if (frameRef === frame) frameRef = null
                },
            )

            if (!isPreloadingOnly && !hasFirstPlaybackSignal && embedErrorCode == null) {
                PremiumVideoLoadingOverlay(
                    showBackdrop = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (embedErrorCode != null && !isPreloadingOnly) {
                Surface(
                    color = Color.Black.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                        .testTag("youtube_embed_recovery_bar"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (isResolvingFallback) "Loading in-app stream..." else "Embed restricted — playing in app",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Surface(
                            onClick = {
                                embedErrorCode = null
                                playerReloadNonce += 1
                            },
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                text = "Retry",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                        if (onSwitchToAudioMode != null) {
                            Surface(
                                onClick = onSwitchToAudioMode,
                                color = YtRed,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = "Play Audio",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (onToggleFullscreen != null) {
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                        .testTag("player_fullscreen_button"),
                ) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun OfflineVideoPlayer(
    localVideoPath: String,
    qualityLabel: String,
    modifier: Modifier = Modifier,
    publicUriString: String = "",
    badgeText: String? = null,
    directStreamHeaders: Map<String, String> = emptyMap(),
    loopPlayback: Boolean = false,
    isFullscreen: Boolean = false,
    playbackController: VideoPlaybackController? = null,
    onSwitchToAudioMode: (() -> Unit)? = null,
    onToggleFullscreen: (() -> Unit)? = null,
    onProgressUpdate: ((currentMs: Long, durationMs: Long, isPlaying: Boolean) -> Unit)? = null,
    onPlaybackCompleted: (() -> Unit)? = null,
    enableSwipeMinimize: Boolean = false,
    onSwipeDragDelta: ((Float) -> Unit)? = null,
    onSwipeDragEnd: ((Float) -> Unit)? = null,
    onSwipeDragCancel: (() -> Unit)? = null,
    onRetryYouTubePlayer: (() -> Unit)? = null,
) {
    val isAudioOnly = localVideoPath.endsWith(".m4a", ignoreCase = true) ||
        localVideoPath.endsWith(".mp3", ignoreCase = true) ||
        localVideoPath.endsWith("audio.webm", ignoreCase = true) ||
        qualityLabel.contains("Audio", ignoreCase = true)
    val mediaUri = remember(localVideoPath, publicUriString) {
        when {
            localVideoPath.isNotBlank() -> Uri.fromFile(java.io.File(localVideoPath))
            publicUriString.startsWith("content://") ||
                publicUriString.startsWith("http://") ||
                publicUriString.startsWith("https://") -> publicUriString.toUri()
            else -> Uri.EMPTY
        }
    }
    val uriKey = mediaUri.toString()
    val latestLoopPlayback = rememberUpdatedState(loopPlayback)
    val latestCompletedCb = rememberUpdatedState(onPlaybackCompleted)
    var videoViewRef by remember { mutableStateOf<android.widget.VideoView?>(null) }
    var isMediaPrepared by remember(uriKey) { mutableStateOf(false) }
    var hasPlaybackError by remember(uriKey) { mutableStateOf(false) }
    var isPlayingLocal by remember(uriKey) { mutableStateOf(false) }
    var currentPosMs by remember(uriKey) { mutableLongStateOf(0L) }
    var durationMs by remember(uriKey) { mutableLongStateOf(0L) }
    var showOverlayControls by remember(uriKey) { mutableStateOf(true) }
    var isUserSeeking by remember(uriKey) { mutableStateOf(false) }
    val latestProgressCb = rememberUpdatedState(onProgressUpdate)
    val latestSwipeEnabled = rememberUpdatedState(enableSwipeMinimize)
    val latestSwipeDelta = rememberUpdatedState(onSwipeDragDelta)
    val latestSwipeEnd = rememberUpdatedState(onSwipeDragEnd)
    val latestSwipeCancel = rememberUpdatedState(onSwipeDragCancel)

    DisposableEffect(playbackController, videoViewRef, uriKey) {
        if (playbackController != null) {
            playbackController.onPlayPause = {
                val vv = videoViewRef
                if (vv != null) {
                    runCatching {
                        if (vv.isPlaying) {
                            vv.pause()
                            isPlayingLocal = false
                        } else {
                            vv.start()
                            isPlayingLocal = true
                        }
                    }
                }
            }
            playbackController.onPlayOnly = {
                runCatching {
                    videoViewRef?.start()
                    isPlayingLocal = true
                }
            }
            playbackController.onPauseOnly = {
                runCatching {
                    videoViewRef?.pause()
                    isPlayingLocal = false
                }
            }
            playbackController.onSeekToSeconds = { sec ->
                val vv = videoViewRef
                if (vv != null && durationMs > 0L) {
                    val targetMs = (sec * 1000.0).toLong().coerceIn(0L, durationMs)
                    runCatching {
                        vv.seekTo(targetMs.toInt())
                        currentPosMs = targetMs
                    }
                }
            }
        }
        onDispose {
            if (playbackController != null) {
                playbackController.onPlayPause = null
                playbackController.onPlayOnly = null
                playbackController.onPauseOnly = null
                playbackController.onSeekToSeconds = null
            }
        }
    }

    LaunchedEffect(uriKey, isMediaPrepared, hasPlaybackError) {
        if (!isMediaPrepared && !hasPlaybackError) {
            delay(10_000L)
            if (!isMediaPrepared) {
                isMediaPrepared = true
                hasPlaybackError = true
            }
        }
    }

    LaunchedEffect(uriKey, isMediaPrepared, videoViewRef) {
        if (!isMediaPrepared) return@LaunchedEffect
        while (isActive) {
            val vv = videoViewRef
            if (vv != null) {
                runCatching {
                    val dur = vv.duration.toLong().coerceAtLeast(0L)
                    val pos = vv.currentPosition.toLong().coerceIn(0L, dur.coerceAtLeast(1L))
                    val playing = vv.isPlaying
                    if (!isUserSeeking) {
                        currentPosMs = pos
                    }
                    if (dur > 0L) durationMs = dur
                    isPlayingLocal = playing
                    latestProgressCb.value?.invoke(pos, dur, playing)
                }
            }
            delay(450L)
        }
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                showOverlayControls = !showOverlayControls
            },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val videoView = android.widget.VideoView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    ).apply {
                        gravity = android.view.Gravity.CENTER
                    }
                    setOnPreparedListener { mp ->
                        mp.isLooping = latestLoopPlayback.value
                        isMediaPrepared = true
                        hasPlaybackError = false
                        durationMs = mp.duration.toLong().coerceAtLeast(0L)
                        runCatching {
                            start()
                            isPlayingLocal = true
                        }
                    }
                    setOnInfoListener { _, what, _ ->
                        if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START ||
                            what == android.media.MediaPlayer.MEDIA_INFO_BUFFERING_END
                        ) {
                            isMediaPrepared = true
                            hasPlaybackError = false
                        }
                        false
                    }
                    setOnCompletionListener {
                        isPlayingLocal = false
                        currentPosMs = durationMs
                        latestCompletedCb.value?.invoke()
                    }
                    setOnErrorListener { _, _, _ ->
                        isMediaPrepared = true
                        hasPlaybackError = true
                        isPlayingLocal = false
                        true
                    }
                    tag = uriKey
                    if (mediaUri != Uri.EMPTY) {
                        post {
                            if (isAttachedToWindow || tag == uriKey) {
                                runCatching {
                                    if (directStreamHeaders.isNotEmpty()) {
                                        setVideoURI(mediaUri, directStreamHeaders)
                                    } else {
                                        setVideoURI(mediaUri)
                                    }
                                }.onFailure { hasPlaybackError = true; isMediaPrepared = true }
                            }
                        }
                    } else {
                        hasPlaybackError = true
                        isMediaPrepared = true
                    }
                }
                videoViewRef = videoView
                SwipeMinimizeFrameLayout(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    isSwipeEnabled = latestSwipeEnabled.value
                    onDragDelta = { delta -> latestSwipeDelta.value?.invoke(delta) }
                    onDragEnd = { vy -> latestSwipeEnd.value?.invoke(vy) }
                    onDragCancel = { latestSwipeCancel.value?.invoke() }
                    addView(
                        videoView,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            Gravity.CENTER,
                        ),
                    )
                }
            },
            update = { frame ->
                frame.isSwipeEnabled = latestSwipeEnabled.value
                frame.onDragDelta = { delta -> latestSwipeDelta.value?.invoke(delta) }
                frame.onDragEnd = { vy -> latestSwipeEnd.value?.invoke(vy) }
                frame.onDragCancel = { latestSwipeCancel.value?.invoke() }
                val vv = frame.getChildAt(0) as? android.widget.VideoView
                if (vv != null && vv.tag != uriKey) {
                    vv.tag = uriKey
                    isMediaPrepared = false
                    hasPlaybackError = false
                    isPlayingLocal = false
                    currentPosMs = 0L
                    durationMs = 0L
                    if (mediaUri != Uri.EMPTY) {
                        vv.post {
                            runCatching {
                                vv.stopPlayback()
                                if (directStreamHeaders.isNotEmpty()) {
                                    vv.setVideoURI(mediaUri, directStreamHeaders)
                                } else {
                                    vv.setVideoURI(mediaUri)
                                }
                            }.onFailure {
                                hasPlaybackError = true
                                isMediaPrepared = true
                            }
                        }
                    } else {
                        hasPlaybackError = true
                        isMediaPrepared = true
                    }
                }
            },
            onRelease = { frame ->
                val vv = frame.getChildAt(0) as? android.widget.VideoView
                vv?.removeCallbacks(null)
                runCatching {
                    vv?.setOnPreparedListener(null)
                    vv?.setOnErrorListener(null)
                    vv?.setOnCompletionListener(null)
                    vv?.pause()
                }
                frame.removeAllViews()
                if (videoViewRef === vv) videoViewRef = null
                if (vv != null) {
                    frame.postDelayed({ runCatching { vv.stopPlayback() } }, 32L)
                }
            },
        )

        if (!isMediaPrepared && !hasPlaybackError) {
            PremiumVideoLoadingOverlay(
                showBackdrop = true,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (hasPlaybackError) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                Text(
                    text = if (onRetryYouTubePlayer != null) {
                        "Stream unavailable — switch back to YouTube Player or Play Audio"
                    } else {
                        "Tap Play Audio or Retry in 720p/1080p MP4"
                    },
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
                if (onRetryYouTubePlayer != null) {
                    Button(
                        onClick = onRetryYouTubePlayer,
                        colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Play in YouTube Player", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (isAudioOnly) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Headphones,
                    contentDescription = "Offline Audio",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp),
                )
                Text(
                    text = "HD Song Audio Playing Offline",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Surface(
            color = Color(0xFF1B5E20).copy(alpha = 0.88f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
        ) {
            Text(
                text = badgeText ?: "Offline • $qualityLabel",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        if (isMediaPrepared && !hasPlaybackError && (showOverlayControls || isAudioOnly)) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { playbackController?.togglePlayPause() ?: run {
                        val vv = videoViewRef
                        if (vv != null) {
                            if (vv.isPlaying) { vv.pause(); isPlayingLocal = false }
                            else { vv.start(); isPlayingLocal = true }
                        }
                    } },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("offline_play_pause_button"),
                ) {
                    Icon(
                        imageVector = if (isPlayingLocal) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlayingLocal) "Pause" else "Play",
                        tint = Color.White,
                    )
                }

                Text(
                    text = formatPlayerMillis(currentPosMs),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )

                val safeDur = durationMs.coerceAtLeast(1L)
                Slider(
                    value = (currentPosMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { fraction ->
                        isUserSeeking = true
                        currentPosMs = (fraction * safeDur).toLong()
                    },
                    onValueChangeFinished = {
                        val target = currentPosMs.toInt()
                        runCatching { videoViewRef?.seekTo(target) }
                        isUserSeeking = false
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = YtRed,
                        activeTrackColor = YtRed,
                        inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                        .testTag("offline_seek_slider"),
                )

                Text(
                    text = formatPlayerMillis(durationMs),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )

                if (onSwitchToAudioMode != null) {
                    IconButton(
                        onClick = onSwitchToAudioMode,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("offline_audio_switch_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Headphones,
                            contentDescription = "Screen-off Audio Mode",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (onToggleFullscreen != null) {
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_fullscreen_button"),
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        } else if (onToggleFullscreen != null) {
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                    .testTag("player_fullscreen_button"),
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
fun OfflineUnavailablePlaceholder(
    localThumbPath: String,
    fallbackThumbUrl: String,
    title: String,
    modifier: Modifier = Modifier,
    onRetryConnectivity: (() -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null,
) {
    // Keep unused fallback signature parameters for drop-in call compatibility without rendering dim video posters offline
    @Suppress("UNUSED_EXPRESSION")
    localThumbPath
    @Suppress("UNUSED_EXPRESSION")
    fallbackThumbUrl
    @Suppress("UNUSED_EXPRESSION")
    title

    Box(
        modifier = modifier
            .background(Color(0xFF0F0F0F))
            .testTag("offline_no_internet_player"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .background(Color(0xFF272727), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = "No internet",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
            Text(
                text = "No internet",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Check your connection. Turn on mobile data or Wi-Fi to watch.",
                color = Color(0xFFAAAAAA),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp,
            )
            if (onRetryConnectivity != null || onOpenDownloads != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onRetryConnectivity != null) {
                        Button(
                            onClick = onRetryConnectivity,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF0F0F0F),
                            ),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("offline_retry_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Retry",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (onOpenDownloads != null) {
                        Button(
                            onClick = onOpenDownloads,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF272727),
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("offline_downloads_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Downloads",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun buildDirectEmbedControllerJs(preloadOnly: Boolean): String {
    return """
        (function() {
          window.__stPreloadOnly = $preloadOnly;
          function getMp() {
            return document.getElementById('movie_player');
          }
          function getVid() {
            return document.querySelector('video');
          }
          function enforceCenteredPlayerLayout() {
            try {
              var styleId = 'st-center-player-style';
              if (!document.getElementById(styleId)) {
                var st = document.createElement('style');
                st.id = styleId;
                st.textContent =
                  '*, *::before, *::after { box-sizing: border-box !important; } ' +
                  'html, body { margin: 0 !important; padding: 0 !important; width: 100% !important; max-width: 100% !important; height: 100% !important; overflow: hidden !important; overflow-x: hidden !important; background: #000 !important; display: flex !important; align-items: center !important; justify-content: center !important; } ' +
                  '#player, #movie_player, .html5-video-container { width: 100% !important; max-width: 100% !important; height: 100% !important; margin: 0 auto !important; padding: 0 !important; float: none !important; left: 0 !important; right: 0 !important; top: 0 !important; overflow: hidden !important; background: #000 !important; display: flex !important; align-items: center !important; justify-content: center !important; } ' +
                  'video, iframe { display: block !important; width: 100% !important; max-width: 100% !important; height: 100% !important; margin: 0 auto !important; left: 0 !important; right: 0 !important; top: 0 !important; float: none !important; object-fit: cover !important; object-position: center center !important; transform: none !important; } ' +
                  'video[data-st-portrait="true"] { object-fit: contain !important; }';
                (document.head || document.documentElement).appendChild(st);
              }
              var v = getVid();
              if (v) {
                var isPortrait = v.videoHeight > 0 && v.videoWidth > 0 && v.videoHeight > v.videoWidth;
                if (isPortrait) {
                  v.setAttribute('data-st-portrait', 'true');
                } else {
                  v.removeAttribute('data-st-portrait');
                }
              }
            } catch (e) {}
          }
          enforceCenteredPlayerLayout();
          function ensurePlayingIfActive() {
            if (window.__stPreloadOnly) return;
            try {
              var mp = getMp();
              var v = getVid();
              if (mp && typeof mp.unMute === 'function') mp.unMute();
              if (v) v.muted = false;
              if (mp && typeof mp.getPlayerState === 'function' && mp.getPlayerState() !== 1 && typeof mp.playVideo === 'function') {
                mp.playVideo();
              } else if (v && v.paused) {
                var p = v.play();
                if (p && typeof p.catch === 'function') { p.catch(function(){}); }
              }
              var bigBtn = document.querySelector('.ytp-large-play-button');
              if (bigBtn && (!v || v.paused)) {
                bigBtn.click();
              }
            } catch (e) {}
          }
          window.player = {
            playVideo: function() {
              try {
                var mp = getMp();
                if (mp && typeof mp.playVideo === 'function') { mp.playVideo(); return; }
                var v = getVid();
                if (v) { var p = v.play(); if (p && p.catch) p.catch(function(){}); }
              } catch (e) {}
            },
            pauseVideo: function() {
              try {
                var mp = getMp();
                if (mp && typeof mp.pauseVideo === 'function') { mp.pauseVideo(); return; }
                var v = getVid();
                if (v) v.pause();
              } catch (e) {}
            },
            seekTo: function(sec) {
              try {
                var s = Number(sec || 0);
                var mp = getMp();
                if (mp && typeof mp.seekTo === 'function') { mp.seekTo(s, true); return; }
                var v = getVid();
                if (v) v.currentTime = s;
              } catch (e) {}
            },
            mute: function() {
              try {
                var mp = getMp();
                if (mp && typeof mp.mute === 'function') mp.mute();
                var v = getVid();
                if (v) v.muted = true;
              } catch (e) {}
            },
            unMute: function() {
              try {
                var mp = getMp();
                if (mp && typeof mp.unMute === 'function') mp.unMute();
                var v = getVid();
                if (v) v.muted = false;
              } catch (e) {}
            },
            getPlayerState: function() {
              try {
                var mp = getMp();
                if (mp && typeof mp.getPlayerState === 'function') return Number(mp.getPlayerState());
                var v = getVid();
                if (!v) return -1;
                if (v.ended) return 0;
                return v.paused ? 2 : 1;
              } catch (e) { return -1; }
            },
            getCurrentTime: function() {
              try {
                var mp = getMp();
                if (mp && typeof mp.getCurrentTime === 'function') return Number(mp.getCurrentTime() || 0);
                var v = getVid();
                return v ? Number(v.currentTime || 0) : 0;
              } catch (e) { return 0; }
            },
            getDuration: function() {
              try {
                var mp = getMp();
                if (mp && typeof mp.getDuration === 'function') return Number(mp.getDuration() || 0);
                var v = getVid();
                return v && isFinite(v.duration) ? Number(v.duration || 0) : 0;
              } catch (e) { return 0; }
            }
          };
          window.reportState = function(playing, ended) {
            if (window.__stPreloadOnly) return;
            try {
              if (!window.StreamTubeBridge) return;
              window.StreamTubeBridge.onPlaybackProgress(
                window.player.getCurrentTime(),
                window.player.getDuration(),
                !!playing,
                !!ended
              );
            } catch (e) {}
          };
          window.__stSetPreloadMode = function(preload) {
            window.__stPreloadOnly = !!preload;
            if (window.__stPreloadOnly) {
              window.player.mute();
            } else {
              ensurePlayingIfActive();
            }
          };
          window.activateFromPreload = function() {
            window.__stSetPreloadMode(false);
          };
          if (window.__stControllerInstalled) {
            window.__stSetPreloadMode(window.__stPreloadOnly);
            return;
          }
          window.__stControllerInstalled = true;
          window.__stErrorSent = false;
          function checkEmbedError() {
            if (window.__stErrorSent) return;
            try {
              var v = getVid();
              if (v && (!v.paused || v.currentTime > 0.1 || v.readyState >= 2)) return;
              var errEl = document.querySelector('.ytp-error, .ytp-error-content-wrap, .ytp-error-content-wrap-reason');
              var txt = ((errEl && errEl.innerText) || (document.body && document.body.innerText) || '').toLowerCase();
              var hasErr = !!errEl ||
                txt.indexOf('error 153') !== -1 ||
                txt.indexOf('error 154') !== -1 ||
                txt.indexOf('configuration error') !== -1 ||
                txt.indexOf('playback on other websites') !== -1 ||
                txt.indexOf('video unavailable') !== -1;
              if (hasErr && window.StreamTubeBridge && typeof window.StreamTubeBridge.onDirectEmbedError === 'function') {
                window.__stErrorSent = true;
                var code = txt.indexOf('153') !== -1 ? 153 : 154;
                window.StreamTubeBridge.onDirectEmbedError(code);
              }
            } catch (e) {}
          }
          function bindVideoEvents() {
            try {
              var v = getVid();
              if (!v || v.__stEventsBound) return;
              v.__stEventsBound = true;
              ['playing', 'loadeddata', 'loadedmetadata', 'canplay', 'resize'].forEach(function(evt) {
                v.addEventListener(evt, function() {
                  enforceCenteredPlayerLayout();
                  if (!window.__stPreloadOnly) {
                    window.reportState(!v.paused, !!v.ended);
                  }
                });
              });
            } catch (e) {}
          }
          bindVideoEvents();
          setInterval(function() {
            enforceCenteredPlayerLayout();
            bindVideoEvents();
            if (window.__stPreloadOnly) return;
            var st = window.player.getPlayerState();
            if (st === 1 || st === 0 || st === 2) {
              window.reportState(st === 1, st === 0);
            }
          }, 500);
          if (!window.__stPreloadOnly) {
            setTimeout(ensurePlayingIfActive, 100);
            setTimeout(ensurePlayingIfActive, 350);
            setTimeout(ensurePlayingIfActive, 800);
          } else {
            window.player.mute();
          }
          setTimeout(checkEmbedError, 350);
          setTimeout(checkEmbedError, 1200);
          setTimeout(checkEmbedError, 2600);
        })();
    """.trimIndent()
}

@Composable
fun PremiumCircularLoadingOrb(
    sizeDp: Int = 42,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "premium_circle_spin")
    val outerAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 950, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "premium_circle_outer_angle",
    )
    Box(
        modifier = modifier
            .size((sizeDp + 16).dp)
            .background(Color.Black.copy(alpha = 0.48f), androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(sizeDp.dp)) {
            val strokePx = 3.2.dp.toPx()
            drawArc(
                color = Color.White.copy(alpha = 0.18f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
            )
            drawArc(
                color = YtRed,
                startAngle = outerAngle,
                sweepAngle = 115f,
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = strokePx,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )
            drawArc(
                color = Color.White.copy(alpha = 0.9f),
                startAngle = outerAngle + 180f,
                sweepAngle = 70f,
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = strokePx * 0.8f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )
        }
    }
}

@Composable
fun BottomGrowingLoadingStrip(
    modifier: Modifier = Modifier,
    heightDp: Float = 3.5f,
) {
    val transition = rememberInfiniteTransition(label = "bottom_strip_grow")
    val fraction by transition.animateFloat(
        initialValue = 0.06f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "bottom_strip_fraction",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .background(Color.White.copy(alpha = 0.18f))
            .testTag("premium_bottom_loading_strip"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(heightDp.dp)
                .background(YtRed),
        )
    }
}

@Composable
fun PremiumVideoLoadingOverlay(
    modifier: Modifier = Modifier,
    showBackdrop: Boolean = true,
    label: String? = null,
) {
    Box(
        modifier = modifier
            .then(
                if (showBackdrop) Modifier.background(Color.Black.copy(alpha = 0.52f)) else Modifier
            )
            .testTag("premium_video_loading_overlay"),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PremiumCircularLoadingOrb(sizeDp = 42)
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        BottomGrowingLoadingStrip(
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}



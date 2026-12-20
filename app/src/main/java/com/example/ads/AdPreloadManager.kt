package com.example.ads

import android.content.Context
import androidx.compose.runtime.Immutable
import coil.imageLoader
import coil.request.ImageRequest
import com.example.data.offline.DeviceIdProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream

@Immutable
data class PreloadedAdState(
    val creative: AdCreative,
    val resolvedUrl: String = creative.destinationUrl,
    val resolvedDomain: String = "asiafilm.org",
    val resolvedTitle: String = creative.title,
    val resolvedSubtitle: String = creative.subtitle,
    val resolvedImageUrl: String = creative.posterUrl,
    val isPreloaded: Boolean = false,
    val isWarming: Boolean = false,
    val lastUpdatedMs: Long = 0L,
)

@Immutable
data class AdVariantStyle(
    val badgeLabel: String,
    val categoryTag: String,
    val headline: String,
    val subline: String,
    val ctaText: String,
    val gradientStartHex: Long,
    val gradientMidHex: Long,
    val accentHex: Long,
)

/**
 * Lightweight background ad pre-loader & continuous rotation engine.
 *
 * Pre-warms the configured Adsterra Direct Links on [Dispatchers.IO] as soon as
 * the app starts — completely avoiding heavy Chromium WebViews inside scrolling feeds —
 * so bottom/inline ad cards are already loaded when scrolled into view, rotate smoothly
 * forever, and launch cleanly into Google Chrome on tap.
 */
object AdPreloadManager {
    private const val PRELOAD_TIMEOUT_MS = 8_000
    private const val MAX_REDIRECT_HOPS = 8
    private const val MAX_HTML_PEEK_BYTES = 131_072
    private const val BACKGROUND_REFRESH_INTERVAL_MS = 90_000L
    private const val STALE_AFTER_MS = 60_000L
    private const val EXTERNAL_LAUNCH_GRACE_MS = 2_200L
    private const val US_ACCEPT_LANGUAGE = "en-US,en;q=0.9"

    private const val MOBILE_CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private val started = AtomicBoolean(false)
    private val refreshInFlight = AtomicBoolean(false)

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var lastExternalBrowserLaunchMs: Long = 0L

    private val _preloadedAdsFlow = MutableStateFlow(buildInitialStateMap())
    val preloadedAdsFlow: StateFlow<Map<String, PreloadedAdState>> = _preloadedAdsFlow.asStateFlow()

    private val _rotationTickFlow = MutableStateFlow(0)
    val rotationTickFlow: StateFlow<Int> = _rotationTickFlow.asStateFlow()

    // Ads start muted by default so background music or user focus is never interrupted.
    private val _isAdMutedFlow = MutableStateFlow(true)
    val isAdMutedFlow: StateFlow<Boolean> = _isAdMutedFlow.asStateFlow()

    private val _adTapRewardEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val adTapRewardEvents: SharedFlow<String> = _adTapRewardEvents.asSharedFlow()

    fun toggleAdMuted() {
        _isAdMutedFlow.value = !_isAdMutedFlow.value
    }

    fun setAdMuted(muted: Boolean) {
        _isAdMutedFlow.value = muted
    }

    fun notifyAdTappedForReward(url: String) {
        if (AdScheduleController.isSafeWebNavigationUrl(url)) {
            _adTapRewardEvents.tryEmit(url.trim())
        }
    }

    private fun buildInitialStateMap(): Map<String, PreloadedAdState> {
        return AdScheduleController.DEFAULT_AD_CREATIVES.associate { creative ->
            creative.destinationUrl to PreloadedAdState(
                creative = creative,
                resolvedUrl = creative.destinationUrl,
                resolvedDomain = extractDomain(creative.destinationUrl),
                resolvedTitle = creative.title,
                resolvedSubtitle = creative.subtitle,
                resolvedImageUrl = creative.posterUrl,
                isPreloaded = false,
                isWarming = false,
                lastUpdatedMs = 0L,
            )
        }
    }

    fun start(context: Context? = null) {
        _isAdMutedFlow.value = true
        if (context != null) {
            val appCtx = context.applicationContext
            appContextRef = appCtx
            runCatching { DeviceIdProvider.warmCacheAsync(appCtx) }
        }
        if (!started.compareAndSet(false, true)) return

        // 1) Pre-warm configured Adsterra Direct Links after initial feed frames settle
        scope.launch {
            val ultraLow = appContextRef?.let { com.example.DevicePerformanceTier.isUltraLowRamDevice(it) } == true
            delay(if (ultraLow) 5_500L else 2_500L)
            preloadAllCreativesInternal()
        }

        // 2) Continuous lightweight rotation tick (collected only inside leaf ad composables)
        if (AdScheduleController.FOREVER_ADS_ENABLED) {
            scope.launch {
                while (true) {
                    delay(AdScheduleController.AD_ROTATION_TICK_MS)
                    _rotationTickFlow.value = (_rotationTickFlow.value + 1) % 100_000
                }
            }
            // 3) Periodic background refresh so pre-loaded offers stay live while app is open
            scope.launch {
                while (true) {
                    delay(BACKGROUND_REFRESH_INTERVAL_MS)
                    preloadAllCreativesInternal()
                }
            }
        }
    }

    fun refreshIfNeeded(isOnline: Boolean) {
        if (!isOnline || !AdScheduleController.ADS_ENABLED) return
        val now = System.currentTimeMillis()
        val hasStaleOrUnready = _preloadedAdsFlow.value.values.any {
            !it.isPreloaded || (now - it.lastUpdatedMs) >= STALE_AFTER_MS
        }
        if (hasStaleOrUnready) {
            scope.launch {
                preloadAllCreativesInternal()
            }
        }
    }

    fun notifyExternalBrowserLaunch(nowMs: Long = System.currentTimeMillis()) {
        lastExternalBrowserLaunchMs = nowMs
    }

    fun isRecentlyLaunchingExternalBrowser(nowMs: Long = System.currentTimeMillis()): Boolean {
        val elapsed = nowMs - lastExternalBrowserLaunchMs
        return elapsed in 0L..EXTERNAL_LAUNCH_GRACE_MS
    }

    private fun isDeviceOnline(): Boolean {
        val ctx = appContextRef ?: return true
        val offlineMgr = (ctx.applicationContext as? com.example.StreamTubeApplication)?.offlineDownloadManager
        if (offlineMgr != null) {
            return offlineMgr.hasWorkingInternet()
        }
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return@runCatching true
            val net = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
            val unsuspended = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            } else {
                true
            }
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                unsuspended
        }.getOrDefault(false)
    }

    private suspend fun preloadAllCreativesInternal() {
        if (!AdScheduleController.ADS_ENABLED || !isDeviceOnline()) return
        if (!refreshInFlight.compareAndSet(false, true)) return
        try {
            val creatives = AdScheduleController.DEFAULT_AD_CREATIVES
            if (creatives.isEmpty()) return

            val ctx = appContextRef
            val isUltraLowRam = ctx != null && com.example.DevicePerformanceTier.isUltraLowRamDevice(ctx)
            val distinctCreatives = creatives.distinctBy { it.destinationUrl }

            if (_preloadedAdsFlow.value.values.any { !it.isPreloaded }) {
                _preloadedAdsFlow.value = _preloadedAdsFlow.value.mapValues { (_, state) ->
                    if (state.isPreloaded) state else state.copy(isWarming = true)
                }
            }

            val previousMap = _preloadedAdsFlow.value
            val updatedEntries = if (isUltraLowRam) {
                buildList {
                    for (creative in distinctCreatives) {
                        add(
                            creative.destinationUrl to fetchAndParseCreative(
                                creative = creative,
                                previousState = previousMap[creative.destinationUrl],
                            )
                        )
                        delay(300L)
                    }
                }
            } else {
                coroutineScope {
                    distinctCreatives.map { creative ->
                        async(Dispatchers.IO) {
                            creative.destinationUrl to fetchAndParseCreative(
                                creative = creative,
                                previousState = previousMap[creative.destinationUrl],
                            )
                        }
                    }.awaitAll()
                }
            }

            val nextMap = _preloadedAdsFlow.value.toMutableMap()
            val prefetchedUrls = HashSet<String>()
            updatedEntries.forEach { (key, state) ->
                nextMap[key] = state
                val imgUrl = state.resolvedImageUrl
                if (ctx != null && imgUrl.startsWith("http", ignoreCase = true) && prefetchedUrls.add(imgUrl)) {
                    runCatching {
                        val targetW = if (isUltraLowRam) 320 else 640
                        val targetH = if (isUltraLowRam) 180 else 360
                        ctx.imageLoader.enqueue(
                            buildAdImageRequest(
                                context = ctx,
                                imageUrl = imgUrl,
                                widthPx = targetW,
                                heightPx = targetH,
                                refererUrl = state.resolvedUrl,
                            )
                        )
                    }
                }
            }
            _preloadedAdsFlow.value = nextMap
        } finally {
            refreshInFlight.set(false)
        }
    }

    internal fun buildAdImageRequest(
        context: Context,
        imageUrl: String,
        widthPx: Int = 640,
        heightPx: Int = 360,
        refererUrl: String = "",
    ): ImageRequest {
        return ImageRequest.Builder(context)
            .data(imageUrl.trim())
            .size(widthPx.coerceAtLeast(120), heightPx.coerceAtLeast(80))
            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
            .addHeader("User-Agent", MOBILE_CHROME_USER_AGENT)
            .addHeader("Accept-Language", US_ACCEPT_LANGUAGE)
            .addHeader("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
            .apply {
                if (refererUrl.startsWith("http", ignoreCase = true)) {
                    addHeader("Referer", refererUrl)
                }
            }
            .crossfade(true)
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
            .networkCachePolicy(coil.request.CachePolicy.ENABLED)
            .build()
    }

    private fun fetchAndParseCreative(
        creative: AdCreative,
        previousState: PreloadedAdState? = null,
    ): PreloadedAdState {
        val startUrl = creative.destinationUrl.trim()
        if (!AdScheduleController.isSafeWebNavigationUrl(startUrl)) {
            return PreloadedAdState(
                creative = creative,
                resolvedImageUrl = previousState?.resolvedImageUrl?.takeIf { it.isNotBlank() } ?: creative.posterUrl,
                isPreloaded = true,
                lastUpdatedMs = System.currentTimeMillis(),
            )
        }
        return runCatching {
            var currentUrl = startUrl
            var finalUrl = startUrl
            var responseHtml = ""
            var hops = 0
            val cookiesByName = LinkedHashMap<String, String>()
            while (hops < MAX_REDIRECT_HOPS) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = PRELOAD_TIMEOUT_MS
                    readTimeout = PRELOAD_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", MOBILE_CHROME_USER_AGENT)
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                    setRequestProperty("Accept-Language", US_ACCEPT_LANGUAGE)
                    setRequestProperty("Accept-Encoding", "gzip")
                    setRequestProperty("Cache-Control", "max-age=0")
                    setRequestProperty("Upgrade-Insecure-Requests", "1")
                    if (cookiesByName.isNotEmpty()) {
                        setRequestProperty(
                            "Cookie",
                            cookiesByName.entries.joinToString("; ") { "${it.key}=${it.value}" },
                        )
                    }
                }
                try {
                    val code = conn.responseCode
                    conn.headerFields
                        ?.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }
                        ?.values
                        ?.flatten()
                        ?.forEach { header ->
                            val pair = header.substringBefore(';').trim()
                            val name = pair.substringBefore('=').trim()
                            val value = pair.substringAfter('=', "").trim()
                            if (name.isNotBlank() && value.isNotBlank()) {
                                cookiesByName[name] = value
                            }
                        }
                    if (code in 300..399) {
                        val location = conn.getHeaderField("Location")?.trim().orEmpty()
                        val resolvedNext = resolveRedirectUrl(currentUrl, location)
                        if (resolvedNext != null && AdScheduleController.isSafeWebNavigationUrl(resolvedNext)) {
                            currentUrl = resolvedNext
                            finalUrl = resolvedNext
                            hops += 1
                            continue
                        }
                    }
                    finalUrl = conn.url?.toString()?.takeIf { AdScheduleController.isSafeWebNavigationUrl(it) } ?: currentUrl
                    if (code in 200..399) {
                        val contentType = conn.contentType?.lowercase().orEmpty()
                        if (contentType.isBlank() || contentType.contains("html") || contentType.contains("text")) {
                            val encoding = conn.contentEncoding?.lowercase().orEmpty()
                            val rawStream = conn.inputStream
                            if (rawStream != null) {
                                val decodedStream = if (encoding.contains("gzip")) {
                                    GZIPInputStream(rawStream)
                                } else {
                                    rawStream
                                }
                                responseHtml = decodedStream.use { stream ->
                                    val buffer = ByteArray(MAX_HTML_PEEK_BYTES)
                                    var total = 0
                                    while (total < MAX_HTML_PEEK_BYTES) {
                                        val read = stream.read(buffer, total, MAX_HTML_PEEK_BYTES - total)
                                        if (read <= 0) break
                                        total += read
                                    }
                                    String(buffer, 0, total, Charsets.UTF_8)
                                }
                            }
                        }
                    }
                    break
                } finally {
                    conn.disconnect()
                }
            }
            parsePreloadedMetadata(
                html = responseHtml,
                finalUrl = finalUrl,
                baseCreative = creative,
                nowMs = System.currentTimeMillis(),
                previousState = previousState,
            )
        }.getOrElse {
            PreloadedAdState(
                creative = creative,
                resolvedUrl = previousState?.resolvedUrl?.takeIf { AdScheduleController.isSafeWebNavigationUrl(it) }
                    ?: creative.destinationUrl,
                resolvedDomain = previousState?.resolvedDomain?.takeIf { it.isNotBlank() }
                    ?: extractDomain(creative.destinationUrl),
                resolvedTitle = previousState?.resolvedTitle?.takeIf { isUsableAdText(it) } ?: creative.title,
                resolvedSubtitle = previousState?.resolvedSubtitle?.takeIf { isUsableAdText(it) } ?: creative.subtitle,
                resolvedImageUrl = previousState?.resolvedImageUrl?.takeIf { isUsableAdImageUrl(it) } ?: creative.posterUrl,
                isPreloaded = true,
                isWarming = false,
                lastUpdatedMs = System.currentTimeMillis(),
            )
        }
    }

    internal fun parsePreloadedMetadata(
        html: String,
        finalUrl: String,
        baseCreative: AdCreative,
        nowMs: Long = System.currentTimeMillis(),
        previousState: PreloadedAdState? = null,
    ): PreloadedAdState {
        val safeFinalUrl = finalUrl.trim().takeIf { AdScheduleController.isSafeWebNavigationUrl(it) }
            ?: baseCreative.destinationUrl
        val domain = extractDomain(safeFinalUrl).ifBlank { extractDomain(baseCreative.destinationUrl) }

        val ogTitle = extractMetaContent(html, "og:title")
        val rawTitle = extractHtmlTitleTag(html)
        val cleanTitle = sequenceOf(ogTitle, rawTitle)
            .map { cleanMetadataText(it) }
            .firstOrNull { isUsableAdText(it) }
            ?: previousState?.resolvedTitle?.takeIf { isUsableAdText(it) }
            ?: baseCreative.title

        val ogDesc = extractMetaContent(html, "og:description")
        val metaDesc = extractMetaContent(html, "description")
        val cleanSubtitle = sequenceOf(ogDesc, metaDesc)
            .map { cleanMetadataText(it) }
            .firstOrNull { isUsableAdText(it) }
            ?: previousState?.resolvedSubtitle?.takeIf { isUsableAdText(it) }
            ?: baseCreative.subtitle

        val resolvedImg = extractBestAdImageUrl(html, safeFinalUrl)
            ?: previousState?.resolvedImageUrl?.takeIf { isUsableAdImageUrl(it) }
            ?: baseCreative.posterUrl

        return PreloadedAdState(
            creative = baseCreative,
            resolvedUrl = safeFinalUrl,
            resolvedDomain = domain,
            resolvedTitle = cleanTitle.take(90),
            resolvedSubtitle = cleanSubtitle.take(140),
            resolvedImageUrl = resolvedImg.take(500),
            isPreloaded = true,
            isWarming = false,
            lastUpdatedMs = nowMs,
        )
    }

    internal fun extractBestAdImageUrl(html: String, baseUrl: String): String? {
        if (html.isBlank()) return null
        val candidates = sequenceOf(
            extractMetaContent(html, "og:image:secure_url"),
            extractMetaContent(html, "og:image"),
            extractMetaContent(html, "twitter:image"),
            extractMetaContent(html, "twitter:image:src"),
            extractItempropImage(html),
            extractLinkImageSrc(html),
        ) + extractFirstHtmlImages(html)
        return candidates
            .mapNotNull { raw ->
                val cleaned = raw.trim().replace("&amp;", "&")
                if (cleaned.isBlank()) return@mapNotNull null
                val resolved = if (cleaned.startsWith("//")) {
                    "https:$cleaned"
                } else {
                    resolveRedirectUrl(baseUrl, cleaned) ?: cleaned
                }
                resolved.takeIf { isUsableAdImageUrl(it) }
            }
            .firstOrNull()
    }

    internal fun isUsableAdImageUrl(rawUrl: String): Boolean {
        val clean = rawUrl.trim()
        if (!AdScheduleController.isSafeWebNavigationUrl(clean)) return false
        val lower = clean.lowercase()
        if (lower.startsWith("data:") || lower.contains(".svg") || lower.contains(".ico")) return false
        val blockedTokens = listOf("1x1", "pixel", "spacer", "blank.gif", "favicon", "beacon", "doubleclick.net/pcs", "analytics")
        return blockedTokens.none { it in lower }
    }

    internal fun resolvePreferredLaunchUrl(
        preloaded: PreloadedAdState?,
        fallbackCreative: AdCreative,
    ): String {
        val configuredUrl = fallbackCreative.destinationUrl.trim()
        if (AdScheduleController.isValidConfiguredAdUrl(configuredUrl)) {
            return configuredUrl
        }
        val preloadedUrl = preloaded?.resolvedUrl?.trim().orEmpty()
        return preloadedUrl.takeIf { AdScheduleController.isSafeWebNavigationUrl(it) } ?: configuredUrl
    }

    internal fun resolveAdVariantStyle(
        slotOffset: Int,
        tick: Int,
        creative: AdCreative,
        preloaded: PreloadedAdState?,
    ): AdVariantStyle {
        val variantIdx = (((slotOffset * 3 + tick) % VARIANT_PRESETS.size) + VARIANT_PRESETS.size) % VARIANT_PRESETS.size
        val preset = VARIANT_PRESETS[variantIdx]
        val liveTitle = preloaded?.resolvedTitle
            ?.takeIf { isUsableAdText(it) && it != creative.title }
        val liveSub = preloaded?.resolvedSubtitle
            ?.takeIf { isUsableAdText(it) && it != creative.subtitle }

        return AdVariantStyle(
            badgeLabel = preset.badgeLabel,
            categoryTag = preset.categoryTag,
            headline = liveTitle ?: preset.headline,
            subline = liveSub ?: preset.subline,
            ctaText = preset.ctaText,
            gradientStartHex = preset.gradientStartHex,
            gradientMidHex = preset.gradientMidHex,
            accentHex = preset.accentHex,
        )
    }

    private fun extractDomain(rawUrl: String): String = runCatching {
        URI(rawUrl.trim()).host?.removePrefix("www.").orEmpty().ifBlank { "asiafilm.org" }
    }.getOrDefault("asiafilm.org")

    private fun resolveRedirectUrl(baseUrl: String, target: String): String? {
        val clean = target.trim()
        if (clean.isBlank()) return null
        return runCatching {
            URI(baseUrl).resolve(clean).toString()
        }.getOrNull()
    }

    private fun extractHtmlTitleTag(html: String): String {
        if (html.isBlank()) return ""
        val match = TITLE_REGEX.find(html) ?: return ""
        return match.groupValues.getOrNull(1).orEmpty()
    }

    private fun extractMetaContent(html: String, nameOrProperty: String): String {
        if (html.isBlank()) return ""
        val escaped = Regex.escape(nameOrProperty)
        val regexA = Regex(
            """<meta[^>]+(?:property|name)\s*=\s*["']$escaped["'][^>]+content\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        regexA.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }

        val regexB = Regex(
            """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["']$escaped["']""",
            RegexOption.IGNORE_CASE,
        )
        return regexB.find(html)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun extractItempropImage(html: String): String {
        val regexA = Regex("""<meta[^>]+itemprop\s*=\s*["']image["'][^>]+content\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        regexA.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
        val regexB = Regex("""<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+itemprop\s*=\s*["']image["']""", RegexOption.IGNORE_CASE)
        return regexB.find(html)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun extractLinkImageSrc(html: String): String {
        val regexA = Regex("""<link[^>]+rel\s*=\s*["']image_src["'][^>]+href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        regexA.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
        val regexB = Regex("""<link[^>]+href\s*=\s*["']([^"']+)["'][^>]+rel\s*=\s*["']image_src["']""", RegexOption.IGNORE_CASE)
        return regexB.find(html)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun extractFirstHtmlImages(html: String): Sequence<String> {
        return IMG_SRC_REGEX.findAll(html)
            .mapNotNull { it.groupValues.getOrNull(1)?.takeIf { src -> src.isNotBlank() } }
            .take(8)
    }

    private fun cleanMetadataText(raw: String): String {
        return raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isUsableAdText(text: String): Boolean {
        val clean = text.trim()
        if (clean.length < 4) return false
        if (clean.startsWith("http", ignoreCase = true)) return false
        val lower = clean.lowercase()
        return "just a moment" !in lower &&
            "attention required" !in lower &&
            "cloudflare" !in lower &&
            "about:blank" !in lower &&
            "403 forbidden" !in lower &&
            "404 not found" !in lower
    }

    fun resolvePresetForStep(step: Int): AdVariantStyle {
        val idx = ((step % VARIANT_PRESETS.size) + VARIANT_PRESETS.size) % VARIANT_PRESETS.size
        return VARIANT_PRESETS[idx]
    }

    private val TITLE_REGEX = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val IMG_SRC_REGEX = Regex("""<img[^>]+(?:data-src|data-lazy-src|src)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private val VARIANT_PRESETS = listOf(
        AdVariantStyle(
            badgeLabel = "HOT GAME",
            categoryTag = "Mobile Gaming",
            headline = "Arena Legends & Multiplayer Action",
            subline = "Instant in-app preview • Play trending arcade & esports titles",
            ctaText = "Play Now",
            gradientStartHex = 0xFF102038L,
            gradientMidHex = 0xFF1E4C7AL,
            accentHex = 0xFF3EA6FFL,
        ),
        AdVariantStyle(
            badgeLabel = "MEGA SALE",
            categoryTag = "Shopping Deals",
            headline = "Flash Sale • Up to 70% Off Today",
            subline = "Verified tech gadgets, fashion & everyday mega savings",
            ctaText = "Shop Deals",
            gradientStartHex = 0xFF0E2920L,
            gradientMidHex = 0xFF175C43L,
            accentHex = 0xFF2ECC71L,
        ),
        AdVariantStyle(
            badgeLabel = "MUST-HAVE APP",
            categoryTag = "Top Apps",
            headline = "Pro Creator Studio & Phone Booster",
            subline = "Smart video tools & storage cleaner • Fast in-app offer",
            ctaText = "Get App",
            gradientStartHex = 0xFF2B1636L,
            gradientMidHex = 0xFF56286EL,
            accentHex = 0xFFE07BFFL,
        ),
        AdVariantStyle(
            badgeLabel = "HD STREAM",
            categoryTag = "Entertainment",
            headline = "4K Cinema, Dramas & Live Sports",
            subline = "Stream trending premieres & highlights inside SnackLink",
            ctaText = "Watch Now",
            gradientStartHex = 0xFF2E1E0EL,
            gradientMidHex = 0xFF6B4316L,
            accentHex = 0xFFFFB300L,
        ),
        AdVariantStyle(
            badgeLabel = "TOP REWARD",
            categoryTag = "Partner Rewards",
            headline = "Unlock Daily Cashback & Gift Cards",
            subline = "Pre-warmed verified partner offer • Opens inside app",
            ctaText = "Claim Offer",
            gradientStartHex = 0xFF122334L,
            gradientMidHex = 0xFF1F5468L,
            accentHex = 0xFF26C6DAL,
        ),
        AdVariantStyle(
            badgeLabel = "VIP OFFER",
            categoryTag = "Esports & Fantasy",
            headline = "Racing Champions • Live Tournaments",
            subline = "Join daily leaderboards & special rewards inside app",
            ctaText = "Join Free",
            gradientStartHex = 0xFF2C131BL,
            gradientMidHex = 0xFF682238L,
            accentHex = 0xFFFF5A79L,
        ),
        AdVariantStyle(
            badgeLabel = "MUSIC & DJ",
            categoryTag = "Audio & Beats",
            headline = "Bass Booster & Offline DJ Remix Studio",
            subline = "Download HD mixtapes, ringtones & equalizer pro free",
            ctaText = "Download",
            gradientStartHex = 0xFF1B1638L,
            gradientMidHex = 0xFF3A2D78L,
            accentHex = 0xFF8C9EFFL,
        ),
        AdVariantStyle(
            badgeLabel = "SPEED PRO",
            categoryTag = "Utility & Security",
            headline = "Turbo RAM Cleaner & Battery Optimizer",
            subline = "One-tap speedup & fast app installer • Tap to download",
            ctaText = "Install Now",
            gradientStartHex = 0xFF0E262DL,
            gradientMidHex = 0xFF185160L,
            accentHex = 0xFF4DD0E1L,
        ),
        AdVariantStyle(
            badgeLabel = "CRICKET LIVE",
            categoryTag = "Sports Pass",
            headline = "T20 Live Match Score & Highlights App",
            subline = "Instant ball-by-ball updates, fantasy picks & HD clips",
            ctaText = "Open Offer",
            gradientStartHex = 0xFF0D2818L,
            gradientMidHex = 0xFF1D5E34L,
            accentHex = 0xFF69F0AEL,
        ),
        AdVariantStyle(
            badgeLabel = "TRAVEL DEAL",
            categoryTag = "Flights & Hotels",
            headline = "Weekend Escape • 50% Hotel Cashback",
            subline = "Book verified local & global stays with instant discount",
            ctaText = "View Deal",
            gradientStartHex = 0xFF2D1B0FL,
            gradientMidHex = 0xFF6D3E1DL,
            accentHex = 0xFFFFAB40L,
        ),
        AdVariantStyle(
            badgeLabel = "CLEARANCE",
            categoryTag = "Watches & Fashion",
            headline = "Smartwatch & Sneakers Flash Drop",
            subline = "Limited stock mega markdowns • Cash on delivery ready",
            ctaText = "Shop Now",
            gradientStartHex = 0xFF2B1324L,
            gradientMidHex = 0xFF62214FL,
            accentHex = 0xFFFF80ABL,
        ),
        AdVariantStyle(
            badgeLabel = "FAST PAY",
            categoryTag = "Finance & Bonus",
            headline = "Digital Rewards & Zero-Fee Transfers",
            subline = "Earn bonus points on top partner offers & mobile top-ups",
            ctaText = "Claim Now",
            gradientStartHex = 0xFF142230L,
            gradientMidHex = 0xFF274A6BL,
            accentHex = 0xFF64B5F6L,
        ),
    )
}

package com.example.ads

import java.net.URI

enum class AdCreativeType {
    VIDEO,
    GAME,
    SHOPPING,
    WEB_OFFER,
    APP,
}

data class AdCreative(
    val id: String,
    val type: AdCreativeType,
    val title: String,
    val subtitle: String,
    val advertiserName: String,
    val ctaLabel: String,
    val ratingText: String,
    val destinationUrl: String,
    val videoStreamUrl: String = "",
    val posterUrl: String = "",
    val playPackageId: String? = null,
    val accentColorHex: Long = 0xFF3EA6FFL,
    val categoryLabel: String = "Sponsored",
    val promoBadge: String = "",
)

/**
 * Schedules ONLY the user's 2 Adsterra Direct Links with strict, lag-free IN-APP rules:
 * 1. Videos start playing immediately when opened (zero pre-roll or video-open blocking).
 * 2. Actively playing videos (< 10 min) show in-app ads scaled by video view counts:
 *    - < 100 views: 1 ad during playback (45s)
 *    - 100..9,999 views: up to 2 ads (45s, 150s)
 *    - 10,000..99,999 views: up to 3 ads (35s, 105s, 185s)
 *    - >= 100,000 views: up to 4 ads (30s, 85s, 150s, 220s)
 * 3. Long videos / movies (>= 10 min) fire an early ad and repeat every ~5.5m (scaled by views):
 *    - < 100 views: 45s then every 5.5m (45s, 375s, 705s, ...)
 *    - 100..9,999 views: 45s then every 5m (45s, 345s, 645s, ...)
 *    - 10,000..99,999 views: 40s then every 4m (40s, 280s, 520s, ...)
 *    - >= 100,000 views: 30s then every 3m (30s, 210s, 390s, ...)
 * 4. Feed scrolling & Search results: 1 inline ad card after every 10 videos.
 * 5. Shorts: 1 occasional ad after 10 watched Shorts.
 * 6. Downloads: 1st download has NO ad; 2nd download triggers BOTH ads in-app.
 */
class AdScheduleController(
    private val creatives: List<AdCreative> = DEFAULT_AD_CREATIVES,
    private val adUrls: List<String> = creatives.map { it.destinationUrl },
    private val cooldownMillis: Long = DEFAULT_AD_COOLDOWN_MS,
    private val initialGraceDownloads: Int = 1,
    initialSessionStartMs: Long = System.currentTimeMillis(),
) {
    private val activeCreatives: List<AdCreative> = when {
        creatives.isNotEmpty() -> creatives.filter { isSafeWebNavigationUrl(it.destinationUrl) }
        adUrls.isNotEmpty() -> adUrls
            .filter { isSafeWebNavigationUrl(it) }
            .mapIndexed { idx, url ->
                AdCreative(
                    id = "adsterra_custom_${idx + 1}",
                    type = AdCreativeType.WEB_OFFER,
                    title = "Sponsored Partner ${idx + 1}",
                    subtitle = "Runs inside StreamTube",
                    advertiserName = "Partner Link ${idx + 1}",
                    ctaLabel = "Open Ad",
                    ratingText = "Partner #${idx + 1}",
                    destinationUrl = url.trim(),
                )
            }
        else -> emptyList()
    }

    private var sessionStartMs: Long = initialSessionStartMs
    private var nextIndex: Int = 0
    private var lastShownAtMs: Long = 0L
    private var lastDismissedAtMs: Long = 0L
    private var lastAutoMidRollAtMs: Long = 0L
    private var lastAutoMidRollVideoId: String = ""
    private var downloadCount: Int = 0

    private val triggeredMidRollSlots = HashSet<Pair<String, Int>>()
    private val triggeredLiveTvSlots = HashSet<Pair<String, Int>>()
    private val adShownShortIds = HashSet<String>()
    private val countedCompletedVideoIds = HashSet<String>()
    private var completedVideosSinceLastAd: Int = 0
    private var briefVideosSinceLastAd: Int = 0
    private var lastLiveTvAdAtMs: Long = 0L

    fun onAppOpened(
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): String? = null

    /**
     * Automatically shows the first high-eCPM Adsterra ad on screen after the initial launch settles,
     * requiring zero manual tick/tap prompts from the user.
     */
    fun onAutoSessionAdRequested(
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): String? {
        if (!ADS_ENABLED || !isOnline || isAdCurrentlyVisible || activeCreatives.isEmpty()) return null
        if (lastShownAtMs > 0L) return null
        if ((nowMs - sessionStartMs) < AUTO_SESSION_AD_DELAY_MS) return null
        return consumeAdAndResetWatchCounters(nowMs)
    }

    fun recordCompletedOrOneMinVideo(videoId: String) {
        if (!ADS_ENABLED || videoId.isBlank()) return
        if (countedCompletedVideoIds.add(videoId)) {
            completedVideosSinceLastAd += 1
        }
    }

    fun recordBriefVideoWatched(videoId: String, watchedSeconds: Long = BRIEF_VIDEO_MIN_SECONDS) {
        if (!ADS_ENABLED || videoId.isBlank()) return
        if (watchedSeconds < BRIEF_VIDEO_MIN_SECONDS) return
        if (videoId in countedCompletedVideoIds) return
        briefVideosSinceLastAd += 1
    }

    fun onShortBriefWatched(
        shortId: String,
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
        creatorAdUrl: String? = null,
        allowOwnerFallback: Boolean = true,
    ): String? {
        if (!ADS_ENABLED || !isOnline || isAdCurrentlyVisible) return null
        val safeCreatorUrl = creatorAdUrl?.trim()?.takeIf { isSafeWebNavigationUrl(it) }
        if (safeCreatorUrl != null) {
            if (shortId.isNotBlank() && shortId in adShownShortIds) return null
            if (!passesGraceWindow(nowMs, POST_DISMISS_MIDROLL_GRACE_MS)) return null
            val lastAdAnchor = maxOf(lastAutoMidRollAtMs, lastShownAtMs)
            if (lastAdAnchor > 0L && (nowMs - lastAdAnchor) < INTER_VIDEO_AD_COOLDOWN_MS) return null
            if (shortId.isNotBlank()) {
                adShownShortIds.add(shortId)
            }
            completedVideosSinceLastAd = 0
            briefVideosSinceLastAd = 0
            countedCompletedVideoIds.clear()
            lastShownAtMs = nowMs
            lastAutoMidRollAtMs = nowMs
            lastAutoMidRollVideoId = shortId
            return safeCreatorUrl
        }
        if (!allowOwnerFallback || activeCreatives.isEmpty()) return null
        if (shortId.isNotBlank() && shortId !in adShownShortIds) {
            briefVideosSinceLastAd += 1
        }
        if (briefVideosSinceLastAd < BRIEF_VIDEOS_PER_AD) return null
        if (!passesGraceWindow(nowMs, POST_DISMISS_MIDROLL_GRACE_MS)) return null

        if (shortId.isNotBlank()) {
            adShownShortIds.add(shortId)
        }
        lastAutoMidRollAtMs = nowMs
        lastAutoMidRollVideoId = shortId
        return consumeAdAndResetWatchCounters(nowMs)
    }

    /**
     * Never interrupt video startup with pre-roll ads; users watch smoothly without ads on every video.
     */
    fun onVideoPlayRequested(
        videoId: String = "",
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): String? = null

    /**
     * Early 4-10s ads disabled so videos play smoothly without interruptions.
     */
    fun onVideoEarlyAdRequested(
        videoId: String,
        activeSeconds: Long,
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): String? = null

    /**
     * 30-second ads disabled so videos play smoothly without interruptions.
     */
    fun onVideoThirtySecondAdRequested(
        videoId: String,
        activeSeconds: Long,
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): String? = null

    /**
     * Evaluates whether an in-app ad should trigger during active video playback:
     * - Every actively playing video gets an ad cleanly once its view-scaled slot threshold is reached.
     * - Videos with more views unlock more ad slots / tighter intervals (both regular videos and movies).
     */
    fun onVideoMidRollRequested(
        videoId: String,
        activeSeconds: Long,
        midRollSlotIndex: Int = 0,
        videoDurationSeconds: Long = 240L,
        viewsCount: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
        creatorAdUrl: String? = null,
        allowOwnerFallback: Boolean = true,
    ): String? {
        val safeCreatorUrl = creatorAdUrl?.trim()?.takeIf { isSafeWebNavigationUrl(it) }
        if (!ADS_ENABLED || !isOnline || isAdCurrentlyVisible) return null
        if (safeCreatorUrl == null && (!allowOwnerFallback || activeCreatives.isEmpty())) return null
        if (videoId.isBlank() || midRollSlotIndex < 0) return null

        val requiredSeconds = thresholdSecondsForSlot(
            slotIndex = midRollSlotIndex,
            videoDurationSeconds = videoDurationSeconds,
            viewsCount = viewsCount,
        )
        if (requiredSeconds == Long.MAX_VALUE || activeSeconds < requiredSeconds) return null
        val slotKey = videoId to midRollSlotIndex
        if (slotKey in triggeredMidRollSlots) return null
        if (lastDismissedAtMs > 0L && (nowMs - lastDismissedAtMs) < POST_DISMISS_MIDROLL_GRACE_MS) return null
        if (lastShownAtMs > 0L && (nowMs - lastShownAtMs) < cooldownMillis) return null
        if (lastAutoMidRollAtMs > 0L &&
            lastAutoMidRollVideoId.isNotBlank() &&
            lastAutoMidRollVideoId != videoId &&
            (nowMs - lastAutoMidRollAtMs) < INTER_VIDEO_AD_COOLDOWN_MS
        ) {
            return null
        }

        triggeredMidRollSlots.add(slotKey)
        lastAutoMidRollAtMs = nowMs
        lastAutoMidRollVideoId = videoId
        if (safeCreatorUrl != null) {
            completedVideosSinceLastAd = 0
            briefVideosSinceLastAd = 0
            countedCompletedVideoIds.clear()
            lastShownAtMs = nowMs
            return safeCreatorUrl
        }
        if (!allowOwnerFallback) return null
        return consumeAdAndResetWatchCounters(nowMs)
    }

    /**
     * Schedules the app owner's Adsterra ads on Live TV every 4-5 minutes of active TV watching
     * (first ad at 4m = 240s, then recurring every 4.5m = 270s) without blocking playback.
     */
    fun onLiveTvAdRequested(
        activeWatchSeconds: Long,
        slotIndex: Int = 0,
        sessionKey: String = "live_tv",
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): String? {
        if (!ADS_ENABLED || !isOnline || isAdCurrentlyVisible || activeCreatives.isEmpty()) return null
        if (slotIndex < 0) return null
        val requiredSeconds = thresholdSecondsForLiveTvSlot(slotIndex)
        if (activeWatchSeconds < requiredSeconds) return null
        val cleanSessionKey = sessionKey.trim().ifBlank { "live_tv" }
        val slotKey = cleanSessionKey to slotIndex
        if (slotKey in triggeredLiveTvSlots) return null
        if (!passesGraceWindow(nowMs, POST_DISMISS_MIDROLL_GRACE_MS)) return null
        if (lastLiveTvAdAtMs > 0L && (nowMs - lastLiveTvAdAtMs) < ((LIVE_TV_RECURRING_AD_SECONDS * 1000L) - 30_000L)) {
            return null
        }
        triggeredLiveTvSlots.add(slotKey)
        lastLiveTvAdAtMs = nowMs
        return consumeAdAndResetWatchCounters(nowMs)
    }

    /**
     * Keeps live in-app ads active every 6 minutes during continuous browsing when not in cooldown.
     */
    fun onPeriodicUsageCheck(
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): String? {
        if (!ADS_ENABLED || !isOnline || isAdCurrentlyVisible || activeCreatives.isEmpty()) return null
        val anchorMs = maxOf(lastShownAtMs, lastDismissedAtMs, sessionStartMs)
        if ((nowMs - anchorMs) < PERIODIC_BROWSING_AD_INTERVAL_MS) return null
        if (!passesGraceWindow(nowMs, POST_DISMISS_BROWSING_GRACE_MS)) return null
        return consumeAdAndResetWatchCounters(nowMs)
    }

    /**
     * Download rule:
     * - 1st download (and every odd download if initialGraceDownloads >= 1): returns emptyList() (no ad).
     * - 2nd download (and every even download): returns BOTH configured Adsterra links together in-app.
     */
    fun onDownloadStartedBatch(
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): List<String> {
        if (!ADS_ENABLED || !isOnline || isAdCurrentlyVisible || activeCreatives.isEmpty()) {
            return emptyList()
        }
        downloadCount += 1
        if (initialGraceDownloads > 0 && downloadCount % 2 == 1) {
            return emptyList()
        }
        if (initialGraceDownloads <= 0) {
            return listOf(consumeNextUrl(nowMs))
        }
        val distinctUrls = activeCreatives.map { it.destinationUrl }.distinct()
        val countToShow = distinctUrls.size.coerceAtLeast(1)
        val picked = LinkedHashSet<String>(countToShow)
        var guard = 0
        while (picked.size < countToShow && guard < activeCreatives.size * 2) {
            picked += consumeNextUrl(nowMs)
            guard += 1
        }
        return picked.toList()
    }

    fun onDownloadStarted(
        nowMs: Long = System.currentTimeMillis(),
        isOnline: Boolean = true,
        isAdCurrentlyVisible: Boolean = false,
    ): String? = onDownloadStartedBatch(nowMs, isOnline, isAdCurrentlyVisible).firstOrNull()

    fun notifyAdDismissed(nowMs: Long = System.currentTimeMillis()) {
        lastDismissedAtMs = nowMs
        lastShownAtMs = nowMs
    }

    fun peekNextAdUrl(): String? {
        if (!ADS_ENABLED || activeCreatives.isEmpty()) return null
        return activeCreatives[nextIndex % activeCreatives.size].destinationUrl
    }

    fun peekNextCreative(): AdCreative? {
        if (!ADS_ENABLED || activeCreatives.isEmpty()) return null
        return activeCreatives[nextIndex % activeCreatives.size]
    }

    fun peekCreativeAt(offset: Int): AdCreative? {
        if (!ADS_ENABLED || activeCreatives.isEmpty()) return null
        val size = activeCreatives.size
        val idx = ((nextIndex + offset) % size + size) % size
        return activeCreatives[idx]
    }

    fun feedCreativeForSlot(slotIndex: Int, tick: Int = 0): AdCreative? {
        if (!ADS_ENABLED || activeCreatives.isEmpty()) return null
        val size = activeCreatives.size
        val idx = (((slotIndex + tick) % size) + size) % size
        return activeCreatives[idx]
    }

    fun resolveCreativeForUrl(
        rawUrl: String,
        creatorTitle: String = "",
        creatorName: String = "",
    ): AdCreative? {
        if (!ADS_ENABLED) return null
        val clean = rawUrl.trim()
        if (!isSafeWebNavigationUrl(clean)) return null
        return activeCreatives.firstOrNull { it.destinationUrl == clean }
            ?: if (creatorTitle.isNotBlank() || creatorName.isNotBlank()) {
                buildCreatorAdCreative(clean, creatorTitle, creatorName)
            } else {
                activeCreatives.firstOrNull()
            }
    }

    fun markAdOpenedManually(nowMs: Long = System.currentTimeMillis()) {
        if (activeCreatives.isEmpty()) return
        lastShownAtMs = nowMs
        lastDismissedAtMs = nowMs
        lastAutoMidRollAtMs = nowMs
        nextIndex = (nextIndex + 1) % activeCreatives.size
    }

    private fun passesGraceWindow(nowMs: Long, minDismissGraceMs: Long): Boolean {
        if (lastDismissedAtMs > 0L && (nowMs - lastDismissedAtMs) < minDismissGraceMs) return false
        if (lastShownAtMs > 0L && (nowMs - lastShownAtMs) < cooldownMillis) return false
        return true
    }

    private fun consumeAdAndResetWatchCounters(nowMs: Long): String {
        completedVideosSinceLastAd = 0
        briefVideosSinceLastAd = 0
        countedCompletedVideoIds.clear()
        return consumeNextUrl(nowMs)
    }

    private fun consumeNextUrl(nowMs: Long): String {
        val chosen = activeCreatives[nextIndex % activeCreatives.size]
        nextIndex = (nextIndex + 1) % activeCreatives.size
        lastShownAtMs = nowMs
        return chosen.destinationUrl
    }

    companion object {
        const val ADS_ENABLED: Boolean = true
        const val FOREVER_ADS_ENABLED: Boolean = true
        const val INLINE_SCROLL_AD_INTERVAL: Int = 10
        const val SEARCH_RESULTS_AD_INTERVAL: Int = 10
        const val AD_ROTATION_TICK_MS: Long = 10_000L
        const val DEFAULT_AD_COOLDOWN_MS: Long = 1_500L
        const val INTER_VIDEO_AD_COOLDOWN_MS: Long = 5L * 60L * 1000L
        const val PERIODIC_BROWSING_AD_INTERVAL_MS: Long = 6L * 60L * 1000L
        const val POST_DISMISS_MIDROLL_GRACE_MS: Long = 1_500L
        const val POST_DISMISS_BROWSING_GRACE_MS: Long = 15L * 1000L
        const val AUTO_SESSION_AD_DELAY_MS: Long = 6_000L

        const val FIRST_VIDEO_AD_SECONDS: Long = 10L
        const val LONG_MOVIE_MIN_SECONDS: Long = 10L * 60L
        const val MOVIE_RECURRING_AD_INTERVAL_SECONDS: Long = 360L
        const val HIGH_VIEWS_AD_THRESHOLD: Long = 100L
        const val MID_HIGH_VIEWS_AD_THRESHOLD: Long = 10_000L
        const val VIRAL_VIEWS_AD_THRESHOLD: Long = 100_000L
        const val REGULAR_LOW_VIEWS_VIDEO_INTERVAL: Int = 1
        val MIDROLL_THRESHOLDS_SECONDS: List<Long> = listOf(
            FIRST_VIDEO_AD_SECONDS,
            345L,
            FIRST_VIDEO_AD_SECONDS + MOVIE_RECURRING_AD_INTERVAL_SECONDS,
        )

        fun maxAdsForRegularVideo(viewsCount: Long): Int = when {
            viewsCount >= VIRAL_VIEWS_AD_THRESHOLD -> 2
            viewsCount >= MID_HIGH_VIEWS_AD_THRESHOLD -> 2
            viewsCount >= HIGH_VIEWS_AD_THRESHOLD -> 2
            else -> 1
        }

        fun thresholdSecondsForSlot(
            slotIndex: Int,
            videoDurationSeconds: Long = 240L,
            viewsCount: Long = 0L,
        ): Long {
            val safeSlot = slotIndex.coerceAtLeast(0)
            if (videoDurationSeconds >= LONG_MOVIE_MIN_SECONDS) {
                // Always show the first ad cleanly at 45s, then space recurring ads ~6 minutes apart
                return FIRST_VIDEO_AD_SECONDS + safeSlot * MOVIE_RECURRING_AD_INTERVAL_SECONDS
            }
            val slots: List<Long> = when {
                viewsCount >= HIGH_VIEWS_AD_THRESHOLD -> listOf(FIRST_VIDEO_AD_SECONDS, 345L)
                else -> listOf(FIRST_VIDEO_AD_SECONDS)
            }
            return slots.getOrElse(safeSlot) { Long.MAX_VALUE }
        }

        const val INITIAL_MIDROLL_SECONDS: Long = FIRST_VIDEO_AD_SECONDS
        const val PERIODIC_MIDROLL_SECONDS: Long = MOVIE_RECURRING_AD_INTERVAL_SECONDS
        const val LIVE_TV_FIRST_AD_SECONDS: Long = 240L
        const val LIVE_TV_RECURRING_AD_SECONDS: Long = 270L
        const val ONE_MINUTE_VIDEO_SECONDS: Long = 60L
        const val BRIEF_VIDEO_MIN_SECONDS: Long = 3L
        const val BRIEF_VIDEOS_PER_AD: Int = 10
        const val FULLSCREEN_AD_COUNTDOWN_SECONDS: Int = 5

        fun canCutVideoAd(remainingCountdownSeconds: Int): Boolean =
            remainingCountdownSeconds <= 0

        fun thresholdSecondsForLiveTvSlot(slotIndex: Int): Long {
            val safeSlot = slotIndex.coerceAtLeast(0)
            return LIVE_TV_FIRST_AD_SECONDS + safeSlot * LIVE_TV_RECURRING_AD_SECONDS
        }

        const val ADSTERRA_DIRECT_LINK_1: String =
            "https://asiafilm.org/4/2639e89bc973484b1c3a7409923d22cb"
        const val ADSTERRA_DIRECT_LINK_2: String =
            "https://asiafilm.org/4/d7269e989bcec4887a5811982585dc88"

        val DEFAULT_AD_CREATIVES: List<AdCreative> = listOf(
            AdCreative(
                id = "adsterra_gaming_1",
                type = AdCreativeType.GAME,
                title = "Arena Legends & Action Games",
                subtitle = "Play top multiplayer games • Smooth in-app preview",
                advertiserName = "Gaming Hub",
                ctaLabel = "Play Now",
                ratingText = "4.9★ Game",
                destinationUrl = ADSTERRA_DIRECT_LINK_1,
                accentColorHex = 0xFF3EA6FFL,
                categoryLabel = "Top Game",
                promoBadge = "HOT GAME",
            ),
            AdCreative(
                id = "adsterra_shopping_2",
                type = AdCreativeType.SHOPPING,
                title = "Flash Deals & Tech Mega Sale",
                subtitle = "Save up to 70% on gadgets & fashion • Verified link",
                advertiserName = "Global Store",
                ctaLabel = "Shop Deals",
                ratingText = "Mega Sale",
                destinationUrl = ADSTERRA_DIRECT_LINK_2,
                accentColorHex = 0xFF2ECC71L,
                categoryLabel = "Shopping",
                promoBadge = "MEGA SALE",
            ),
            AdCreative(
                id = "adsterra_apps_3",
                type = AdCreativeType.APP,
                title = "Pro Creator Studio & Booster App",
                subtitle = "Fast video editor & storage optimizer • Free trial",
                advertiserName = "App Studio",
                ctaLabel = "Get App",
                ratingText = "4.8★ App",
                destinationUrl = ADSTERRA_DIRECT_LINK_1,
                accentColorHex = 0xFFE07BFFL,
                categoryLabel = "Top App",
                promoBadge = "MUST-HAVE APP",
            ),
            AdCreative(
                id = "adsterra_video_4",
                type = AdCreativeType.VIDEO,
                title = "4K Movie & Live Sports Pass",
                subtitle = "Watch trending premieres & live highlights inside app",
                advertiserName = "Stream Plus",
                ctaLabel = "Watch Now",
                ratingText = "4K HD",
                destinationUrl = ADSTERRA_DIRECT_LINK_2,
                accentColorHex = 0xFFFFB300L,
                categoryLabel = "Streaming",
                promoBadge = "HD STREAM",
            ),
            AdCreative(
                id = "adsterra_rewards_5",
                type = AdCreativeType.WEB_OFFER,
                title = "Partner Rewards & Bonus Offers",
                subtitle = "Explore verified partner rewards without leaving app",
                advertiserName = "Rewards Club",
                ctaLabel = "Claim Offer",
                ratingText = "Bonus",
                destinationUrl = ADSTERRA_DIRECT_LINK_1,
                accentColorHex = 0xFF26C6DAL,
                categoryLabel = "Rewards",
                promoBadge = "TOP REWARD",
            ),
            AdCreative(
                id = "adsterra_vip_6",
                type = AdCreativeType.GAME,
                title = "Racing Champions & Fantasy League",
                subtitle = "Compete in daily tournaments • Instant in-app preview",
                advertiserName = "Esports Live",
                ctaLabel = "Join Free",
                ratingText = "Esports",
                destinationUrl = ADSTERRA_DIRECT_LINK_2,
                accentColorHex = 0xFFFF5A79L,
                categoryLabel = "Esports Game",
                promoBadge = "VIP OFFER",
            ),
        )

        val DEFAULT_AD_URLS: List<String> = DEFAULT_AD_CREATIVES.map { it.destinationUrl }.distinct()

        private val ALLOWED_CONFIGURED_AD_URLS: Set<String> = setOf(
            ADSTERRA_DIRECT_LINK_1,
            ADSTERRA_DIRECT_LINK_2,
        )

        fun isValidConfiguredAdUrl(rawUrl: String): Boolean {
            val clean = rawUrl.trim()
            return clean in ALLOWED_CONFIGURED_AD_URLS && isSafeWebNavigationUrl(clean)
        }

        fun isSafeWebNavigationUrl(rawUrl: String): Boolean {
            return runCatching {
                val uri = URI(rawUrl.trim())
                val scheme = uri.scheme?.lowercase().orEmpty()
                (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
            }.getOrDefault(false)
        }

        fun buildCreatorAdCreative(
            creatorAdUrl: String,
            creatorAdTitle: String = "",
            creatorName: String = "Creator",
        ): AdCreative? {
            val cleanUrl = creatorAdUrl.trim()
            if (!isSafeWebNavigationUrl(cleanUrl)) return null
            val safeCreator = creatorName.trim().ifBlank { "Creator" }
            val resolvedTitle = creatorAdTitle.trim().ifBlank { "$safeCreator Sponsor Link" }
            return AdCreative(
                id = "creator_ad_${cleanUrl.hashCode()}",
                type = AdCreativeType.WEB_OFFER,
                title = resolvedTitle,
                subtitle = "Attached to $safeCreator's submitted video/link",
                advertiserName = safeCreator,
                ctaLabel = "Open Sponsor",
                ratingText = "Creator Ad",
                destinationUrl = cleanUrl,
                accentColorHex = 0xFF2ECC71L,
                categoryLabel = "Creator Sponsor",
                promoBadge = "CREATOR AD",
            )
        }
    }
}

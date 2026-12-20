package com.example.data.tv

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.data.model.SocialMediaLinkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

enum class ChannelStreamHealth {
    UNKNOWN,
    CHECKING,
    LIVE,
    OFFLINE,
}

@Immutable
data class TvStreamProbeResult(
    val channelId: String,
    val health: ChannelStreamHealth,
    val workingUrlSlot: Int = 0,
)

enum class TvRegionFilter(val label: String) {
    ALL("All"),
    WORKING_ONLY("Working Only"),
    PAKISTAN("Pakistan"),
    INDIA("India"),
    USA("USA"),
    DRAMAS("Dramas"),
    MOVIES("Movies"),
    NEWS("News"),
    ENTERTAINMENT("Entertainment"),
    SPORTS("Sports"),
    RELIGIOUS("Religious"),
    MUSIC("Music"),
    KIDS("Kids"),
    CUSTOM_LINKS("Saved Links"),
}

enum class TvCountry(val displayName: String, val shortCode: String, val badgeHex: Long) {
    PAKISTAN("Pakistan", "PK", 0xFF0A6E3D),
    INDIA("India", "IN", 0xFFE66B00),
    USA("USA", "US", 0xFF1E56A0),
}

@Immutable
data class TvChannelItem(
    val id: String,
    val name: String,
    val shortTag: String,
    val country: TvCountry,
    val category: String,
    val language: String,
    val primaryStreamUrl: String,
    val fallbackStreamUrl: String,
    val logoUrl: String = "",
    val httpUserAgent: String = "",
    val httpReferer: String = "",
    val isFreeDataFriendly: Boolean = false,
    val isIptvPlaylist: Boolean = false,
    val isCustomLink: Boolean = false,
    val isGeoOrScheduleLimited: Boolean = false,
    val accentHex: Long,
) {
    val dualCallUrls: List<String>
        get() = listOf(primaryStreamUrl, fallbackStreamUrl)
            .map { it.trim() }
            .filter { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            .distinct()
}

object TvChannelCatalog {

    const val PAKISTAN_IPTV_PLAYLIST_URL: String =
        "https://iptv-org.github.io/iptv/countries/pk.m3u"

    const val INDIA_IPTV_PLAYLIST_URL: String =
        "https://iptv-org.github.io/iptv/countries/in.m3u"

    const val USA_IPTV_PLAYLIST_URL: String =
        "https://iptv-org.github.io/iptv/countries/us.m3u"

    const val GLOBAL_NEWS_IPTV_PLAYLIST_URL: String =
        "https://iptv-org.github.io/iptv/categories/news.m3u"

    const val FREE_TV_PLAYLIST_URL: String =
        "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"

    private const val CACHE_FILE_NAME: String = "pk_iptv_cache.m3u"
    private const val IN_CACHE_FILE_NAME: String = "in_iptv_cache.m3u"
    private const val US_CACHE_FILE_NAME: String = "us_iptv_cache.m3u"
    private const val GLOBAL_NEWS_CACHE_FILE_NAME: String = "global_news_iptv_cache.m3u"
    private const val FETCH_TIMEOUT_MS: Int = 12_000
    private const val STREAM_PROBE_TIMEOUT_MS: Int = 4_500
    private const val MAX_M3U_DOWNLOAD_BYTES: Int = 2 * 1024 * 1024

    private val MATCH_PARENS_REGEX = Regex("\\([^)]*\\)")
    private val MATCH_BRACKETS_REGEX = Regex("\\[[^]]*]")
    private val MATCH_QUALIFIERS_REGEX = Regex("\\b(hd|sd|fhd|uhd|4k|1080p|720p|576p|480p|360p|240p|live|tv|india|pakistan|usa|uk)\\b")
    private val MATCH_NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val M3U_PARENS_REGEX = Regex("\\s*\\([^)]*\\)")
    private val M3U_QUALIFIERS_REGEX = Regex("\\s+(hd|sd|uhd|4k|720p|1080p|576p|480p|360p)$", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val CLEAN_TAGS_REGEX = Regex("\\s*\\[(?:Geo-blocked|Not 24/7)[^]]*]", RegexOption.IGNORE_CASE)
    private val ATTR_REGEX_MAP = mapOf(
        "tvg-id" to Regex("""tvg-id\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE),
        "tvg-logo" to Regex("""tvg-logo\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE),
        "group-title" to Regex("""group-title\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE),
        "user-agent" to Regex("""user-agent\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE),
    )

    private val CATEGORY_PALETTE: List<Long> = listOf(
        0xFF0D8A4E,
        0xFFE50914,
        0xFF1E6BF1,
        0xFFE66B00,
        0xFF8E24AA,
        0xFF00897B,
        0xFFD81B60,
    )

    val CHANNELS: List<TvChannelItem> = emptyList()

    private fun indianChannel(
        id: String,
        name: String,
        shortTag: String,
        category: String,
        url: String,
        accentHex: Long,
    ): TvChannelItem = TvChannelItem(
        id = id,
        name = name,
        shortTag = shortTag,
        country = TvCountry.INDIA,
        category = category,
        language = "India • Hindi",
        primaryStreamUrl = url,
        fallbackStreamUrl = url,
        logoUrl = "",
        isFreeDataFriendly = true,
        isIptvPlaylist = false,
        isCustomLink = false,
        accentHex = accentHex,
    )

    val INDIAN_FEATURED_CHANNELS: List<TvChannelItem> = emptyList()

    val FEATURED_PAKISTAN_CHANNELS: List<TvChannelItem> = emptyList()

    val FEATURED_USA_CHANNELS: List<TvChannelItem> = emptyList()

    val ALL_CURATED_FEATURED_CHANNELS: List<TvChannelItem> = emptyList()

    private val VERIFIED_DIRECT_HLS_MAP: Map<String, Pair<String, String>> = emptyMap()

    private fun upgradeWithVerifiedDirectHls(channel: TvChannelItem): TvChannelItem = channel

    fun initialPlayableFeaturedChannels(): List<TvChannelItem> = emptyList()

    private val KNOWN_WEB_PORTAL_HOSTS = listOf(
        "arydigital.tv",
        "hum.tv",
        "geo.tv",
        "hotstar.com",
        "sonyliv.com",
        "zee5.com",
        "jiotv.com",
        "mhone.in",
        "songdew.com",
        "dangaltv.in",
        "shemaroome.com",
        "b4umovies.in",
        "goldmines.co.in",
        "abcnews.go.com",
        "cbsnews.com",
        "nbcnews.com",
        "pluto.tv",
    )

    private val DRM_LOGIN_LOCKED_PORTAL_HOSTS = listOf(
        "hotstar.com",
        "sonyliv.com",
        "zee5.com",
        "jiotv.com",
    )

    fun isDirectMediaStreamUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
        return lower.contains(".m3u8") ||
            lower.contains(".mpd") ||
            lower.contains(".mp4") ||
            lower.contains(".ts?") ||
            lower.endsWith(".ts") ||
            lower.contains("/hls/") ||
            lower.contains("chunklist") ||
            lower.contains("playlist.m3u") ||
            lower.contains("/live/")
    }

    fun isKnownWebPortalUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
        if (isDirectMediaStreamUrl(lower)) return false
        return KNOWN_WEB_PORTAL_HOSTS.any { host -> lower.contains(host) }
    }

    fun isKnownDrmOrLoginLockedPortal(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
        if (isDirectMediaStreamUrl(lower)) return false
        return DRM_LOGIN_LOCKED_PORTAL_HOSTS.any { host -> lower.contains(host) }
    }

    fun pruneBrokenNonCustomChannels(
        channels: List<TvChannelItem>,
        healthMap: Map<String, ChannelStreamHealth>,
    ): List<TvChannelItem> {
        if (channels.isEmpty() || healthMap.isEmpty()) return channels
        return channels.filter { ch ->
            ch.isCustomLink || (healthMap[ch.id] ?: ChannelStreamHealth.UNKNOWN) != ChannelStreamHealth.OFFLINE
        }
    }

    fun pruneChannels(
        channels: List<TvChannelItem>,
        healthMap: Map<String, ChannelStreamHealth>,
        deletedIds: Set<String> = emptySet(),
    ): List<TvChannelItem> {
        if (channels.isEmpty()) return channels
        if (healthMap.isEmpty() && deletedIds.isEmpty()) return channels
        return channels.filter { ch ->
            ch.id !in deletedIds &&
                (ch.isCustomLink || (healthMap[ch.id] ?: ChannelStreamHealth.UNKNOWN) != ChannelStreamHealth.OFFLINE)
        }
    }

    fun shouldUseExoPlayerForUrl(channel: TvChannelItem, streamUrl: String): Boolean {
        val clean = streamUrl.trim()
        if (clean.isBlank()) return false
        if (isDirectMediaStreamUrl(clean)) return true
        if (channel.isIptvPlaylist && !isKnownWebPortalUrl(clean)) return true
        return false
    }

    fun isYouTubeHostUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("youtube.com") ||
            lower.contains("youtu.be") ||
            lower.contains("youtube-nocookie.com")
    }

    fun sortChannelsByHealth(
        channels: List<TvChannelItem>,
        healthMap: Map<String, ChannelStreamHealth>,
    ): List<TvChannelItem> {
        if (channels.size <= 1) return channels
        return channels.sortedWith(
            compareBy<TvChannelItem>(
                { ch ->
                    when (healthMap[ch.id] ?: ChannelStreamHealth.UNKNOWN) {
                        ChannelStreamHealth.LIVE -> 0
                        ChannelStreamHealth.CHECKING -> 1
                        ChannelStreamHealth.UNKNOWN -> 2
                        ChannelStreamHealth.OFFLINE -> 3
                    }
                },
                { ch ->
                    // Prioritize direct ExoPlayer (.m3u8/.mp4/IPTV) streams ahead of login-walled web portals
                    if (shouldUseExoPlayerForUrl(ch, ch.primaryStreamUrl)) 0 else 1
                },
                { ch ->
                    if (!ch.isGeoOrScheduleLimited) 0 else 1
                },
            )
        )
    }

    /**
     * Picks the best working fallback channel when the currently selected stream fails
     * both Call 1 and Call 2, avoiding channels that just failed in this session.
     */
    fun findNextFailoverChannel(
        currentChannelId: String,
        allChannels: List<TvChannelItem>,
        healthMap: Map<String, ChannelStreamHealth>,
        recentlyFailedIds: Set<String> = emptySet(),
    ): TvChannelItem? {
        val candidates = allChannels.filter { ch ->
            ch.id != currentChannelId && ch.id !in recentlyFailedIds
        }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { ch ->
            (healthMap[ch.id] == ChannelStreamHealth.LIVE) && shouldUseExoPlayerForUrl(ch, ch.primaryStreamUrl)
        } ?: candidates.firstOrNull { ch ->
            healthMap[ch.id] == ChannelStreamHealth.LIVE
        } ?: candidates.firstOrNull { ch ->
            (healthMap[ch.id] ?: ChannelStreamHealth.UNKNOWN) != ChannelStreamHealth.OFFLINE &&
                shouldUseExoPlayerForUrl(ch, ch.primaryStreamUrl)
        } ?: candidates.firstOrNull { ch ->
            (healthMap[ch.id] ?: ChannelStreamHealth.UNKNOWN) != ChannelStreamHealth.OFFLINE
        }
    }

    suspend fun probeAllChannelStreams(
        channels: List<TvChannelItem>,
        maxConcurrent: Int = 10,
        onBatchUpdate: (Map<String, ChannelStreamHealth>, Map<String, Int>) -> Unit = { _, _ -> },
    ): List<TvStreamProbeResult> = withContext(Dispatchers.IO) {
        if (channels.isEmpty()) return@withContext emptyList()
        val semaphore = Semaphore(maxConcurrent.coerceIn(1, 16))
        val healthLock = Any()
        val healthSnapshot = HashMap<String, ChannelStreamHealth>(channels.size)
        val slotSnapshot = HashMap<String, Int>(channels.size)
        val emitInterval = maxOf(25, channels.size / 2)
        var lastEmittedSize = 0

        val results = coroutineScope {
            channels.map { channel ->
                async {
                    semaphore.withPermit {
                        val res = probeChannelStream(channel)
                        var batchHealth: Map<String, ChannelStreamHealth>? = null
                        var batchSlots: Map<String, Int>? = null
                        synchronized(healthLock) {
                            healthSnapshot[res.channelId] = res.health
                            slotSnapshot[res.channelId] = res.workingUrlSlot
                            val currentSize = healthSnapshot.size
                            if (currentSize - lastEmittedSize >= emitInterval || currentSize == channels.size) {
                                lastEmittedSize = currentSize
                                batchHealth = healthSnapshot.toMap()
                                batchSlots = slotSnapshot.toMap()
                            }
                        }
                        val bh = batchHealth
                        val bs = batchSlots
                        if (bh != null && bs != null) {
                            onBatchUpdate(bh, bs)
                        }
                        res
                    }
                }
            }.awaitAll()
        }
        if (lastEmittedSize < healthSnapshot.size) {
            onBatchUpdate(healthSnapshot.toMap(), slotSnapshot.toMap())
        }
        results
    }

    suspend fun probeChannelStream(channel: TvChannelItem): TvStreamProbeResult = withContext(Dispatchers.IO) {
        val urls = listOf(channel.primaryStreamUrl.trim(), channel.fallbackStreamUrl.trim())
            .filter { it.startsWith("https://", true) || it.startsWith("http://", true) }
        if (urls.isEmpty()) {
            return@withContext TvStreamProbeResult(
                channelId = channel.id,
                health = ChannelStreamHealth.OFFLINE,
                workingUrlSlot = 0,
            )
        }
        urls.forEachIndexed { idx, candidateUrl ->
            if (!channel.isCustomLink && isKnownDrmOrLoginLockedPortal(candidateUrl)) {
                return@forEachIndexed
            }
            val allowPortal = isKnownWebPortalUrl(candidateUrl) || (!channel.isIptvPlaylist && !isDirectMediaStreamUrl(candidateUrl))
            if (isUrlStreamReachableAndPlayable(candidateUrl, channel.httpUserAgent, channel.httpReferer, allowWebPortal = allowPortal)) {
                return@withContext TvStreamProbeResult(
                    channelId = channel.id,
                    health = ChannelStreamHealth.LIVE,
                    workingUrlSlot = idx.coerceAtMost(1),
                )
            }
        }
        TvStreamProbeResult(
            channelId = channel.id,
            health = ChannelStreamHealth.OFFLINE,
            workingUrlSlot = 0,
        )
    }

    private fun isUrlStreamReachableAndPlayable(
        startUrl: String,
        userAgent: String,
        referer: String,
        allowWebPortal: Boolean = false,
    ): Boolean {
        return runCatching {
            var current = startUrl.trim()
            var hops = 0
            var useRangeHeader = true
            while (hops < 4) {
                val isPlaylistProbe = current.contains(".m3u8", true) || current.contains(".m3u", true)
                val sentRange = useRangeHeader && !allowWebPortal && !isPlaylistProbe
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = STREAM_PROBE_TIMEOUT_MS
                    readTimeout = STREAM_PROBE_TIMEOUT_MS
                    requestMethod = "GET"
                    useCaches = false
                    setRequestProperty(
                        "User-Agent",
                        userAgent.trim().ifBlank { "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36" },
                    )
                    if (referer.isNotBlank()) {
                        setRequestProperty("Referer", referer.trim())
                    }
                    setRequestProperty("Accept", "*/*")
                    if (sentRange) {
                        setRequestProperty("Range", "bytes=0-2047")
                    }
                }
                try {
                    val code = conn.responseCode
                    if (sentRange && (code == 403 || code == 405 || code == 416)) {
                        useRangeHeader = false
                        continue
                    }
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                        val resolved = resolveRedirectUrl(current, loc)
                        if (resolved != null) {
                            current = resolved
                            hops += 1
                            continue
                        }
                        return@runCatching false
                    }
                    if (allowWebPortal && code in 200..299) {
                        if (isKnownDrmOrLoginLockedPortal(current)) {
                            return@runCatching false
                        }
                        val peekBuf = ByteArray(2048)
                        val peekRead = runCatching { conn.inputStream?.use { it.read(peekBuf) } ?: 0 }.getOrDefault(0)
                        if (peekRead <= 0) return@runCatching false
                        val bodySnippet = String(peekBuf, 0, peekRead, Charsets.UTF_8).lowercase()
                        val hasBlockedPage = "access denied" in bodySnippet ||
                            "attention required" in bodySnippet ||
                            "just a moment" in bodySnippet ||
                            "403 forbidden" in bodySnippet ||
                            "404 not found" in bodySnippet ||
                            "not available in your region" in bodySnippet ||
                            "sign in" in bodySnippet ||
                            "log in" in bodySnippet ||
                            "login to watch" in bodySnippet ||
                            "subscribe to watch" in bodySnippet ||
                            "membership" in bodySnippet ||
                            "upgrade to premium" in bodySnippet ||
                            "channel offline" in bodySnippet ||
                            "stream unavailable" in bodySnippet ||
                            "stream offline" in bodySnippet ||
                            "page not found" in bodySnippet
                        val hasVideoCues = "<video" in bodySnippet ||
                            ".m3u8" in bodySnippet ||
                            "application/vnd.apple.mpegurl" in bodySnippet ||
                            "jwplayer" in bodySnippet ||
                            "hls" in bodySnippet
                        if (hasBlockedPage && !hasVideoCues) return@runCatching false
                        return@runCatching true
                    }
                    if (code !in 200..299 && code != 416) {
                        return@runCatching false
                    }
                    val contentType = conn.contentType?.lowercase().orEmpty()
                    if ("text/html" in contentType) {
                        return@runCatching allowWebPortal && !isKnownDrmOrLoginLockedPortal(current)
                    }
                    val buffer = ByteArray(1024)
                    val readCount = runCatching { conn.inputStream?.use { it.read(buffer) } ?: 0 }.getOrDefault(0)
                    if (readCount <= 0) {
                        if (sentRange) {
                            useRangeHeader = false
                            continue
                        }
                        return@runCatching ("mpegurl" in contentType || "video/" in contentType || "octet-stream" in contentType)
                    }
                    // MPEG-TS sync byte (0x47)
                    if (buffer[0] == 0x47.toByte()) return@runCatching true
                    val sampleText = String(buffer, 0, readCount, Charsets.UTF_8).trim().lowercase()
                    if (sampleText.startsWith("<!doctype") || sampleText.startsWith("<html") || "<html" in sampleText) {
                        return@runCatching allowWebPortal
                    }
                    if (isPlaylistProbe) {
                        return@runCatching sampleText.contains("#extm3u") ||
                            sampleText.contains("#ext-x") ||
                            "mpegurl" in contentType
                    }
                    if (sampleText.contains("#extm3u") || sampleText.contains("#ext-x") || "mpegurl" in contentType || "video/" in contentType) {
                        return@runCatching true
                    }
                    return@runCatching true
                } finally {
                    runCatching { conn.disconnect() }
                }
            }
            false
        }.getOrDefault(false)
    }

    fun filterChannels(
        regionFilter: TvRegionFilter,
        query: String = "",
        playlistChannels: List<TvChannelItem> = CHANNELS,
        customChannels: List<TvChannelItem> = emptyList(),
        channelHealthMap: Map<String, ChannelStreamHealth> = emptyMap(),
        deletedChannelIds: Set<String> = emptySet(),
    ): List<TvChannelItem> {
        val cleanQuery = query.trim().lowercase()
        val combined = if (regionFilter == TvRegionFilter.CUSTOM_LINKS) {
            customChannels.distinctBy { it.id }.filterNot { it.id in deletedChannelIds }
        } else {
            pruneChannels(
                channels = deduplicateDisplayChannels(customChannels + playlistChannels + CHANNELS),
                healthMap = channelHealthMap,
                deletedIds = deletedChannelIds,
            )
        }
        val filtered = combined.filter { ch ->
            val matchesFilter = when (regionFilter) {
                TvRegionFilter.ALL -> true
                TvRegionFilter.WORKING_ONLY -> (channelHealthMap[ch.id] ?: ChannelStreamHealth.UNKNOWN) == ChannelStreamHealth.LIVE
                TvRegionFilter.PAKISTAN -> ch.country == TvCountry.PAKISTAN
                TvRegionFilter.INDIA -> ch.country == TvCountry.INDIA
                TvRegionFilter.USA -> ch.country == TvCountry.USA
                TvRegionFilter.DRAMAS -> ch.category.contains("Drama", ignoreCase = true) ||
                    ch.category.contains("Series", ignoreCase = true)
                TvRegionFilter.MOVIES -> ch.category.contains("Movie", ignoreCase = true) ||
                    ch.category.contains("Cinema", ignoreCase = true)
                TvRegionFilter.NEWS -> ch.category.contains("News", ignoreCase = true)
                TvRegionFilter.ENTERTAINMENT -> ch.category.contains("Entertainment", ignoreCase = true) ||
                    ch.category.contains("General", ignoreCase = true) ||
                    ch.category.contains("Drama", ignoreCase = true) ||
                    ch.category.contains("Movie", ignoreCase = true)
                TvRegionFilter.SPORTS -> ch.category.contains("Sport", ignoreCase = true)
                TvRegionFilter.RELIGIOUS -> ch.category.contains("Relig", ignoreCase = true) ||
                    ch.category.contains("Islam", ignoreCase = true)
                TvRegionFilter.MUSIC -> ch.category.contains("Music", ignoreCase = true)
                TvRegionFilter.KIDS -> ch.category.contains("Kid", ignoreCase = true) ||
                    ch.category.contains("Anim", ignoreCase = true)
                TvRegionFilter.CUSTOM_LINKS -> ch.isCustomLink
            }
            val matchesQuery = cleanQuery.isBlank() ||
                ch.name.lowercase().contains(cleanQuery) ||
                ch.country.displayName.lowercase().contains(cleanQuery) ||
                ch.category.lowercase().contains(cleanQuery) ||
                ch.language.lowercase().contains(cleanQuery) ||
                ch.shortTag.lowercase().contains(cleanQuery)
            matchesFilter && matchesQuery
        }
        return sortChannelsByHealth(filtered, channelHealthMap)
    }

    internal fun deduplicateDisplayChannels(channels: List<TvChannelItem>): List<TvChannelItem> {
        if (channels.size <= 1) return channels
        val outByKey = LinkedHashMap<String, TvChannelItem>(channels.size)
        for (ch in channels.distinctBy { it.id }) {
            val normName = normalizeChannelMatchKey(ch.name)
            val dedupKey = if (normName.isNotBlank()) "${ch.country.name}:$normName" else ch.id
            val existing = outByKey[dedupKey]
            if (existing == null) {
                outByKey[dedupKey] = ch
            } else if (!ch.isCustomLink && !existing.isCustomLink) {
                val existingExo = shouldUseExoPlayerForUrl(existing, existing.primaryStreamUrl)
                val newExo = shouldUseExoPlayerForUrl(ch, ch.primaryStreamUrl)
                val winner = when {
                    !existingExo && newExo -> ch.copy(
                        fallbackStreamUrl = ch.fallbackStreamUrl.ifBlank { existing.primaryStreamUrl },
                        logoUrl = ch.logoUrl.ifBlank { existing.logoUrl },
                    )
                    existing.fallbackStreamUrl.isBlank() || existing.fallbackStreamUrl == existing.primaryStreamUrl ->
                        existing.copy(
                            fallbackStreamUrl = ch.primaryStreamUrl.ifBlank { existing.fallbackStreamUrl },
                            logoUrl = existing.logoUrl.ifBlank { ch.logoUrl },
                        )
                    else -> existing
                }
                outByKey[dedupKey] = winner
            }
        }
        return outByKey.values.toList()
    }

    private fun normalizeChannelMatchKey(name: String): String = name.lowercase()
        .replace(MATCH_PARENS_REGEX, " ")
        .replace(MATCH_BRACKETS_REGEX, " ")
        .replace("&", "and")
        .replace(MATCH_QUALIFIERS_REGEX, " ")
        .replace(MATCH_NON_ALNUM_REGEX, "")

    fun mergeFeaturedWithIptv(
        featured: List<TvChannelItem>,
        iptvList: List<TvChannelItem>,
    ): List<TvChannelItem> {
        if (iptvList.isEmpty()) {
            return featured.filterNot { !it.isCustomLink && isKnownDrmOrLoginLockedPortal(it.primaryStreamUrl) }
        }
        val iptvByNorm = LinkedHashMap<String, TvChannelItem>()
        iptvList.forEach { cand ->
            val key = normalizeChannelMatchKey(cand.name)
            val prev = iptvByNorm[key]
            if (prev == null || (prev.isGeoOrScheduleLimited && !cand.isGeoOrScheduleLimited)) {
                iptvByNorm[key] = cand
            }
        }
        val usedIptvIds = HashSet<String>()

        val upgradedFeatured = featured.mapNotNull { base ->
            val key = normalizeChannelMatchKey(base.name)
            val matched = iptvByNorm[key] ?: iptvList.firstOrNull { cand ->
                val candKey = normalizeChannelMatchKey(cand.name)
                key.length >= 3 && candKey.length >= 3 &&
                    (candKey == key || (key.length >= 4 && candKey.contains(key)) || (candKey.length >= 4 && key.contains(candKey)))
            }
            if (matched != null && matched.primaryStreamUrl.isNotBlank()) {
                usedIptvIds.add(matched.id)
                val backupUrl = matched.fallbackStreamUrl.takeIf {
                    it.isNotBlank() && it != matched.primaryStreamUrl
                } ?: base.fallbackStreamUrl.ifBlank { base.primaryStreamUrl }
                base.copy(
                    primaryStreamUrl = matched.primaryStreamUrl,
                    fallbackStreamUrl = backupUrl,
                    logoUrl = base.logoUrl.ifBlank { matched.logoUrl },
                    httpUserAgent = matched.httpUserAgent,
                    httpReferer = matched.httpReferer,
                    isIptvPlaylist = matched.isIptvPlaylist,
                    isGeoOrScheduleLimited = matched.isGeoOrScheduleLimited,
                )
            } else if (!base.isCustomLink && isKnownDrmOrLoginLockedPortal(base.primaryStreamUrl)) {
                null
            } else {
                base
            }
        }
        val extra = iptvList.filterNot { it.id in usedIptvIds }
        return deduplicateDisplayChannels(upgradedFeatured + extra)
    }

    fun mergeIndianFeaturedWithIptv(
        featured: List<TvChannelItem> = INDIAN_FEATURED_CHANNELS,
        indiaIptv: List<TvChannelItem>,
    ): List<TvChannelItem> = mergeFeaturedWithIptv(featured, indiaIptv)

    private fun readCachedCountryChannels(
        context: Context?,
        fileName: String,
        country: TvCountry,
        maxChannels: Int,
    ): List<TvChannelItem> {
        if (context == null) return emptyList()
        val raw = runCatching {
            val file = File(context.filesDir, fileName)
            if (file.exists() && file.length() > 20L) file.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
        if (raw.isBlank()) return emptyList()
        return parseM3uPlaylist(
            rawText = raw,
            country = country,
            markAsCustom = false,
            markAsIptvPlaylist = true,
            maxChannels = maxChannels,
        )
    }

    fun clearLegacyIptvCacheFiles(context: Context?) {
        if (context == null) return
        listOf(CACHE_FILE_NAME, IN_CACHE_FILE_NAME, US_CACHE_FILE_NAME, GLOBAL_NEWS_CACHE_FILE_NAME).forEach { fileName ->
            runCatching {
                val f = File(context.filesDir, fileName)
                if (f.exists()) f.delete()
            }
        }
    }

    fun readCachedPakistanIptvChannels(context: Context?): List<TvChannelItem> {
        clearLegacyIptvCacheFiles(context)
        return emptyList()
    }

    private fun interleaveCountries(
        pk: List<TvChannelItem>,
        india: List<TvChannelItem>,
        usa: List<TvChannelItem>,
    ): List<TvChannelItem> {
        fun cleanDirectPlayable(list: List<TvChannelItem>): List<TvChannelItem> {
            val upgraded = list
                .map { upgradeWithVerifiedDirectHls(it) }
                .filterNot { !it.isCustomLink && isKnownDrmOrLoginLockedPortal(it.primaryStreamUrl) }
            val directOnly = upgraded.filter { ch ->
                ch.isCustomLink || shouldUseExoPlayerForUrl(ch, ch.primaryStreamUrl)
            }
            return directOnly.ifEmpty {
                upgraded.sortedBy { if (shouldUseExoPlayerForUrl(it, it.primaryStreamUrl)) 0 else 1 }
            }
        }
        val sortedPk = cleanDirectPlayable(pk)
        val sortedIn = cleanDirectPlayable(india)
        val sortedUs = cleanDirectPlayable(usa)
        val headPk = sortedPk.take(18)
        val headIn = sortedIn.take(10)
        val headUs = sortedUs.take(6)
        val tailPk = sortedPk.drop(18)
        val tailIn = sortedIn.drop(10)
        val tailUs = sortedUs.drop(6)
        return (headPk + headIn + headUs + tailPk + tailIn + tailUs).distinctBy { it.id }
    }

    suspend fun fetchPakistanIptvChannels(context: Context?): Result<List<TvChannelItem>> =
        withContext(Dispatchers.IO) {
            clearLegacyIptvCacheFiles(context)
            Result.success(emptyList())
        }

    private fun downloadTextWithRedirects(startUrl: String): String {
        var current = startUrl.trim()
        var hops = 0
        while (hops < 5) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = FETCH_TIMEOUT_MS
                readTimeout = FETCH_TIMEOUT_MS
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("User-Agent", "StreamTube/1.0 (Android; IPTV)")
                setRequestProperty("Accept", "*/*")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                    val resolved = resolveRedirectUrl(current, loc)
                    if (resolved != null) {
                        current = resolved
                        hops += 1
                        continue
                    }
                }
                if (code !in 200..299) {
                    error("HTTP $code loading channel playlist")
                }
                conn.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < MAX_M3U_DOWNLOAD_BYTES) {
                        val toRead = minOf(buffer.size, MAX_M3U_DOWNLOAD_BYTES - total)
                        val read = input.read(buffer, 0, toRead)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    return out.toString(Charsets.UTF_8.name())
                }
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        error("Too many redirects loading channel playlist")
    }

    internal fun resolveRedirectUrl(currentUrl: String, locationHeader: String): String? {
        val loc = locationHeader.trim()
        if (loc.isBlank()) return null
        val resolved = runCatching {
            if (loc.startsWith("https://", ignoreCase = true) || loc.startsWith("http://", ignoreCase = true)) {
                loc
            } else {
                URL(URL(currentUrl), loc).toString()
            }
        }.getOrNull() ?: return null
        return resolved.takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        }
    }

    /**
     * Parses a complete #EXTM3U playlist (such as https://iptv-org.github.io/iptv/countries/pk.m3u),
     * extracting tvg-id, tvg-logo, group-title, #EXTVLCOPT headers, and merging duplicate channel entries
     * into Dual-Call primary + backup stream URLs.
     */
    fun parseM3uPlaylist(
        rawText: String,
        country: TvCountry = TvCountry.PAKISTAN,
        optionalName: String = "",
        markAsCustom: Boolean = false,
        markAsIptvPlaylist: Boolean = true,
        maxChannels: Int = 500,
    ): List<TvChannelItem> {
        if (rawText.isBlank()) return emptyList()
        val lines = rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val byChannelKey = LinkedHashMap<String, TvChannelItem>()
        var pendingName: String? = null
        var pendingTvgId: String? = null
        var pendingLogo: String = ""
        var pendingGroup: String = ""
        var pendingUa: String = ""
        var pendingReferer: String = ""
        var pendingLimited = false

        for (line in lines) {
            if (line.startsWith("#EXTM3U", ignoreCase = true)) continue
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                pendingTvgId = extractAttr(line, "tvg-id")
                pendingLogo = extractAttr(line, "tvg-logo")
                    .takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
                    .orEmpty()
                pendingGroup = extractAttr(line, "group-title")
                    .substringBefore(";")
                    .trim()
                extractAttr(line, "user-agent").takeIf { it.isNotBlank() }?.let { pendingUa = it }
                val rawTitle = line.substringAfterLast(",", "").trim()
                if (rawTitle.isNotBlank()) {
                    pendingLimited = rawTitle.contains("[Geo-blocked", ignoreCase = true) ||
                        rawTitle.contains("[Not 24/7", ignoreCase = true)
                    pendingName = cleanChannelName(rawTitle)
                }
                continue
            }
            if (line.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                val opt = line.substringAfter(":", "").trim()
                when {
                    opt.startsWith("http-user-agent=", ignoreCase = true) ->
                        pendingUa = opt.substringAfter("=", "").trim()
                    opt.startsWith("http-referrer=", ignoreCase = true) ->
                        pendingReferer = opt.substringAfter("=", "").trim()
                    opt.startsWith("http-referer=", ignoreCase = true) ->
                        pendingReferer = opt.substringAfter("=", "").trim()
                }
                continue
            }
            if (line.startsWith("#")) continue

            val parts = line.split("|").map { it.trim() }.filter { it.isNotBlank() }
            val explicitLabel = if (parts.size >= 2 && !parts[0].contains("http", ignoreCase = true)) {
                parts[0]
            } else {
                null
            }
            val urlsInLine = parts.map { SocialMediaLinkHelper.extractOrCleanUrl(it) }
                .filter { SocialMediaLinkHelper.isValidHttpUrl(it) }
                .ifEmpty {
                    listOf(SocialMediaLinkHelper.extractOrCleanUrl(line))
                        .filter { SocialMediaLinkHelper.isValidHttpUrl(it) }
                }
            if (urlsInLine.isEmpty()) continue

            val primary = urlsInLine.first()
            if (primary.contains("tamashaweb.com", ignoreCase = true) ||
                (!markAsCustom && isKnownDrmOrLoginLockedPortal(primary))
            ) {
                pendingName = null
                pendingTvgId = null
                pendingLogo = ""
                pendingGroup = ""
                pendingUa = ""
                pendingReferer = ""
                pendingLimited = false
                continue
            }
            val backup = urlsInLine.getOrNull(1)?.takeUnless { it.contains("tamashaweb.com", ignoreCase = true) }
                ?: primary

            val resolvedName = cleanChannelName(
                (explicitLabel ?: pendingName ?: optionalName.trim())
                    .ifBlank { deriveChannelTitleFromUrl(primary) }
            ).take(52)

            val category = pendingGroup.ifBlank {
                inferCategoryFromName(resolvedName)
            }
            val normKey = (pendingTvgId?.takeIf { it.isNotBlank() } ?: resolvedName.lowercase()
                .replace(M3U_PARENS_REGEX, "")
                .replace(M3U_QUALIFIERS_REGEX, "")
                .trim())

            val existing = byChannelKey[normKey]
            if (existing != null) {
                if (!pendingLimited && existing.isGeoOrScheduleLimited && primary != existing.primaryStreamUrl) {
                    byChannelKey[normKey] = existing.copy(
                        primaryStreamUrl = primary,
                        fallbackStreamUrl = existing.primaryStreamUrl,
                        logoUrl = existing.logoUrl.ifBlank { pendingLogo },
                        httpUserAgent = pendingUa.ifBlank { existing.httpUserAgent },
                        httpReferer = pendingReferer.ifBlank { existing.httpReferer },
                        isGeoOrScheduleLimited = false,
                    )
                } else if (existing.fallbackStreamUrl == existing.primaryStreamUrl && primary != existing.primaryStreamUrl) {
                    byChannelKey[normKey] = existing.copy(
                        fallbackStreamUrl = primary,
                        logoUrl = existing.logoUrl.ifBlank { pendingLogo },
                        httpUserAgent = existing.httpUserAgent.ifBlank { pendingUa },
                        httpReferer = existing.httpReferer.ifBlank { pendingReferer },
                    )
                }
            } else if (byChannelKey.size < maxChannels) {
                val shortTag = resolvedName
                    .split(WHITESPACE_REGEX)
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.take(3).uppercase() }
                    .ifBlank { "TV" }
                    .take(7)

                val idSeed = "${normKey}_$primary"
                val idHash = idSeed.hashCode().toUInt().toString(16)
                val accent = CATEGORY_PALETTE[kotlin.math.abs(category.hashCode()) % CATEGORY_PALETTE.size]
                val prefix = when {
                    markAsCustom -> "custom_tv"
                    country == TvCountry.INDIA -> "in_iptv"
                    country == TvCountry.USA -> "us_iptv"
                    else -> "pk_iptv"
                }
                byChannelKey[normKey] = TvChannelItem(
                    id = "${prefix}_$idHash",
                    name = resolvedName,
                    shortTag = shortTag,
                    country = country,
                    category = category,
                    language = if (markAsCustom) "Saved Link" else "${country.displayName} Live",
                    primaryStreamUrl = primary,
                    fallbackStreamUrl = backup,
                    logoUrl = pendingLogo,
                    httpUserAgent = pendingUa,
                    httpReferer = pendingReferer,
                    isFreeDataFriendly = false,
                    isIptvPlaylist = markAsIptvPlaylist || isDirectMediaStreamUrl(primary),
                    isCustomLink = markAsCustom,
                    isGeoOrScheduleLimited = pendingLimited,
                    accentHex = accent,
                )
            }

            pendingName = null
            pendingTvgId = null
            pendingLogo = ""
            pendingGroup = ""
            pendingUa = ""
            pendingReferer = ""
            pendingLimited = false
        }

        return byChannelKey.values.toList()
    }

    /**
     * Parses pasted custom TV stream links, pipe-delimited "Name | URL", or M3U/M3U8 playlist lines
     * into playable dual-call [TvChannelItem] entries.
     */
    fun parseCustomTvLinksInput(
        rawText: String,
        optionalName: String = "",
        country: TvCountry = TvCountry.PAKISTAN,
    ): List<TvChannelItem> {
        return parseM3uPlaylist(
            rawText = rawText,
            country = country,
            optionalName = optionalName,
            markAsCustom = true,
            markAsIptvPlaylist = false,
            maxChannels = 250,
        )
    }

    private fun extractAttr(extInfLine: String, attrName: String): String {
        val pattern = ATTR_REGEX_MAP[attrName.lowercase()] ?: Regex(
            """$attrName\s*=\s*"([^"]*)"""",
            RegexOption.IGNORE_CASE,
        )
        return pattern.find(extInfLine)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    private fun cleanChannelName(raw: String): String {
        return raw
            .replace(CLEAN_TAGS_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    private fun inferCategoryFromName(name: String): String {
        val lower = name.lowercase()
        return when {
            listOf("news", "sam", "geo ", "ary news", "dunya", "express", "hum news", "gnn", "92", "24 ", "aaj", "neo", "bol ", "abb tak", "rohi", "waseb", "ktv", "ptv news", "dawn", "samaa", "public news", "lahore rang", "city 42", "city 41", "roze", "channel 5", "ndtv", "republic", "india tv", "abp", "zee news").any { it in lower } -> "News"
            listOf("movie", "cinema", "pictures", "gold", "max", "wah", "cineplex", "b4u", "goldmines", "filmy", "uttam", "utv").any { it in lower } -> "Movies"
            listOf("drama", "starplus", "star bharat", "star utsav", "sony set", "sony sab", "sony pal", "zee tv", "zee anmol", "&tv", "colors", "dangal", "shemaroo", "hum tv", "ary digital").any { it in lower } -> "Dramas"
            listOf("sport", "ptv sports", "a sports", "ten ", "cricket").any { it in lower } -> "Sports"
            listOf("madani", "qtv", "paigham", "noor", "hadi", "makkah", "madina", "quran", "islam", "aastha", "sanskar").any { it in lower } -> "Religious"
            listOf("music", "8xm", "jalwa", "oxy", "roshni", "mh one", "songdew", "jiotv music", "9xm", "mastiii", "b4u music").any { it in lower } -> "Music"
            listOf("kid", "cartoon", "baby", "pogo", "nick", "sonic", "hungama").any { it in lower } -> "Kids"
            else -> "Entertainment"
        }
    }

    private fun deriveChannelTitleFromUrl(url: String): String {
        val clean = url.removePrefix("https://").removePrefix("http://")
        val host = clean.substringBefore("/").removePrefix("www.").removePrefix("live.")
        val lastSeg = clean.substringAfterLast("/", "")
            .substringBefore("?")
            .substringBefore(".")
            .replace("-", " ")
            .replace("_", " ")
            .trim()
        return when {
            lastSeg.length in 3..24 && !lastSeg.equals("playlist", true) && !lastSeg.equals("master", true) && !lastSeg.equals("index", true) ->
                lastSeg.replaceFirstChar { it.uppercase() }
            else -> host.substringBefore(".").replaceFirstChar { it.uppercase() }.ifBlank { "Live TV Stream" }
        }
    }
}

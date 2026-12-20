package com.example.data.network

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.CategoryRecommendationEngine
import com.example.data.model.SocialMediaLinkHelper
import com.example.data.model.VideoType
import com.example.data.model.YouTubeLinkParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

data class YouTubeVideoMetadata(
    val videoId: String,
    val title: String,
    val authorName: String,
    val durationText: String,
    val category: String,
    val keywords: String,
    val thumbnailUrl: String,
    val fetchedFromYouTube: Boolean,
    val resolvedCanonicalUrl: String = "",
    val platformLabel: String = "YouTube",
    val maxNativeHeight: Int = 0,
    val availableSizeHintBytes: Long = -1L,
    val hasHdSource: Boolean = false,
    val viewsCount: Long = 0L,
    val youtubeChannelId: String = "",
)

data class SyncedYouTubeVideo(
    val videoId: String,
    val canonicalUrl: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String,
    val publishedAtMillis: Long,
    val durationText: String,
    val videoType: VideoType,
    val viewsCount: Long,
)

data class YouTubeChannelSyncResult(
    val channelId: String,
    val name: String,
    val handle: String,
    val avatarUrl: String,
    val bio: String,
    val subscribersCount: Long,
    val canonicalChannelUrl: String,
    val videos: List<SyncedYouTubeVideo>,
)

data class TikWmResolvedPayload(
    val rawJson: String,
    val title: String,
    val authorName: String,
    val thumbnailUrl: String,
    val durationText: String,
    val durationSeconds: Long,
    val hdPlayUrl: String?,
    val playUrl: String?,
    val wmPlayUrl: String?,
    val musicUrl: String?,
    val hdSizeBytes: Long,
    val stdSizeBytes: Long,
    val width: Int,
    val height: Int,
)

object YouTubeMetadataFetcher {
    private const val TIKWM_CACHE_TTL_MS = 10 * 60 * 1000L
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private data class CachedTikWmEntry(
        val payload: TikWmResolvedPayload,
        val fetchedAtMs: Long,
    )

    private data class CachedRedirectEntry(
        val resolution: RedirectResolution,
        val fetchedAtMs: Long,
    )

    private data class CachedVideoMetaEntry(
        val metadata: YouTubeVideoMetadata,
        val fetchedAtMs: Long,
    )

    private val tikWmCache = ConcurrentHashMap<String, CachedTikWmEntry>()
    private val tikWmMissCache = ConcurrentHashMap<String, Long>()
    private val redirectCache = ConcurrentHashMap<String, CachedRedirectEntry>()
    private val videoMetadataCache = ConcurrentHashMap<String, CachedVideoMetaEntry>()
    private val persistentTitleCache = ConcurrentHashMap<String, String>()
    private val tikWmRateLimitLock = Any()
    private const val TITLE_CACHE_PREFS = "yt_resolved_titles_cache"
    private const val TITLE_CACHE_KEY = "titles_json"
    private const val MAX_PERSISTENT_TITLES = 600
    private val PLACEHOLDER_TITLE_REGEX = Regex(
        """^(youtube(\s+(video|short|live))?|video|short|live)(\s*\([^)]{2,40}\))?$""",
        RegexOption.IGNORE_CASE,
    )
    private val PLATFORM_PLACEHOLDER_REGEX = Regex(
        """^(tiktok|instagram|facebook|x\s*/?\s*twitter|twitter|snackvideo|likee|kwai|snapchat|telegram|reddit|vimeo|dailymotion|threads|direct\s+video|web\s+video)\s+(video|reel|short|clip|post)(\s*\([^)]{2,40}\))?$""",
        RegexOption.IGNORE_CASE,
    )

    @Volatile
    private var titlePrefsRef: SharedPreferences? = null

    @Volatile
    private var lastTikWmRequestMs: Long = 0L

    fun initPersistentCache(context: Context) {
        if (titlePrefsRef != null) return
        val prefs = context.applicationContext.getSharedPreferences(TITLE_CACHE_PREFS, Context.MODE_PRIVATE)
        titlePrefsRef = prefs
        runCatching {
            val raw = prefs.getString(TITLE_CACHE_KEY, null).orEmpty()
            if (raw.isNotBlank()) {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    val v = obj.optString(k, "").trim()
                    if (k.isNotBlank() && !isGenericPlaceholderTitle(v)) {
                        persistentTitleCache[k] = v.take(140)
                    }
                }
            }
        }
    }

    fun isGenericPlaceholderTitle(rawTitle: String?): Boolean {
        val clean = rawTitle?.trim().orEmpty()
        if (clean.isBlank()) return true
        if (PLACEHOLDER_TITLE_REGEX.matches(clean)) return true
        if (PLATFORM_PLACEHOLDER_REGEX.matches(clean)) return true
        if (clean.equals("untitled", ignoreCase = true) ||
            clean.equals("untitled video", ignoreCase = true) ||
            clean.equals("loading...", ignoreCase = true) ||
            clean.equals("checking...", ignoreCase = true) ||
            clean.equals("youtube - broadcast yourself", ignoreCase = true) ||
            clean.equals("- youtube", ignoreCase = true)
        ) {
            return true
        }
        return false
    }

    fun getAllCachedTitlesSnapshot(): Map<String, String> =
        if (persistentTitleCache.isEmpty()) emptyMap() else LinkedHashMap(persistentTitleCache)

    fun getCachedTitle(youtubeUrlOrId: String): String? {
        val key = resolveTitleCacheKey(youtubeUrlOrId) ?: return null
        val fromMeta = videoMetadataCache[key]?.metadata?.title?.takeIf { !isGenericPlaceholderTitle(it) }
        if (fromMeta != null) return fromMeta
        return persistentTitleCache[key]?.takeIf { !isGenericPlaceholderTitle(it) }
    }

    fun cacheResolvedTitle(youtubeUrlOrId: String, rawTitle: String) {
        val cleanTitle = cleanResolvedTitle(rawTitle) ?: return
        val key = resolveTitleCacheKey(youtubeUrlOrId) ?: return
        val prev = persistentTitleCache.put(key, cleanTitle)
        if (prev == cleanTitle) return
        if (persistentTitleCache.size > MAX_PERSISTENT_TITLES) {
            val overflow = persistentTitleCache.size - MAX_PERSISTENT_TITLES
            persistentTitleCache.keys.take(overflow).forEach { persistentTitleCache.remove(it) }
        }
        persistTitleCacheAsync()
    }

    private fun resolveTitleCacheKey(youtubeUrlOrId: String): String? {
        val clean = youtubeUrlOrId.trim()
        if (clean.isBlank()) return null
        YouTubeLinkParser.parse(clean)?.videoId?.let { return it }
        if (clean.matches(Regex("^[a-zA-Z0-9_\\-]{11}$"))) return clean
        return null
    }

    private fun persistTitleCacheAsync() {
        val prefs = titlePrefsRef ?: return
        runCatching {
            val obj = JSONObject()
            for ((k, v) in persistentTitleCache) {
                obj.put(k, v)
            }
            prefs.edit().putString(TITLE_CACHE_KEY, obj.toString()).apply()
        }
    }

    private fun cleanResolvedTitle(raw: String?): String? {
        val decoded = decodeHtmlEntities(raw.orEmpty())
            .replace(Regex("""\s*[-|]\s*YouTube\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(140)
        return decoded.takeIf { !isGenericPlaceholderTitle(it) }
    }

    private fun decodeHtmlEntities(raw: String): String {
        if (raw.isBlank() || '&' !in raw) return raw
        var out = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        out = Regex("&#(\\d{2,6});").replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 32..65535) code.toChar().toString() else m.value
        }
        out = Regex("&#x([0-9a-fA-F]{2,4});").replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 32..65535) code.toChar().toString() else m.value
        }
        return out
    }

    fun getCachedVideoMetadata(youtubeUrlOrId: String): YouTubeVideoMetadata? {
        val parsed = YouTubeLinkParser.parse(youtubeUrlOrId) ?: return null
        val entry = videoMetadataCache[parsed.videoId] ?: return null
        return if (System.currentTimeMillis() - entry.fetchedAtMs < 10 * 60 * 1000L) entry.metadata else null
    }

    suspend fun fetchRealTitle(
        youtubeUrlOrId: String,
        fallbackType: VideoType = VideoType.VIDEO,
    ): String? = withContext(Dispatchers.IO) {
        val parsed = YouTubeLinkParser.parse(youtubeUrlOrId) ?: return@withContext null
        val videoId = parsed.videoId
        getCachedTitle(videoId)?.let { return@withContext it }
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val fetched = withTimeoutOrNull(4500L) {
            coroutineScope {
                val ytOembed = async { fetchOembed(watchUrl) }
                val noembed = async { fetchNoembed(watchUrl) }
                val t1 = cleanResolvedTitle(ytOembed.await()?.title)
                if (t1 != null) return@coroutineScope t1
                val t2 = cleanResolvedTitle(noembed.await()?.title)
                if (t2 != null) return@coroutineScope t2
                val playerTitle = cleanResolvedTitle(fetchPlayerApiDetails(videoId)?.title)
                if (playerTitle != null) return@coroutineScope playerTitle
                cleanResolvedTitle(fetchWatchPageDetails(watchUrl)?.title)
            }
        }
        if (fetched != null) {
            cacheResolvedTitle(videoId, fetched)
            return@withContext fetched
        }
        // Final attempt using full fetch fallback if needed
        val full = fetch(watchUrl, fallbackType)
        full?.title?.takeIf { !isGenericPlaceholderTitle(it) }?.also {
            cacheResolvedTitle(videoId, it)
        }
    }

    suspend fun fetchLiveVideoViews(videoIdOrUrl: String): Long? = withContext(Dispatchers.IO) {
        val parsed = YouTubeLinkParser.parse(videoIdOrUrl) ?: return@withContext null
        val now = System.currentTimeMillis()
        videoMetadataCache[parsed.videoId]?.let { cached ->
            if (now - cached.fetchedAtMs < 60_000L && cached.metadata.viewsCount > 0L) {
                return@withContext cached.metadata.viewsCount
            }
        }
        val watchUrl = "https://www.youtube.com/watch?v=${parsed.videoId}"
        val details = withTimeoutOrNull(3200L) {
            fetchWatchPageDetails(watchUrl)
        } ?: return@withContext null
        if (details.viewsCount > 0L) {
            val prev = videoMetadataCache[parsed.videoId]?.metadata
            val updated = (prev ?: YouTubeVideoMetadata(
                videoId = parsed.videoId,
                title = details.title.orEmpty(),
                authorName = "",
                durationText = details.durationText.orEmpty(),
                category = mapYouTubeCategory(
                    rawCategory = details.category,
                    fallbackType = if (parsed.isShortsUrl) VideoType.SHORT else VideoType.VIDEO,
                    title = details.title.orEmpty(),
                    keywords = details.keywords.orEmpty(),
                ),
                keywords = details.keywords.orEmpty(),
                thumbnailUrl = parsed.thumbnailUrl,
                fetchedFromYouTube = !details.title.isNullOrBlank(),
                resolvedCanonicalUrl = parsed.canonicalUrl,
                platformLabel = "YouTube",
            )).copy(
                viewsCount = maxOf(details.viewsCount, prev?.viewsCount ?: 0L),
                youtubeChannelId = details.youtubeChannelId.ifBlank { prev?.youtubeChannelId.orEmpty() },
            )
            videoMetadataCache[parsed.videoId] = CachedVideoMetaEntry(updated, System.currentTimeMillis())
        }
        details.viewsCount.takeIf { it > 0L }
    }

    suspend fun fetch(
        youtubeUrlOrId: String,
        fallbackType: VideoType,
    ): YouTubeVideoMetadata? = withContext(Dispatchers.IO) {
        val parsed = YouTubeLinkParser.parse(youtubeUrlOrId) ?: return@withContext null
        val videoId = parsed.videoId
        getCachedVideoMetadata(videoId)?.let { cached ->
            if (cached.fetchedFromYouTube && !isGenericPlaceholderTitle(cached.title)) {
                return@withContext cached
            }
        }
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val cachedTitle = getCachedTitle(videoId)

        withTimeoutOrNull(4800L) {
            coroutineScope {
                val oembedDeferred = async { fetchOembed(watchUrl) }
                val noembedDeferred = async { fetchNoembed(watchUrl) }
                val playerApiDeferred = async { fetchPlayerApiDetails(videoId) }
                val pageDeferred = async { fetchWatchPageDetails(watchUrl) }

                val oembed = oembedDeferred.await()
                val noembed = noembedDeferred.await()
                val playerDetails = playerApiDeferred.await()
                val page = pageDeferred.await()

                val realTitle = sequenceOf(
                    oembed?.title,
                    noembed?.title,
                    playerDetails?.title,
                    page?.title,
                    cachedTitle,
                ).mapNotNull { cleanResolvedTitle(it) }.firstOrNull()

                val resolvedTitle = realTitle
                    ?: if (fallbackType == VideoType.SHORT) {
                        "YouTube Short ($videoId)"
                    } else {
                        "YouTube Video ($videoId)"
                    }

                val resolvedDuration = when {
                    fallbackType == VideoType.LIVE -> "LIVE"
                    !playerDetails?.durationText.isNullOrBlank() -> playerDetails.durationText
                    !page?.durationText.isNullOrBlank() -> page.durationText
                    else -> ""
                }

                val resolvedKeywords = page?.keywords?.takeIf { it.isNotBlank() }
                    ?: playerDetails?.keywords.orEmpty()
                val resolvedAuthor = oembed?.authorName?.takeIf { it.isNotBlank() }
                    ?: noembed?.authorName?.takeIf { it.isNotBlank() }
                    ?: playerDetails?.authorName.orEmpty()
                val resolvedCategory = mapYouTubeCategory(
                    rawCategory = page?.category ?: playerDetails?.category,
                    fallbackType = fallbackType,
                    title = resolvedTitle,
                    keywords = resolvedKeywords,
                    channelName = resolvedAuthor.take(80),
                )
                val fetchedAny = realTitle != null

                if (realTitle != null) {
                    cacheResolvedTitle(videoId, realTitle)
                }

                val meta = YouTubeVideoMetadata(
                    videoId = videoId,
                    title = resolvedTitle.take(140),
                    authorName = resolvedAuthor.take(80),
                    durationText = resolvedDuration.take(16),
                    category = resolvedCategory,
                    keywords = resolvedKeywords.take(400),
                    thumbnailUrl = oembed?.thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: noembed?.thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: parsed.thumbnailUrl,
                    fetchedFromYouTube = fetchedAny,
                    resolvedCanonicalUrl = parsed.canonicalUrl,
                    platformLabel = "YouTube",
                    viewsCount = maxOf(playerDetails?.viewsCount ?: 0L, page?.viewsCount ?: 0L),
                    youtubeChannelId = playerDetails?.youtubeChannelId?.ifBlank { page?.youtubeChannelId.orEmpty() }
                        ?: page?.youtubeChannelId.orEmpty(),
                )
                if (fetchedAny || meta.viewsCount > 0L || !playerDetails?.durationText.isNullOrBlank()) {
                    videoMetadataCache[videoId] = CachedVideoMetaEntry(meta, System.currentTimeMillis())
                }
                meta
            }
        } ?: YouTubeVideoMetadata(
            videoId = videoId,
            title = cachedTitle
                ?: if (fallbackType == VideoType.SHORT) "YouTube Short ($videoId)" else "YouTube Video ($videoId)",
            authorName = "",
            durationText = if (fallbackType == VideoType.LIVE) "LIVE" else "",
            category = when (fallbackType) {
                VideoType.LIVE -> "Live"
                VideoType.SHORT -> "Mixes"
                VideoType.VIDEO -> "Music"
            },
            keywords = "",
            thumbnailUrl = parsed.thumbnailUrl,
            fetchedFromYouTube = cachedTitle != null,
            resolvedCanonicalUrl = parsed.canonicalUrl,
            platformLabel = "YouTube",
        )
    }

    /**
     * Resolves any YouTube URL — including channel/@handle/live, /channel/UC.../live, /c/.../live,
     * clips, or short/redirect links — into a ParsedYouTubeLink + VideoMetadata if possible.
     */
    suspend fun resolveYouTubeLink(
        urlOrText: String,
        fallbackType: VideoType = VideoType.VIDEO,
    ): Pair<com.example.data.model.ParsedYouTubeLink, YouTubeVideoMetadata>? = withContext(Dispatchers.IO) {
        val direct = YouTubeLinkParser.parse(urlOrText)
        if (direct != null) {
            val meta = fetch(direct.canonicalUrl, fallbackType)
                ?: YouTubeVideoMetadata(
                    videoId = direct.videoId,
                    title = if (fallbackType == VideoType.SHORT) "YouTube Short" else if (fallbackType == VideoType.LIVE) "YouTube Live" else "YouTube Video",
                    authorName = "",
                    durationText = if (fallbackType == VideoType.LIVE) "LIVE" else "",
                    category = when (fallbackType) {
                        VideoType.LIVE -> "Live"
                        VideoType.SHORT -> "Mixes"
                        VideoType.VIDEO -> "Music"
                    },
                    keywords = "",
                    thumbnailUrl = direct.thumbnailUrl,
                    fetchedFromYouTube = false,
                    resolvedCanonicalUrl = direct.canonicalUrl,
                    platformLabel = "YouTube",
                )
            return@withContext direct to meta
        }

        val extracted = YouTubeLinkParser.extractFirstUrl(urlOrText.trim())
            ?: return@withContext null
        if (!YouTubeLinkParser.looksLikeYouTubeUrl(extracted)) return@withContext null

        withTimeoutOrNull(4000L) {
            val redirected = resolveRedirectUrl(extracted) ?: extracted
            val redirectedParsed = YouTubeLinkParser.parse(redirected)
            if (redirectedParsed != null) {
                val meta = fetch(redirectedParsed.canonicalUrl, fallbackType)
                if (meta != null) return@withTimeoutOrNull redirectedParsed to meta
            }

            val html = httpGet(redirected, maxBytes = 320 * 1024) ?: return@withTimeoutOrNull null
            val canonicalHref = Regex("""<link\s+rel=["']canonical["']\s+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)
            val fromCanonical = canonicalHref?.let { YouTubeLinkParser.parse(it) }
            val fromHtmlId = fromCanonical ?: extractVideoIdFromHtml(html)?.let { vid ->
                YouTubeLinkParser.parse("https://www.youtube.com/watch?v=$vid")
            } ?: return@withTimeoutOrNull null

            val title = parseHtmlTitle(html)
                ?: if (fallbackType == VideoType.LIVE) "YouTube Live (${fromHtmlId.videoId})" else "YouTube Video (${fromHtmlId.videoId})"
            val duration = if (fallbackType == VideoType.LIVE) {
                "LIVE"
            } else {
                parseDurationFromHtml(html).orEmpty()
            }
            val parsedKeywords = parseKeywordsFromHtml(html).orEmpty().take(400)
            val meta = YouTubeVideoMetadata(
                videoId = fromHtmlId.videoId,
                title = title.take(140),
                authorName = "",
                durationText = duration.take(16),
                category = mapYouTubeCategory(
                    rawCategory = parseCategoryFromHtml(html),
                    fallbackType = fallbackType,
                    title = title,
                    keywords = parsedKeywords,
                ),
                keywords = parsedKeywords,
                thumbnailUrl = fromHtmlId.thumbnailUrl,
                fetchedFromYouTube = true,
                resolvedCanonicalUrl = fromHtmlId.canonicalUrl,
                platformLabel = "YouTube",
                viewsCount = parseVideoViewsFromHtml(html),
                youtubeChannelId = parseChannelIdFromWatchHtml(html),
            )
            videoMetadataCache[fromHtmlId.videoId] = CachedVideoMetaEntry(meta, System.currentTimeMillis())
            fromHtmlId to meta
        }
    }

    internal fun extractVideoIdFromHtml(html: String): String? {
        val patterns = listOf(
            Regex(""""videoId"\s*:\s*"([a-zA-Z0-9_\-]{11})""""),
            Regex("""<meta\s+(?:property|name)=["']og:url["']\s+content=["'][^"']*watch\?v=([a-zA-Z0-9_\-]{6,20})["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta\s+(?:itemprop|property|name)=["']videoId["']\s+content=["']([a-zA-Z0-9_\-]{6,20})["']""", RegexOption.IGNORE_CASE),
        )
        for (pat in patterns) {
            val found = pat.find(html)?.groupValues?.get(1)
            if (!found.isNullOrBlank()) return found
        }
        return null
    }

    internal data class RedirectResolution(
        val finalUrl: String,
        val cookiesHeader: String = "",
    )

    suspend fun fetchDownloadMetadata(
        urlOrText: String,
        fallbackType: VideoType = VideoType.VIDEO,
        forceRefresh: Boolean = false,
    ): YouTubeVideoMetadata? = withContext(Dispatchers.IO) {
        val cleanUrl = SocialMediaLinkHelper.extractOrCleanUrl(urlOrText)
        if (forceRefresh && cleanUrl.isNotBlank()) {
            tikWmMissCache.remove(cleanUrl)
            redirectCache.keys.removeAll { it.startsWith("$cleanUrl|") }
        }
        if (YouTubeLinkParser.parse(cleanUrl) != null) {
            return@withContext fetch(cleanUrl, fallbackType)
        }
        if (!SocialMediaLinkHelper.isValidHttpUrl(cleanUrl)) return@withContext null

        val fallbackPlatform = SocialMediaLinkHelper.detectPlatformLabel(cleanUrl)
        val fallbackId = SocialMediaLinkHelper.buildSafeMediaId(cleanUrl)

        val isInputTikTok = SocialMediaLinkHelper.isTikTokUrl(cleanUrl)

        withTimeoutOrNull(7000L) {
            val resolved = withTimeoutOrNull(3500L) {
                resolveRedirectWithCookies(cleanUrl)
            }
            val resolvedUrl = resolved?.finalUrl?.takeIf { it.isNotBlank() } ?: cleanUrl
            if (forceRefresh && resolvedUrl.isNotBlank()) {
                tikWmMissCache.remove(resolvedUrl)
            }
            val ytAfterRedirect = YouTubeLinkParser.parse(resolvedUrl)
            if (ytAfterRedirect != null) {
                return@withTimeoutOrNull fetch(ytAfterRedirect.canonicalUrl, fallbackType)
            }

            val platform = SocialMediaLinkHelper.detectPlatformLabel(resolvedUrl)
            val isTikTok = isInputTikTok || SocialMediaLinkHelper.isTikTokUrl(resolvedUrl)
            val isTelegram = SocialMediaLinkHelper.isTelegramUrl(resolvedUrl) || SocialMediaLinkHelper.isTelegramUrl(cleanUrl)
            val isSnapchat = SocialMediaLinkHelper.isSnapchatUrl(resolvedUrl) || SocialMediaLinkHelper.isSnapchatUrl(cleanUrl)
            val htmlFetchTarget = if (isTelegram) buildTelegramEmbedUrl(resolvedUrl) else resolvedUrl
            coroutineScope {
                val tikWmDeferred = async {
                    if (isTikTok) {
                        withTimeoutOrNull(4500L) {
                            resolveTikWmWithCache(resolvedUrl, fallbackCleanUrl = cleanUrl)
                        }
                    } else {
                        null
                    }
                }
                val tikOembedDeferred = async {
                    if (isTikTok) {
                        withTimeoutOrNull(2500L) {
                            fetchGenericOembed("https://www.tiktok.com/oembed?url=${URLEncoder.encode(resolvedUrl, "UTF-8")}")
                        }
                    } else {
                        null
                    }
                }
                val vimeoOembedDeferred = async {
                    if (SocialMediaLinkHelper.isVimeoUrl(resolvedUrl)) {
                        withTimeoutOrNull(2500L) {
                            fetchGenericOembed("https://vimeo.com/api/oembed.json?url=${URLEncoder.encode(resolvedUrl, "UTF-8")}")
                        }
                    } else {
                        null
                    }
                }
                val htmlDeferred = if (!isTikTok) {
                    async {
                        withTimeoutOrNull(3800L) {
                            httpGet(
                                urlString = htmlFetchTarget,
                                maxBytes = 256 * 1024,
                                cookiesHeader = resolved?.cookiesHeader,
                                userAgent = MOBILE_UA,
                                referer = if (isTelegram) "https://t.me/" else null,
                            )
                        }
                    }
                } else {
                    null
                }

                val tikPayload = tikWmDeferred.await()
                val oembedMeta = tikOembedDeferred.await() ?: vimeoOembedDeferred.await()
                val html = htmlDeferred?.await() ?: if (isTikTok && tikPayload == null && oembedMeta == null) {
                    withTimeoutOrNull(3000L) {
                        httpGet(
                            urlString = htmlFetchTarget,
                            maxBytes = 256 * 1024,
                            cookiesHeader = resolved?.cookiesHeader,
                            userAgent = DESKTOP_UA,
                            referer = "https://www.tiktok.com/",
                        )
                    }
                } else {
                    null
                }
                val htmlTikMeta = if (isTikTok && html != null) parseTikTokHtmlMetadata(html) else null
                val htmlTgMeta = if (isTelegram && html != null) parseTelegramHtmlMetadata(html) else null
                val htmlSnapMeta = if (isSnapchat && html != null) parseSnapchatHtmlMetadata(html) else null
                val isSnackVideo = SocialMediaLinkHelper.isSnackVideoUrl(resolvedUrl) || SocialMediaLinkHelper.isSnackVideoUrl(cleanUrl)
                val htmlSnackMeta = if (isSnackVideo && html != null) parseSnackVideoHtmlMetadata(html) else null

                val parsedTitle = tikPayload?.title?.takeIf { it.isNotBlank() }
                    ?: htmlTikMeta?.title?.takeIf { it.isNotBlank() }
                    ?: htmlTgMeta?.title?.takeIf { it.isNotBlank() }
                    ?: htmlSnapMeta?.title?.takeIf { it.isNotBlank() }
                    ?: htmlSnackMeta?.title?.takeIf { it.isNotBlank() }
                    ?: oembedMeta?.title?.takeIf { it.isNotBlank() }
                    ?: html?.let { parseHtmlTitle(it) }?.takeIf { it.isNotBlank() }
                    ?: "$platform Video"
                val parsedThumb = tikPayload?.thumbnailUrl?.takeIf { it.startsWith("http") }
                    ?: htmlTikMeta?.thumbnailUrl?.takeIf { it.startsWith("http") }
                    ?: htmlTgMeta?.thumbnailUrl?.takeIf { it.startsWith("http") }
                    ?: htmlSnapMeta?.thumbnailUrl?.takeIf { it.startsWith("http") }
                    ?: htmlSnackMeta?.thumbnailUrl?.takeIf { it.startsWith("http") }
                    ?: oembedMeta?.thumbnailUrl?.takeIf { it.startsWith("http") }
                    ?: html?.let { parseMetaContent(it, "og:image") }?.takeIf { it.startsWith("http") }
                    ?: ""
                val parsedAuthor = tikPayload?.authorName?.takeIf { it.isNotBlank() }
                    ?: htmlTikMeta?.authorName?.takeIf { it.isNotBlank() }
                    ?: htmlTgMeta?.authorName?.takeIf { it.isNotBlank() }
                    ?: htmlSnapMeta?.authorName?.takeIf { it.isNotBlank() }
                    ?: htmlSnackMeta?.authorName?.takeIf { it.isNotBlank() }
                    ?: oembedMeta?.authorName?.takeIf { it.isNotBlank() }
                    ?: html?.let { parseMetaContent(it, "og:site_name") ?: parseMetaContent(it, "author") }
                        ?.takeIf { it.isNotBlank() }
                    ?: "$platform Creator"
                val parsedDuration = tikPayload?.durationText?.takeIf { it.isNotBlank() }
                    ?: htmlTikMeta?.durationText?.takeIf { it.isNotBlank() }
                    ?: htmlTgMeta?.durationText?.takeIf { it.isNotBlank() }
                    ?: htmlSnapMeta?.durationText?.takeIf { it.isNotBlank() }
                    ?: htmlSnackMeta?.durationText?.takeIf { it.isNotBlank() }
                    ?: html?.let { parseDurationFromHtml(it) }
                    ?: if (fallbackType == VideoType.LIVE) "LIVE" else ""

                val nativeDim = maxOf(
                    minOf(tikPayload?.width ?: 0, tikPayload?.height ?: 0).takeIf { it > 0 } ?: 0,
                    tikPayload?.height?.takeIf { (tikPayload.width == 0 || tikPayload.width >= it) } ?: 0,
                    if (tikPayload?.hdPlayUrl != null) 1080 else if (tikPayload?.playUrl != null) 720 else 0,
                ).coerceAtMost(2160)
                val sizeHint = tikPayload?.hdSizeBytes?.takeIf { it > 0L }
                    ?: tikPayload?.stdSizeBytes?.takeIf { it > 0L }
                    ?: -1L

                val isFbOrIg = platform == "Facebook" || platform == "Instagram"
                val htmlCanonicalUrl = if (html != null && (isFbOrIg || "/share/" in resolvedUrl.lowercase())) {
                    extractCanonicalOrOgUrl(html)?.takeIf { candidate ->
                        SocialMediaLinkHelper.isValidHttpUrl(candidate) &&
                            !isLoginOrHomeRedirect(candidate) &&
                            "/share/" !in candidate.lowercase()
                    }
                } else {
                    null
                }
                val finalCanonicalUrl = htmlCanonicalUrl ?: resolvedUrl

                YouTubeVideoMetadata(
                    videoId = SocialMediaLinkHelper.buildSafeMediaId(finalCanonicalUrl),
                    title = parsedTitle.take(140),
                    authorName = parsedAuthor.take(80),
                    durationText = parsedDuration.take(16),
                    category = "Downloads",
                    keywords = "",
                    thumbnailUrl = parsedThumb.take(500),
                    fetchedFromYouTube = tikPayload != null || htmlTikMeta != null || htmlTgMeta != null || htmlSnapMeta != null || htmlSnackMeta != null || oembedMeta != null || html != null,
                    resolvedCanonicalUrl = finalCanonicalUrl.take(300),
                    platformLabel = platform,
                    maxNativeHeight = nativeDim,
                    availableSizeHintBytes = sizeHint,
                    hasHdSource = (tikPayload?.hdPlayUrl != null) || nativeDim >= 720,
                )
            }
        } ?: YouTubeVideoMetadata(
            videoId = fallbackId,
            title = "$fallbackPlatform Video",
            authorName = "$fallbackPlatform Creator",
            durationText = if (fallbackType == VideoType.LIVE) "LIVE" else "",
            category = "Downloads",
            keywords = "",
            thumbnailUrl = "",
            fetchedFromYouTube = false,
            resolvedCanonicalUrl = cleanUrl.take(300),
            platformLabel = fallbackPlatform,
        )
    }

    internal data class OembedResult(
        val title: String,
        val authorName: String,
        val thumbnailUrl: String,
        val durationText: String = "",
    )

    private data class WatchPageDetails(
        val title: String?,
        val durationText: String?,
        val category: String?,
        val keywords: String?,
        val viewsCount: Long = 0L,
        val youtubeChannelId: String = "",
    )

    private fun fetchGenericOembed(endpointUrl: String): OembedResult? {
        return runCatching {
            val body = httpGet(endpointUrl, maxBytes = 64 * 1024) ?: return null
            parseOembedJson(body)
        }.getOrNull()
    }

    fun getCachedTikWm(url: String): TikWmResolvedPayload? {
        val now = System.currentTimeMillis()
        val entry = tikWmCache[url] ?: return null
        return if (now - entry.fetchedAtMs < TIKWM_CACHE_TTL_MS) entry.payload else null
    }

    fun resolveTikWmWithCache(
        targetUrl: String,
        fallbackCleanUrl: String? = null,
        bypassMissCache: Boolean = false,
    ): TikWmResolvedPayload? {
        getCachedTikWm(targetUrl)?.let { return it }
        fallbackCleanUrl?.let { getCachedTikWm(it) }?.let { return it }

        if (!bypassMissCache) {
            val now = System.currentTimeMillis()
            val missTs = tikWmMissCache[targetUrl] ?: fallbackCleanUrl?.let { tikWmMissCache[it] }
            if (missTs != null && now - missTs < 4_000L) {
                return null
            }
        }

        val urlsToTry = listOfNotNull(targetUrl, fallbackCleanUrl).distinct()
        for (candidateUrl in urlsToTry) {
            val encoded = URLEncoder.encode(candidateUrl, "UTF-8")
            for (hostBase in listOf("https://www.tikwm.com/api/", "https://tikwm.com/api/")) {
                val getResp = throttledTikWmRequest(
                    urlString = "$hostBase?url=$encoded&hd=1",
                    method = "GET",
                )
                val parsedGet = getResp?.let { parseTikWmPayload(it) }
                if (parsedGet != null) {
                    cacheTikWm(parsedGet, urlsToTry)
                    return parsedGet
                }

                // If rate-limited or GET failed, try POST form endpoint (slot reservation handles spacing cleanly)
                val postResp = throttledTikWmRequest(
                    urlString = hostBase,
                    method = "POST",
                    formBody = "url=$encoded&hd=1",
                )
                val parsedPost = postResp?.let { parseTikWmPayload(it) }
                if (parsedPost != null) {
                    cacheTikWm(parsedPost, urlsToTry)
                    return parsedPost
                }
            }
        }
        val failedAt = System.currentTimeMillis()
        urlsToTry.forEach { if (it.isNotBlank()) tikWmMissCache[it] = failedAt }
        return null
    }

    private fun cacheTikWm(payload: TikWmResolvedPayload, keys: List<String>) {
        val now = System.currentTimeMillis()
        val entry = CachedTikWmEntry(payload = payload, fetchedAtMs = now)
        keys.forEach { k ->
            if (k.isNotBlank()) {
                tikWmMissCache.remove(k)
                tikWmCache[k] = entry
            }
        }
    }

    private fun throttledTikWmRequest(
        urlString: String,
        method: String,
        formBody: String? = null,
    ): String? {
        val waitMs: Long = synchronized(tikWmRateLimitLock) {
            val now = System.currentTimeMillis()
            val nextSlot = maxOf(now, lastTikWmRequestMs + 1050L)
            lastTikWmRequestMs = nextSlot
            (nextSlot - now).coerceAtLeast(0L)
        }
        if (waitMs > 0L) {
            runCatching { Thread.sleep(waitMs) }
        }
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 3500
                readTimeout = 4500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", DESKTOP_UA)
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                setRequestProperty("Referer", "https://www.tikwm.com/")
                setRequestProperty("Origin", "https://www.tikwm.com")
                if (method == "POST" && formBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                }
            }
            try {
                if (method == "POST" && formBody != null) {
                    conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
                }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    internal fun parseTikWmPayload(rawJson: String): TikWmResolvedPayload? {
        return runCatching {
            val root = JSONObject(rawJson)
            if (root.optInt("code", -1) != 0) return null
            val data = root.optJSONObject("data") ?: return null
            fun normalizeTikWmUrl(raw: String): String? {
                val trimmed = raw.trim()
                if (trimmed.isBlank()) return null
                return when {
                    trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
                    trimmed.startsWith("//") -> "https:$trimmed"
                    trimmed.startsWith("/") -> "https://www.tikwm.com$trimmed"
                    else -> null
                }
            }
            val title = data.optString("title", "").trim().ifBlank { "TikTok Video" }
            val authorObj = data.optJSONObject("author")
            val author = authorObj?.optString("nickname", "").orEmpty().trim()
                .ifBlank { authorObj?.optString("unique_id", "").orEmpty().trim() }
                .ifBlank { "TikTok Creator" }
            val cover = normalizeTikWmUrl(data.optString("cover", ""))
                ?: normalizeTikWmUrl(data.optString("origin_cover", ""))
                ?: normalizeTikWmUrl(data.optString("ai_dynamic_cover", ""))
                ?: ""
            val durSec = data.optLong("duration", 0L)
            val durText = if (durSec > 0L) formatDurationSeconds(durSec) else ""
            val hdPlay = normalizeTikWmUrl(data.optString("hdplay", ""))
            val play = normalizeTikWmUrl(data.optString("play", ""))
            val wmPlay = normalizeTikWmUrl(data.optString("wmplay", ""))
            val music = normalizeTikWmUrl(data.optString("music", ""))
            if (hdPlay == null && play == null && wmPlay == null && music == null) return null

            TikWmResolvedPayload(
                rawJson = rawJson,
                title = title,
                authorName = author,
                thumbnailUrl = cover,
                durationText = durText,
                durationSeconds = durSec,
                hdPlayUrl = hdPlay,
                playUrl = play,
                wmPlayUrl = wmPlay,
                musicUrl = music,
                hdSizeBytes = data.optLong("hd_size", -1L).takeIf { it > 0L } ?: -1L,
                stdSizeBytes = data.optLong("size", -1L).takeIf { it > 0L } ?: -1L,
                width = data.optInt("width", 0),
                height = data.optInt("height", 0),
            )
        }.getOrNull()
    }

    private fun parseTikTokHtmlMetadata(html: String): OembedResult? {
        return runCatching {
            val jsonRegex = Regex(
                """<script[^>]+id=["'](?:__UNIVERSAL_DATA_FOR_REHYDRATION__|SIGI_STATE)["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
            val jsonStr = jsonRegex.find(html)?.groupValues?.get(1)?.trim() ?: return null
            val root = JSONObject(jsonStr)
            val defaultScope = root.optJSONObject("__DEFAULT_SCOPE__")
            val itemStruct = defaultScope?.optJSONObject("webapp.video-detail")
                ?.optJSONObject("itemInfo")
                ?.optJSONObject("itemStruct")
                ?: root.optJSONObject("ItemModule")?.let { mod ->
                    val keys = mod.keys()
                    if (keys.hasNext()) mod.optJSONObject(keys.next()) else null
                }
                ?: return null
            val desc = itemStruct.optString("desc", "").trim()
            val authorObj = itemStruct.optJSONObject("author")
            val author = authorObj?.optString("nickname", "").orEmpty().trim()
                .ifBlank { authorObj?.optString("uniqueId", "").orEmpty().trim() }
            val videoObj = itemStruct.optJSONObject("video")
            val cover = videoObj?.optString("cover", "").orEmpty().trim()
                .ifBlank { videoObj?.optString("originCover", "").orEmpty().trim() }
            val durSec = videoObj?.optLong("duration", 0L) ?: 0L
            val durText = if (durSec > 0L) formatDurationSeconds(durSec) else ""
            if (desc.isBlank() && cover.isBlank()) return null
            OembedResult(
                title = desc.ifBlank { "TikTok Video" },
                authorName = author.ifBlank { "TikTok Creator" },
                thumbnailUrl = cover,
                durationText = durText,
            )
        }.getOrNull()
    }

    internal fun buildTelegramEmbedUrl(rawUrl: String): String {
        val base = rawUrl.substringBefore('?').substringBefore('#').trimEnd('/')
        val normalized = base
            .replace("://telegram.me/", "://t.me/", ignoreCase = true)
            .replace("://telegram.dog/", "://t.me/", ignoreCase = true)
            .replace("://www.t.me/", "://t.me/", ignoreCase = true)
        val noS = normalized.replace("t.me/s/", "t.me/", ignoreCase = true)
        return "$noS?embed=1&mode=tme"
    }

    internal fun parseTelegramHtmlMetadata(html: String): OembedResult? {
        return runCatching {
            val author = Regex("""class=["'][^"']*tgme_widget_message_author_name[^"']*["'][^>]*>(.*?)</""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1)
                ?.replace(Regex("<[^>]+>"), "")
                ?.trim()
                ?: parseMetaContent(html, "og:title")
                ?: ""
            val messageText = Regex("""class=["'][^"']*tgme_widget_message_text[^"']*["'][^>]*>(.*?)</div>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1)
                ?.replace(Regex("<[^>]+>"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?: parseMetaContent(html, "og:description")
                ?: ""
            val thumb = Regex("""tgme_widget_message_video_thumb[^>]+style=["'][^"']*background-image\s*:\s*url\(['"]?(https?://[^'")]+)['"]?\)""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)
                ?: parseMetaContent(html, "og:image")
                ?: ""
            val dur = Regex("""class=["'][^"']*message_video_duration[^"']*["'][^>]*>([^<]+)<""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.trim().orEmpty()
            val title = messageText.ifBlank { author }.ifBlank { return null }
            OembedResult(
                title = title,
                authorName = author.ifBlank { "Telegram Channel" },
                thumbnailUrl = thumb,
                durationText = dur,
            )
        }.getOrNull()
    }

    internal fun parseSnapchatHtmlMetadata(html: String): OembedResult? {
        return runCatching {
            val nextJson = Regex("""<script[^>]+id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1)?.trim() ?: return null
            val root = JSONObject(nextJson)
            val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps") ?: return null
            val story = pageProps.optJSONObject("story")
            val snapList = story?.optJSONArray("snapList")
            val firstSnap = snapList?.optJSONObject(0)
            val title = story?.optJSONObject("storyTitle")?.optString("value", "").orEmpty().trim()
                .ifBlank { pageProps.optJSONObject("videoMetadata")?.optString("name", "").orEmpty().trim() }
                .ifBlank { parseMetaContent(html, "og:title").orEmpty() }
            val author = pageProps.optJSONObject("userProfile")?.optJSONObject("publicProfileInfo")?.optString("title", "").orEmpty().trim()
                .ifBlank { story?.optString("username", "").orEmpty().trim() }
            val thumb = firstSnap?.optJSONObject("snapUrls")?.optString("mediaPreviewUrl")?.optIfHttp()
                ?: parseMetaContent(html, "og:image")
                ?: ""
            if (title.isBlank() && thumb.isBlank()) return null
            OembedResult(
                title = title.ifBlank { "Snapchat Video" },
                authorName = author.ifBlank { "Snapchat Creator" },
                thumbnailUrl = thumb,
            )
        }.getOrNull()
    }

    internal fun parseSnackVideoHtmlMetadata(html: String): OembedResult? {
        return runCatching {
            val title = parseMetaContent(html, "og:title")
                ?: parseMetaContent(html, "og:description")
                ?: Regex(""""caption"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.get(1)
                ?: ""
            val thumb = parseMetaContent(html, "og:image")?.optIfHttp()
                ?: Regex(""""coverUrl"\s*:\s*"(https?:[^"]+)"""").find(html)?.groupValues?.get(1)
                    ?.replace("\\u002F", "/")?.replace("\\/", "/")?.optIfHttp()
                ?: ""
            val author = Regex(""""userName"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.get(1)
                ?: Regex(""""authorName"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.get(1)
                ?: ""
            if (title.isBlank() && thumb.isBlank()) return null
            OembedResult(
                title = title.ifBlank { "SnackVideo Clip" },
                authorName = author.ifBlank { "SnackVideo Creator" },
                thumbnailUrl = thumb,
            )
        }.getOrNull()
    }

    private fun String?.optIfHttp(): String? = this?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

    internal fun resolveRedirectUrl(urlString: String): String? =
        resolveRedirectWithCookies(urlString)?.finalUrl

    internal fun resolveRedirectWithCookies(
        urlString: String,
        userAgent: String = MOBILE_UA,
    ): RedirectResolution? {
        val cacheKey = "$urlString|$userAgent"
        val now = System.currentTimeMillis()
        redirectCache[cacheKey]?.let { cached ->
            if (now - cached.fetchedAtMs < 5 * 60 * 1000L) return cached.resolution
        }
        val resolved = runCatching {
            var current = urlString
            val cookieJar = LinkedHashMap<String, String>()
            repeat(6) {
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 3000
                    readTimeout = 3500
                    setRequestProperty("User-Agent", userAgent)
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                    if (cookieJar.isNotEmpty()) {
                        setRequestProperty("Cookie", cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" })
                    }
                }
                try {
                    val code = conn.responseCode
                    conn.headerFields?.forEach { (key, values) ->
                        if (key.equals("Set-Cookie", ignoreCase = true)) {
                            values.forEach { rawCookie ->
                                val nv = rawCookie.substringBefore(';').trim()
                                val eq = nv.indexOf('=')
                                if (eq > 0) {
                                    cookieJar[nv.substring(0, eq).trim()] = nv.substring(eq + 1).trim()
                                }
                            }
                        }
                    }
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location")?.trim()
                        if (!loc.isNullOrBlank()) {
                            val lowerLoc = loc.lowercase()
                            val isHttpTarget = lowerLoc.startsWith("https://") ||
                                lowerLoc.startsWith("http://") ||
                                loc.startsWith("/") ||
                                !loc.contains("://")
                            if (!isHttpTarget) {
                                return@runCatching RedirectResolution(
                                    finalUrl = unwrapLoginNextUrl(current),
                                    cookiesHeader = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" },
                                )
                            }
                            val nextUrl = if (lowerLoc.startsWith("http")) loc else URL(URL(current), loc).toString()
                            val unwrapped = unwrapLoginNextUrl(nextUrl)
                            if (isLoginOrHomeRedirect(unwrapped) && !isLoginOrHomeRedirect(current)) {
                                return@runCatching RedirectResolution(
                                    finalUrl = unwrapLoginNextUrl(current),
                                    cookiesHeader = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" },
                                )
                            }
                            current = unwrapped
                        } else {
                            return@runCatching RedirectResolution(
                                finalUrl = unwrapLoginNextUrl(current),
                                cookiesHeader = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" },
                            )
                        }
                    } else {
                        return@runCatching RedirectResolution(
                            finalUrl = unwrapLoginNextUrl(current),
                            cookiesHeader = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" },
                        )
                    }
                } finally {
                    conn.disconnect()
                }
            }
            RedirectResolution(
                finalUrl = unwrapLoginNextUrl(current),
                cookiesHeader = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" },
            )
        }.getOrNull()
        if (resolved != null) {
            redirectCache[cacheKey] = CachedRedirectEntry(resolved, System.currentTimeMillis())
        }
        return resolved
    }

    internal fun isLoginOrHomeRedirect(url: String): Boolean {
        val parsedUri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        val host = parsedUri.host?.lowercase().orEmpty()
        val isSocialHost = "facebook.com" in host ||
            "fb.com" in host ||
            "instagram.com" in host ||
            "tiktok.com" in host ||
            "snapchat.com" in host ||
            "twitter.com" in host ||
            "x.com" in host
        if (!isSocialHost) return false
        val path = parsedUri.path?.lowercase().orEmpty().trimEnd('/')
        val query = parsedUri.query?.lowercase().orEmpty()
        val hasVideoQuery = Regex("(?:^|&)v=[^&]+").containsMatchIn(query) ||
            Regex("(?:^|&)story_fbid=[^&]+").containsMatchIn(query)
        if (hasVideoQuery) return false
        if (path.isEmpty()) return true
        val loginPrefixes = listOf(
            "/login",
            "/login.php",
            "/accounts/login",
            "/accounts/emailsignup",
            "/checkpoint",
            "/unsupportedbrowser",
            "/cookie/consent",
            "/challenge",
        )
        return loginPrefixes.any { prefix -> path == prefix || path.startsWith("$prefix/") }
    }

    private fun extractCanonicalOrOgUrl(html: String): String? {
        val canonicalMatch = Regex(
            """<link[^>]+rel=["']canonical["'][^>]+href=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        ).find(html)?.groupValues?.get(1)
            ?: Regex(
                """<link[^>]+href=["']([^"']+)["'][^>]+rel=["']canonical["']""",
                RegexOption.IGNORE_CASE,
            ).find(html)?.groupValues?.get(1)
        val ogUrl = parseMetaContent(html, "og:url")
        return (canonicalMatch ?: ogUrl)
            ?.replace("&amp;", "&")
            ?.trim()
            ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }

    internal fun unwrapLoginNextUrl(url: String): String {
        val lower = url.lowercase()
        val isFbLogin = "facebook.com/login" in lower || "fb.com/login" in lower
        val isIgLogin = "instagram.com/accounts/login" in lower
        if (!isFbLogin && !isIgLogin) return url
        val nextMatch = Regex("[?&]next=([^&#]+)").find(url)?.groupValues?.get(1) ?: return url
        val decoded = runCatching { java.net.URLDecoder.decode(nextMatch, "UTF-8") }.getOrNull().orEmpty().trim()
        return when {
            decoded.startsWith("https://") || decoded.startsWith("http://") -> decoded
            decoded.startsWith("/") && isIgLogin -> "https://www.instagram.com$decoded"
            decoded.startsWith("/") && isFbLogin -> "https://www.facebook.com$decoded"
            else -> url
        }
    }

    private fun fetchOembed(watchUrl: String): OembedResult? {
        return runCatching {
            val encoded = URLEncoder.encode(watchUrl, "UTF-8")
            val endpoint = "https://www.youtube.com/oembed?url=$encoded&format=json"
            val body = httpGet(endpoint, maxBytes = 64 * 1024) ?: return null
            parseOembedJson(body)
        }.getOrNull()
    }

    private fun fetchNoembed(watchUrl: String): OembedResult? {
        return runCatching {
            val encoded = URLEncoder.encode(watchUrl, "UTF-8")
            val endpoint = "https://noembed.com/embed?url=$encoded"
            val body = httpGet(endpoint, maxBytes = 64 * 1024) ?: return null
            parseOembedJson(body)
        }.getOrNull()
    }

    private data class PlayerApiDetails(
        val title: String?,
        val authorName: String?,
        val durationText: String?,
        val category: String?,
        val keywords: String?,
        val viewsCount: Long,
        val youtubeChannelId: String,
    )

    private fun fetchPlayerApiDetails(videoId: String): PlayerApiDetails? {
        return fetchPlayerApiDetailsForClient(
            videoId = videoId,
            clientName = "ANDROID",
            clientVersion = "19.44.38",
            userAgent = "com.google.android.youtube/19.44.38 (Linux; U; Android 14) gzip",
            androidSdk = 34,
        ) ?: fetchPlayerApiDetailsForClient(
            videoId = videoId,
            clientName = "IOS",
            clientVersion = "19.45.4",
            userAgent = "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X)",
            androidSdk = null,
        )
    }

    private fun fetchPlayerApiDetailsForClient(
        videoId: String,
        clientName: String,
        clientVersion: String,
        userAgent: String,
        androidSdk: Int?,
    ): PlayerApiDetails? {
        return runCatching {
            val payload = JSONObject().apply {
                put("videoId", videoId)
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", clientName)
                        put("clientVersion", clientVersion)
                        if (androidSdk != null) {
                            put("androidSdkVersion", androidSdk)
                        }
                        put("hl", "en")
                        put("gl", "US")
                    })
                })
            }.toString()
            val conn = (URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 2800
                readTimeout = 3200
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", userAgent)
            }
            try {
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(8192)
                    val sb = StringBuilder()
                    while (sb.length < 180 * 1024) {
                        val read = reader.read(buffer)
                        if (read <= 0) break
                        sb.append(buffer, 0, read)
                    }
                    sb.toString()
                }
                val json = JSONObject(body)
                val details = json.optJSONObject("videoDetails") ?: return@runCatching null
                val secs = details.optString("lengthSeconds", "").toLongOrNull()?.takeIf { it > 0L }
                    ?: details.optLong("lengthSeconds", 0L).takeIf { it > 0L }
                    ?: parseDurationFromHtml(body)?.let { durText ->
                        val parts = durText.split(":").mapNotNull { it.toLongOrNull() }
                        when (parts.size) {
                            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
                            2 -> parts[0] * 60L + parts[1]
                            else -> null
                        }
                    }
                val isLive = details.optBoolean("isLiveContent", false) && (secs == null || secs <= 0L)
                val duration = when {
                    isLive -> "LIVE"
                    secs != null && secs > 0L -> formatDurationSeconds(secs)
                    else -> null
                }
                val kwArr = details.optJSONArray("keywords")
                val keywordsJoined = buildString {
                    if (kwArr != null) {
                        for (i in 0 until minOf(kwArr.length(), 12)) {
                            val item = kwArr.optString(i, "").trim()
                            if (item.isNotBlank()) {
                                if (isNotEmpty()) append(", ")
                                append(item)
                            }
                        }
                    }
                }
                val microCategory = json.optJSONObject("microformat")
                    ?.optJSONObject("playerMicroformatRenderer")
                    ?.optString("category", "")
                    ?.takeIf { it.isNotBlank() }
                PlayerApiDetails(
                    title = details.optString("title", "").trim().takeIf { it.isNotBlank() },
                    authorName = details.optString("author", "").trim().takeIf { it.isNotBlank() },
                    durationText = duration,
                    category = microCategory,
                    keywords = keywordsJoined.takeIf { it.isNotBlank() },
                    viewsCount = details.optString("viewCount", "").toLongOrNull() ?: 0L,
                    youtubeChannelId = details.optString("channelId", "").trim(),
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun fetchWatchPageDetails(watchUrl: String): WatchPageDetails? {
        return runCatching {
            val html = httpGet(watchUrl, maxBytes = 760 * 1024, cookiesHeader = "SOCS=CAI") ?: return null
            WatchPageDetails(
                title = parseHtmlTitle(html),
                durationText = parseDurationFromHtml(html),
                category = parseCategoryFromHtml(html),
                keywords = parseKeywordsFromHtml(html),
                viewsCount = parseVideoViewsFromHtml(html),
                youtubeChannelId = parseChannelIdFromWatchHtml(html),
            )
        }.getOrNull()
    }

    private fun parseChannelIdFromWatchHtml(html: String): String {
        return Regex(""""(?:channelId|externalId)"\s*:\s*"(UC[a-zA-Z0-9_\-]{10,40})"""")
            .find(html)?.groupValues?.get(1)
            .orEmpty()
    }

    private fun parseMetaContent(html: String, key: String): String? {
        val escaped = Regex.escape(key)
        val p1 = Regex("""<meta\s+(?:property|name)=["']$escaped["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val p2 = Regex("""<meta\s+content=["']([^"']+)["']\s+(?:property|name)=["']$escaped["']""", RegexOption.IGNORE_CASE)
        return (p1.find(html)?.groupValues?.get(1) ?: p2.find(html)?.groupValues?.get(1))
            ?.replace("&amp;", "&")
            ?.replace("&quot;", "\"")
            ?.replace("&#39;", "'")
            ?.trim()
    }

    private fun httpGet(
        urlString: String,
        maxBytes: Int,
        cookiesHeader: String? = null,
        userAgent: String = MOBILE_UA,
        referer: String? = null,
    ): String? {
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3000
                readTimeout = 3500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                if (!referer.isNullOrBlank()) {
                    setRequestProperty("Referer", referer)
                }
                if (!cookiesHeader.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookiesHeader)
                }
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(8192)
                    val sb = StringBuilder()
                    while (sb.length < maxBytes) {
                        val read = reader.read(buffer)
                        if (read <= 0) break
                        sb.append(buffer, 0, read)
                    }
                    sb.toString()
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun parseOembedJson(jsonText: String): OembedResult? {
        return runCatching {
            val json = JSONObject(jsonText)
            val title = cleanResolvedTitle(json.optString("title", "")) ?: return null
            OembedResult(
                title = title,
                authorName = json.optString("author_name", "").trim(),
                thumbnailUrl = json.optString("thumbnail_url", "").trim(),
            )
        }.getOrNull()
    }

    internal fun parseDurationFromHtml(html: String): String? {
        val lengthMatch = Regex("""\\?"lengthSeconds\\?"\s*:\s*\\?"?(\d+)\\?"?""").find(html)
        if (lengthMatch != null) {
            val secs = lengthMatch.groupValues[1].toLongOrNull()
            if (secs != null && secs > 0L) return formatDurationSeconds(secs)
        }

        val approxMsMatch = Regex("""\\?"approxDurationMs\\?"\s*:\s*\\?"?(\d+)\\?"?""").find(html)
        if (approxMsMatch != null) {
            val ms = approxMsMatch.groupValues[1].toLongOrNull()
            if (ms != null && ms > 0L) {
                return formatDurationSeconds((ms / 1000.0).roundToLong().coerceAtLeast(1L))
            }
        }

        val isoMatch = Regex("""itemprop=["']duration["'][^>]*content=["'](PT[^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("""content=["'](PT[^"']+)["'][^>]*itemprop=["']duration["']""", RegexOption.IGNORE_CASE).find(html)
        if (isoMatch != null) {
            val secs = parseIsoDuration(isoMatch.groupValues[1])
            if (secs != null && secs > 0L) return formatDurationSeconds(secs)
        }

        val ogDurSec = Regex("""<meta\s+(?:property|name)=["'](?:video:duration|og:video:duration)["']\s+content=["'](\d+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)?.toLongOrNull()
            ?.takeIf { it > 0L }
        if (ogDurSec != null) return formatDurationSeconds(ogDurSec)

        return null
    }

    suspend fun fetchExactDurationText(
        urlOrId: String,
        fallbackType: VideoType = VideoType.VIDEO,
    ): String? = withContext(Dispatchers.IO) {
        if (fallbackType == VideoType.LIVE) return@withContext "LIVE"
        val parsed = YouTubeLinkParser.parse(urlOrId)
        if (parsed != null) {
            val meta = withTimeoutOrNull(4500L) { fetch(parsed.canonicalUrl, fallbackType) }
            return@withContext meta?.durationText?.takeIf { it.isNotBlank() }
        }
        val cleanUrl = SocialMediaLinkHelper.extractOrCleanUrl(urlOrId)
        if (!SocialMediaLinkHelper.isValidHttpUrl(cleanUrl)) return@withContext null
        val meta = withTimeoutOrNull(4500L) { fetchDownloadMetadata(cleanUrl, fallbackType) }
        meta?.durationText?.takeIf { it.isNotBlank() }
    }

    internal fun parseIsoDuration(iso: String): Long? {
        val match = Regex("""^PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?$""", RegexOption.IGNORE_CASE)
            .matchEntire(iso.trim()) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val mins = match.groupValues[2].toLongOrNull() ?: 0L
        val secs = match.groupValues[3].toLongOrNull() ?: 0L
        val total = hours * 3600L + mins * 60L + secs
        return total.takeIf { it > 0L }
    }

    internal fun formatDurationSeconds(totalSeconds: Long): String {
        val clamped = totalSeconds.coerceAtLeast(1L)
        val hours = clamped / 3600L
        val minutes = (clamped % 3600L) / 60L
        val seconds = clamped % 60L
        return if (hours > 0L) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    /**
     * Converts compact timer strings ("4:32", "1:05:10", "0:45", "LIVE") into clear human-readable labels
     * showing exact minutes & seconds when posting or previewing a link.
     */
    fun formatHumanDurationLabel(durationText: String): String {
        val clean = durationText.trim()
        if (clean.isBlank()) return ""
        if (clean.equals("LIVE", ignoreCase = true)) return "LIVE Stream"
        val parts = clean.split(":").mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> {
                val mins = parts[0]
                val secs = parts[1]
                when {
                    mins <= 0L && secs > 0L -> "$clean ($secs sec)"
                    mins > 0L && secs == 0L -> "$clean ($mins min)"
                    else -> "$clean ($mins min $secs sec)"
                }
            }
            3 -> {
                val hrs = parts[0]
                val mins = parts[1]
                if (mins > 0L) "$clean ($hrs hr $mins min)" else "$clean ($hrs hr)"
            }
            else -> clean
        }
    }

    internal fun parseHtmlTitle(html: String): String? {
        val ogTitle = Regex("""<meta\s+(?:property|name)=["']og:title["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
        val raw = ogTitle ?: Regex("""<title>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)
        return cleanResolvedTitle(raw)
    }

    private fun parseCategoryFromHtml(html: String): String? {
        return Regex(""""category"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.get(1)?.trim()
    }

    private fun parseKeywordsFromHtml(html: String): String? {
        return Regex("""<meta\s+name=["']keywords["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)?.trim()
    }

    internal fun mapYouTubeCategory(
        rawCategory: String?,
        fallbackType: VideoType,
        title: String = "",
        keywords: String = "",
        channelName: String = "",
    ): String {
        return CategoryRecommendationEngine.inferCategoryFromText(
            rawCategory = rawCategory,
            title = title,
            description = keywords,
            channelName = channelName,
            videoType = fallbackType,
        )
    }

    internal data class ParsedChannelHtmlMeta(
        val channelId: String?,
        val name: String,
        val handle: String,
        val avatarUrl: String,
        val bio: String,
        val subscribersCount: Long,
        val canonicalChannelUrl: String,
    )

    internal data class HtmlVideoEnrichment(
        val durationText: String = "",
        val viewsCount: Long = 0L,
        val isShort: Boolean = false,
        val title: String = "",
    )

    suspend fun fetchChannelAndVideos(
        channelUrlOrId: String,
    ): YouTubeChannelSyncResult? = withContext(Dispatchers.IO) {
        val parsed = YouTubeLinkParser.parseChannel(channelUrlOrId) ?: return@withContext null
        withTimeoutOrNull(9000L) {
            val baseChannelUrl = parsed.canonicalUrl.trimEnd('/')
            val videosTabUrl = "$baseChannelUrl/videos"
            val shortsTabUrl = "$baseChannelUrl/shorts"

            coroutineScope {
                val mainHtmlDeferred = async {
                    httpGet(
                        urlString = videosTabUrl,
                        maxBytes = 420 * 1024,
                        cookiesHeader = "SOCS=CAI",
                        userAgent = DESKTOP_UA,
                    ) ?: httpGet(
                        urlString = baseChannelUrl,
                        maxBytes = 420 * 1024,
                        cookiesHeader = "SOCS=CAI",
                        userAgent = DESKTOP_UA,
                    )
                }
                val shortsHtmlDeferred = async {
                    withTimeoutOrNull(4500L) {
                        httpGet(
                            urlString = shortsTabUrl,
                            maxBytes = 320 * 1024,
                            cookiesHeader = "SOCS=CAI",
                            userAgent = DESKTOP_UA,
                        )
                    }
                }
                val mainHtml = mainHtmlDeferred.await().orEmpty()
                val htmlMeta = parseChannelMetadataFromHtml(mainHtml, baseChannelUrl)
                val resolvedChannelId = (parsed.channelId ?: htmlMeta.channelId)
                    ?.takeIf { it.startsWith("UC") && it.length >= 12 }
                    ?: return@coroutineScope null

                val rssUrl = "https://www.youtube.com/feeds/videos.xml?channel_id=$resolvedChannelId"
                val rssDeferred = async {
                    httpGet(
                        urlString = rssUrl,
                        maxBytes = 512 * 1024,
                        cookiesHeader = "SOCS=CAI",
                        userAgent = DESKTOP_UA,
                    )
                }
                val shortsHtml = shortsHtmlDeferred.await().orEmpty()
                val rssXml = rssDeferred.await().orEmpty()

                val videoEnrichments = parseHtmlVideoEnrichments(mainHtml)
                val shortsEnrichments = parseHtmlVideoEnrichments(shortsHtml, forceShort = true)
                val rssVideos = parseYouTubeRssXml(rssXml)

                val mergedMap = LinkedHashMap<String, SyncedYouTubeVideo>()
                for (item in rssVideos) {
                    val vEnrich = videoEnrichments[item.videoId]
                    val sEnrich = shortsEnrichments[item.videoId]
                    val isShort = sEnrich != null || vEnrich?.isShort == true || item.videoType == VideoType.SHORT
                    val bestViews = maxOf(item.viewsCount, vEnrich?.viewsCount ?: 0L, sEnrich?.viewsCount ?: 0L)
                    val bestDur = sEnrich?.durationText?.takeIf { it.isNotBlank() }
                        ?: vEnrich?.durationText?.takeIf { it.isNotBlank() }
                        ?: item.durationText
                    mergedMap[item.videoId] = item.copy(
                        videoType = if (isShort) VideoType.SHORT else item.videoType,
                        canonicalUrl = if (isShort) {
                            "https://www.youtube.com/shorts/${item.videoId}"
                        } else {
                            "https://www.youtube.com/watch?v=${item.videoId}"
                        },
                        durationText = bestDur,
                        viewsCount = bestViews,
                    )
                }

                // Include Shorts or channel grid videos even if outside the latest 15 RSS entries
                val nowMs = System.currentTimeMillis()
                for ((vidId, enrich) in shortsEnrichments + videoEnrichments) {
                    if (vidId !in mergedMap && enrich.title.isNotBlank()) {
                        val isShort = enrich.isShort || vidId in shortsEnrichments
                        mergedMap[vidId] = SyncedYouTubeVideo(
                            videoId = vidId,
                            canonicalUrl = if (isShort) {
                                "https://www.youtube.com/shorts/$vidId"
                            } else {
                                "https://www.youtube.com/watch?v=$vidId"
                            },
                            title = enrich.title.take(140),
                            description = "",
                            thumbnailUrl = "https://img.youtube.com/vi/$vidId/hqdefault.jpg",
                            publishedAtMillis = nowMs - 60_000L,
                            durationText = enrich.durationText,
                            videoType = if (isShort) VideoType.SHORT else VideoType.VIDEO,
                            viewsCount = enrich.viewsCount,
                        )
                    }
                }

                // Enrich top channel videos that still have 0 views with live watch-page view counts
                val zeroViewIds = mergedMap.values
                    .filter { it.viewsCount <= 0L }
                    .take(8)
                    .map { it.videoId }
                if (zeroViewIds.isNotEmpty()) {
                    withTimeoutOrNull(3600L) {
                        coroutineScope {
                            zeroViewIds.map { vidId ->
                                async {
                                    vidId to fetchWatchPageDetails("https://www.youtube.com/watch?v=$vidId")
                                }
                            }.forEach { deferred ->
                                val (vidId, details) = deferred.await()
                                if (details != null) {
                                    val existing = mergedMap[vidId] ?: return@forEach
                                    val enrichedViews = maxOf(existing.viewsCount, details.viewsCount)
                                    val enrichedDuration = details.durationText?.takeIf { it.isNotBlank() } ?: existing.durationText
                                    mergedMap[vidId] = existing.copy(
                                        viewsCount = enrichedViews,
                                        durationText = enrichedDuration,
                                    )
                                }
                            }
                        }
                    }
                }

                val safeHandle = htmlMeta.handle.ifBlank {
                    parsed.handle ?: "@${htmlMeta.name.replace(Regex("[^a-zA-Z0-9_]"), "").take(24).ifBlank { "youtube" }}"
                }
                YouTubeChannelSyncResult(
                    channelId = resolvedChannelId,
                    name = htmlMeta.name.ifBlank { safeHandle.removePrefix("@") }.take(80),
                    handle = (if (safeHandle.startsWith("@")) safeHandle else "@$safeHandle").take(40),
                    avatarUrl = htmlMeta.avatarUrl.take(500),
                    bio = htmlMeta.bio.take(300),
                    subscribersCount = htmlMeta.subscribersCount,
                    canonicalChannelUrl = "https://www.youtube.com/channel/$resolvedChannelId",
                    videos = mergedMap.values.toList(),
                )
            }
        }
    }

    internal fun parseChannelMetadataFromHtml(
        html: String,
        fallbackUrl: String,
    ): ParsedChannelHtmlMeta {
        val channelId = Regex("""<link\s+rel=["']canonical["']\s+href=["']https?://(?:www\.)?youtube\.com/channel/(UC[a-zA-Z0-9_\-]{10,40})["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
            ?: Regex(""""(?:externalId|channelId|browseId)"\s*:\s*"(UC[a-zA-Z0-9_\-]{10,40})"""").find(html)?.groupValues?.get(1)
            ?: Regex("""youtube\.com/channel/(UC[a-zA-Z0-9_\-]{10,40})""").find(html)?.groupValues?.get(1)

        val name = parseMetaContent(html, "og:title")
            ?.replace(" - YouTube", "")
            ?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("YouTube", ignoreCase = true) }
            ?: Regex(""""title"\s*:\s*"([^"]{1,80})"\s*,\s*"avatar"""").find(html)?.groupValues?.get(1)
            ?: ""

        val vanityHandle = Regex(""""vanityChannelUrl"\s*:\s*"https?://(?:www\.)?youtube\.com/(@[^"/?]+)"""")
            .find(html)?.groupValues?.get(1)
            ?: Regex(""""canonicalBaseUrl"\s*:\s*"/(@[^"/?]+)"""")
                .find(html)?.groupValues?.get(1)
            ?: ""

        val avatarUrl = parseMetaContent(html, "og:image")?.takeIf { it.startsWith("http") }
            ?: Regex(""""avatar"\s*:\s*\{\s*"thumbnails"\s*:\s*\[\s*\{\s*"url"\s*:\s*"(https:[^"]+)"""")
                .find(html)?.groupValues?.get(1)?.replace("\\u002F", "/")
            ?: ""

        val bio = parseMetaContent(html, "og:description").orEmpty()

        val subsRaw = Regex(""""subscriberCountText"\s*:\s*\{\s*(?:"accessibility"[^}]+\}\s*,\s*)?"simpleText"\s*:\s*"([^"]+)"""")
            .find(html)?.groupValues?.get(1)
            ?: Regex(""""attributedSubscriberCountText"\s*:\s*\{\s*"content"\s*:\s*"([^"]+)"""")
                .find(html)?.groupValues?.get(1)
            ?: Regex("""([0-9]+(?:\.[0-9]+)?\s*[KMBkmb]?)\s+subscribers?""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)
            ?: "0"

        return ParsedChannelHtmlMeta(
            channelId = channelId,
            name = unescapeHtmlEntities(name),
            handle = vanityHandle,
            avatarUrl = avatarUrl,
            bio = unescapeHtmlEntities(bio),
            subscribersCount = parseCompactCountText(subsRaw),
            canonicalChannelUrl = channelId?.let { "https://www.youtube.com/channel/$it" } ?: fallbackUrl,
        )
    }

    internal fun parseYouTubeRssXml(xml: String): List<SyncedYouTubeVideo> {
        if (xml.isBlank()) return emptyList()
        val entryRegex = Regex("""<entry>(.*?)</entry>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val result = mutableListOf<SyncedYouTubeVideo>()
        for (match in entryRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val videoId = Regex("""<yt:videoId>([^<]+)</yt:videoId>""").find(block)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.matches(Regex("^[a-zA-Z0-9_\\-]{6,20}$")) } ?: continue
            val title = unescapeHtmlEntities(
                Regex("""<title>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL).find(block)?.groupValues?.get(1)?.trim().orEmpty()
            ).ifBlank { "YouTube Video ($videoId)" }
            val altHref = Regex("""<link\s+rel=["']alternate["']\s+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val isShort = "/shorts/" in altHref.lowercase()
            val publishedRaw = Regex("""<published>([^<]+)</published>""").find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val publishedMs = parseIsoTimestampMillis(publishedRaw)
            val thumb = Regex("""<media:thumbnail\s+[^>]*url=["']([^"']+)["']""").find(block)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.startsWith("http") }
                ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
            val desc = unescapeHtmlEntities(
                Regex("""<media:description>(.*?)</media:description>""", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1)?.trim().orEmpty()
            ).take(800)
            val views = Regex("""<media:statistics\s+[^>]*views=["'](\d+)["']""").find(block)?.groupValues?.get(1)?.toLongOrNull()
                ?: 0L
            result += SyncedYouTubeVideo(
                videoId = videoId,
                canonicalUrl = if (isShort) "https://www.youtube.com/shorts/$videoId" else "https://www.youtube.com/watch?v=$videoId",
                title = title.take(140),
                description = desc,
                thumbnailUrl = thumb,
                publishedAtMillis = publishedMs,
                durationText = "",
                videoType = if (isShort) VideoType.SHORT else VideoType.VIDEO,
                viewsCount = views.coerceAtLeast(0L),
            )
        }
        return result
    }

    internal fun parseHtmlVideoEnrichments(
        html: String,
        forceShort: Boolean = false,
    ): Map<String, HtmlVideoEnrichment> {
        if (html.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, HtmlVideoEnrichment>()
        val windowRegex = Regex(""""videoId"\s*:\s*"([a-zA-Z0-9_\-]{11})"""")
        for (match in windowRegex.findAll(html)) {
            val vidId = match.groupValues[1]
            if (vidId in map) continue
            val sliceStart = (match.range.first - 80).coerceAtLeast(0)
            val sliceEnd = (match.range.last + 1400).coerceAtMost(html.length)
            val window = html.substring(sliceStart, sliceEnd)
            val title = Regex(""""title"\s*:\s*\{\s*(?:"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"([^"]{1,140})"|"simpleText"\s*:\s*"([^"]{1,140})")""")
                .find(window)
                ?.let { m -> m.groupValues[1].ifBlank { m.groupValues[2] } }
                .orEmpty()
            val viewsRaw = Regex(""""viewCountText"\s*:\s*\{\s*"simpleText"\s*:\s*"([^"]+)"""")
                .find(window)?.groupValues?.get(1)
                ?: Regex(""""viewCountText"\s*:\s*"([^"]+)"""").find(window)?.groupValues?.get(1)
                ?: ""
            val durationRaw = Regex(""""lengthText"\s*:\s*\{\s*(?:"accessibility"[^}]+\}\s*,\s*)?"simpleText"\s*:\s*"([0-9:]{3,9})"""")
                .find(window)?.groupValues?.get(1)
                ?: Regex(""""lengthText"\s*:\s*\{\s*(?:"accessibility"[^}]+\}\s*,\s*)?"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"([0-9:]{3,9})"""")
                    .find(window)?.groupValues?.get(1)
                ?: Regex(""""thumbnailOverlayTimeStatusRenderer"\s*:\s*\{[^}]*"text"\s*:\s*\{\s*(?:"accessibility"[^}]+\}\s*,\s*)?"simpleText"\s*:\s*"([0-9:]{3,9})"""")
                    .find(window)?.groupValues?.get(1)
                .orEmpty()
            val isShortUrl = forceShort || "/shorts/$vidId" in window
            map[vidId] = HtmlVideoEnrichment(
                durationText = durationRaw,
                viewsCount = parseCompactCountText(viewsRaw),
                isShort = isShortUrl,
                title = unescapeHtmlEntities(title),
            )
        }
        return map
    }

    internal fun parseVideoViewsFromHtml(html: String): Long {
        if (html.isBlank()) return 0L
        val exactQuotedJson = Regex(""""viewCount"\s*:\s*"(\d+)"""").find(html)?.groupValues?.get(1)?.toLongOrNull()
        if (exactQuotedJson != null && exactQuotedJson >= 0L) return exactQuotedJson
        val exactNumericJson = Regex(""""viewCount"\s*:\s*(\d+)""").find(html)?.groupValues?.get(1)?.toLongOrNull()
        if (exactNumericJson != null && exactNumericJson >= 0L) return exactNumericJson
        val metaCount = Regex("""itemprop=["']interactionCount["'][^>]*content=["'](\d+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)?.toLongOrNull()
            ?: Regex("""content=["'](\d+)["'][^>]*itemprop=["']interactionCount["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.toLongOrNull()
        if (metaCount != null && metaCount >= 0L) return metaCount
        val simpleTextMatch = Regex(""""(?:viewCountText|shortViewCountText)"\s*:\s*\{\s*"simpleText"\s*:\s*"([^"]+)"""")
            .find(html)?.groupValues?.get(1)
        if (!simpleTextMatch.isNullOrBlank()) {
            val parsed = parseCompactCountText(simpleTextMatch)
            if (parsed > 0L) return parsed
        }
        val runsMatch = Regex(""""(?:viewCountText|shortViewCountText)"\s*:\s*\{\s*"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"([^"]+)"""")
            .find(html)?.groupValues?.get(1)
        if (!runsMatch.isNullOrBlank()) {
            val parsed = parseCompactCountText(runsMatch)
            if (parsed > 0L) return parsed
        }
        return 0L
    }

    internal fun parseCompactCountText(raw: String): Long {
        val cleaned = raw.replace(",", "").trim()
        val match = Regex("""([0-9]+(?:\.[0-9]+)?)\s*([KMBkmb])?""").find(cleaned) ?: return 0L
        val num = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val mult = when (match.groupValues[2].uppercase()) {
            "K" -> 1_000.0
            "M" -> 1_000_000.0
            "B" -> 1_000_000_000.0
            else -> 1.0
        }
        return (num * mult).roundToLong().coerceAtLeast(0L)
    }

    internal fun parseIsoTimestampMillis(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        )
        for (pattern in formats) {
            runCatching {
                val sdf = java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                sdf.parse(raw.trim())?.time
            }.getOrNull()?.let { return it }
        }
        return System.currentTimeMillis()
    }

    private fun unescapeHtmlEntities(input: String): String =
        input.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("\\u0026", "&")
            .replace("\\\"", "\"")
            .trim()
}

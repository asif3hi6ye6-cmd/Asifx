package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.min

enum class VideoType(val label: String) {
    VIDEO("Video"),
    SHORT("Shorts"),
    LIVE("Live");

    companion object {
        fun fromRaw(raw: String?): VideoType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: VIDEO
    }
}

enum class LibraryEntryType {
    HISTORY,
    LIKED,
    DISLIKED,
    STARRED,
    WATCH_LATER,
    SAVED,
    SUBSCRIPTION;

    companion object {
        fun fromRaw(raw: String?): LibraryEntryType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HISTORY
    }
}

enum class PayoutProvider(val displayName: String, val urduLabel: String) {
    JAZZCASH("JazzCash", "جیز کیش"),
    NAYAPAY("NayaPay", "نیا پے"),
    SADAPAY("SadaPay", "سادہ پے"),
    CARD("Global Card (Visa / Mastercard)", "عالمی کارڈ (ہر ملک میں)");

    companion object {
        val GLOBAL_UI_PROVIDERS: List<PayoutProvider> = listOf(JAZZCASH, CARD)

        fun fromRaw(raw: String?): PayoutProvider =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CARD
    }
}

enum class PayoutStatus(val label: String) {
    PROCESSING("Processing"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String?): PayoutStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PROCESSING
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val photoUrl: String = "",
    val bio: String = "",
    val preferredLanguage: String = "English",
    val preferredQuality: String = "Auto",
    val autoplayEnabled: Boolean = true,
    val dataSaverEnabled: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val withdrawnPkr: Double = 0.0,
    val bonusStarsPkr: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Immutable
@Keep
@IgnoreExtraProperties
data class ChannelProfile(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val handle: String = "",
    val avatarUrl: String = "",
    val bio: String = "",
    val subscribersCount: Long = 0L,
    val videosCount: Long = 0L,
    val publicChannel: Boolean = true,
    val youtubeChannelUrl: String = "",
    val youtubeChannelId: String = "",
    val defaultCreatorAdUrl: String = "",
    val defaultCreatorAdTitle: String = "",
    val lastSyncedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

fun buildChannelLookupMap(channels: List<ChannelProfile>): Map<String, ChannelProfile> {
    if (channels.isEmpty()) return emptyMap()
    return buildMap {
        for (ch in channels) {
            if (ch.id.isNotBlank()) put(ch.id, ch)
        }
        for (ch in channels) {
            if (ch.ownerId.isNotBlank()) putIfAbsent(ch.ownerId, ch)
        }
    }
}

fun resolveChannelForKeys(
    channels: List<ChannelProfile>,
    primaryId: String,
    secondaryId: String = "",
): ChannelProfile? {
    val c1 = primaryId.trim()
    val c2 = secondaryId.trim()
    if (c1.isBlank() && c2.isBlank()) return null
    return (if (c1.isNotBlank()) channels.firstOrNull { it.id == c1 } else null)
        ?: (if (c2.isNotBlank()) channels.firstOrNull { it.id == c2 } else null)
        ?: (if (c1.isNotBlank()) channels.firstOrNull { it.ownerId == c1 } else null)
        ?: (if (c2.isNotBlank()) channels.firstOrNull { it.ownerId == c2 } else null)
}

enum class WatchTier {
    SHORT,
    HALF,
    FULL;

    companion object {
        fun fromRaw(raw: String?): WatchTier? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class VideoPost(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val channelHandle: String = "",
    val channelAvatarUrl: String = "",
    val youtubeUrl: String = "",
    val youtubeVideoId: String = "",
    val youtubeChannelId: String = "",
    val thumbnailUrl: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "All",
    val durationText: String = "",
    val creatorAdUrl: String = "",
    val creatorAdTitle: String = "",
    val videoType: String = VideoType.VIDEO.name,
    val visibility: String = "public",
    val viewsCount: Long = 0L,
    val shortViewsCount: Long = 0L,
    val longFullViewsCount: Long = 0L,
    val longHalfViewsCount: Long = 0L,
    val likesCount: Long = 0L,
    val dislikesCount: Long = 0L,
    val starsCount: Long = 0L,
    val commentsCount: Long = 0L,
    val sharesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedType: VideoType
        get() = VideoType.fromRaw(videoType)

    fun hasCreatorAd(): Boolean =
        com.example.ads.AdScheduleController.isSafeWebNavigationUrl(creatorAdUrl)

    fun isCreatorSubmittedVideo(): Boolean =
        ownerId.isNotBlank() ||
            youtubeChannelId.isNotBlank() ||
            hasCreatorAd() ||
            id.startsWith("vid_") ||
            id.startsWith("yt_") ||
            id.startsWith("inapp_") ||
            id.startsWith("dl_")

    fun parseDurationSeconds(): Long {
        val parts = durationText.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            3 -> (parts[0] * 3600L) + (parts[1] * 60L) + parts[2]
            2 -> (parts[0] * 60L) + parts[1]
            1 -> parts[0]
            else -> if (parsedType == VideoType.SHORT) 45L else 210L
        }.coerceAtLeast(1L)
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class DeviceViewRecord(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val deviceId: String = "",
    val viewerUid: String = "",
    val videoType: String = VideoType.VIDEO.name,
    val watchTier: String = WatchTier.HALF.name,
    val watchedPercent: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Immutable
@Keep
@IgnoreExtraProperties
data class VideoComment(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val userId: String = "",
    val authorName: String = "",
    val authorAvatarUrl: String = "",
    val text: String = "",
    val likesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Immutable
@Keep
@IgnoreExtraProperties
data class CommunityPost(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val channelName: String = "",
    val channelAvatarUrl: String = "",
    val content: String = "",
    val linkedYoutubeUrl: String = "",
    val visibility: String = "public",
    val likesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Immutable
@Keep
@IgnoreExtraProperties
data class UserLibraryEntry(
    @DocumentId val id: String = "",
    val entryType: String = LibraryEntryType.HISTORY.name,
    val targetId: String = "",
    val title: String = "",
    val subtitle: String = "",
    val thumbnailUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedType: LibraryEntryType
        get() = LibraryEntryType.fromRaw(entryType)
}

@Immutable
@Keep
@IgnoreExtraProperties
data class PayoutMethod(
    @DocumentId val id: String = "",
    val provider: String = PayoutProvider.CARD.name,
    val accountTitle: String = "",
    val accountIdentifier: String = "",
    val cardBrand: String = "Visa",
    val maxUsdLimit: Double = 100.0,
    val primaryMethod: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedProvider: PayoutProvider
        get() = PayoutProvider.fromRaw(provider)
}

@Immutable
@Keep
@IgnoreExtraProperties
data class PayoutRequest(
    @DocumentId val id: String = "",
    val provider: String = PayoutProvider.CARD.name,
    val accountSummary: String = "",
    val amountPkr: Double = 0.0,
    val amountUsd: Double = 0.0,
    val viewsClaimed: Long = 0L,
    val status: String = PayoutStatus.PROCESSING.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val parsedProvider: PayoutProvider
        get() = PayoutProvider.fromRaw(provider)

    val parsedStatus: PayoutStatus
        get() = PayoutStatus.fromRaw(status)
}

@Immutable
data class ParsedYouTubeLink(
    val videoId: String,
    val canonicalUrl: String,
    val thumbnailUrl: String,
    val isShortsUrl: Boolean,
)

@Immutable
data class ParsedYouTubeChannel(
    val channelId: String?,
    val handle: String?,
    val customPath: String?,
    val canonicalUrl: String,
)

object YouTubeLinkParser {
    private val safeIdRegex = Regex("^[a-zA-Z0-9_\\-]{6,20}$")
    private val urlExtractRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val schemelessYoutubeRegex = Regex(
        """(?:(?:www|m|music)\.)?(?:youtube(?:-nocookie)?\.com|youtu\.be)/[^\s<>"']+""",
        RegexOption.IGNORE_CASE,
    )
    private val schemelessSocialRegex = Regex(
        """(?:(?:www|m|vm|vt|l|k|t|old|mobile|player|v|story|share)\.)?(?:tiktok\.com|tiktokv\.com|instagram\.com|instagr\.am|facebook\.com|fb\.watch|fb\.com|x\.com|twitter\.com|t\.co|vimeo\.com|dailymotion\.com|dai\.ly|reddit\.com|redd\.it|threads\.net|threads\.com|pinterest\.com|pin\.it|snackvideo\.com|sck\.io|likee\.video|kwai\.com|snapchat\.com|t\.me|telegram\.me|telegram\.dog)/[^\s<>"']+""",
        RegexOption.IGNORE_CASE,
    )
    private val schemelessGeneralRegex = Regex(
        """(?:[a-zA-Z0-9\-]+\.)+[a-zA-Z]{2,24}/[^\s<>"']+""",
        RegexOption.IGNORE_CASE,
    )
    private val youtubePatterns = listOf(
        Regex("""(?:youtube(?:-nocookie)?\.com/shorts/)([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
        Regex("""(?:youtube(?:-nocookie)?\.com/live/)([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
        Regex("""(?:youtube(?:-nocookie)?\.com/embed/)([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
        Regex("""(?:youtube(?:-nocookie)?\.com/v/)([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
        Regex("""(?:youtube(?:-nocookie)?\.com/watch/)([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
        Regex("""(?:youtu\.be/)([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
        Regex("""[?&]v=([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
        Regex("""[?&]vi=([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
        Regex("""(?:v%3D|v=|shorts%2F)([a-zA-Z0-9_\-]{6,20})""", RegexOption.IGNORE_CASE),
    )

    private fun stripInvisibleAndTrimUrl(url: String): String =
        url.replace(Regex("""[\u200B-\u200F\uFEFF]"""), "")
            .trimEnd('.', ',', ';', ')', ']', '"', '\'', '!')

    fun extractAllUrls(text: String): List<String> =
        urlExtractRegex.findAll(text)
            .map { stripInvisibleAndTrimUrl(it.value) }
            .filter { it.isNotBlank() }
            .toList()

    fun extractFirstUrl(text: String): String? {
        val cleanedText = text.replace(Regex("""[\u200B-\u200F\uFEFF]"""), "")
        val all = extractAllUrls(cleanedText)
        if (all.isNotEmpty()) {
            return all.firstOrNull { isYouTubeHost(it) } ?: all.first()
        }
        val schemelessYt = schemelessYoutubeRegex.find(cleanedText)?.value
            ?.let(::stripInvisibleAndTrimUrl)
        if (!schemelessYt.isNullOrBlank()) return "https://$schemelessYt"

        val schemelessSoc = schemelessSocialRegex.find(cleanedText)?.value
            ?.let(::stripInvisibleAndTrimUrl)
        if (!schemelessSoc.isNullOrBlank()) return "https://$schemelessSoc"

        val schemelessAny = schemelessGeneralRegex.find(cleanedText)?.value
            ?.let(::stripInvisibleAndTrimUrl)
        return schemelessAny?.let { "https://$it" }
    }

    private fun isYouTubeHost(url: String): Boolean {
        val lower = url.lowercase()
        return "youtube.com" in lower || "youtu.be" in lower || "youtube-nocookie.com" in lower
    }

    fun looksLikeYouTubeUrl(input: String): Boolean {
        val raw = input.trim()
        if (raw.isEmpty()) return false
        val candidate = extractFirstUrl(raw) ?: raw
        return isYouTubeHost(candidate)
    }

    fun isSupportedMediaUrl(input: String): Boolean = parse(input) != null

    fun parse(input: String): ParsedYouTubeLink? {
        val rawTrimmed = input.trim()
        if (rawTrimmed.isEmpty()) return null

        val candidateUrls = extractAllUrls(rawTrimmed)
        val candidates = buildList {
            candidateUrls.filter { isYouTubeHost(it) }.forEach { add(it) }
            extractFirstUrl(rawTrimmed)?.let { add(it) }
            add(rawTrimmed)
        }.distinct()

        for (candidate in candidates) {
            val isShort = candidate.contains("/shorts/", ignoreCase = true)
            var extractedId: String? = null

            for (pattern in youtubePatterns) {
                val match = pattern.find(candidate)
                if (match != null) {
                    extractedId = match.groupValues[1]
                    break
                }
            }

            if (extractedId == null && safeIdRegex.matches(candidate)) {
                extractedId = candidate
            }

            val finalId = extractedId?.takeIf { safeIdRegex.matches(it) } ?: continue
            val canonical = if (isShort) {
                "https://www.youtube.com/shorts/$finalId"
            } else {
                "https://www.youtube.com/watch?v=$finalId"
            }
            return ParsedYouTubeLink(
                videoId = finalId,
                canonicalUrl = canonical,
                thumbnailUrl = "https://img.youtube.com/vi/$finalId/hqdefault.jpg",
                isShortsUrl = isShort,
            )
        }
        return null
    }

    private val channelIdRegex = Regex("""(?:youtube\.com/channel/)(UC[a-zA-Z0-9_\-]{10,40})""", RegexOption.IGNORE_CASE)
    private val handleRegex = Regex("""(?:youtube\.com/)(@[a-zA-Z0-9_.\-]{2,50})""", RegexOption.IGNORE_CASE)
    private val customChannelRegex = Regex("""(?:youtube\.com/)(?:c|user)/([a-zA-Z0-9_.\-]{2,60})""", RegexOption.IGNORE_CASE)

    fun parseChannel(input: String): ParsedYouTubeChannel? {
        val raw = input.trim()
        if (raw.isEmpty()) return null

        val candidate = buildList {
            extractAllUrls(raw).filter { isYouTubeHost(it) }.forEach { add(it) }
            extractFirstUrl(raw)?.let { add(it) }
            add(raw)
        }.firstOrNull { isYouTubeHost(it) || it.startsWith("@") || it.matches(Regex("^UC[a-zA-Z0-9_\\-]{20,32}$")) }
            ?: return null

        val normalized = when {
            candidate.startsWith("@") -> "https://www.youtube.com/${candidate.substringBefore('?').substringBefore('/')}"
            candidate.matches(Regex("^UC[a-zA-Z0-9_\\-]{20,32}$")) -> "https://www.youtube.com/channel/$candidate"
            else -> candidate
        }
        // If it's explicitly a single watch/shorts video URL without a channel segment, don't misclassify as channel
        val cleanNoQuery = normalized.substringBefore('?').substringBefore('#')
        if (cleanNoQuery.contains("/watch", ignoreCase = true) ||
            cleanNoQuery.contains("/shorts/", ignoreCase = true) ||
            cleanNoQuery.contains("youtu.be/", ignoreCase = true)
        ) {
            return null
        }

        channelIdRegex.find(cleanNoQuery)?.let { match ->
            val cid = match.groupValues[1]
            return ParsedYouTubeChannel(
                channelId = cid,
                handle = null,
                customPath = null,
                canonicalUrl = "https://www.youtube.com/channel/$cid",
            )
        }
        handleRegex.find(cleanNoQuery)?.let { match ->
            val handle = match.groupValues[1]
            return ParsedYouTubeChannel(
                channelId = null,
                handle = handle,
                customPath = null,
                canonicalUrl = "https://www.youtube.com/$handle",
            )
        }
        customChannelRegex.find(cleanNoQuery)?.let { match ->
            val custom = match.groupValues[1]
            val prefix = if ("/user/" in cleanNoQuery.lowercase()) "user" else "c"
            return ParsedYouTubeChannel(
                channelId = null,
                handle = null,
                customPath = "$prefix/$custom",
                canonicalUrl = "https://www.youtube.com/$prefix/$custom",
            )
        }
        // Also accept bare vanity URL like youtube.com/MrBeast
        val afterDomain = cleanNoQuery.substringAfter("youtube.com/", "").trimEnd('/')
        if (afterDomain.isNotBlank() &&
            '/' !in afterDomain &&
            afterDomain.lowercase() !in setOf("feed", "results", "playlist", "live", "gaming", "music", "news", "sports", "shorts")
        ) {
            return ParsedYouTubeChannel(
                channelId = null,
                handle = if (afterDomain.startsWith("@")) afterDomain else "@$afterDomain",
                customPath = afterDomain,
                canonicalUrl = "https://www.youtube.com/$afterDomain",
            )
        }
        return null
    }

    const val DEFAULT_APP_ORIGIN = "https://com.aistudio.streamtube.k7m9qx"

    fun buildAppOrigin(packageName: String?): String {
        val cleanPkg = packageName?.trim()?.lowercase()?.takeIf { pkg ->
            pkg.isNotBlank() && pkg.all { it.isLetterOrDigit() || it == '.' || it == '_' }
        } ?: "com.aistudio.streamtube.k7m9qx"
        return "https://$cleanPkg"
    }

    fun buildDirectEmbedUrl(
        videoId: String,
        autoplay: Boolean = true,
        muted: Boolean = false,
        loop: Boolean = false,
        useNoCookie: Boolean = false,
        appOrigin: String = DEFAULT_APP_ORIGIN,
    ): String {
        val safeId = videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        val safeOrigin = appOrigin.trim().removeSuffix("/").ifBlank { DEFAULT_APP_ORIGIN }
        val encodedOrigin = runCatching {
            java.net.URLEncoder.encode(safeOrigin, "UTF-8")
        }.getOrDefault(safeOrigin)
        val host = if (useNoCookie) "https://www.youtube-nocookie.com" else "https://www.youtube.com"
        val autoplayInt = if (autoplay) 1 else 0
        val muteInt = if (muted) 1 else 0
        val loopClause = if (loop && safeId.isNotBlank()) "&loop=1&playlist=$safeId" else ""
        return "$host/embed/$safeId?autoplay=$autoplayInt&mute=$muteInt&playsinline=1&rel=0&modestbranding=1&enablejsapi=1&origin=$encodedOrigin&widget_referrer=$encodedOrigin$loopClause"
    }

    fun buildEmbedHtml(
        videoId: String,
        autoplay: Boolean = true,
        muted: Boolean = false,
        loop: Boolean = false,
        appOrigin: String = DEFAULT_APP_ORIGIN,
    ): String {
        val safeId = videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        val safeOrigin = appOrigin.trim().removeSuffix("/").ifBlank { DEFAULT_APP_ORIGIN }
        val autoplayInt = if (autoplay) 1 else 0
        val mutedInt = if (muted) 1 else 0
        val loopInt = if (loop) 1 else 0
        val playlistClause = if (loop) ", playlist: '$safeId'" else ""
        val fallbackMuteQuery = if (muted) "&mute=1" else ""
        val fallbackLoopQuery = if (loop) "&loop=1&playlist=$safeId" else ""
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
              <link rel="preconnect" href="https://www.youtube.com"/>
              <link rel="preconnect" href="https://www.youtube-nocookie.com"/>
              <link rel="preconnect" href="https://i.ytimg.com"/>
              <link rel="dns-prefetch" href="https://googlevideo.com"/>
              <style>
                *, *::before, *::after { box-sizing: border-box; }
                html, body { margin: 0; padding: 0; width: 100%; max-width: 100%; height: 100%; background: #000000; overflow: hidden; overflow-x: hidden; display: flex; align-items: center; justify-content: center; }
                #player-wrap, #player { margin: 0 auto; padding: 0; width: 100%; max-width: 100%; height: 100%; background: #000000; overflow: hidden; display: flex; align-items: center; justify-content: center; float: none; }
                iframe, video { display: block; margin: 0 auto; width: 100%; max-width: 100%; height: 100%; border: 0; float: none; object-fit: cover; object-position: center center; }
                video[data-st-portrait="true"] { object-fit: contain; }
              </style>
            </head>
            <body>
              <div id="player-wrap"><div id="player"></div></div>
              <script>
                var player = null;
                var timer = null;
                var fallbackTimer = null;
                var fallbackSec = 0;
                var embedStage = 0;
                var playerReady = false;
                var isPreloadOnly = ${!autoplay};
                function startFallbackTimer() {
                  if (fallbackTimer || isPreloadOnly) return;
                  fallbackTimer = setInterval(function() {
                    if (isPreloadOnly) return;
                    fallbackSec += 1;
                    try {
                      if (window.StreamTubeBridge) {
                        window.StreamTubeBridge.onPlaybackProgress(fallbackSec, 0, true, false);
                      }
                    } catch (e) {}
                  }, 1000);
                }
                function renderFallbackIframe(errCode) {
                  var wrap = document.getElementById('player-wrap');
                  if (!wrap) return;
                  if (embedStage === 0) {
                    embedStage = 1;
                    if (timer) { clearInterval(timer); timer = null; }
                    player = null;
                    try {
                      if (window.StreamTubeBridge && typeof window.StreamTubeBridge.onFallbackToDirectEmbed === 'function') {
                        window.StreamTubeBridge.onFallbackToDirectEmbed(Number(errCode || 154));
                        return;
                      }
                    } catch (e) {}
                    var ap = isPreloadOnly ? 0 : 1;
                    wrap.innerHTML = '<iframe id="fallback-frame" style="display:block;margin:0 auto;width:100%;height:100%;border:0;float:none;" src="https://www.youtube-nocookie.com/embed/$safeId?autoplay=' + ap + '&playsinline=1&rel=0&modestbranding=1$fallbackMuteQuery$fallbackLoopQuery" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" referrerpolicy="strict-origin-when-cross-origin" allowfullscreen></iframe>';
                    startFallbackTimer();
                  } else if (errCode) {
                    try {
                      if (window.StreamTubeBridge && typeof window.StreamTubeBridge.onPlaybackError === 'function') {
                        window.StreamTubeBridge.onPlaybackError(Number(errCode || 150));
                      }
                    } catch (e) {}
                  }
                }
                function activateFromPreload() {
                  isPreloadOnly = false;
                  try {
                    if (player) {
                      if (typeof player.unMute === 'function') player.unMute();
                      if (typeof player.playVideo === 'function') player.playVideo();
                    } else {
                      var frame = document.querySelector('#player-wrap iframe');
                      if (frame && frame.src && frame.src.indexOf('autoplay=0') !== -1) {
                        frame.src = frame.src.replace('autoplay=0', 'autoplay=1').replace('&mute=1', '');
                        startFallbackTimer();
                      }
                    }
                  } catch (e) {}
                }
                function reportState(playing, ended) {
                  if (isPreloadOnly) return;
                  try {
                    if (!window.StreamTubeBridge || !player || typeof player.getCurrentTime !== 'function') return;
                    var cur = Number(player.getCurrentTime() || 0);
                    var dur = Number(player.getDuration() || 0);
                    window.StreamTubeBridge.onPlaybackProgress(cur, dur, !!playing, !!ended);
                  } catch (e) {}
                }
                function onYouTubeIframeAPIReady() {
                  try {
                    player = new YT.Player('player', {
                      width: '100%',
                      height: '100%',
                      videoId: '$safeId',
                      host: 'https://www.youtube.com',
                      playerVars: { autoplay: $autoplayInt, mute: $mutedInt, loop: $loopInt, playsinline: 1, rel: 0, modestbranding: 1, enablejsapi: 1, origin: '$safeOrigin', widget_referrer: '$safeOrigin'$playlistClause },
                      events: {
                        onReady: function(ev) {
                          playerReady = true;
                          try {
                            if (isPreloadOnly) {
                              if (typeof ev.target.mute === 'function') ev.target.mute();
                            } else {
                              if ($mutedInt === 0 && typeof ev.target.unMute === 'function') ev.target.unMute();
                              ev.target.playVideo();
                            }
                          } catch (e) {}
                          if (!timer) {
                            timer = setInterval(function() {
                              if (!isPreloadOnly && player && typeof player.getPlayerState === 'function') {
                                var st = player.getPlayerState();
                                reportState(st === 1, st === 0);
                              }
                            }, 900);
                          }
                        },
                        onStateChange: function(ev) {
                          if (!isPreloadOnly) {
                            reportState(ev.data === 1, ev.data === 0);
                          }
                        },
                        onError: function(ev) {
                          var code = ev && ev.data ? Number(ev.data) : 150;
                          renderFallbackIframe(code);
                        }
                      }
                    });
                  } catch (e) {
                    renderFallbackIframe(150);
                  }
                }
                setTimeout(function() {
                  if (typeof YT === 'undefined' || !YT.Player || (!isPreloadOnly && !playerReady)) {
                    renderFallbackIframe(154);
                  }
                }, 2200);
              </script>
              <script src="https://www.youtube.com/iframe_api" async></script>
            </body>
            </html>
        """.trimIndent()
    }
}

object SocialMediaLinkHelper {
    private val hostRegex = Regex("^https?://([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE)

    fun extractHost(url: String): String =
        url.trim()
            .substringAfter("://", missingDelimiterValue = url.trim())
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
            .lowercase()

    private fun hostMatches(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")

    fun extractOrCleanUrl(input: String): String {
        val raw = input.replace(Regex("""[\u200B-\u200F\uFEFF]"""), "").trim()
        return YouTubeLinkParser.extractFirstUrl(raw) ?: raw
    }

    fun isValidHttpUrl(input: String): Boolean {
        val candidate = extractOrCleanUrl(input)
        if (candidate.isBlank() || candidate.any { it.isWhitespace() }) return false
        return hostRegex.matches(candidate)
    }

    fun isValidYouTubeUrl(input: String): Boolean {
        val candidate = extractOrCleanUrl(input)
        if (candidate.isBlank() || candidate.any { it.isWhitespace() }) return false
        return YouTubeLinkParser.parse(candidate) != null ||
            YouTubeLinkParser.parseChannel(candidate) != null ||
            YouTubeLinkParser.looksLikeYouTubeUrl(candidate)
    }

    fun isTikTokUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "tiktok.com") || hostMatches(host, "tiktokv.com")
    }

    fun isInstagramUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "instagram.com") || hostMatches(host, "instagr.am")
    }

    fun isFacebookUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "facebook.com") || hostMatches(host, "fb.watch") || hostMatches(host, "fb.com")
    }

    fun isTwitterXUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "x.com") || hostMatches(host, "twitter.com") || hostMatches(host, "t.co")
    }

    fun isRedditUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "reddit.com") || hostMatches(host, "redd.it")
    }

    fun isVimeoUrl(url: String): Boolean = hostMatches(extractHost(url), "vimeo.com")

    fun isDailymotionUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "dailymotion.com") || hostMatches(host, "dai.ly")
    }

    fun isSnapchatUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "snapchat.com")
    }

    fun isSnackVideoUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "snackvideo.com") ||
            hostMatches(host, "sck.io") ||
            hostMatches(host, "kwai.com")
    }

    fun isTelegramUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "t.me") ||
            hostMatches(host, "telegram.me") ||
            hostMatches(host, "telegram.dog")
    }

    fun detectPlatformLabel(url: String): String {
        val host = extractHost(url)
        return when {
            hostMatches(host, "youtube.com") || hostMatches(host, "youtu.be") || hostMatches(host, "youtube-nocookie.com") -> "YouTube"
            hostMatches(host, "tiktok.com") || hostMatches(host, "tiktokv.com") -> "TikTok"
            hostMatches(host, "instagram.com") || hostMatches(host, "instagr.am") -> "Instagram"
            hostMatches(host, "facebook.com") || hostMatches(host, "fb.watch") || hostMatches(host, "fb.com") -> "Facebook"
            hostMatches(host, "x.com") || hostMatches(host, "twitter.com") || hostMatches(host, "t.co") -> "X / Twitter"
            hostMatches(host, "vimeo.com") -> "Vimeo"
            hostMatches(host, "dailymotion.com") || hostMatches(host, "dai.ly") -> "Dailymotion"
            hostMatches(host, "reddit.com") || hostMatches(host, "redd.it") -> "Reddit"
            hostMatches(host, "threads.net") || hostMatches(host, "threads.com") -> "Threads"
            hostMatches(host, "pinterest.com") || hostMatches(host, "pin.it") -> "Pinterest"
            hostMatches(host, "snackvideo.com") || hostMatches(host, "sck.io") -> "SnackVideo"
            hostMatches(host, "likee.video") -> "Likee"
            hostMatches(host, "kwai.com") -> "Kwai"
            hostMatches(host, "snapchat.com") -> "Snapchat"
            hostMatches(host, "t.me") || hostMatches(host, "telegram.me") || hostMatches(host, "telegram.dog") -> "Telegram"
            else -> "Social Video"
        }
    }

    fun canonicalMediaKey(urlOrId: String): String {
        val clean = extractOrCleanUrl(urlOrId)
        val yt = YouTubeLinkParser.parse(clean)
        if (yt != null) return "yt:${yt.videoId}"
        return clean.substringBefore('#').trim().trimEnd('/').lowercase()
    }

    fun buildSafeMediaId(url: String): String {
        val clean = extractOrCleanUrl(url)
        val yt = YouTubeLinkParser.parse(clean)
        if (yt != null) return yt.videoId
        return "soc_${canonicalMediaKey(clean).hashCode().toUInt().toString(16)}"
    }

    /**
     * Returns a single canonical uniqueness key for any video so the exact same link
     * (e.g. youtu.be/ABC, youtube.com/watch?v=ABC&si=..., youtube.com/shorts/ABC)
     * always maps to the exact same key and can never appear twice.
     */
    fun canonicalUniqueVideoKey(
        youtubeUrl: String,
        youtubeVideoId: String = "",
        fallbackId: String = "",
    ): String {
        val cleanUrl = extractOrCleanUrl(youtubeUrl)
        val parsed = YouTubeLinkParser.parse(cleanUrl)
        if (parsed != null) return "yt:${parsed.videoId.lowercase()}"
        val cleanYtId = youtubeVideoId.trim()
        if (cleanYtId.length == 11 &&
            cleanYtId.all { it.isLetterOrDigit() || it == '_' || it == '-' }
        ) {
            return "yt:${cleanYtId.lowercase()}"
        }
        if (cleanUrl.isNotBlank()) {
            val mediaKey = canonicalMediaKey(cleanUrl)
            if (mediaKey.isNotBlank()) return mediaKey
        }
        if (cleanYtId.isNotBlank()) return "mid:${cleanYtId.lowercase()}"
        return "id:${fallbackId.trim().lowercase()}"
    }

    /**
     * Deterministic Firestore/local video document ID for a link so duplicate submissions
     * never produce a second random UUID entry.
     */
    fun canonicalVideoDocId(youtubeUrl: String, mediaId: String = ""): String {
        val key = canonicalUniqueVideoKey(youtubeUrl = youtubeUrl, youtubeVideoId = mediaId)
        val sanitized = if (key.startsWith("yt:")) {
            "yt_" + key.removePrefix("yt:").filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(20)
        } else {
            "lnk_" + key.hashCode().toUInt().toString(16).padStart(8, '0')
        }
        return "vid_$sanitized"
    }
    fun fallbackThumbnailUrl(url: String): String {
        val safeHost = extractHost(url).ifBlank { "tiktok.com" }
        return "https://www.google.com/s2/favicons?sz=256&domain=$safeHost"
    }

    fun isDirectMediaUrl(url: String): Boolean {
        val pathOnly = url.substringBefore('?').substringBefore('#').lowercase()
        return pathOnly.endsWith(".mp4") ||
            pathOnly.endsWith(".m4a") ||
            pathOnly.endsWith(".mp3") ||
            pathOnly.endsWith(".webm") ||
            pathOnly.endsWith(".mov")
    }
}

fun VideoPost.canonicalUniqueKey(): String = SocialMediaLinkHelper.canonicalUniqueVideoKey(
    youtubeUrl = youtubeUrl,
    youtubeVideoId = youtubeVideoId,
    fallbackId = id,
)

/**
 * Deduplicates videos strictly by canonical link key so each video link appears once,
 * keeping the richest metadata and highest interaction counts when merging duplicates.
 */
fun deduplicateVideosByCanonicalLink(videos: List<VideoPost>): List<VideoPost> {
    if (videos.size <= 1) return videos
    val byKey = LinkedHashMap<String, VideoPost>(videos.size)
    for (v in videos) {
        val key = v.canonicalUniqueKey()
        val prev = byKey[key]
        if (prev == null) {
            byKey[key] = v
        } else {
            val keepCurrent = (v.durationText.isNotBlank() && prev.durationText.isBlank()) ||
                (v.thumbnailUrl.startsWith("http") && !prev.thumbnailUrl.startsWith("http")) ||
                (!v.id.startsWith("inapp_") && prev.id.startsWith("inapp_"))
            val primary = if (keepCurrent) v else prev
            val secondary = if (keepCurrent) prev else v
            val primaryTitlePlaceholder = primary.title.isBlank() ||
                com.example.data.network.YouTubeMetadataFetcher.isGenericPlaceholderTitle(primary.title)
            val secondaryTitleReal = secondary.title.isNotBlank() &&
                !com.example.data.network.YouTubeMetadataFetcher.isGenericPlaceholderTitle(secondary.title)
            val mergedTitle = if (primaryTitlePlaceholder && secondaryTitleReal) secondary.title else primary.title
            byKey[key] = primary.copy(
                title = mergedTitle,
                viewsCount = maxOf(primary.viewsCount, secondary.viewsCount),
                shortViewsCount = maxOf(primary.shortViewsCount, secondary.shortViewsCount),
                longFullViewsCount = maxOf(primary.longFullViewsCount, secondary.longFullViewsCount),
                longHalfViewsCount = maxOf(primary.longHalfViewsCount, secondary.longHalfViewsCount),
                likesCount = maxOf(primary.likesCount, secondary.likesCount),
                dislikesCount = maxOf(primary.dislikesCount, secondary.dislikesCount),
                sharesCount = maxOf(primary.sharesCount, secondary.sharesCount),
                commentsCount = maxOf(primary.commentsCount, secondary.commentsCount),
                durationText = primary.durationText.ifBlank { secondary.durationText },
                description = primary.description.ifBlank { secondary.description },
                creatorAdUrl = primary.creatorAdUrl.ifBlank { secondary.creatorAdUrl },
                creatorAdTitle = primary.creatorAdTitle.ifBlank { secondary.creatorAdTitle },
                channelAvatarUrl = primary.channelAvatarUrl.ifBlank { secondary.channelAvatarUrl },
            )
        }
    }
    return byKey.values.toList()
}

object EarningsCalculator {
    // Ad-Only Payout Rates: Rs. 1.00 per 1,000 Ads (converted to USD $) — no earnings from video views
    const val PKR_PER_1000_SHORT_VIEWS = 1.0
    const val PKR_PER_1000_LONG_HALF_VIEWS = 1.0
    const val PKR_PER_1000_LONG_FULL_VIEWS = 1.0
    const val WATCH_EARN_PKR_PER_VIEW = 1.0 / 1000.0
    const val PKR_PER_100_FOLLOWERS = 6.0
    const val PKR_PER_1000_VIDEO_ADS = 1.0
    const val VIDEO_AD_EARN_PKR = 1.0 / 1000.0
    const val AD_TAP_EARN_PKR = 0.25
    const val DOWNLOAD_EARN_PKR = 0.50

    const val USD_PER_STAR = 0.10
    const val PKR_PER_USD = 278.0
    const val NEW_USER_WELCOME_BONUS_PKR = 278.0 // $1.00 USD welcome bonus for new users
    const val MAX_CARD_PAYOUT_USD = 100.0
    const val MIN_WITHDRAW_USD = 100.0

    fun calculateFollowersEarningsPkr(followersCount: Long): Double =
        (followersCount.coerceAtLeast(0L) / 100.0) * PKR_PER_100_FOLLOWERS

    fun calculateFollowersEarningsUsd(followersCount: Long): Double =
        pkrToUsd(calculateFollowersEarningsPkr(followersCount))

    fun calculateVideoAdEarningsPkr(videoAdsCount: Long): Double =
        (videoAdsCount.coerceAtLeast(0L) / 1000.0) * PKR_PER_1000_VIDEO_ADS

    fun calculateAdEarningsUsd(adsCount: Long): Double =
        pkrToUsd(calculateVideoAdEarningsPkr(adsCount))

    fun calculateAdWalletAvailableUsd(
        adCreditPkr: Double,
        withdrawnPkr: Double,
    ): Double = (pkrToUsd(adCreditPkr) - pkrToUsd(withdrawnPkr)).coerceAtLeast(0.0)

    fun calculateAdTapEarningsPkr(adTapsCount: Long): Double =
        adTapsCount.coerceAtLeast(0L) * AD_TAP_EARN_PKR

    fun calculateDownloadEarningsPkr(downloadsCount: Long): Double =
        downloadsCount.coerceAtLeast(0L) * DOWNLOAD_EARN_PKR

    fun tieredViewsToPkr(
        shortViews: Long,
        longHalfViews: Long,
        longFullViews: Long,
    ): Double {
        val shortsPkr = (shortViews.coerceAtLeast(0L) / 1000.0) * PKR_PER_1000_SHORT_VIEWS
        val halfPkr = (longHalfViews.coerceAtLeast(0L) / 1000.0) * PKR_PER_1000_LONG_HALF_VIEWS
        val fullPkr = (longFullViews.coerceAtLeast(0L) / 1000.0) * PKR_PER_1000_LONG_FULL_VIEWS
        return shortsPkr + halfPkr + fullPkr
    }

    fun calculateVideoEarningsPkr(video: VideoPost): Double {
        val classified = video.shortViewsCount + video.longHalfViewsCount + video.longFullViewsCount
        val unclassified = (video.viewsCount - classified).coerceAtLeast(0L)
        return when (video.parsedType) {
            VideoType.SHORT -> tieredViewsToPkr(
                shortViews = video.shortViewsCount + unclassified,
                longHalfViews = video.longHalfViewsCount,
                longFullViews = video.longFullViewsCount,
            )
            VideoType.VIDEO, VideoType.LIVE -> tieredViewsToPkr(
                shortViews = video.shortViewsCount,
                longHalfViews = video.longHalfViewsCount + unclassified,
                longFullViews = video.longFullViewsCount,
            )
        }
    }

    fun calculateVideosEarningsPkr(videos: List<VideoPost>): Double =
        videos.sumOf { calculateVideoEarningsPkr(it) }

    fun calculateVideosEarningsUsd(videos: List<VideoPost>): Double =
        pkrToUsd(calculateVideosEarningsPkr(videos))

    fun viewsBreakdown(videos: List<VideoPost>): Triple<Long, Long, Long> {
        var shortSum = 0L
        var halfSum = 0L
        var fullSum = 0L
        for (v in videos) {
            val classified = v.shortViewsCount + v.longHalfViewsCount + v.longFullViewsCount
            val unclassified = (v.viewsCount - classified).coerceAtLeast(0L)
            shortSum += v.shortViewsCount + if (v.parsedType == VideoType.SHORT) unclassified else 0L
            halfSum += v.longHalfViewsCount + if (v.parsedType != VideoType.SHORT) unclassified else 0L
            fullSum += v.longFullViewsCount
        }
        return Triple(shortSum, halfSum, fullSum)
    }

    fun starsToUsd(stars: Long): Double = stars.coerceAtLeast(0L) * USD_PER_STAR

    fun pkrToUsd(pkr: Double): Double = pkr.coerceAtLeast(0.0) / PKR_PER_USD

    fun usdToPkr(usd: Double): Double = usd.coerceAtLeast(0.0) * PKR_PER_USD

    fun capUsdAtCardLimit(usd: Double): Double = min(usd.coerceAtLeast(0.0), MAX_CARD_PAYOUT_USD)

    fun canWithdrawUsd(amountUsd: Double, availableUsd: Double): Boolean {
        return availableUsd + 1e-6 >= MIN_WITHDRAW_USD &&
            amountUsd + 1e-6 >= MIN_WITHDRAW_USD &&
            amountUsd - 1e-6 <= MAX_CARD_PAYOUT_USD &&
            amountUsd - 1e-6 <= availableUsd
    }

    fun formatCompactCount(count: Long): String {
        return when {
            count >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", count / 1_000_000.0).replace(".0M", "M")
            count >= 1_000L -> String.format(java.util.Locale.US, "%.1fK", count / 1_000.0).replace(".0K", "K")
            else -> count.toString()
        }
    }

    fun formatUsd(amount: Double): String = String.format(java.util.Locale.US, "$%.2f", amount)

    fun formatPkr(amount: Double): String = String.format(java.util.Locale.US, "Rs. %.2f", amount)
}

package com.example.data.offline

import android.content.Context
import com.example.data.model.ChannelProfile
import com.example.data.model.EarningsCalculator
import com.example.data.model.LibraryEntryType
import com.example.data.model.UserLibraryEntry
import com.example.data.model.UserProfile
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.network.YouTubeChannelSyncResult
import com.example.data.tv.TvChannelCatalog
import com.example.data.tv.TvChannelItem
import com.example.data.tv.TvCountry
import com.google.firebase.Timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared local store for linked public YouTube channels, auto-synced videos,
 * guest-published links, and optional guest library/preferences so the app works
 * smoothly without requiring login, while merging seamlessly when signed in.
 */
class LinkedChannelLocalStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val videosStoreFile by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        java.io.File(appContext.filesDir, VIDEOS_FILE_NAME)
    }
    private val videosTmpFile by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        java.io.File(appContext.filesDir, "$VIDEOS_FILE_NAME.tmp")
    }
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    @Volatile
    private var channelsMutated = false
    @Volatile
    private var videosMutated = false
    @Volatile
    private var libraryMutated = false
    @Volatile
    private var profileMutated = false
    @Volatile
    private var watchedCountMutated = false
    @Volatile
    private var deltasMutated = false
    @Volatile
    private var ytViewsMutated = false
    @Volatile
    private var localViewsMutated = false

    private val _channels = MutableStateFlow<List<ChannelProfile>>(emptyList())
    val channelsFlow: StateFlow<List<ChannelProfile>> = _channels.asStateFlow()

    private val _videos = MutableStateFlow<List<VideoPost>>(emptyList())
    val videosFlow: StateFlow<List<VideoPost>> = _videos.asStateFlow()

    private val _guestLibrary = MutableStateFlow<List<UserLibraryEntry>>(emptyList())
    val guestLibraryFlow: StateFlow<List<UserLibraryEntry>> = _guestLibrary.asStateFlow()

    private val _guestProfile = MutableStateFlow(defaultGuestProfile())
    val guestProfileFlow: StateFlow<UserProfile> = _guestProfile.asStateFlow()

    private val _guestSubDeltas = MutableStateFlow<Map<String, Long>>(emptyMap())
    val guestSubDeltasFlow: StateFlow<Map<String, Long>> = _guestSubDeltas.asStateFlow()

    private val _youtubeVideoViews = MutableStateFlow<Map<String, Long>>(emptyMap())
    val youtubeVideoViewsFlow: StateFlow<Map<String, Long>> = _youtubeVideoViews.asStateFlow()

    private val _localRecordedViews = MutableStateFlow<Map<String, Long>>(emptyMap())
    val localRecordedViewsFlow: StateFlow<Map<String, Long>> = _localRecordedViews.asStateFlow()

    private val _watchedVideosCount = MutableStateFlow(0L)
    val watchedVideosCountFlow: StateFlow<Long> = _watchedVideosCount.asStateFlow()

    private val _adTapsCount = MutableStateFlow(0L)
    val adTapsCountFlow: StateFlow<Long> = _adTapsCount.asStateFlow()

    private val _videoAdsShownCount = MutableStateFlow(0L)
    val videoAdsShownCountFlow: StateFlow<Long> = _videoAdsShownCount.asStateFlow()

    private val _downloadsEarnedCount = MutableStateFlow(0L)
    val downloadsEarnedCountFlow: StateFlow<Long> = _downloadsEarnedCount.asStateFlow()

    private val _customTvLinks = MutableStateFlow<List<TvChannelItem>>(emptyList())
    val customTvLinksFlow: StateFlow<List<TvChannelItem>> = _customTvLinks.asStateFlow()

    @Volatile
    private var customTvMutated = false

    data class DefaultCreatorAd(
        val adUrl: String = "",
        val adTitle: String = "",
    ) {
        val isConfigured: Boolean
            get() = com.example.ads.AdScheduleController.isSafeWebNavigationUrl(adUrl)
    }

    private val userDefaultCreatorAdFlows =
        java.util.concurrent.ConcurrentHashMap<String, MutableStateFlow<DefaultCreatorAd>>()

    init {
        storeScope.launch {
            val loadedChannels = readChannels()
            val needsZeroReset = !prefs.getBoolean(KEY_RESET_EXTERNAL_YT_VIEWS_V1, false)
            val rawLoadedVideos = readVideos()
            val loadedVideos = if (needsZeroReset) {
                val zeroed = rawLoadedVideos.map { v ->
                    v.copy(
                        viewsCount = 0L,
                        shortViewsCount = 0L,
                        longHalfViewsCount = 0L,
                        longFullViewsCount = 0L,
                    )
                }
                if (zeroed.isNotEmpty()) {
                    persistVideos(zeroed)
                }
                prefs.edit()
                    .remove(KEY_YT_VIDEO_VIEWS)
                    .putBoolean(KEY_RESET_EXTERNAL_YT_VIEWS_V1, true)
                    .apply()
                zeroed
            } else {
                rawLoadedVideos
            }
            val loadedLibrary = readGuestLibrary()
            val loadedProfile = readGuestProfile()
            val loadedDeltas = readGuestSubDeltas()
            val loadedLocalViews = readLocalRecordedViews()
            val loadedWatchedCount = prefs.getLong(KEY_WATCHED_VIDEOS_COUNT, 0L).coerceAtLeast(0L)
            val loadedAdTapsCount = prefs.getLong(KEY_AD_TAPS_COUNT, 0L).coerceAtLeast(0L)
            val loadedVideoAdsShownCount = prefs.getLong(KEY_VIDEO_ADS_SHOWN_COUNT, 0L).coerceAtLeast(0L)
            val loadedDownloadsEarnedCount = prefs.getLong(KEY_DOWNLOADS_EARNED_COUNT, 0L).coerceAtLeast(0L)
            synchronized(lock) {
                if (loadedChannels.isNotEmpty()) {
                    _channels.value = if (channelsMutated) {
                        (_channels.value + loadedChannels).distinctBy { it.id }
                    } else {
                        loadedChannels
                    }
                }
                if (loadedVideos.isNotEmpty()) {
                    _videos.value = if (videosMutated) {
                        val base = if (needsZeroReset) {
                            _videos.value.map { v ->
                                v.copy(
                                    viewsCount = 0L,
                                    shortViewsCount = 0L,
                                    longHalfViewsCount = 0L,
                                    longFullViewsCount = 0L,
                                )
                            }
                        } else {
                            _videos.value
                        }
                        com.example.data.model.deduplicateVideosByCanonicalLink(base + loadedVideos)
                            .sortedByDescending { it.createdAt?.seconds ?: 0L }
                    } else {
                        com.example.data.model.deduplicateVideosByCanonicalLink(loadedVideos)
                    }
                }
                if (loadedLibrary.isNotEmpty()) {
                    _guestLibrary.value = if (libraryMutated) {
                        (_guestLibrary.value + loadedLibrary).distinctBy { it.id }
                    } else {
                        loadedLibrary
                    }
                }
                if (!profileMutated) {
                    _guestProfile.value = loadedProfile
                }
                if (loadedDeltas.isNotEmpty() && !deltasMutated) {
                    _guestSubDeltas.value = loadedDeltas
                } else if (loadedDeltas.isNotEmpty()) {
                    _guestSubDeltas.value = loadedDeltas + _guestSubDeltas.value
                }
                if (loadedLocalViews.isNotEmpty()) {
                    if (!localViewsMutated) {
                        _localRecordedViews.value = loadedLocalViews
                    } else {
                        val merged = loadedLocalViews.toMutableMap()
                        _localRecordedViews.value.forEach { (k, v) ->
                            merged[k] = maxOf(merged[k] ?: 0L, v)
                        }
                        _localRecordedViews.value = merged
                    }
                }
                _youtubeVideoViews.value = emptyMap()
                if (!watchedCountMutated) {
                    _watchedVideosCount.value = loadedWatchedCount
                } else {
                    _watchedVideosCount.value = maxOf(_watchedVideosCount.value, loadedWatchedCount)
                }
                _adTapsCount.value = maxOf(_adTapsCount.value, loadedAdTapsCount)
                _videoAdsShownCount.value = maxOf(_videoAdsShownCount.value, loadedVideoAdsShownCount)
                _downloadsEarnedCount.value = maxOf(_downloadsEarnedCount.value, loadedDownloadsEarnedCount)
            }
            val loadedCustomTv = readCustomTvLinks()
            synchronized(lock) {
                if (loadedCustomTv.isNotEmpty()) {
                    _customTvLinks.value = if (customTvMutated) {
                        (_customTvLinks.value + loadedCustomTv).distinctBy { it.id }
                    } else {
                        loadedCustomTv
                    }
                }
            }
        }
    }

    fun upsertLinkedYouTubeChannel(
        syncResult: YouTubeChannelSyncResult,
        ownerId: String = GUEST_OWNER_ID,
        defaultCreatorAdUrl: String = "",
        defaultCreatorAdTitle: String = "",
    ): Pair<ChannelProfile, List<VideoPost>> {
        val ytChannelId = syncResult.channelId.trim()
        val channelDocId = "ytch_${sanitizeSegment(ytChannelId)}"
        val nowMs = System.currentTimeMillis()
        val safeOwner = ownerId.ifBlank { GUEST_OWNER_ID }
        val safeName = syncResult.name.trim().ifBlank { "YouTube Creator" }.take(80)
        val safeHandle = syncResult.handle.trim()
            .let { if (it.startsWith("@")) it else "@$it" }
            .ifBlank { "@youtube" }
            .take(40)
        val safeAvatar = syncResult.avatarUrl.trim().take(500)
        val safeBio = syncResult.bio.trim().ifBlank { "Linked public YouTube channel" }.take(300)
        val safeSubs = syncResult.subscribersCount.coerceAtLeast(0L)
        val safeUrl = syncResult.canonicalChannelUrl.trim().take(300)

        synchronized(lock) {
            val currentChannels = _channels.value.toMutableList()
            val prevChannel = currentChannels.firstOrNull {
                it.id == channelDocId || it.youtubeChannelId == ytChannelId
            }
            val (resolvedChannelAdUrl, resolvedChannelAdTitle) = resolveChannelDefaultAd(
                explicitAdUrl = defaultCreatorAdUrl,
                explicitAdTitle = defaultCreatorAdTitle,
                existingChannelAdUrl = prevChannel?.defaultCreatorAdUrl.orEmpty(),
                existingChannelAdTitle = prevChannel?.defaultCreatorAdTitle.orEmpty(),
            )
            val channel = ChannelProfile(
                id = channelDocId,
                ownerId = prevChannel?.ownerId?.takeIf { it != GUEST_OWNER_ID && it.isNotBlank() } ?: safeOwner,
                name = safeName,
                handle = safeHandle,
                avatarUrl = safeAvatar.ifBlank { prevChannel?.avatarUrl.orEmpty() },
                bio = safeBio,
                subscribersCount = maxOf(safeSubs, prevChannel?.subscribersCount ?: 0L),
                videosCount = maxOf(syncResult.videos.size.toLong(), prevChannel?.videosCount ?: 0L),
                publicChannel = true,
                youtubeChannelUrl = safeUrl.ifBlank { prevChannel?.youtubeChannelUrl.orEmpty() },
                youtubeChannelId = ytChannelId,
                defaultCreatorAdUrl = resolvedChannelAdUrl,
                defaultCreatorAdTitle = resolvedChannelAdTitle,
                lastSyncedAtMs = nowMs,
                createdAt = prevChannel?.createdAt ?: Timestamp.now(),
                updatedAt = Timestamp.now(),
            )
            currentChannels.removeAll { it.id == channelDocId || it.youtubeChannelId == ytChannelId }
            currentChannels.add(0, channel)
            persistChannels(currentChannels)
            _channels.value = currentChannels

            val currentVideos = _videos.value.toMutableList()
            val existingById = currentVideos.associateBy { it.id }
            val syncedPosts = mutableListOf<VideoPost>()
            syncResult.videos.forEach { ytVideo ->
                val safeYtVid = ytVideo.videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                if (safeYtVid.length < 6) return@forEach
                val vidDocId = "yt_${sanitizeSegment(ytChannelId.takeLast(8))}_${sanitizeSegment(safeYtVid)}"
                val existing = existingById[vidDocId]
                val publishedTs = Timestamp(
                    java.util.Date(ytVideo.publishedAtMillis.coerceAtMost(System.currentTimeMillis() - 1000L))
                )
                val resolvedTitle = ytVideo.title.ifBlank { existing?.title ?: "YouTube Video ($safeYtVid)" }.take(140)
                val resolvedDesc = ytVideo.description.ifBlank { existing?.description.orEmpty() }.take(1000)
                val resolvedCategory = existing?.category?.takeIf { it.isNotBlank() }
                    ?: com.example.data.model.CategoryRecommendationEngine.inferCategoryFromText(
                        rawCategory = "",
                        title = resolvedTitle,
                        description = resolvedDesc,
                        channelName = safeName,
                        videoType = ytVideo.videoType,
                    )
                val (videoCreatorAdUrl, videoCreatorAdTitle) = resolveSyncedVideoCreatorAd(
                    channelAdUrl = resolvedChannelAdUrl,
                    channelAdTitle = resolvedChannelAdTitle,
                    existingVideoAdUrl = existing?.creatorAdUrl.orEmpty(),
                    existingVideoAdTitle = existing?.creatorAdTitle.orEmpty(),
                )
                val post = VideoPost(
                    id = vidDocId,
                    ownerId = existing?.ownerId?.takeIf { it != GUEST_OWNER_ID && it.isNotBlank() } ?: channel.ownerId,
                    channelId = channelDocId,
                    channelName = safeName,
                    channelHandle = safeHandle,
                    channelAvatarUrl = channel.avatarUrl,
                    youtubeUrl = ytVideo.canonicalUrl.take(300),
                    youtubeVideoId = safeYtVid.take(20),
                    youtubeChannelId = ytChannelId,
                    thumbnailUrl = ytVideo.thumbnailUrl.ifBlank {
                        "https://img.youtube.com/vi/$safeYtVid/hqdefault.jpg"
                    }.take(500),
                    title = resolvedTitle,
                    description = resolvedDesc,
                    category = resolvedCategory,
                    durationText = ytVideo.durationText.ifBlank {
                        existing?.durationText?.takeIf { it.isNotBlank() }.orEmpty()
                    }.take(16),
                    creatorAdUrl = videoCreatorAdUrl,
                    creatorAdTitle = videoCreatorAdTitle,
                    videoType = ytVideo.videoType.name,
                    visibility = "public",
                    viewsCount = existing?.viewsCount ?: 0L,
                    likesCount = existing?.likesCount ?: 0L,
                    dislikesCount = existing?.dislikesCount ?: 0L,
                    sharesCount = existing?.sharesCount ?: 0L,
                    commentsCount = existing?.commentsCount ?: 0L,
                    createdAt = existing?.createdAt ?: publishedTs,
                    updatedAt = Timestamp.now(),
                )
                syncedPosts += post
                currentVideos.removeAll { it.id == vidDocId || (it.youtubeChannelId == ytChannelId && it.youtubeVideoId == safeYtVid) }
                currentVideos.add(post)
            }
            val sortedVideos = currentVideos.sortedByDescending { it.createdAt?.seconds ?: 0L }
            persistVideos(sortedVideos)
            _videos.value = sortedVideos

            return channel to syncedPosts
        }
    }

    fun recordSyncedYouTubeViews(youtubeVideoId: String, viewsCount: Long) = Unit

    fun recordSyncedYouTubeViewsBatch(viewsByVideoId: Map<String, Long>) = Unit

    private fun mergeYoutubeVideoViewsLocked(incoming: Map<String, Long>) {
        var changed = false
        val nextMap = _youtubeVideoViews.value.toMutableMap()
        incoming.forEach { (rawKey, rawVal) ->
            val key = rawKey.trim()
            val safeVal = rawVal.coerceAtLeast(0L)
            if (key.isNotBlank() && safeVal > (nextMap[key] ?: 0L)) {
                nextMap[key] = safeVal
                changed = true
            }
        }
        if (changed) {
            val capped = if (nextMap.size > 500) {
                nextMap.entries.sortedByDescending { it.value }.take(500).associate { it.key to it.value }
            } else {
                nextMap
            }
            persistYoutubeVideoViews(capped)
            _youtubeVideoViews.value = capped
        }
    }

    fun saveGuestVideo(video: VideoPost) {
        synchronized(lock) {
            val newKey = com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
                youtubeUrl = video.youtubeUrl,
                youtubeVideoId = video.youtubeVideoId,
                fallbackId = video.id,
            )
            val filtered = _videos.value.filterNot { existing ->
                existing.id == video.id ||
                    com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
                        youtubeUrl = existing.youtubeUrl,
                        youtubeVideoId = existing.youtubeVideoId,
                        fallbackId = existing.id,
                    ) == newKey
            }
            val updated = com.example.data.model.deduplicateVideosByCanonicalLink(listOf(video) + filtered)
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
            persistVideos(updated)
            _videos.value = updated
        }
    }

    fun updateVideoDuration(videoId: String, durationText: String) {
        val cleanId = videoId.trim()
        val cleanDur = durationText.trim().take(16)
        if (cleanId.isBlank() || cleanDur.isBlank()) return
        synchronized(lock) {
            var changed = false
            val updated = _videos.value.map { existing ->
                if (existing.id == cleanId && existing.durationText != cleanDur) {
                    changed = true
                    existing.copy(durationText = cleanDur)
                } else {
                    existing
                }
            }
            if (changed) {
                persistVideos(updated)
                _videos.value = updated
            }
        }
    }

    fun updateVideoTitle(videoId: String, title: String) {
        val cleanId = videoId.trim()
        val cleanTitle = title.trim().take(140)
        if (cleanId.isBlank() || com.example.data.network.YouTubeMetadataFetcher.isGenericPlaceholderTitle(cleanTitle)) return
        synchronized(lock) {
            var changed = false
            val updated = _videos.value.map { existing ->
                val matches = existing.id == cleanId ||
                    (existing.youtubeVideoId.isNotBlank() && existing.youtubeVideoId == cleanId)
                if (matches && existing.title != cleanTitle &&
                    com.example.data.network.YouTubeMetadataFetcher.isGenericPlaceholderTitle(existing.title)
                ) {
                    changed = true
                    existing.copy(title = cleanTitle)
                } else {
                    existing
                }
            }
            if (changed) {
                persistVideos(updated)
                _videos.value = updated
            }
        }
    }

    fun deleteGuestVideo(videoId: String) {
        synchronized(lock) {
            val updated = _videos.value.filterNot { it.id == videoId }
            persistVideos(updated)
            _videos.value = updated
        }
    }

    fun recordGuestView(
        videoId: String,
        earnPkr: Double,
        incrementGlobalWatched: Boolean = true,
        baseViewsCount: Long = 0L,
    ): Boolean {
        if (videoId.isBlank()) return false
        synchronized(lock) {
            val prevVideoViews = _videos.value.firstOrNull { it.id == videoId }?.viewsCount ?: 0L
            val prevLocalFloor = _localRecordedViews.value[videoId] ?: 0L
            val nextFloor = maxOf(prevVideoViews, prevLocalFloor, baseViewsCount.coerceAtLeast(0L)) + 1L

            val nextViewsMap = _localRecordedViews.value.toMutableMap()
            nextViewsMap[videoId] = nextFloor
            val cappedMap = if (nextViewsMap.size > 600) {
                nextViewsMap.entries.sortedByDescending { it.value }.take(600).associate { it.key to it.value }
            } else {
                nextViewsMap
            }
            _localRecordedViews.value = cappedMap
            persistLocalRecordedViews(cappedMap)

            val hasInVideos = _videos.value.any { it.id == videoId }
            if (hasInVideos) {
                val current = _videos.value.map { v ->
                    if (v.id == videoId) v.copy(viewsCount = maxOf(v.viewsCount + 1L, nextFloor)) else v
                }
                persistVideos(current)
                _videos.value = current
            }
            if (earnPkr > 0.0) {
                val curProfile = _guestProfile.value
                val nextProfile = curProfile.copy(bonusStarsPkr = curProfile.bonusStarsPkr + earnPkr)
                persistGuestProfile(nextProfile)
                _guestProfile.value = nextProfile
            }
            if (incrementGlobalWatched) {
                incrementWatchedVideosCountLocked()
            }
            return true
        }
    }

    fun recordLocalViewFloor(videoId: String, minViewsCount: Long) {
        if (videoId.isBlank() || minViewsCount <= 0L) return
        synchronized(lock) {
            val prevFloor = _localRecordedViews.value[videoId] ?: 0L
            if (minViewsCount > prevFloor) {
                val nextViewsMap = _localRecordedViews.value.toMutableMap()
                nextViewsMap[videoId] = minViewsCount
                val cappedMap = if (nextViewsMap.size > 600) {
                    nextViewsMap.entries.sortedByDescending { it.value }.take(600).associate { it.key to it.value }
                } else {
                    nextViewsMap
                }
                _localRecordedViews.value = cappedMap
                persistLocalRecordedViews(cappedMap)
            }
        }
    }

    fun incrementWatchedVideosCount() {
        synchronized(lock) {
            incrementWatchedVideosCountLocked()
        }
    }

    private fun incrementWatchedVideosCountLocked() {
        watchedCountMutated = true
        val next = (_watchedVideosCount.value + 1L).coerceAtLeast(1L)
        _watchedVideosCount.value = next
        storeScope.launch {
            prefs.edit().putLong(KEY_WATCHED_VIDEOS_COUNT, next).apply()
        }
    }

    fun incrementAdTapsCount() {
        synchronized(lock) {
            val next = (_adTapsCount.value + 1L).coerceAtLeast(1L)
            _adTapsCount.value = next
            storeScope.launch {
                prefs.edit().putLong(KEY_AD_TAPS_COUNT, next).apply()
            }
        }
    }

    fun incrementVideoAdsShownCount() {
        synchronized(lock) {
            val next = (_videoAdsShownCount.value + 1L).coerceAtLeast(1L)
            _videoAdsShownCount.value = next
            storeScope.launch {
                prefs.edit().putLong(KEY_VIDEO_ADS_SHOWN_COUNT, next).apply()
            }
        }
    }

    fun incrementDownloadsEarnedCount() {
        synchronized(lock) {
            val next = (_downloadsEarnedCount.value + 1L).coerceAtLeast(1L)
            _downloadsEarnedCount.value = next
            storeScope.launch {
                prefs.edit().putLong(KEY_DOWNLOADS_EARNED_COUNT, next).apply()
            }
        }
    }

    fun recordGuestWatchHistory(video: VideoPost) {
        if (video.id.isBlank()) return
        val historyId = "history_${sanitizeSegment(video.id)}"
        val now = Timestamp.now()
        upsertGuestLibraryEntry(
            UserLibraryEntry(
                id = historyId,
                entryType = LibraryEntryType.HISTORY.name,
                targetId = video.id,
                title = video.title.take(140),
                subtitle = video.channelName.take(80),
                thumbnailUrl = video.thumbnailUrl.take(500),
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    fun clearGuestWatchHistory() {
        synchronized(lock) {
            val updated = _guestLibrary.value.filterNot { it.parsedType == LibraryEntryType.HISTORY }
            persistGuestLibrary(updated)
            _guestLibrary.value = updated
        }
    }

    fun toggleGuestLike(video: VideoPost): Boolean {
        val safeVid = sanitizeSegment(video.id)
        val likeId = "liked_$safeVid"
        val dislikeId = "disliked_$safeVid"
        synchronized(lock) {
            val list = _guestLibrary.value.toMutableList()
            val wasLiked = list.any { it.id == likeId }
            val wasDisliked = list.any { it.id == dislikeId }
            list.removeAll { it.id == likeId || it.id == dislikeId }
            if (!wasLiked) {
                val now = Timestamp.now()
                list.add(
                    0,
                    UserLibraryEntry(
                        id = likeId,
                        entryType = LibraryEntryType.LIKED.name,
                        targetId = video.id,
                        title = video.title.take(140),
                        subtitle = video.channelName.take(80),
                        thumbnailUrl = video.thumbnailUrl.take(500),
                        createdAt = now,
                        updatedAt = now,
                    )
                )
            }
            persistGuestLibrary(list)
            _guestLibrary.value = list

            val updatedVideos = _videos.value.map { v ->
                if (v.id == video.id) {
                    v.copy(
                        likesCount = (v.likesCount + if (wasLiked) -1L else 1L).coerceAtLeast(0L),
                        dislikesCount = if (!wasLiked && wasDisliked) (v.dislikesCount - 1L).coerceAtLeast(0L) else v.dislikesCount,
                    )
                } else {
                    v
                }
            }
            persistVideos(updatedVideos)
            _videos.value = updatedVideos
            return !wasLiked
        }
    }

    fun toggleGuestDislike(video: VideoPost): Boolean {
        val safeVid = sanitizeSegment(video.id)
        val likeId = "liked_$safeVid"
        val dislikeId = "disliked_$safeVid"
        synchronized(lock) {
            val list = _guestLibrary.value.toMutableList()
            val wasLiked = list.any { it.id == likeId }
            val wasDisliked = list.any { it.id == dislikeId }
            list.removeAll { it.id == likeId || it.id == dislikeId }
            if (!wasDisliked) {
                val now = Timestamp.now()
                list.add(
                    0,
                    UserLibraryEntry(
                        id = dislikeId,
                        entryType = LibraryEntryType.DISLIKED.name,
                        targetId = video.id,
                        title = video.title.take(140),
                        subtitle = video.channelName.take(80),
                        thumbnailUrl = video.thumbnailUrl.take(500),
                        createdAt = now,
                        updatedAt = now,
                    )
                )
            }
            persistGuestLibrary(list)
            _guestLibrary.value = list

            val updatedVideos = _videos.value.map { v ->
                if (v.id == video.id) {
                    v.copy(
                        dislikesCount = (v.dislikesCount + if (wasDisliked) -1L else 1L).coerceAtLeast(0L),
                        likesCount = if (!wasDisliked && wasLiked) (v.likesCount - 1L).coerceAtLeast(0L) else v.likesCount,
                    )
                } else {
                    v
                }
            }
            persistVideos(updatedVideos)
            _videos.value = updatedVideos
            return !wasDisliked
        }
    }

    fun toggleGuestBookmark(video: VideoPost, entryType: LibraryEntryType): Boolean {
        val prefix = when (entryType) {
            LibraryEntryType.WATCH_LATER -> "watchlater"
            LibraryEntryType.SAVED -> "saved"
            else -> entryType.name.lowercase()
        }
        val docId = "${prefix}_${sanitizeSegment(video.id)}"
        synchronized(lock) {
            val list = _guestLibrary.value.toMutableList()
            val existed = list.any { it.id == docId }
            list.removeAll { it.id == docId }
            if (!existed) {
                val now = Timestamp.now()
                list.add(
                    0,
                    UserLibraryEntry(
                        id = docId,
                        entryType = entryType.name,
                        targetId = video.id,
                        title = video.title.take(140),
                        subtitle = video.channelName.take(80),
                        thumbnailUrl = video.thumbnailUrl.take(500),
                        createdAt = now,
                        updatedAt = now,
                    )
                )
            }
            persistGuestLibrary(list)
            _guestLibrary.value = list
            return !existed
        }
    }

    fun toggleGuestSubscription(
        channelId: String,
        channelName: String,
        channelAvatarUrl: String,
        fallbackOwnerId: String = "",
        currentSubsCount: Long = 0L,
        matchedChannel: ChannelProfile? = null,
    ): Pair<Boolean, Long> {
        val cleanId = channelId.trim().ifBlank { fallbackOwnerId.trim() }.ifBlank { return false to 0L }
        val cleanFallback = fallbackOwnerId.trim()
        val safeChannelId = sanitizeSegment(cleanId)
        val subId = "sub_$safeChannelId"
        val altSubId = if (cleanFallback.isNotBlank() && cleanFallback != cleanId) {
            "sub_${sanitizeSegment(cleanFallback)}"
        } else {
            null
        }
        synchronized(lock) {
            val matchedId = matchedChannel?.id?.trim().orEmpty()
            val matchedOwner = matchedChannel?.ownerId?.trim().orEmpty()
            val candidateIds = buildSet {
                add(cleanId)
                if (cleanFallback.isNotBlank()) add(cleanFallback)
                if (matchedId.isNotBlank()) add(matchedId)
                if (matchedOwner.isNotBlank()) add(matchedOwner)
            }
            val list = _guestLibrary.value.toMutableList()
            val existed = list.any {
                it.id == subId ||
                    (altSubId != null && it.id == altSubId) ||
                    (matchedId.isNotBlank() && it.id == "sub_${sanitizeSegment(matchedId)}") ||
                    (it.parsedType == LibraryEntryType.SUBSCRIPTION && it.targetId in candidateIds)
            }
            list.removeAll {
                it.id == subId ||
                    (altSubId != null && it.id == altSubId) ||
                    (matchedId.isNotBlank() && it.id == "sub_${sanitizeSegment(matchedId)}") ||
                    (it.parsedType == LibraryEntryType.SUBSCRIPTION && it.targetId in candidateIds)
            }
            val primaryTargetId = matchedId.ifBlank { cleanId }
            val primarySubDocId = "sub_${sanitizeSegment(primaryTargetId)}"
            if (!existed) {
                val now = Timestamp.now()
                list.add(
                    0,
                    UserLibraryEntry(
                        id = primarySubDocId,
                        entryType = LibraryEntryType.SUBSCRIPTION.name,
                        targetId = primaryTargetId,
                        title = channelName.trim().ifBlank { "Creator" }.take(140),
                        subtitle = "Subscribed",
                        thumbnailUrl = channelAvatarUrl.trim().take(500),
                        createdAt = now,
                        updatedAt = now,
                    )
                )
            }
            persistGuestLibrary(list)
            _guestLibrary.value = list

            val nowSubscribed = !existed
            val delta = if (nowSubscribed) 1L else -1L
            var resolvedCount = (maxOf(matchedChannel?.subscribersCount ?: 0L, currentSubsCount) + delta).coerceAtLeast(0L)

            val exactIdIdx = _channels.value.indexOfFirst {
                it.id == primaryTargetId || it.id == cleanId
            }
            val fallbackMatchIdx = if (exactIdIdx >= 0) {
                exactIdIdx
            } else {
                _channels.value.indexOfFirst { ch ->
                    ch.ownerId == cleanId ||
                        (cleanFallback.isNotBlank() && (ch.id == cleanFallback || ch.ownerId == cleanFallback))
                }
            }

            val updatedChannels = _channels.value.toMutableList()
            if (fallbackMatchIdx >= 0) {
                val ch = updatedChannels[fallbackMatchIdx]
                val baseCount = if (nowSubscribed) {
                    maxOf(ch.subscribersCount, currentSubsCount, matchedChannel?.subscribersCount ?: 0L)
                } else {
                    maxOf(ch.subscribersCount, currentSubsCount)
                }
                val next = (baseCount + delta).coerceAtLeast(0L)
                resolvedCount = next
                updatedChannels[fallbackMatchIdx] = ch.copy(
                    subscribersCount = next,
                    updatedAt = Timestamp.now(),
                )
            } else {
                val baseCount = maxOf(matchedChannel?.subscribersCount ?: 0L, currentSubsCount).coerceAtLeast(0L)
                resolvedCount = (baseCount + delta).coerceAtLeast(0L)
                val safeHandle = "@" + channelName
                    .replace(Regex("[^a-zA-Z0-9_]"), "")
                    .take(24)
                    .ifBlank { "creator" }
                val newEntry = (matchedChannel ?: ChannelProfile(
                    id = primaryTargetId,
                    ownerId = cleanFallback.ifBlank { primaryTargetId },
                    name = channelName.trim().ifBlank { "Creator" }.take(80),
                    handle = safeHandle,
                    avatarUrl = channelAvatarUrl.trim().take(500),
                    bio = "Official StreamTube Creator Channel",
                    publicChannel = true,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now(),
                )).copy(
                    subscribersCount = resolvedCount,
                    updatedAt = Timestamp.now(),
                )
                updatedChannels.add(0, newEntry)
            }

            persistChannels(updatedChannels)
            _channels.value = updatedChannels

            val deltaKey = updatedChannels.getOrNull(if (fallbackMatchIdx >= 0) fallbackMatchIdx else 0)?.id ?: primaryTargetId
            val nextDeltas = _guestSubDeltas.value.toMutableMap()
            val curDelta = nextDeltas[deltaKey] ?: nextDeltas[cleanId] ?: 0L
            val newDelta = curDelta + delta
            if (newDelta == 0L) {
                nextDeltas.remove(deltaKey)
                nextDeltas.remove(cleanId)
            } else {
                nextDeltas[deltaKey] = newDelta
                if (cleanId != deltaKey) {
                    nextDeltas[cleanId] = newDelta
                }
            }
            persistGuestSubDeltas(nextDeltas)
            _guestSubDeltas.value = nextDeltas

            return nowSubscribed to resolvedCount
        }
    }

    fun updateGuestPreferences(
        language: String,
        quality: String,
        autoplay: Boolean,
        dataSaver: Boolean,
        notifications: Boolean,
    ) {
        synchronized(lock) {
            val next = _guestProfile.value.copy(
                preferredLanguage = language,
                preferredQuality = quality,
                autoplayEnabled = autoplay,
                dataSaverEnabled = dataSaver,
                notificationsEnabled = notifications,
            )
            persistGuestProfile(next)
            _guestProfile.value = next
        }
    }

    private fun upsertGuestLibraryEntry(entry: UserLibraryEntry) {
        synchronized(lock) {
            val updated = listOf(entry) + _guestLibrary.value.filterNot { it.id == entry.id }
            persistGuestLibrary(updated.take(250))
            _guestLibrary.value = updated.take(250)
        }
    }

    private fun persistChannels(list: List<ChannelProfile>) {
        channelsMutated = true
        val snapshot = list.toList()
        storeScope.launch {
            val array = JSONArray()
            snapshot.forEach { ch ->
                array.put(
                    JSONObject().apply {
                        put("id", ch.id)
                        put("ownerId", ch.ownerId)
                        put("name", ch.name)
                        put("handle", ch.handle)
                        put("avatarUrl", ch.avatarUrl)
                        put("bio", ch.bio)
                        put("subscribersCount", ch.subscribersCount)
                        put("videosCount", ch.videosCount)
                        put("publicChannel", ch.publicChannel)
                        put("youtubeChannelUrl", ch.youtubeChannelUrl)
                        put("youtubeChannelId", ch.youtubeChannelId)
                        put("defaultCreatorAdUrl", ch.defaultCreatorAdUrl)
                        put("defaultCreatorAdTitle", ch.defaultCreatorAdTitle)
                        put("lastSyncedAtMs", ch.lastSyncedAtMs)
                        put("createdAtSec", ch.createdAt?.seconds ?: (System.currentTimeMillis() / 1000L))
                    }
                )
            }
            prefs.edit().putString(KEY_CHANNELS, array.toString()).apply()
        }
    }

    private fun readChannels(): List<ChannelProfile> {
        val raw = prefs.getString(KEY_CHANNELS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val createdSec = obj.optLong("createdAtSec", 0L)
                    add(
                        ChannelProfile(
                            id = obj.optString("id"),
                            ownerId = obj.optString("ownerId"),
                            name = obj.optString("name"),
                            handle = obj.optString("handle"),
                            avatarUrl = obj.optString("avatarUrl"),
                            bio = obj.optString("bio"),
                            subscribersCount = obj.optLong("subscribersCount", 0L),
                            videosCount = obj.optLong("videosCount", 0L),
                            publicChannel = obj.optBoolean("publicChannel", true),
                            youtubeChannelUrl = obj.optString("youtubeChannelUrl"),
                            youtubeChannelId = obj.optString("youtubeChannelId"),
                            defaultCreatorAdUrl = obj.optString("defaultCreatorAdUrl"),
                            defaultCreatorAdTitle = obj.optString("defaultCreatorAdTitle"),
                            lastSyncedAtMs = obj.optLong("lastSyncedAtMs", 0L),
                            createdAt = if (createdSec > 0L) Timestamp(createdSec, 0) else null,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistVideos(list: List<VideoPost>) {
        videosMutated = true
        val snapshot = list.toList()
        storeScope.launch {
            runCatching {
                val array = JSONArray()
                snapshot.forEach { v ->
                    array.put(
                        JSONObject().apply {
                            put("id", v.id)
                            put("ownerId", v.ownerId)
                            put("channelId", v.channelId)
                            put("channelName", v.channelName)
                            put("channelHandle", v.channelHandle)
                            put("channelAvatarUrl", v.channelAvatarUrl)
                            put("youtubeUrl", v.youtubeUrl)
                            put("youtubeVideoId", v.youtubeVideoId)
                            put("youtubeChannelId", v.youtubeChannelId)
                            put("thumbnailUrl", v.thumbnailUrl)
                            put("title", v.title)
                            put("description", v.description)
                            put("category", v.category)
                            put("durationText", v.durationText)
                            put("creatorAdUrl", v.creatorAdUrl)
                            put("creatorAdTitle", v.creatorAdTitle)
                            put("videoType", v.videoType)
                            put("visibility", v.visibility)
                            put("viewsCount", v.viewsCount)
                            put("likesCount", v.likesCount)
                            put("dislikesCount", v.dislikesCount)
                            put("sharesCount", v.sharesCount)
                            put("commentsCount", v.commentsCount)
                            put("createdAtSec", v.createdAt?.seconds ?: (System.currentTimeMillis() / 1000L))
                        }
                    )
                }
                videosTmpFile.writeText(array.toString())
                if (!videosTmpFile.renameTo(videosStoreFile)) {
                    videosStoreFile.writeText(array.toString())
                    videosTmpFile.delete()
                }
                if (prefs.contains(KEY_VIDEOS)) {
                    prefs.edit().remove(KEY_VIDEOS).apply()
                }
            }
        }
    }

    private fun readVideos(): List<VideoPost> {
        val rawFromFile = runCatching {
            if (videosStoreFile.exists()) videosStoreFile.readText() else ""
        }.getOrDefault("")
        val raw = if (rawFromFile.isNotBlank()) {
            rawFromFile
        } else {
            prefs.getString(KEY_VIDEOS, null).orEmpty()
        }
        if (raw.isBlank()) return emptyList()
        val parsed = runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val createdSec = obj.optLong("createdAtSec", 0L)
                    add(
                        VideoPost(
                            id = obj.optString("id"),
                            ownerId = obj.optString("ownerId"),
                            channelId = obj.optString("channelId"),
                            channelName = obj.optString("channelName"),
                            channelHandle = obj.optString("channelHandle"),
                            channelAvatarUrl = obj.optString("channelAvatarUrl"),
                            youtubeUrl = obj.optString("youtubeUrl"),
                            youtubeVideoId = obj.optString("youtubeVideoId"),
                            youtubeChannelId = obj.optString("youtubeChannelId"),
                            thumbnailUrl = obj.optString("thumbnailUrl"),
                            title = obj.optString("title"),
                            description = obj.optString("description"),
                            category = obj.optString("category"),
                            durationText = obj.optString("durationText"),
                            creatorAdUrl = obj.optString("creatorAdUrl"),
                            creatorAdTitle = obj.optString("creatorAdTitle"),
                            videoType = obj.optString("videoType", VideoType.VIDEO.name),
                            visibility = obj.optString("visibility", "public"),
                            viewsCount = obj.optLong("viewsCount", 0L),
                            likesCount = obj.optLong("likesCount", 0L),
                            dislikesCount = obj.optLong("dislikesCount", 0L),
                            sharesCount = obj.optLong("sharesCount", 0L),
                            commentsCount = obj.optLong("commentsCount", 0L),
                            createdAt = if (createdSec > 0L) Timestamp(createdSec, 0) else null,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        if (rawFromFile.isBlank() && parsed.isNotEmpty()) {
            persistVideos(parsed)
        }
        return parsed
    }

    private fun persistGuestLibrary(list: List<UserLibraryEntry>) {
        libraryMutated = true
        val snapshot = list.take(250)
        storeScope.launch {
            val array = JSONArray()
            snapshot.forEach { e ->
                array.put(
                    JSONObject().apply {
                        put("id", e.id)
                        put("entryType", e.entryType)
                        put("targetId", e.targetId)
                        put("title", e.title)
                        put("subtitle", e.subtitle)
                        put("thumbnailUrl", e.thumbnailUrl)
                        put("updatedAtSec", e.updatedAt?.seconds ?: (System.currentTimeMillis() / 1000L))
                    }
                )
            }
            prefs.edit().putString(KEY_GUEST_LIBRARY, array.toString()).apply()
        }
    }

    private fun readGuestLibrary(): List<UserLibraryEntry> {
        val raw = prefs.getString(KEY_GUEST_LIBRARY, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val sec = obj.optLong("updatedAtSec", 0L)
                    val ts = if (sec > 0L) Timestamp(sec, 0) else null
                    add(
                        UserLibraryEntry(
                            id = obj.optString("id"),
                            entryType = obj.optString("entryType"),
                            targetId = obj.optString("targetId"),
                            title = obj.optString("title"),
                            subtitle = obj.optString("subtitle"),
                            thumbnailUrl = obj.optString("thumbnailUrl"),
                            createdAt = ts,
                            updatedAt = ts,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistGuestProfile(profile: UserProfile) {
        profileMutated = true
        storeScope.launch {
            val json = JSONObject().apply {
                put("displayName", profile.displayName)
                put("handle", profile.handle)
                put("bio", profile.bio)
                put("photoUrl", profile.photoUrl)
                put("preferredLanguage", profile.preferredLanguage)
                put("preferredQuality", profile.preferredQuality)
                put("autoplayEnabled", profile.autoplayEnabled)
                put("dataSaverEnabled", profile.dataSaverEnabled)
                put("notificationsEnabled", profile.notificationsEnabled)
                put("bonusStarsPkr", profile.bonusStarsPkr)
                put("withdrawnPkr", profile.withdrawnPkr)
            }
            prefs.edit().putString(KEY_GUEST_PROFILE, json.toString()).apply()
        }
    }

    private fun defaultGuestProfile(): UserProfile = UserProfile(
        id = GUEST_OWNER_ID,
        userId = GUEST_OWNER_ID,
        displayName = "SnackLink Guest",
        handle = "@guest",
        bio = "Watch music & videos free (Sign up with Gmail to earn)",
        preferredLanguage = "English",
        preferredQuality = "Auto",
        autoplayEnabled = true,
        dataSaverEnabled = false,
        notificationsEnabled = true,
        withdrawnPkr = 0.0,
        bonusStarsPkr = 0.0,
    )

    private fun readGuestProfile(): UserProfile {
        val raw = prefs.getString(KEY_GUEST_PROFILE, null).orEmpty()
        val obj = runCatching { if (raw.isBlank()) null else JSONObject(raw) }.getOrNull()
        val defaults = defaultGuestProfile()
        return defaults.copy(
            displayName = obj?.optString("displayName", defaults.displayName)?.takeIf { it.isNotBlank() }
                ?: defaults.displayName,
            handle = obj?.optString("handle", defaults.handle)?.takeIf { it.isNotBlank() }
                ?: defaults.handle,
            bio = obj?.optString("bio", defaults.bio) ?: defaults.bio,
            photoUrl = obj?.optString("photoUrl", defaults.photoUrl) ?: defaults.photoUrl,
            preferredLanguage = obj?.optString("preferredLanguage", "English") ?: "English",
            preferredQuality = obj?.optString("preferredQuality", "Auto") ?: "Auto",
            autoplayEnabled = obj?.optBoolean("autoplayEnabled", true) ?: true,
            dataSaverEnabled = obj?.optBoolean("dataSaverEnabled", false) ?: false,
            notificationsEnabled = obj?.optBoolean("notificationsEnabled", true) ?: true,
            withdrawnPkr = 0.0,
            bonusStarsPkr = 0.0,
        )
    }

    private fun persistGuestSubDeltas(deltas: Map<String, Long>) {
        deltasMutated = true
        val snapshot = deltas.toMap()
        storeScope.launch {
            val json = JSONObject()
            snapshot.forEach { (k, v) -> json.put(k, v) }
            prefs.edit().putString(KEY_GUEST_SUB_DELTAS, json.toString()).apply()
        }
    }

    private fun readGuestSubDeltas(): Map<String, Long> {
        val raw = prefs.getString(KEY_GUEST_SUB_DELTAS, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optLong(k, 0L)
                    if (v != 0L) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun persistYoutubeVideoViews(viewsMap: Map<String, Long>) {
        ytViewsMutated = true
        val snapshot = viewsMap.toMap()
        storeScope.launch {
            val json = JSONObject()
            snapshot.forEach { (k, v) -> json.put(k, v) }
            prefs.edit().putString(KEY_YT_VIDEO_VIEWS, json.toString()).apply()
        }
    }

    private fun readYoutubeVideoViews(): Map<String, Long> {
        val raw = prefs.getString(KEY_YT_VIDEO_VIEWS, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optLong(k, 0L)
                    if (v > 0L) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun persistLocalRecordedViews(viewsMap: Map<String, Long>) {
        localViewsMutated = true
        val snapshot = viewsMap.toMap()
        storeScope.launch {
            val json = JSONObject()
            snapshot.forEach { (k, v) -> json.put(k, v) }
            prefs.edit().putString(KEY_LOCAL_VIDEO_VIEWS, json.toString()).apply()
        }
    }

    private fun readLocalRecordedViews(): Map<String, Long> {
        val raw = prefs.getString(KEY_LOCAL_VIDEO_VIEWS, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optLong(k, 0L)
                    if (v > 0L) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun addCustomTvLinks(
        rawInput: String,
        optionalName: String = "",
        country: TvCountry = TvCountry.PAKISTAN,
    ): Int {
        val parsed = TvChannelCatalog.parseCustomTvLinksInput(
            rawText = rawInput,
            optionalName = optionalName,
            country = country,
        )
        if (parsed.isEmpty()) return 0
        synchronized(lock) {
            val merged = (parsed + _customTvLinks.value)
                .distinctBy { it.id }
                .take(150)
            persistCustomTvLinks(merged)
            _customTvLinks.value = merged
            return parsed.size
        }
    }

    fun removeCustomTvLink(channelId: String) {
        synchronized(lock) {
            val updated = _customTvLinks.value.filterNot { it.id == channelId }
            persistCustomTvLinks(updated)
            _customTvLinks.value = updated
        }
    }

    private fun persistCustomTvLinks(list: List<TvChannelItem>) {
        customTvMutated = true
        val snapshot = list.take(150)
        storeScope.launch {
            val array = JSONArray()
            snapshot.forEach { ch ->
                array.put(
                    JSONObject().apply {
                        put("id", ch.id)
                        put("name", ch.name)
                        put("shortTag", ch.shortTag)
                        put("country", ch.country.name)
                        put("category", ch.category)
                        put("language", ch.language)
                        put("primaryStreamUrl", ch.primaryStreamUrl)
                        put("fallbackStreamUrl", ch.fallbackStreamUrl)
                        put("logoUrl", ch.logoUrl)
                        put("httpUserAgent", ch.httpUserAgent)
                        put("httpReferer", ch.httpReferer)
                        put("isIptvPlaylist", ch.isIptvPlaylist)
                        put("isFreeDataFriendly", ch.isFreeDataFriendly)
                        put("accentHex", ch.accentHex)
                    }
                )
            }
            prefs.edit().putString(KEY_CUSTOM_TV_LINKS, array.toString()).apply()
        }
    }

    private fun readCustomTvLinks(): List<TvChannelItem> {
        val raw = prefs.getString(KEY_CUSTOM_TV_LINKS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val primary = obj.optString("primaryStreamUrl")
                    if (primary.isBlank() || primary.contains("tamashaweb.com", ignoreCase = true)) continue
                    val fallback = obj.optString("fallbackStreamUrl", primary)
                        .takeUnless { it.contains("tamashaweb.com", ignoreCase = true) }
                        ?.ifBlank { primary }
                        ?: primary
                    val countryEnum = runCatching {
                        TvCountry.valueOf(obj.optString("country", TvCountry.PAKISTAN.name))
                    }.getOrDefault(TvCountry.PAKISTAN)
                    add(
                        TvChannelItem(
                            id = obj.optString("id"),
                            name = obj.optString("name", "Live TV").ifBlank { "Live TV" },
                            shortTag = obj.optString("shortTag", "TV").ifBlank { "TV" },
                            country = countryEnum,
                            category = obj.optString("category", "Live TV").ifBlank { "Live TV" },
                            language = obj.optString("language", "Saved Link").ifBlank { "Saved Link" },
                            primaryStreamUrl = primary,
                            fallbackStreamUrl = fallback,
                            logoUrl = obj.optString("logoUrl", ""),
                            httpUserAgent = obj.optString("httpUserAgent", ""),
                            httpReferer = obj.optString("httpReferer", ""),
                            isIptvPlaylist = obj.optBoolean("isIptvPlaylist", false),
                            isFreeDataFriendly = obj.optBoolean("isFreeDataFriendly", false),
                            isCustomLink = true,
                            accentHex = obj.optLong("accentHex", 0xFFE50914),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private val syncedMirrorFlowMap = java.util.concurrent.ConcurrentHashMap<String, MutableStateFlow<Map<String, SyncedLibraryMirrorItem>>>()

    data class SyncedLibraryMirrorItem(
        val entryType: LibraryEntryType,
        val targetId: String,
        val active: Boolean,
        val title: String = "",
        val subtitle: String = "",
        val thumbnailUrl: String = "",
        val updatedAtMs: Long = System.currentTimeMillis(),
    )

    fun observeSyncedLibraryMirror(uid: String): StateFlow<Map<String, SyncedLibraryMirrorItem>> {
        val cleanUid = sanitizeSegment(uid)
        return syncedMirrorFlowMap.getOrPut(cleanUid) {
            MutableStateFlow(readSyncedMirror(cleanUid))
        }.asStateFlow()
    }

    fun recordSyncedLibraryMirror(
        uid: String,
        entryType: LibraryEntryType,
        targetId: String,
        active: Boolean,
        title: String = "",
        subtitle: String = "",
        thumbnailUrl: String = "",
    ) {
        if (uid.isBlank() || targetId.isBlank()) return
        val cleanUid = sanitizeSegment(uid)
        val compositeKey = "${entryType.name}:::$targetId"
        val flow = syncedMirrorFlowMap.getOrPut(cleanUid) {
            MutableStateFlow(readSyncedMirror(cleanUid))
        }
        synchronized(lock) {
            val nextMap = flow.value.toMutableMap()
            nextMap[compositeKey] = SyncedLibraryMirrorItem(
                entryType = entryType,
                targetId = targetId,
                active = active,
                title = title.take(140),
                subtitle = subtitle.take(80),
                thumbnailUrl = thumbnailUrl.take(500),
                updatedAtMs = System.currentTimeMillis(),
            )
            flow.value = nextMap
            persistSyncedMirror(cleanUid, nextMap)
        }
    }

    private fun readSyncedMirror(cleanUid: String): Map<String, SyncedLibraryMirrorItem> {
        val raw = prefs.getString("synced_lib_mirror_$cleanUid", null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = LinkedHashMap<String, SyncedLibraryMirrorItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val typeStr = obj.optString("entryType")
                val type = runCatching { LibraryEntryType.valueOf(typeStr) }.getOrNull() ?: continue
                val targetId = obj.optString("targetId")
                if (targetId.isBlank()) continue
                val key = "${type.name}:::$targetId"
                map[key] = SyncedLibraryMirrorItem(
                    entryType = type,
                    targetId = targetId,
                    active = obj.optBoolean("active", true),
                    title = obj.optString("title", ""),
                    subtitle = obj.optString("subtitle", ""),
                    thumbnailUrl = obj.optString("thumbnailUrl", ""),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L),
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun persistSyncedMirror(cleanUid: String, map: Map<String, SyncedLibraryMirrorItem>) {
        val snapshot = map.values.toList().takeLast(300)
        storeScope.launch {
            val arr = JSONArray()
            snapshot.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("entryType", item.entryType.name)
                        put("targetId", item.targetId)
                        put("active", item.active)
                        put("title", item.title)
                        put("subtitle", item.subtitle)
                        put("thumbnailUrl", item.thumbnailUrl)
                        put("updatedAtMs", item.updatedAtMs)
                    }
                )
            }
            prefs.edit().putString("synced_lib_mirror_$cleanUid", arr.toString()).apply()
        }
    }

    data class SyncedSubCountRecord(
        val targetId: String,
        val subscribersCount: Long,
        val isSubscribed: Boolean,
        val delta: Long,
        val channelName: String = "",
        val channelAvatarUrl: String = "",
        val ownerId: String = "",
        val updatedAtMs: Long = System.currentTimeMillis(),
    )

    private val syncedSubCountsFlowMap =
        java.util.concurrent.ConcurrentHashMap<String, MutableStateFlow<Map<String, SyncedSubCountRecord>>>()

    fun observeSyncedSubCounts(uid: String): StateFlow<Map<String, SyncedSubCountRecord>> {
        val cleanUid = sanitizeSegment(uid)
        return syncedSubCountsFlowMap.getOrPut(cleanUid) {
            MutableStateFlow(readSyncedSubCounts(cleanUid))
        }.asStateFlow()
    }

    fun recordSyncedSubCount(
        uid: String,
        targetKeys: Collection<String>,
        subscribersCount: Long,
        isSubscribed: Boolean,
        delta: Long,
        channelName: String = "",
        channelAvatarUrl: String = "",
        fallbackOwnerId: String = "",
    ) {
        val cleanUid = sanitizeSegment(uid)
        val keys = targetKeys.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (uid.isBlank() || keys.isEmpty()) return
        val safeCount = subscribersCount.coerceAtLeast(if (isSubscribed) 1L else 0L)
        val flow = syncedSubCountsFlowMap.getOrPut(cleanUid) {
            MutableStateFlow(readSyncedSubCounts(cleanUid))
        }
        synchronized(lock) {
            val nextMap = flow.value.toMutableMap()
            val primaryKey = keys.first()
            val nowMs = System.currentTimeMillis()
            val cleanName = channelName.trim().take(80)
            val cleanAvatar = channelAvatarUrl.trim().take(500)
            val cleanOwner = fallbackOwnerId.trim().ifBlank { primaryKey }
            keys.forEach { k ->
                val prev = nextMap[k]
                nextMap[k] = SyncedSubCountRecord(
                    targetId = primaryKey,
                    subscribersCount = safeCount,
                    isSubscribed = isSubscribed,
                    delta = delta,
                    channelName = cleanName.ifBlank { prev?.channelName.orEmpty() },
                    channelAvatarUrl = cleanAvatar.ifBlank { prev?.channelAvatarUrl.orEmpty() },
                    ownerId = cleanOwner.ifBlank { prev?.ownerId.orEmpty() },
                    updatedAtMs = nowMs,
                )
            }
            flow.value = nextMap
            persistSyncedSubCounts(cleanUid, nextMap)
        }
    }

    private fun readSyncedSubCounts(cleanUid: String): Map<String, SyncedSubCountRecord> {
        val raw = prefs.getString("synced_sub_counts_$cleanUid", null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = LinkedHashMap<String, SyncedSubCountRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("key")
                val targetId = obj.optString("targetId").ifBlank { key }
                if (key.isBlank()) continue
                map[key] = SyncedSubCountRecord(
                    targetId = targetId,
                    subscribersCount = obj.optLong("subscribersCount", 0L).coerceAtLeast(0L),
                    isSubscribed = obj.optBoolean("isSubscribed", false),
                    delta = obj.optLong("delta", 0L),
                    channelName = obj.optString("channelName", ""),
                    channelAvatarUrl = obj.optString("channelAvatarUrl", ""),
                    ownerId = obj.optString("ownerId", ""),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L),
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun persistSyncedSubCounts(cleanUid: String, map: Map<String, SyncedSubCountRecord>) {
        val snapshot = map.entries.toList().takeLast(300)
        storeScope.launch {
            val arr = JSONArray()
            snapshot.forEach { (key, item) ->
                arr.put(
                    JSONObject().apply {
                        put("key", key)
                        put("targetId", item.targetId)
                        put("subscribersCount", item.subscribersCount)
                        put("isSubscribed", item.isSubscribed)
                        put("delta", item.delta)
                        put("channelName", item.channelName)
                        put("channelAvatarUrl", item.channelAvatarUrl)
                        put("ownerId", item.ownerId)
                        put("updatedAtMs", item.updatedAtMs)
                    }
                )
            }
            prefs.edit().putString("synced_sub_counts_$cleanUid", arr.toString()).apply()
        }
    }

    data class LocalProfileOverride(
        val ownerKey: String,
        val name: String,
        val handle: String,
        val bio: String,
        val avatarUrl: String,
        val hasCustomAvatar: Boolean,
        val updatedAtMs: Long = System.currentTimeMillis(),
    )

    private val profileOverrideFlows =
        java.util.concurrent.ConcurrentHashMap<String, MutableStateFlow<LocalProfileOverride?>>()

    fun observeProfileOverride(ownerKey: String): StateFlow<LocalProfileOverride?> {
        val cleanOwner = sanitizeSegment(ownerKey.ifBlank { GUEST_OWNER_ID })
        return profileOverrideFlows.getOrPut(cleanOwner) {
            MutableStateFlow(readProfileOverride(cleanOwner))
        }.asStateFlow()
    }

    fun saveLocalProfileOverride(
        ownerKey: String,
        name: String,
        handle: String,
        bio: String,
        avatarUrl: String?,
    ) {
        val rawOwner = ownerKey.ifBlank { GUEST_OWNER_ID }
        val cleanOwner = sanitizeSegment(rawOwner)
        val flow = profileOverrideFlows.getOrPut(cleanOwner) {
            MutableStateFlow(readProfileOverride(cleanOwner))
        }
        synchronized(lock) {
            val prevOverride = flow.value
            val resolvedAvatar = avatarUrl ?: prevOverride?.avatarUrl.orEmpty()
            val hasAvatar = avatarUrl != null || (prevOverride?.hasCustomAvatar == true)
            val updatedOverride = LocalProfileOverride(
                ownerKey = rawOwner,
                name = name,
                handle = handle,
                bio = bio,
                avatarUrl = resolvedAvatar,
                hasCustomAvatar = hasAvatar,
                updatedAtMs = System.currentTimeMillis(),
            )
            flow.value = updatedOverride
            persistProfileOverride(cleanOwner, updatedOverride)

            if (rawOwner == GUEST_OWNER_ID) {
                val nextGuest = _guestProfile.value.copy(
                    displayName = name,
                    handle = handle,
                    bio = bio,
                    photoUrl = if (hasAvatar) resolvedAvatar else _guestProfile.value.photoUrl,
                    updatedAt = Timestamp.now(),
                )
                _guestProfile.value = nextGuest
                persistGuestProfile(nextGuest)
            }

            val currentChannels = _channels.value.toMutableList()
            val existingIdx = currentChannels.indexOfFirst {
                (it.id == rawOwner || it.ownerId == rawOwner) && it.youtubeChannelId.isBlank()
            }
            if (existingIdx >= 0) {
                val existing = currentChannels[existingIdx]
                currentChannels[existingIdx] = existing.copy(
                    name = name,
                    handle = handle,
                    bio = bio,
                    avatarUrl = if (hasAvatar) resolvedAvatar else existing.avatarUrl,
                    updatedAt = Timestamp.now(),
                )
            } else {
                currentChannels.add(
                    0,
                    ChannelProfile(
                        id = rawOwner,
                        ownerId = rawOwner,
                        name = name,
                        handle = handle,
                        avatarUrl = resolvedAvatar,
                        bio = bio,
                        publicChannel = true,
                        createdAt = Timestamp.now(),
                        updatedAt = Timestamp.now(),
                    ),
                )
            }
            persistChannels(currentChannels)
            _channels.value = currentChannels

            var videosChanged = false
            val updatedVideos = _videos.value.map { video ->
                if ((video.ownerId == rawOwner || video.channelId == rawOwner) && video.youtubeChannelId.isBlank()) {
                    videosChanged = true
                    video.copy(
                        channelName = name,
                        channelHandle = handle,
                        channelAvatarUrl = if (hasAvatar) resolvedAvatar else video.channelAvatarUrl,
                    )
                } else {
                    video
                }
            }
            if (videosChanged) {
                persistVideos(updatedVideos)
                _videos.value = updatedVideos
            }
        }
    }

    private fun readProfileOverride(cleanOwner: String): LocalProfileOverride? {
        val raw = prefs.getString("profile_override_$cleanOwner", null).orEmpty()
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val name = obj.optString("name", "")
            val handle = obj.optString("handle", "")
            if (name.isBlank() || handle.length < 2) return null
            LocalProfileOverride(
                ownerKey = obj.optString("ownerKey", cleanOwner),
                name = name,
                handle = handle,
                bio = obj.optString("bio", ""),
                avatarUrl = obj.optString("avatarUrl", ""),
                hasCustomAvatar = obj.optBoolean("hasCustomAvatar", false),
                updatedAtMs = obj.optLong("updatedAtMs", 0L),
            )
        }.getOrNull()
    }

    private fun persistProfileOverride(cleanOwner: String, item: LocalProfileOverride) {
        storeScope.launch {
            val obj = JSONObject().apply {
                put("ownerKey", item.ownerKey)
                put("name", item.name)
                put("handle", item.handle)
                put("bio", item.bio)
                put("avatarUrl", item.avatarUrl)
                put("hasCustomAvatar", item.hasCustomAvatar)
                put("updatedAtMs", item.updatedAtMs)
            }
            prefs.edit().putString("profile_override_$cleanOwner", obj.toString()).apply()
        }
    }

    private fun sanitizeSegment(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80).ifBlank { "item" }

    fun observeUserDefaultCreatorAd(ownerKey: String): StateFlow<DefaultCreatorAd> {
        val cleanOwner = sanitizeSegment(ownerKey.ifBlank { GUEST_OWNER_ID })
        return userDefaultCreatorAdFlows.getOrPut(cleanOwner) {
            MutableStateFlow(readUserDefaultCreatorAd(cleanOwner))
        }.asStateFlow()
    }

    fun saveUserDefaultCreatorAd(
        ownerKey: String,
        adUrl: String,
        adTitle: String = "",
    ): DefaultCreatorAd {
        val rawOwner = ownerKey.ifBlank { GUEST_OWNER_ID }
        val cleanOwner = sanitizeSegment(rawOwner)
        val flow = userDefaultCreatorAdFlows.getOrPut(cleanOwner) {
            MutableStateFlow(readUserDefaultCreatorAd(cleanOwner))
        }
        val extracted = com.example.data.model.SocialMediaLinkHelper
            .extractOrCleanUrl(adUrl)
            .take(300)
        val safeUrl = if (com.example.ads.AdScheduleController.isSafeWebNavigationUrl(extracted)) {
            extracted
        } else {
            ""
        }
        val cleanTitle = if (safeUrl.isBlank()) "" else adTitle.trim().take(80)
        val next = DefaultCreatorAd(adUrl = safeUrl, adTitle = cleanTitle)

        synchronized(lock) {
            val prevUrl = flow.value.adUrl.trim()
            flow.value = next
            persistUserDefaultCreatorAd(cleanOwner, next)

            var channelsChanged = false
            val updatedChannels = _channels.value.map { ch ->
                val isOwnChannel = ch.ownerId == rawOwner ||
                    ch.id == rawOwner ||
                    (rawOwner != GUEST_OWNER_ID && (ch.ownerId == GUEST_OWNER_ID || ch.id == GUEST_OWNER_ID))
                if (isOwnChannel && (ch.defaultCreatorAdUrl.isBlank() || (prevUrl.isNotBlank() && ch.defaultCreatorAdUrl == prevUrl))) {
                    channelsChanged = true
                    ch.copy(
                        defaultCreatorAdUrl = safeUrl,
                        defaultCreatorAdTitle = cleanTitle,
                    )
                } else {
                    ch
                }
            }
            if (channelsChanged) {
                persistChannels(updatedChannels)
                _channels.value = updatedChannels
            }

            var videosChanged = false
            val updatedVideos = _videos.value.map { v ->
                val isOwnVideo = v.ownerId == rawOwner ||
                    v.channelId == rawOwner ||
                    (rawOwner != GUEST_OWNER_ID && (v.ownerId == GUEST_OWNER_ID || v.channelId == GUEST_OWNER_ID))
                if (isOwnVideo && (v.creatorAdUrl.isBlank() || (prevUrl.isNotBlank() && v.creatorAdUrl == prevUrl))) {
                    videosChanged = true
                    v.copy(
                        creatorAdUrl = safeUrl,
                        creatorAdTitle = cleanTitle,
                    )
                } else {
                    v
                }
            }
            if (videosChanged) {
                persistVideos(updatedVideos)
                _videos.value = updatedVideos
            }
        }
        return next
    }

    private fun readUserDefaultCreatorAd(cleanOwner: String): DefaultCreatorAd {
        val raw = prefs.getString("user_default_creator_ad_$cleanOwner", null).orEmpty()
        if (raw.isBlank()) return DefaultCreatorAd()
        return runCatching {
            val obj = JSONObject(raw)
            val url = obj.optString("adUrl", "").trim().take(300)
            if (!com.example.ads.AdScheduleController.isSafeWebNavigationUrl(url)) {
                DefaultCreatorAd()
            } else {
                DefaultCreatorAd(
                    adUrl = url,
                    adTitle = obj.optString("adTitle", "").trim().take(80),
                )
            }
        }.getOrDefault(DefaultCreatorAd())
    }

    private fun persistUserDefaultCreatorAd(cleanOwner: String, item: DefaultCreatorAd) {
        storeScope.launch {
            if (item.adUrl.isBlank()) {
                prefs.edit().remove("user_default_creator_ad_$cleanOwner").apply()
            } else {
                val obj = JSONObject().apply {
                    put("adUrl", item.adUrl)
                    put("adTitle", item.adTitle)
                }
                prefs.edit().putString("user_default_creator_ad_$cleanOwner", obj.toString()).apply()
            }
        }
    }

    companion object {
        const val GUEST_OWNER_ID = "guest_local"
        private const val PREFS_NAME = "streamtube_linked_public_store"
        private const val VIDEOS_FILE_NAME = "streamtube_videos_store.json"
        private const val KEY_CHANNELS = "linked_channels_json"
        private const val KEY_VIDEOS = "synced_videos_json"
        private const val KEY_GUEST_LIBRARY = "guest_library_json"
        private const val KEY_GUEST_PROFILE = "guest_profile_json"
        private const val KEY_GUEST_SUB_DELTAS = "guest_sub_deltas_json"
        private const val KEY_YT_VIDEO_VIEWS = "yt_video_views_json"
        private const val KEY_LOCAL_VIDEO_VIEWS = "local_video_views_json"
        private const val KEY_CUSTOM_TV_LINKS = "custom_tv_links_json"
        private const val KEY_RESET_EXTERNAL_YT_VIEWS_V1 = "reset_external_yt_views_v1"
        private const val KEY_WATCHED_VIDEOS_COUNT = "watched_videos_count"
        private const val KEY_AD_TAPS_COUNT = "ad_taps_earned_count"
        private const val KEY_VIDEO_ADS_SHOWN_COUNT = "video_ads_shown_count"
        private const val KEY_DOWNLOADS_EARNED_COUNT = "downloads_earned_count"

        fun resolveChannelDefaultAd(
            explicitAdUrl: String,
            explicitAdTitle: String,
            existingChannelAdUrl: String = "",
            existingChannelAdTitle: String = "",
        ): Pair<String, String> {
            val cleanedExplicit = com.example.data.model.SocialMediaLinkHelper
                .extractOrCleanUrl(explicitAdUrl)
                .take(300)
            val safeExplicit = if (com.example.ads.AdScheduleController.isSafeWebNavigationUrl(cleanedExplicit)) {
                cleanedExplicit
            } else {
                ""
            }
            val cleanedExisting = com.example.data.model.SocialMediaLinkHelper
                .extractOrCleanUrl(existingChannelAdUrl)
                .take(300)
            val safeExisting = if (com.example.ads.AdScheduleController.isSafeWebNavigationUrl(cleanedExisting)) {
                cleanedExisting
            } else {
                ""
            }
            val finalUrl = safeExplicit.ifBlank { safeExisting }
            val finalTitle = if (finalUrl.isBlank()) {
                ""
            } else if (safeExplicit.isNotBlank()) {
                explicitAdTitle.trim().take(80).ifBlank { existingChannelAdTitle.trim().take(80) }
            } else {
                existingChannelAdTitle.trim().take(80)
            }
            return finalUrl to finalTitle
        }

        fun resolveSyncedVideoCreatorAd(
            channelAdUrl: String,
            channelAdTitle: String,
            existingVideoAdUrl: String = "",
            existingVideoAdTitle: String = "",
        ): Pair<String, String> {
            val cleanExisting = existingVideoAdUrl.trim().take(300)
            val validExisting = if (com.example.ads.AdScheduleController.isSafeWebNavigationUrl(cleanExisting)) {
                cleanExisting
            } else {
                ""
            }
            val cleanChannel = channelAdUrl.trim().take(300)
            val validChannel = if (com.example.ads.AdScheduleController.isSafeWebNavigationUrl(cleanChannel)) {
                cleanChannel
            } else {
                ""
            }
            return if (validExisting.isNotBlank() && (validChannel.isBlank() || validExisting != validChannel)) {
                validExisting to existingVideoAdTitle.trim().take(80)
            } else if (validChannel.isNotBlank()) {
                validChannel to channelAdTitle.trim().take(80)
            } else {
                "" to ""
            }
        }

        fun resolveEffectiveCreatorAd(
            videoAdUrl: String = "",
            videoAdTitle: String = "",
            channelAdUrl: String = "",
            channelAdTitle: String = "",
            userDefaultAdUrl: String = "",
            userDefaultAdTitle: String = "",
            isOwnedByCurrentUser: Boolean = false,
        ): Pair<String, String> {
            val cleanVideo = com.example.data.model.SocialMediaLinkHelper
                .extractOrCleanUrl(videoAdUrl)
                .take(300)
            if (com.example.ads.AdScheduleController.isSafeWebNavigationUrl(cleanVideo)) {
                return cleanVideo to videoAdTitle.trim().take(80)
            }
            val cleanChannel = com.example.data.model.SocialMediaLinkHelper
                .extractOrCleanUrl(channelAdUrl)
                .take(300)
            if (com.example.ads.AdScheduleController.isSafeWebNavigationUrl(cleanChannel)) {
                return cleanChannel to channelAdTitle.trim().take(80)
            }
            if (isOwnedByCurrentUser) {
                val cleanDefault = com.example.data.model.SocialMediaLinkHelper
                    .extractOrCleanUrl(userDefaultAdUrl)
                    .take(300)
                if (com.example.ads.AdScheduleController.isSafeWebNavigationUrl(cleanDefault)) {
                    return cleanDefault to userDefaultAdTitle.trim().take(80)
                }
            }
            return "" to ""
        }
    }
}

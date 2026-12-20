package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ads.AdPreloadManager
import com.example.data.firebase.StreamTubeRepository
import com.example.data.model.ChannelProfile
import com.example.data.model.CommunityPost
import com.example.data.model.EarningsCalculator
import com.example.data.model.LibraryEntryType
import com.example.data.model.UserLibraryEntry
import com.example.data.model.UserProfile
import com.example.data.model.VideoComment
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.model.WatchTier
import com.example.data.model.YouTubeLinkParser
import com.example.data.network.YouTubeChannelSyncResult
import com.example.data.network.YouTubeMetadataFetcher
import com.example.data.offline.ActiveDownloadProgress
import com.example.data.offline.DeviceIdProvider
import com.example.data.offline.DownloadQuality
import com.example.data.offline.DownloadedVideoItem
import com.example.data.offline.LinkedChannelLocalStore
import com.example.data.offline.MediaDownloadProbeResult
import com.example.data.offline.OfflineDownloadManager
import com.example.data.tv.ChannelStreamHealth
import com.example.data.tv.TvChannelCatalog
import com.example.data.tv.TvChannelItem
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class MainTab(val label: String) {
    HOME("Home"),
    SHORTS("Shorts"),
    PUBLISH("Publish"),
    LIVE_TV("Downloads"),
    YOU("You"),
}

enum class SecondaryDestination {
    NONE,
    SEARCH,
    NOTIFICATIONS,
    CHANNEL,
    WALLET,
    SETTINGS,
    LIBRARY_PLAYLIST,
}

enum class PlaylistFilter(val title: String) {
    HISTORY("History"),
    LIKED("Liked videos"),
    SUBSCRIPTIONS("Subscribed channels"),
    YOUR_VIDEOS("Your videos"),
    SAVED("Downloads & Saved"),
    WATCH_LATER("Watch later"),
}

enum class VideoStatField {
    VIEWS,
    LIKES,
    DISLIKES,
    SHARES,
    COMMENTS,
}

data class StatAdjustment(
    val delta: Long,
    val expectedValue: Long,
    val token: Long,
)

internal fun reconcileOptimisticCount(
    rawValue: Long,
    adjustment: StatAdjustment?,
): Long {
    if (adjustment == null || adjustment.delta == 0L) return rawValue
    if ((adjustment.delta > 0L && rawValue >= adjustment.expectedValue) ||
        (adjustment.delta < 0L && rawValue <= adjustment.expectedValue)
    ) {
        return rawValue
    }
    return (rawValue + adjustment.delta).coerceAtLeast(0L)
}

internal fun resolveUnreadNotificationCount(
    videos: List<VideoPost>,
    seenVideoIds: Set<String>,
): Int {
    if (videos.isEmpty()) return 0
    return videos.count { it.id.isNotBlank() && it.id !in seenVideoIds }
}

private const val OPTIMISTIC_RETENTION_MS = 8_000L

@OptIn(ExperimentalCoroutinesApi::class)
class StreamTubeViewModel(
    private val repository: StreamTubeRepository,
    val currentUserId: String,
    firebaseUser: FirebaseUser?,
    private val offlineDownloadManager: OfflineDownloadManager? = null,
    private val appContext: Context? = null,
) : ViewModel() {

    private val recordedWatchTiers = java.util.concurrent.ConcurrentHashMap<String, WatchTier>()
    private val activeSessionIds = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val ioExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            Log.w("StreamTubeVM", "Caught background coroutine failure", throwable)
        }
    }
    private val deviceId: String by lazy {
        appContext?.let { DeviceIdProvider.getDeviceId(it) }.orEmpty()
    }

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _recentSearchTerms = MutableStateFlow<List<String>>(emptyList())
    val recentSearchTerms: StateFlow<List<String>> = _recentSearchTerms.asStateFlow()

    private val _recentInterestVideos = MutableStateFlow<List<VideoPost>>(emptyList())
    val recentInterestVideos: StateFlow<List<VideoPost>> = _recentInterestVideos.asStateFlow()

    private val _activeVideoId = MutableStateFlow<String?>(null)
    val activeVideoId: StateFlow<String?> = _activeVideoId.asStateFlow()

    private val _activeCommentsVideoId = MutableStateFlow<String?>(null)
    val activeCommentsVideoId: StateFlow<String?> = _activeCommentsVideoId.asStateFlow()

    private val _activeChannelId = MutableStateFlow<String?>(null)
    val activeChannelId: StateFlow<String?> = _activeChannelId.asStateFlow()

    private val _isPublishing = MutableStateFlow(false)
    val isPublishing: StateFlow<Boolean> = _isPublishing.asStateFlow()

    private val _isSyncingChannel = MutableStateFlow(false)
    val isSyncingChannel: StateFlow<Boolean> = _isSyncingChannel.asStateFlow()

    private val _publishError = MutableStateFlow<String?>(null)
    val publishError: StateFlow<String?> = _publishError.asStateFlow()

    private val _activeTvChannel = MutableStateFlow<TvChannelItem?>(null)
    val activeTvChannel: StateFlow<TvChannelItem?> = _activeTvChannel.asStateFlow()

    private val _liveIptvChannels = MutableStateFlow<List<TvChannelItem>>(emptyList())
    val liveIptvChannelsFlow: StateFlow<List<TvChannelItem>> = _liveIptvChannels.asStateFlow()

    private val _isLoadingIptv = MutableStateFlow(false)
    val isLoadingIptvFlow: StateFlow<Boolean> = _isLoadingIptv.asStateFlow()

    private val _iptvError = MutableStateFlow<String?>(null)
    val iptvErrorFlow: StateFlow<String?> = _iptvError.asStateFlow()

    private val _channelHealthMap = MutableStateFlow<Map<String, ChannelStreamHealth>>(emptyMap())
    val channelHealthMapFlow: StateFlow<Map<String, ChannelStreamHealth>> = _channelHealthMap.asStateFlow()

    private val _workingUrlSlotMap = MutableStateFlow<Map<String, Int>>(emptyMap())
    val workingUrlSlotMapFlow: StateFlow<Map<String, Int>> = _workingUrlSlotMap.asStateFlow()

    private val _deletedTvChannelIds = MutableStateFlow<Set<String>>(emptySet())
    val deletedTvChannelIdsFlow: StateFlow<Set<String>> = _deletedTvChannelIds.asStateFlow()

    private val _isCheckingChannels = MutableStateFlow(false)
    val isCheckingChannelsFlow: StateFlow<Boolean> = _isCheckingChannels.asStateFlow()

    private var tvHealthProbeJob: Job? = null

    fun clearPublishError() {
        _publishError.value = null
    }

    val downloadedItems: StateFlow<List<DownloadedVideoItem>> =
        offlineDownloadManager?.downloadsFlow ?: MutableStateFlow(emptyList())

    val activeDownloads: StateFlow<List<ActiveDownloadProgress>> =
        offlineDownloadManager?.activeDownloadsFlow ?: MutableStateFlow(emptyList())

    val activeDownload: StateFlow<ActiveDownloadProgress?> =
        offlineDownloadManager?.activeDownloadFlow ?: MutableStateFlow(null)

    val isOnlineFlow: StateFlow<Boolean> =
        offlineDownloadManager?.isOnlineFlow ?: MutableStateFlow(true)

    val hasDataConnectionFlow: StateFlow<Boolean> =
        offlineDownloadManager?.hasDataConnectionFlow ?: MutableStateFlow(true)

    val cachedShortPaths: StateFlow<Map<String, String>> =
        offlineDownloadManager?.cachedShortPathsFlow ?: MutableStateFlow(emptyMap())

    fun prefetchUpcomingShorts(upcomingShorts: List<VideoPost>) {
        offlineDownloadManager?.prefetchUpcomingShorts(upcomingShorts)
    }

    fun resolveOrBuildInAppVideo(rawUrl: String): VideoPost? {
        val cleanUrl = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(rawUrl)
        val parsedYt = YouTubeLinkParser.parse(cleanUrl)
        if (parsedYt == null && !com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl(cleanUrl)) {
            return null
        }
        val canonicalKey = com.example.data.model.SocialMediaLinkHelper.canonicalMediaKey(cleanUrl)
        val allVideos = (videosState.value as? UiState.Success)?.data.orEmpty()
        val matched = allVideos.firstOrNull { v ->
            (parsedYt != null && v.youtubeVideoId == parsedYt.videoId) ||
                (canonicalKey.isNotBlank() &&
                    com.example.data.model.SocialMediaLinkHelper.canonicalMediaKey(v.youtubeUrl) == canonicalKey)
        }
        if (matched != null) return matched

        return if (parsedYt != null) {
            val cachedTitle = YouTubeMetadataFetcher.getCachedTitle(parsedYt.videoId)
            VideoPost(
                id = "inapp_${parsedYt.videoId}",
                channelName = "YouTube",
                youtubeUrl = parsedYt.canonicalUrl,
                youtubeVideoId = parsedYt.videoId,
                thumbnailUrl = parsedYt.thumbnailUrl,
                title = cachedTitle ?: if (parsedYt.isShortsUrl) "YouTube Short" else "YouTube Video",
                category = "General",
                durationText = "",
                videoType = if (parsedYt.isShortsUrl) VideoType.SHORT.name else VideoType.VIDEO.name,
            )
        } else {
            val platform = com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(cleanUrl)
            val safeId = com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId(cleanUrl)
            VideoPost(
                id = "inapp_$safeId",
                channelName = platform,
                youtubeUrl = cleanUrl,
                youtubeVideoId = safeId,
                thumbnailUrl = com.example.data.model.SocialMediaLinkHelper.fallbackThumbnailUrl(cleanUrl),
                title = "$platform Video",
                category = "General",
                durationText = "",
                videoType = VideoType.VIDEO.name,
            )
        }
    }

    fun isOnline(): Boolean = isOnlineFlow.value

    fun hasAnyDataConnection(): Boolean = hasDataConnectionFlow.value

    private val _feedReconnectEpoch = MutableStateFlow(0)
    private var profileInitialized = false
    private val activeFirebaseUser: FirebaseUser? = firebaseUser
    val isSignedIn: Boolean get() = activeFirebaseUser != null
    private val linkedLocalStore: LinkedChannelLocalStore? = appContext?.let { LinkedChannelLocalStore(it) }
    val customTvLinksFlow: StateFlow<List<TvChannelItem>> =
        linkedLocalStore?.customTvLinksFlow ?: MutableStateFlow(emptyList())
    private val effectiveUserKey: String = currentUserId.ifBlank { LinkedChannelLocalStore.GUEST_OWNER_ID }
    val userDefaultCreatorAdFlow: StateFlow<LinkedChannelLocalStore.DefaultCreatorAd> =
        linkedLocalStore?.observeUserDefaultCreatorAd(effectiveUserKey)
            ?: MutableStateFlow(LinkedChannelLocalStore.DefaultCreatorAd()).asStateFlow()

    fun saveUserDefaultCreatorAd(adUrl: String, adTitle: String = "") {
        val raw = adUrl.trim()
        val extracted = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(raw).take(300)
        if (raw.isNotBlank() && !com.example.ads.AdScheduleController.isSafeWebNavigationUrl(extracted)) {
            _snackbarEvents.tryEmit("Please enter a valid http/https Sponsor or Adsterra link.")
            return
        }
        val saved = linkedLocalStore?.saveUserDefaultCreatorAd(
            ownerKey = effectiveUserKey,
            adUrl = extracted,
            adTitle = adTitle,
        )
        if (saved == null || !saved.isConfigured) {
            _snackbarEvents.tryEmit("Default Creator Ad link removed.")
        } else {
            _snackbarEvents.tryEmit("Creator Ad link saved once — auto-applied to all your videos & channels!")
        }
    }

    fun refreshNetworkState() {
        offlineDownloadManager?.refreshNetworkState()
        viewModelScope.launch {
            if (isOnlineFlow.value) {
                AdPreloadManager.refreshIfNeeded(isOnline = true)
                repository.enableNetworkSync()
                if (!profileInitialized && activeFirebaseUser != null) {
                    repository.ensureUserAndChannelInitialized(activeFirebaseUser)
                        .onSuccess { profileInitialized = true }
                }
                syncAllLinkedYouTubeChannels(force = false)
            }
            if (videosState.value is UiState.Error ||
                channelsState.value is UiState.Error ||
                libraryState.value is UiState.Error
            ) {
                _feedReconnectEpoch.value += 1
            }
        }
    }

    suspend fun probeDownloadQualities(videoUrl: String, youtubeVideoId: String = ""): MediaDownloadProbeResult? {
        return offlineDownloadManager?.probeAvailableQualities(videoUrl, youtubeVideoId)
    }

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private fun <T> Flow<T>.toUiState(tag: String, fallbackError: String): StateFlow<UiState<T>> {
        var lastSuccess: UiState.Success<T>? = null
        return distinctUntilChanged()
            .map<T, UiState<T>> { value ->
                UiState.Success(value).also { lastSuccess = it }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(tag, fallbackError, rootError)
                emit(lastSuccess ?: UiState.Error(rootError.message ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )
    }

    private data class OptimisticLibraryFlag(
        val active: Boolean,
        val token: Long,
    )

    private data class OptimisticSubDelta(
        val delta: Long,
        val expectedSubscribed: Boolean,
        val expectedCount: Long,
        val token: Long,
    )

    private val optimisticTokenGen = java.util.concurrent.atomic.AtomicLong(0L)
    private val _optimisticLibraryFlags = MutableStateFlow<Map<Pair<LibraryEntryType, String>, OptimisticLibraryFlag>>(emptyMap())
    private val _optimisticSubDelta = MutableStateFlow<Map<String, OptimisticSubDelta>>(emptyMap())
    private val _optimisticSubStubs = MutableStateFlow<Map<String, Pair<ChannelProfile, Long>>>(emptyMap())
    private val _optimisticStatAdjustments = MutableStateFlow<Map<Pair<String, VideoStatField>, StatAdjustment>>(emptyMap())
    private val _likedCountFloors = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _dislikedCountFloors = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _optimisticPublishedVideos = MutableStateFlow<List<VideoPost>>(emptyList())
    private val _durationOverrides = MutableStateFlow<Map<String, String>>(emptyMap())
    private val durationBackfillAttemptedIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private val _titleOverrides = MutableStateFlow<Map<String, String>>(YouTubeMetadataFetcher.getAllCachedTitlesSnapshot())
    val titleOverrides: StateFlow<Map<String, String>> = _titleOverrides.asStateFlow()
    private val titleBackfillAttemptedIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private val inFlightSubIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private val inFlightLikeIds = java.util.Collections.synchronizedSet(HashSet<String>())

    @Volatile
    private var latestRawVideosById: Map<String, VideoPost> = emptyMap()

    @Volatile
    private var latestRawChannelsById: Map<String, ChannelProfile> = emptyMap()

    private val userPrefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        appContext?.getSharedPreferences("streamtube_user_prefs_$effectiveUserKey", Context.MODE_PRIVATE)
    }

    private fun saveStringSetPref(key: String, values: Set<String>) {
        val snapshot = values.toSet()
        viewModelScope.launch(Dispatchers.IO) {
            userPrefs?.edit()?.putStringSet(key, snapshot)?.apply()
        }
    }

    private fun readCountFloorMapPref(key: String): Map<String, Long> {
        val raw = userPrefs?.getString(key, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(raw)
            val result = LinkedHashMap<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optLong(k, 0L)
                if (k.isNotBlank() && v > 0L) {
                    result[k] = v
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun saveCountFloorMapPref(key: String, map: Map<String, Long>) {
        val snapshot = map.entries.toList().takeLast(200)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val obj = org.json.JSONObject()
                snapshot.forEach { (k, v) ->
                    if (k.isNotBlank() && v > 0L) obj.put(k, v)
                }
                userPrefs?.edit()?.putString(key, obj.toString())?.apply()
            }
        }
    }

    private val _mutedBellChannelIds = MutableStateFlow<Set<String>>(emptySet())
    val mutedBellChannelIds: StateFlow<Set<String>> = _mutedBellChannelIds.asStateFlow()

    private val _seenNotificationIds = MutableStateFlow<Set<String>>(emptySet())
    val seenNotificationIds: StateFlow<Set<String>> = _seenNotificationIds.asStateFlow()

    @Volatile
    private var lastAdRewardCreditedMs: Long = 0L

    init {
        // Wallet tap crediting removed; ads run directly without wallet payout complexity.
        viewModelScope.launch(Dispatchers.IO) {
            val muted = userPrefs?.getStringSet("muted_bell_channels", emptySet())?.toSet().orEmpty()
            val seen = userPrefs?.getStringSet("seen_notification_ids", emptySet())?.toSet().orEmpty()
            val deletedTvIds = userPrefs?.getStringSet("deleted_tv_channel_ids", emptySet())?.toSet().orEmpty()
            val loadedLikeFloors = readCountFloorMapPref("liked_count_floors")
            val loadedDislikeFloors = readCountFloorMapPref("disliked_count_floors")
            if (loadedLikeFloors.isNotEmpty()) {
                _likedCountFloors.update { cur -> loadedLikeFloors + cur }
            }
            if (loadedDislikeFloors.isNotEmpty()) {
                _dislikedCountFloors.update { cur -> loadedDislikeFloors + cur }
            }
            if (muted.isNotEmpty()) {
                _mutedBellChannelIds.update { cur -> if (cur.isEmpty()) muted else cur + muted }
            }
            if (seen.isNotEmpty()) {
                _seenNotificationIds.update { cur -> if (cur.isEmpty()) seen else cur + seen }
            }
            if (deletedTvIds.isNotEmpty()) {
                _deletedTvChannelIds.update { cur -> if (cur.isEmpty()) deletedTvIds else cur + deletedTvIds }
            }
            TvChannelCatalog.clearLegacyIptvCacheFiles(appContext)
            _liveIptvChannels.value = emptyList()
        }
    }

    fun pauseChannelHealthProbing() {
        tvHealthProbeJob?.cancel()
        tvHealthProbeJob = null
        _isCheckingChannels.value = false
    }

    fun refreshLiveIptvChannels(forceRefresh: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            refreshLiveIptvChannelsInternal(forceRefresh = forceRefresh, probeHealthOnSuccess = true)
        }
    }

    fun checkAllTvChannelsHealth(
        @Suppress("UNUSED_PARAMETER") explicitChannels: List<TvChannelItem>? = null,
        @Suppress("UNUSED_PARAMETER") forceRecheck: Boolean = false,
    ) {
        // Built-in IPTV channels removed for a lighter, smoother app.
        pauseChannelHealthProbing()
    }

    private fun recordDeletedTvChannels(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val idSet = ids.toSet()
        _deletedTvChannelIds.update { cur ->
            val updated = cur + idSet
            saveStringSetPref("deleted_tv_channel_ids", updated)
            updated
        }
        _liveIptvChannels.update { cur ->
            cur.filterNot { it.id in idSet }
        }
        val activeId = _activeTvChannel.value?.id
        if (activeId != null && activeId in idSet) {
            _activeTvChannel.value = null
        }
    }

    fun markChannelHealth(channelId: String, health: ChannelStreamHealth) {
        if (channelId.isBlank()) return
        _channelHealthMap.update { cur -> cur + (channelId to health) }
    }

    private suspend fun refreshLiveIptvChannelsInternal(
        forceRefresh: Boolean,
        probeHealthOnSuccess: Boolean = false,
    ) {
        TvChannelCatalog.clearLegacyIptvCacheFiles(appContext)
        _liveIptvChannels.value = emptyList()
        _iptvError.value = null
        _isLoadingIptv.value = false
    }

    fun isChannelBellEnabled(channelId: String, ownerId: String = ""): Boolean {
        val muted = _mutedBellChannelIds.value
        val c1 = channelId.trim()
        val c2 = ownerId.trim()
        return (c1.isBlank() || c1 !in muted) && (c2.isBlank() || c2 !in muted)
    }

    fun toggleChannelBell(
        channelId: String,
        channelName: String,
        channelAvatarUrl: String,
        fallbackOwnerId: String = "",
        currentlySubscribed: Boolean,
    ) {
        val cleanId = channelId.trim().ifBlank { fallbackOwnerId.trim() }.ifBlank { return }
        val cleanFallback = fallbackOwnerId.trim()
        val keys = listOfNotNull(cleanId, cleanFallback.takeIf { it.isNotBlank() }).distinct()
        if (!currentlySubscribed) {
            _mutedBellChannelIds.update { cur ->
                val updated = cur - keys.toSet()
                saveStringSetPref("muted_bell_channels", updated)
                updated
            }
            toggleSubscribe(cleanId, channelName, channelAvatarUrl, cleanFallback)
            return
        }
        var enabledNow = true
        _mutedBellChannelIds.update { cur ->
            val currentlyMuted = keys.any { it in cur }
            enabledNow = currentlyMuted
            val updated = if (currentlyMuted) cur - keys.toSet() else cur + keys
            saveStringSetPref("muted_bell_channels", updated)
            updated
        }
        _snackbarEvents.tryEmit(
            if (enabledNow) {
                "All notifications turned ON for $channelName"
            } else {
                "Notifications muted for $channelName"
            }
        )
    }

    fun markNotificationsSeen(videoIds: Collection<String>) {
        if (videoIds.isEmpty()) return
        _seenNotificationIds.update { cur ->
            val merged = (cur + videoIds.filter { it.isNotBlank() }).toList()
            val updated = (if (merged.size > 200) merged.takeLast(200) else merged).toSet()
            saveStringSetPref("seen_notification_ids", updated)
            updated
        }
    }

    private val localProfileOverrideFlow: Flow<LinkedChannelLocalStore.LocalProfileOverride?> =
        linkedLocalStore?.observeProfileOverride(effectiveUserKey) ?: flowOf(null)

    val userProfileState: StateFlow<UiState<UserProfile?>> =
        _feedReconnectEpoch
            .flatMapLatest {
                if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
                    repository.observeUserProfile(currentUserId)
                } else {
                    linkedLocalStore?.guestProfileFlow ?: flowOf(null)
                }
            }
            .combine(localProfileOverrideFlow) { profile, override ->
                if (override == null) {
                    profile
                } else {
                    val base = profile ?: UserProfile(
                        id = effectiveUserKey,
                        userId = effectiveUserKey,
                    )
                    base.copy(
                        displayName = override.name,
                        handle = override.handle,
                        bio = override.bio,
                        photoUrl = if (override.hasCustomAvatar) override.avatarUrl else base.photoUrl,
                    )
                }
            }
            .toUiState("StreamTubeVM", "Failed to load user profile")

    private val localVideosFlow: Flow<List<VideoPost>> =
        linkedLocalStore?.videosFlow ?: flowOf(emptyList())

    private val localRecordedViewsFlow: Flow<Map<String, Long>> =
        linkedLocalStore?.localRecordedViewsFlow ?: flowOf(emptyMap())

    private val localChannelsFlow: Flow<List<ChannelProfile>> =
        linkedLocalStore?.channelsFlow ?: flowOf(emptyList())

    private val guestSubDeltasFlow: Flow<Map<String, Long>> =
        linkedLocalStore?.guestSubDeltasFlow ?: flowOf(emptyMap())

    private val syncedSubCountsFlow: Flow<Map<String, LinkedChannelLocalStore.SyncedSubCountRecord>> =
        if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
            linkedLocalStore?.observeSyncedSubCounts(currentUserId) ?: flowOf(emptyMap())
        } else {
            flowOf(emptyMap())
        }

    private val guestLibraryFlow: Flow<List<UserLibraryEntry>> =
        linkedLocalStore?.guestLibraryFlow ?: flowOf(emptyList())

    private val isLowRamTier: Boolean = appContext?.let {
        com.example.DevicePerformanceTier.isLowRamDevice(it)
    } ?: false

    private val isUltraLowRamTier: Boolean = appContext?.let {
        com.example.DevicePerformanceTier.isUltraLowRamDevice(it)
    } ?: false

    private val publicFeedLimit: Long = com.example.DevicePerformanceTier.firestoreFeedLimitForTier(
        isLowRam = isLowRamTier,
        isUltraLowRam = isUltraLowRamTier,
    )

    private val _videoLoadLimit = MutableStateFlow(
        com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE.toLong()
    )
    val videoLoadLimit: StateFlow<Long> = _videoLoadLimit.asStateFlow()

    private val _isLoadingMoreVideos = MutableStateFlow(false)
    val isLoadingMoreVideos: StateFlow<Boolean> = _isLoadingMoreVideos.asStateFlow()

    private val _hasMoreRemoteVideos = MutableStateFlow(true)

    val canLoadMoreVideos: StateFlow<Boolean> = combine(_videoLoadLimit, _hasMoreRemoteVideos) { limit, hasMore ->
        hasMore && limit < publicFeedLimit
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = true,
    )

    @Volatile
    private var lastBatchAdvanceMs: Long = 0L

    fun loadNextVideoBatch() {
        val current = _videoLoadLimit.value
        if (current >= publicFeedLimit) {
            _isLoadingMoreVideos.value = false
            return
        }
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastBatchAdvanceMs < 250L) return
        lastBatchAdvanceMs = nowMs
        val next = (current + com.example.DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE.toLong())
            .coerceAtMost(publicFeedLimit)
        if (next > current) {
            _isLoadingMoreVideos.value = true
            _hasMoreRemoteVideos.value = true
            _videoLoadLimit.value = next
            val expectedLimit = next
            viewModelScope.launch {
                kotlinx.coroutines.delay(4_500L)
                if (_videoLoadLimit.value == expectedLimit && _isLoadingMoreVideos.value) {
                    _isLoadingMoreVideos.value = false
                }
            }
        }
    }

    val videosState: StateFlow<UiState<List<VideoPost>>> =
        combine(_feedReconnectEpoch, _videoLoadLimit) { _, limit -> limit }
            .flatMapLatest { limit ->
                val publicFlow = repository.observePublicVideos(limitCount = limit)
                    .catch { emit(emptyList()) }
                val mineFlow = if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
                    repository.observeUserVideos(
                        userId = currentUserId,
                        limitCount = minOf(limit + 5L, if (isUltraLowRamTier) 50L else 150L),
                    )
                        .catch { emit(emptyList()) }
                } else {
                    flowOf(emptyList())
                }
                publicFlow.combine(mineFlow) { pub, mine ->
                    _hasMoreRemoteVideos.value = pub.size >= limit && limit < publicFeedLimit
                    _isLoadingMoreVideos.value = false
                    com.example.data.model.deduplicateVideosByCanonicalLink(mine + pub)
                }
            }
            .combine(localVideosFlow) { remoteList, localList ->
                mergeUniqueVideos(remoteList, localList)
            }
            .combine(localRecordedViewsFlow) { list, localFloors ->
                if (localFloors.isEmpty()) {
                    list
                } else {
                    list.map { v ->
                        val floor = localFloors[v.id] ?: 0L
                        if (floor > v.viewsCount) v.copy(viewsCount = floor) else v
                    }
                }
            }
            .combine(_likedCountFloors) { list, likeFloors ->
                if (likeFloors.isEmpty()) {
                    list
                } else {
                    list.map { v ->
                        val floor = likeFloors[v.id] ?: 0L
                        if (floor > v.likesCount) v.copy(likesCount = floor) else v
                    }
                }
            }
            .combine(_dislikedCountFloors) { list, dislikeFloors ->
                if (dislikeFloors.isEmpty()) {
                    list
                } else {
                    list.map { v ->
                        val floor = dislikeFloors[v.id] ?: 0L
                        if (floor > v.dislikesCount) v.copy(dislikesCount = floor) else v
                    }
                }
            }
            .combine(_durationOverrides) { list, durMap ->
                if (durMap.isEmpty()) {
                    list
                } else {
                    list.map { v ->
                        val resolved = durMap[v.id]?.takeIf { it.isNotBlank() }
                        if (resolved != null && resolved != v.durationText) v.copy(durationText = resolved) else v
                    }
                }
            }
            .combine(_titleOverrides) { list, titleMap ->
                if (titleMap.isEmpty()) {
                    list
                } else {
                    list.map { v ->
                        if (YouTubeMetadataFetcher.isGenericPlaceholderTitle(v.title)) {
                            val resolved = titleMap[v.id]
                                ?.takeIf { !YouTubeMetadataFetcher.isGenericPlaceholderTitle(it) }
                                ?: titleMap[v.youtubeVideoId]
                                    ?.takeIf { !YouTubeMetadataFetcher.isGenericPlaceholderTitle(it) }
                            if (resolved != null && resolved != v.title) v.copy(title = resolved) else v
                        } else {
                            v
                        }
                    }
                }
            }
            .combine(_optimisticPublishedVideos) { list, optimistic ->
                val existingKeys = list.asSequence()
                    .map {
                        com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
                            youtubeUrl = it.youtubeUrl,
                            youtubeVideoId = it.youtubeVideoId,
                            fallbackId = it.id,
                        )
                    }
                    .toHashSet()
                val pending = optimistic.filterNot { opt ->
                    com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
                        youtubeUrl = opt.youtubeUrl,
                        youtubeVideoId = opt.youtubeVideoId,
                        fallbackId = opt.id,
                    ) in existingKeys
                }
                val combined = com.example.data.model.deduplicateVideosByCanonicalLink(pending + list)
                latestRawVideosById = combined.associateBy { it.id }
                val pinnedIds = optimistic.asSequence().map { it.id }.toHashSet()
                combined to pinnedIds
            }
            .combine(_optimisticStatAdjustments) { (list, pinnedIds), adjustments ->
                val adjusted = if (adjustments.isEmpty()) {
                    list
                } else {
                    list.map { v ->
                        val viewAdj = adjustments[v.id to VideoStatField.VIEWS]
                        val likeAdj = adjustments[v.id to VideoStatField.LIKES]
                        val dislikeAdj = adjustments[v.id to VideoStatField.DISLIKES]
                        val shareAdj = adjustments[v.id to VideoStatField.SHARES]
                        val commentAdj = adjustments[v.id to VideoStatField.COMMENTS]
                        if (viewAdj != null || likeAdj != null || dislikeAdj != null || shareAdj != null || commentAdj != null) {
                            v.copy(
                                viewsCount = reconcileOptimisticCount(v.viewsCount, viewAdj),
                                likesCount = reconcileOptimisticCount(v.likesCount, likeAdj),
                                dislikesCount = reconcileOptimisticCount(v.dislikesCount, dislikeAdj),
                                sharesCount = reconcileOptimisticCount(v.sharesCount, shareAdj),
                                commentsCount = reconcileOptimisticCount(v.commentsCount, commentAdj),
                            )
                        } else {
                            v
                        }
                    }
                }
                val sorted = sortVideosByViewsAndEngagement(adjusted)
                if (pinnedIds.isEmpty()) {
                    sorted
                } else {
                    val pinned = sorted.filter { it.id in pinnedIds }
                    val rest = sorted.filterNot { it.id in pinnedIds }
                    pinned + rest
                }
            }
            .combine(localProfileOverrideFlow) { list, override ->
                if (override == null) {
                    list
                } else {
                    list.map { v ->
                        val isOwnLocalOrRemote = v.youtubeChannelId.isBlank() &&
                            (v.ownerId == effectiveUserKey || v.channelId == effectiveUserKey)
                        if (isOwnLocalOrRemote) {
                            v.copy(
                                channelName = override.name,
                                channelHandle = override.handle,
                                channelAvatarUrl = if (override.hasCustomAvatar) override.avatarUrl else v.channelAvatarUrl,
                            )
                        } else {
                            v
                        }
                    }
                }
            }
            .combine(userDefaultCreatorAdFlow) { list, defaultAd ->
                if (!defaultAd.isConfigured) {
                    list
                } else {
                    list.map { v ->
                        val isOwn = v.ownerId == effectiveUserKey ||
                            v.channelId == effectiveUserKey ||
                            (effectiveUserKey != LinkedChannelLocalStore.GUEST_OWNER_ID &&
                                (v.ownerId == LinkedChannelLocalStore.GUEST_OWNER_ID || v.channelId == LinkedChannelLocalStore.GUEST_OWNER_ID))
                        if (isOwn && !v.hasCreatorAd()) {
                            v.copy(
                                creatorAdUrl = defaultAd.adUrl,
                                creatorAdTitle = defaultAd.adTitle,
                            )
                        } else {
                            v
                        }
                    }
                }
            }
            .conflate()
            .flowOn(Dispatchers.Default)
            .toUiState("StreamTubeVM", "Failed to load videos feed")

    val channelsState: StateFlow<UiState<List<ChannelProfile>>> =
        _feedReconnectEpoch
            .flatMapLatest {
                repository.observePublicChannels(limitCount = if (isUltraLowRamTier) 35L else 80L)
                    .catch { emit(emptyList()) }
            }
            .combine(localChannelsFlow) { remoteList, localList ->
                remoteList to localList
            }
            .combine(guestSubDeltasFlow) { (remoteList, localList), guestDeltas ->
                val guestOverriddenIds = if (activeFirebaseUser == null) guestDeltas.keys else emptySet()
                mergeUniqueChannels(remoteList, localList, guestOverriddenIds)
            }
            .combine(syncedSubCountsFlow) { list, syncedSubs ->
                if (syncedSubs.isEmpty()) {
                    list
                } else {
                    val existingIds = HashSet<String>(list.size * 2)
                    val updated = list.map { ch ->
                        if (ch.id.isNotBlank()) existingIds += ch.id
                        if (ch.ownerId.isNotBlank()) existingIds += ch.ownerId
                        val rec = syncedSubs[ch.id] ?: syncedSubs[ch.ownerId]
                        if (rec == null) {
                            ch
                        } else if (rec.isSubscribed) {
                            val persistedFloor = maxOf(ch.subscribersCount, rec.subscribersCount)
                            if (persistedFloor != ch.subscribersCount) ch.copy(subscribersCount = persistedFloor) else ch
                        } else {
                            ch
                        }
                    }
                    val missingStubs = syncedSubs.values
                        .asSequence()
                        .filter { it.isSubscribed && it.targetId.isNotBlank() }
                        .distinctBy { it.targetId }
                        .filter { rec ->
                            rec.targetId !in existingIds &&
                                (rec.ownerId.isBlank() || rec.ownerId !in existingIds)
                        }
                        .map { rec ->
                            val safeHandle = "@" + rec.channelName
                                .replace(Regex("[^a-zA-Z0-9_]"), "")
                                .take(24)
                                .ifBlank { "creator" }
                            ChannelProfile(
                                id = rec.targetId,
                                ownerId = rec.ownerId.ifBlank { rec.targetId },
                                name = rec.channelName.ifBlank { "Creator" },
                                handle = safeHandle,
                                avatarUrl = rec.channelAvatarUrl,
                                subscribersCount = rec.subscribersCount.coerceAtLeast(1L),
                                publicChannel = true,
                            )
                        }
                        .toList()
                    if (missingStubs.isEmpty()) updated else updated + missingStubs
                }
            }
            .combine(_optimisticSubDelta) { list, deltas ->
                val base = list.distinctBy { it.id }
                latestRawChannelsById = com.example.data.model.buildChannelLookupMap(base)
                if (deltas.isEmpty()) {
                    base
                } else {
                    base.map { ch ->
                        val d = deltas[ch.id] ?: deltas[ch.ownerId]
                        if (d != null && d.delta != 0L) {
                            val settled = (d.delta > 0L && ch.subscribersCount >= d.expectedCount) ||
                                (d.delta < 0L && ch.subscribersCount <= d.expectedCount)
                            if (settled) ch else ch.copy(subscribersCount = (ch.subscribersCount + d.delta).coerceAtLeast(0L))
                        } else {
                            ch
                        }
                    }
                }
            }
            .combine(_optimisticSubStubs) { list, stubs ->
                if (stubs.isEmpty()) {
                    list
                } else {
                    val existingIds = HashSet<String>(list.size * 2)
                    list.forEach { ch ->
                        if (ch.id.isNotBlank()) existingIds += ch.id
                        if (ch.ownerId.isNotBlank()) existingIds += ch.ownerId
                    }
                    val missingStubs = stubs.values
                        .map { it.first }
                        .distinctBy { it.id.ifBlank { it.ownerId } }
                        .filter { stub -> stub.id !in existingIds && stub.ownerId !in existingIds }
                    if (missingStubs.isEmpty()) list else list + missingStubs
                }
            }
            .combine(localProfileOverrideFlow) { list, override ->
                if (override == null) {
                    list
                } else {
                    var foundOwn = false
                    val mapped = list.map { ch ->
                        val isOwn = ch.youtubeChannelId.isBlank() &&
                            (ch.id == effectiveUserKey || ch.ownerId == effectiveUserKey)
                        if (isOwn) {
                            foundOwn = true
                            ch.copy(
                                name = override.name,
                                handle = override.handle,
                                bio = override.bio,
                                avatarUrl = if (override.hasCustomAvatar) override.avatarUrl else ch.avatarUrl,
                            )
                        } else {
                            ch
                        }
                    }
                    if (foundOwn) {
                        mapped
                    } else {
                        listOf(
                            ChannelProfile(
                                id = effectiveUserKey,
                                ownerId = effectiveUserKey,
                                name = override.name,
                                handle = override.handle,
                                avatarUrl = override.avatarUrl,
                                bio = override.bio,
                                publicChannel = true,
                            ),
                        ) + mapped
                    }
                }
            }
            .flowOn(Dispatchers.Default)
            .toUiState("StreamTubeVM", "Failed to load channels")

    val libraryState: StateFlow<UiState<List<UserLibraryEntry>>> =
        _feedReconnectEpoch
            .flatMapLatest {
                if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
                    val remoteFlow = repository.observeUserLibrary(
                        userId = currentUserId,
                        limitCount = if (isUltraLowRamTier) 70L else 120L,
                    )
                        .catch { emit(emptyList()) }
                    val mirrorFlow = linkedLocalStore?.observeSyncedLibraryMirror(currentUserId)
                        ?: flowOf(emptyMap())
                    remoteFlow.combine(mirrorFlow) { remoteList, mirrorMap ->
                        if (mirrorMap.isEmpty()) {
                            remoteList
                        } else {
                            val suppressedKeys = HashSet<Pair<LibraryEntryType, String>>()
                            mirrorMap.values.forEach { m ->
                                val matchingRemote = remoteList.firstOrNull {
                                    it.parsedType == m.entryType && it.targetId == m.targetId
                                }
                                val remoteMs = matchingRemote?.updatedAt?.toDate()?.time
                                    ?: matchingRemote?.createdAt?.toDate()?.time
                                    ?: 0L
                                if (!m.active && remoteMs <= m.updatedAtMs + 5_000L) {
                                    suppressedKeys += (m.entryType to m.targetId)
                                }
                            }
                            val merged = remoteList.filterNot {
                                (it.parsedType to it.targetId) in suppressedKeys
                            }.toMutableList()
                            mirrorMap.values.forEach { m ->
                                if (m.active && merged.none { it.parsedType == m.entryType && it.targetId == m.targetId }) {
                                    val prefix = when (m.entryType) {
                                        LibraryEntryType.SUBSCRIPTION -> "sub"
                                        LibraryEntryType.LIKED -> "liked"
                                        LibraryEntryType.DISLIKED -> "disliked"
                                        LibraryEntryType.WATCH_LATER -> "watchlater"
                                        LibraryEntryType.SAVED -> "saved"
                                        LibraryEntryType.HISTORY -> "history"
                                        else -> m.entryType.name.lowercase()
                                    }
                                    val ts = Timestamp(java.util.Date(m.updatedAtMs))
                                    merged += UserLibraryEntry(
                                        id = "${prefix}_${m.targetId}",
                                        entryType = m.entryType.name,
                                        targetId = m.targetId,
                                        title = m.title,
                                        subtitle = m.subtitle,
                                        thumbnailUrl = m.thumbnailUrl,
                                        createdAt = ts,
                                        updatedAt = ts,
                                    )
                                }
                            }
                            merged
                        }
                    }
                } else {
                    guestLibraryFlow
                }
            }
            .combine(_optimisticLibraryFlags) { list, overrides ->
                val base = list.distinctBy { it.id }
                val adjusted = if (overrides.isEmpty()) {
                    base
                } else {
                    val filtered = base.filterNot { entry ->
                        overrides[entry.parsedType to entry.targetId]?.active == false
                    }.toMutableList()
                    overrides.forEach { (key, flag) ->
                        val (entryType, targetId) = key
                        if (flag.active && filtered.none { it.parsedType == entryType && it.targetId == targetId }) {
                            val prefix = when (entryType) {
                                LibraryEntryType.SUBSCRIPTION -> "sub"
                                LibraryEntryType.LIKED -> "liked"
                                LibraryEntryType.DISLIKED -> "disliked"
                                LibraryEntryType.WATCH_LATER -> "watchlater"
                                LibraryEntryType.SAVED -> "saved"
                                else -> entryType.name.lowercase()
                            }
                            filtered += UserLibraryEntry(
                                id = "${prefix}_$targetId",
                                entryType = entryType.name,
                                targetId = targetId,
                            )
                        }
                    }
                    filtered
                }
                adjusted.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .flowOn(Dispatchers.Default)
            .toUiState("StreamTubeVM", "Failed to load user library")

    val postsState: StateFlow<UiState<List<CommunityPost>>> =
        _feedReconnectEpoch
            .flatMapLatest { repository.observePublicPosts() }
            .map { list ->
                list.distinctBy { it.id }
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .flowOn(Dispatchers.Default)
            .toUiState("StreamTubeVM", "Failed to load community posts")


    val activeCommentsState: StateFlow<UiState<List<VideoComment>>> =
        _activeCommentsVideoId
            .flatMapLatest { videoId ->
                if (videoId.isNullOrBlank()) {
                    flowOf(emptyList())
                } else {
                    repository.observeVideoComments(videoId)
                        .map { list ->
                            list.distinctBy { it.id }
                                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                        }
                        .flowOn(Dispatchers.Default)
                }
            }
            .toUiState("StreamTubeVM", "Failed to load video comments")

    init {
        if (appContext != null) {
            viewModelScope.launch(Dispatchers.IO) {
                DeviceIdProvider.warmCache(appContext)
                deviceId
            }
        }
        if (firebaseUser != null) {
            viewModelScope.launch {
                repository.ensureUserAndChannelInitialized(firebaseUser)
                    .onSuccess { profileInitialized = true }
                    .onFailure { e ->
                        if (isOnline()) {
                            _snackbarEvents.tryEmit(e.localizedMessage ?: "Profile setup failed")
                        }
                    }
                if (userPrefs?.getBoolean("reset_owned_yt_views_v1", false) != true) {
                    repository.resetOwnedExternalYouTubeViews()
                        .onSuccess {
                            userPrefs?.edit()?.putBoolean("reset_owned_yt_views_v1", true)?.apply()
                        }
                }
            }
        }
        viewModelScope.launch {
            if (isOnlineFlow.value) {
                kotlinx.coroutines.delay(900L)
                syncAllLinkedYouTubeChannels(force = false)
            }
            var wasOnline = isOnlineFlow.value
            isOnlineFlow.collect { onlineNow ->
                if (onlineNow && !wasOnline) {
                    AdPreloadManager.refreshIfNeeded(isOnline = true)
                    repository.enableNetworkSync()
                    if (!profileInitialized && activeFirebaseUser != null) {
                        repository.ensureUserAndChannelInitialized(activeFirebaseUser)
                            .onSuccess { profileInitialized = true }
                    }
                    syncAllLinkedYouTubeChannels(force = false)
                    if (videosState.value is UiState.Error ||
                        channelsState.value is UiState.Error ||
                        libraryState.value is UiState.Error
                    ) {
                        _feedReconnectEpoch.value += 1
                    }
                }
                wasOnline = onlineNow
            }
        }
    }

    private fun mergeUniqueVideos(remote: List<VideoPost>, local: List<VideoPost>): List<VideoPost> {
        val byKey = LinkedHashMap<String, VideoPost>()
        fun keyFor(v: VideoPost): String =
            com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
                youtubeUrl = v.youtubeUrl,
                youtubeVideoId = v.youtubeVideoId,
                fallbackId = v.id,
            )
        for (v in local) {
            if (v.id.isNotBlank()) byKey[keyFor(v)] = v
        }
        for (v in remote) {
            if (v.id.isBlank()) continue
            val k = keyFor(v)
            val prev = byKey[k]
            byKey[k] = if (prev == null) {
                v
            } else {
                val preservedTitle = when {
                    !YouTubeMetadataFetcher.isGenericPlaceholderTitle(v.title) -> v.title
                    !YouTubeMetadataFetcher.isGenericPlaceholderTitle(prev.title) -> prev.title
                    else -> v.title.ifBlank { prev.title }
                }
                v.copy(
                    title = preservedTitle,
                    viewsCount = maxOf(v.viewsCount, prev.viewsCount),
                    likesCount = maxOf(v.likesCount, prev.likesCount),
                    dislikesCount = maxOf(v.dislikesCount, prev.dislikesCount),
                    sharesCount = maxOf(v.sharesCount, prev.sharesCount),
                    commentsCount = maxOf(v.commentsCount, prev.commentsCount),
                    durationText = v.durationText.ifBlank { prev.durationText },
                    creatorAdUrl = v.creatorAdUrl.ifBlank { prev.creatorAdUrl },
                    creatorAdTitle = v.creatorAdTitle.ifBlank { prev.creatorAdTitle },
                    description = v.description.ifBlank { prev.description },
                )
            }
        }
        return byKey.values.toList()
    }

    private fun mergeUniqueChannels(
        remote: List<ChannelProfile>,
        local: List<ChannelProfile>,
        guestOverriddenIds: Set<String> = emptySet(),
    ): List<ChannelProfile> {
        val byKey = LinkedHashMap<String, ChannelProfile>()
        fun keyFor(c: ChannelProfile): String =
            if (c.youtubeChannelId.isNotBlank()) "ytch_${c.youtubeChannelId}" else c.id
        for (c in local) {
            if (c.id.isNotBlank()) byKey[keyFor(c)] = c
        }
        for (c in remote) {
            if (c.id.isBlank()) continue
            val k = keyFor(c)
            val prev = byKey[k]
            byKey[k] = if (prev == null) {
                c
            } else {
                val useLocalSubs = c.id in guestOverriddenIds ||
                    prev.id in guestOverriddenIds ||
                    (c.ownerId.isNotBlank() && c.ownerId in guestOverriddenIds)
                c.copy(
                    subscribersCount = if (useLocalSubs) {
                        prev.subscribersCount
                    } else {
                        maxOf(c.subscribersCount, prev.subscribersCount)
                    },
                    videosCount = maxOf(c.videosCount, prev.videosCount),
                    youtubeChannelUrl = c.youtubeChannelUrl.ifBlank { prev.youtubeChannelUrl },
                    youtubeChannelId = c.youtubeChannelId.ifBlank { prev.youtubeChannelId },
                    lastSyncedAtMs = maxOf(c.lastSyncedAtMs, prev.lastSyncedAtMs),
                    avatarUrl = c.avatarUrl.ifBlank { prev.avatarUrl },
                )
            }
        }
        return byKey.values.toList()
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
        if (!category.equals("All", ignoreCase = true) && _videoLoadLimit.value < 15L) {
            loadNextVideoBatch()
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        val trimmed = query.trim()
        if (trimmed.length >= 3) {
            _recentSearchTerms.update { current ->
                val head = current.firstOrNull()
                val next = if (head != null && trimmed.startsWith(head, ignoreCase = true)) {
                    listOf(trimmed) + current.drop(1).filterNot { it.equals(trimmed, ignoreCase = true) }
                } else if (head != null && head.startsWith(trimmed, ignoreCase = true)) {
                    current
                } else {
                    listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) }
                }
                next.take(12)
            }
        }
    }

    fun recordSearchTerm(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        _recentSearchTerms.update { current ->
            (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) }).take(12)
        }
    }

    private fun pushRecentInterestVideo(video: VideoPost) {
        if (video.id.isBlank()) return
        _recentInterestVideos.update { current ->
            (listOf(video) + current.filterNot { it.id == video.id }).take(20)
        }
    }

    fun openVideo(video: VideoPost) {
        pushRecentInterestVideo(video)
        if (_isCheckingChannels.value) {
            tvHealthProbeJob?.cancel()
            _isCheckingChannels.value = false
        }
        if (activeSessionIds.size > 120) {
            activeSessionIds.clear()
            recordedWatchTiers.clear()
        }
        if (_activeVideoId.value != video.id || !activeSessionIds.containsKey(video.id)) {
            recordedWatchTiers.remove(video.id)
            activeSessionIds[video.id] = "s_${System.currentTimeMillis()}_${optimisticTokenGen.incrementAndGet()}"
        }
        _activeVideoId.value = video.id
        _activeCommentsVideoId.value = video.id
        backfillMissingTitleIfNeeded(video)
        if (activeFirebaseUser == null) {
            linkedLocalStore?.recordGuestWatchHistory(video)
        } else {
            if (currentUserId.isNotBlank()) {
                linkedLocalStore?.recordSyncedLibraryMirror(
                    uid = currentUserId,
                    entryType = LibraryEntryType.HISTORY,
                    targetId = video.id,
                    active = true,
                    title = video.title,
                    subtitle = video.channelName,
                    thumbnailUrl = video.thumbnailUrl,
                )
            }
            viewModelScope.launch {
                repository.recordWatchHistory(video)
            }
        }
    }

    fun onShortFocused(shortVideo: VideoPost) {
        if (activeSessionIds.size > 120) {
            activeSessionIds.clear()
            recordedWatchTiers.clear()
        }
        if (_activeCommentsVideoId.value != shortVideo.id || !activeSessionIds.containsKey(shortVideo.id)) {
            recordedWatchTiers.remove(shortVideo.id)
            activeSessionIds[shortVideo.id] = "s_${System.currentTimeMillis()}_${optimisticTokenGen.incrementAndGet()}"
        }
        _activeCommentsVideoId.value = shortVideo.id
    }

    @Suppress("UNUSED_PARAMETER")
    fun syncYouTubeVideoViews(video: VideoPost, force: Boolean = false) = Unit

    fun reportShortWatchView(shortVideo: VideoPost) {
        pushRecentInterestVideo(shortVideo)
        if (shortVideo.id.isNotBlank()) {
            if (activeFirebaseUser == null) {
                linkedLocalStore?.recordGuestWatchHistory(shortVideo)
            } else if (currentUserId.isNotBlank()) {
                linkedLocalStore?.recordSyncedLibraryMirror(
                    uid = currentUserId,
                    entryType = LibraryEntryType.HISTORY,
                    targetId = shortVideo.id,
                    active = true,
                    title = shortVideo.title,
                    subtitle = shortVideo.channelName,
                    thumbnailUrl = shortVideo.thumbnailUrl,
                )
                viewModelScope.launch {
                    repository.recordWatchHistory(shortVideo)
                }
            }
        }
        reportWatchTier(shortVideo, WatchTier.SHORT, watchedPercent = 100)
    }

    fun reportVideoWatchProgress(
        video: VideoPost,
        tier: WatchTier,
        watchedPercent: Int,
    ) {
        reportWatchTier(video, tier, watchedPercent)
    }

    private fun reportWatchTier(
        video: VideoPost,
        tier: WatchTier,
        watchedPercent: Int,
    ) {
        if (video.id.isBlank()) return

        val inMemoryTier = recordedWatchTiers[video.id]
        if (inMemoryTier == WatchTier.FULL || inMemoryTier == WatchTier.SHORT) return
        if (inMemoryTier == WatchTier.HALF && tier != WatchTier.FULL) return

        val isFirstInMemory = (inMemoryTier == null)
        recordedWatchTiers[video.id] = tier
        val sessionId = activeSessionIds.getOrPut(video.id) {
            "s_${System.currentTimeMillis()}_${optimisticTokenGen.incrementAndGet()}"
        }
        val token = optimisticTokenGen.incrementAndGet()
        viewModelScope.launch(Dispatchers.IO) {
            val devId = deviceId
                .ifBlank { appContext?.let { DeviceIdProvider.getDeviceId(it) }.orEmpty() }
                .ifBlank { "dev_${currentUserId.take(24)}" }

            val shouldShowOptimisticView = isFirstInMemory
            val rawViews = latestRawVideosById[video.id]?.viewsCount ?: video.viewsCount
            val expectedViews = rawViews + 1L
            if (shouldShowOptimisticView) {
                _optimisticStatAdjustments.update { map ->
                    map + ((video.id to VideoStatField.VIEWS) to StatAdjustment(
                        delta = 1L,
                        expectedValue = expectedViews,
                        token = token,
                    ))
                }
            }

            if (activeFirebaseUser == null) {
                val ok = linkedLocalStore?.recordGuestView(
                    videoId = video.id,
                    earnPkr = 0.0,
                    incrementGlobalWatched = false,
                    baseViewsCount = rawViews,
                ) ?: true
                kotlinx.coroutines.delay(if (ok) 600L else 0L)
                _optimisticStatAdjustments.update { map ->
                    val key = video.id to VideoStatField.VIEWS
                    if (map[key]?.token == token) map - key else map
                }
                return@launch
            }

            repository.recordMonetizedView(
                video = video,
                deviceId = devId,
                watchTier = tier,
                watchedPercent = watchedPercent,
                sessionId = sessionId,
            ).onSuccess { recordedOrUpgraded ->
                if (isFirstInMemory) {
                    linkedLocalStore?.incrementWatchedVideosCount()
                }
                if (shouldShowOptimisticView) {
                    if (!recordedOrUpgraded) {
                        _optimisticStatAdjustments.update { map ->
                            val key = video.id to VideoStatField.VIEWS
                            if (map[key]?.token == token) map - key else map
                        }
                    } else {
                        kotlinx.coroutines.delay(OPTIMISTIC_RETENTION_MS)
                        val latestRaw = latestRawVideosById[video.id]?.viewsCount ?: 0L
                        if (latestRaw < expectedViews) {
                            linkedLocalStore?.recordLocalViewFloor(video.id, expectedViews)
                        }
                        _optimisticStatAdjustments.update { map ->
                            val key = video.id to VideoStatField.VIEWS
                            if (map[key]?.token == token) map - key else map
                        }
                    }
                }
            }.onFailure { err ->
                Log.w("StreamTubeVM", "recordMonetizedView fallback for ${video.id}", err)
                linkedLocalStore?.recordGuestView(
                    videoId = video.id,
                    earnPkr = 0.0,
                    incrementGlobalWatched = isFirstInMemory,
                    baseViewsCount = rawViews,
                )
                if (shouldShowOptimisticView) {
                    kotlinx.coroutines.delay(600L)
                    _optimisticStatAdjustments.update { map ->
                        val key = video.id to VideoStatField.VIEWS
                        if (map[key]?.token == token) map - key else map
                    }
                }
            }
        }
    }

    fun selectCommentsTarget(videoId: String) {
        _activeCommentsVideoId.value = videoId
    }

    fun closeVideo() {
        _activeVideoId.value?.let { id ->
            recordedWatchTiers.remove(id)
            activeSessionIds.remove(id)
        }
        _activeVideoId.value = null
    }

    fun setActiveChannel(channelId: String?) {
        _activeChannelId.value = channelId
    }

    fun reportResolvedVideoDuration(videoId: String, durationSeconds: Double) {
        if (videoId.isBlank() || durationSeconds < 1.0) return
        val secs = kotlin.math.round(durationSeconds).toLong().coerceAtLeast(1L)
        val hours = secs / 3600L
        val mins = (secs % 3600L) / 60L
        val remSecs = secs % 60L
        val formatted = if (hours > 0L) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, mins, remSecs)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", mins, remSecs)
        }
        val existing = latestRawVideosById[videoId]?.durationText
        if (existing == formatted) return
        _durationOverrides.update { cur ->
            val next = LinkedHashMap<String, String>(minOf(cur.size + 1, 500))
            next.putAll(cur)
            next[videoId] = formatted
            if (next.size > 500) {
                next.keys.take(next.size - 500).forEach { next.remove(it) }
            }
            next
        }
        linkedLocalStore?.updateVideoDuration(videoId, formatted)
        val ownerId = latestRawVideosById[videoId]?.ownerId
        if (activeFirebaseUser != null && ownerId == currentUserId) {
            viewModelScope.launch(Dispatchers.IO) {
                repository.updateVideoDuration(videoId, formatted)
            }
        }
    }

    private var durationBackfillJob: Job? = null

    fun backfillMissingDurationsStaggered(videos: List<VideoPost>) {
        if (!isOnline()) return
        val candidates = videos
            .asSequence()
            .filter { it.id.isNotBlank() && it.parsedType != VideoType.LIVE && it.durationText.isBlank() }
            .take(4)
            .toList()
        if (candidates.isEmpty()) return
        if (durationBackfillJob?.isActive == true) return
        durationBackfillJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            kotlinx.coroutines.delay(1_600L)
            for (video in candidates) {
                if (!isOnline()) break
                val shouldAttempt = synchronized(durationBackfillAttemptedIds) {
                    if (durationBackfillAttemptedIds.size >= 500) {
                        durationBackfillAttemptedIds.clear()
                    }
                    durationBackfillAttemptedIds.add(video.id)
                }
                if (!shouldAttempt) continue
                val fetched = runCatching {
                    YouTubeMetadataFetcher.fetchExactDurationText(video.youtubeUrl, video.parsedType)
                }.getOrNull()?.takeIf { it.isNotBlank() }
                if (fetched != null) {
                    applyResolvedDuration(video, fetched)
                }
                kotlinx.coroutines.delay(300L)
            }
        }
    }

    private suspend fun applyResolvedDuration(video: VideoPost, fetched: String) {
        _durationOverrides.update { cur ->
            val next = LinkedHashMap<String, String>(minOf(cur.size + 1, 500))
            next.putAll(cur)
            next[video.id] = fetched
            if (next.size > 500) {
                next.keys.take(next.size - 500).forEach { next.remove(it) }
            }
            next
        }
        linkedLocalStore?.updateVideoDuration(video.id, fetched)
        if (activeFirebaseUser != null && video.ownerId == currentUserId) {
            repository.updateVideoDuration(video.id, fetched)
        }
    }

    fun backfillMissingDurationIfNeeded(video: VideoPost) {
        if (video.id.isBlank() || video.parsedType == VideoType.LIVE || video.durationText.isNotBlank()) return
        if (!isOnline()) return
        synchronized(durationBackfillAttemptedIds) {
            if (durationBackfillAttemptedIds.size >= 500) {
                durationBackfillAttemptedIds.clear()
            }
            if (!durationBackfillAttemptedIds.add(video.id)) return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val fetched = YouTubeMetadataFetcher.fetchExactDurationText(video.youtubeUrl, video.parsedType)
                ?.takeIf { it.isNotBlank() }
                ?: return@launch
            applyResolvedDuration(video, fetched)
        }
    }

    private var titleBackfillJob: Job? = null

    fun reportResolvedVideoTitle(videoId: String, youtubeUrl: String, title: String) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank() || YouTubeMetadataFetcher.isGenericPlaceholderTitle(cleanTitle)) return
        val ytId = YouTubeLinkParser.parse(youtubeUrl)?.videoId.orEmpty()
        val cacheTarget = youtubeUrl.ifBlank { ytId }
        if (cacheTarget.isNotBlank()) {
            YouTubeMetadataFetcher.cacheResolvedTitle(cacheTarget, cleanTitle)
        }
        _titleOverrides.update { cur ->
            val next = LinkedHashMap<String, String>(minOf(cur.size + 2, 600))
            next.putAll(cur)
            if (videoId.isNotBlank()) next[videoId] = cleanTitle
            if (ytId.isNotBlank()) next[ytId] = cleanTitle
            if (next.size > 600) {
                next.keys.take(next.size - 600).forEach { next.remove(it) }
            }
            next
        }
        if (videoId.isNotBlank()) {
            linkedLocalStore?.updateVideoTitle(videoId, cleanTitle)
        }
    }

    fun backfillMissingTitlesStaggered(videos: List<VideoPost>) {
        if (!isOnline()) return
        val candidates = videos
            .asSequence()
            .filter {
                it.id.isNotBlank() &&
                    YouTubeMetadataFetcher.isGenericPlaceholderTitle(it.title) &&
                    (YouTubeLinkParser.parse(it.youtubeUrl) != null || it.youtubeVideoId.length == 11)
            }
            .take(6)
            .toList()
        if (candidates.isEmpty()) return
        if (titleBackfillJob?.isActive == true) return
        titleBackfillJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            kotlinx.coroutines.delay(450L)
            for (video in candidates) {
                if (!isOnline()) break
                val lookupKey = video.youtubeUrl.ifBlank { video.youtubeVideoId }
                val cached = YouTubeMetadataFetcher.getCachedTitle(lookupKey)
                if (cached != null) {
                    applyResolvedTitle(video, cached)
                    continue
                }
                val attemptKey = video.youtubeVideoId.ifBlank { video.id }
                val shouldAttempt = synchronized(titleBackfillAttemptedIds) {
                    if (titleBackfillAttemptedIds.size >= 600) {
                        titleBackfillAttemptedIds.clear()
                    }
                    titleBackfillAttemptedIds.add(attemptKey)
                }
                if (!shouldAttempt) continue
                val fetched = runCatching {
                    YouTubeMetadataFetcher.fetchRealTitle(lookupKey, video.parsedType)
                }.getOrNull()?.takeIf { !YouTubeMetadataFetcher.isGenericPlaceholderTitle(it) }
                if (fetched != null) {
                    applyResolvedTitle(video, fetched)
                }
                kotlinx.coroutines.delay(250L)
            }
        }
    }

    private suspend fun applyResolvedTitle(video: VideoPost, resolvedTitle: String) {
        val cleanTitle = resolvedTitle.trim()
        if (YouTubeMetadataFetcher.isGenericPlaceholderTitle(cleanTitle)) return
        val cacheTarget = video.youtubeUrl.ifBlank { video.youtubeVideoId }
        if (cacheTarget.isNotBlank()) {
            YouTubeMetadataFetcher.cacheResolvedTitle(cacheTarget, cleanTitle)
        }
        _titleOverrides.update { cur ->
            val next = LinkedHashMap<String, String>(minOf(cur.size + 2, 600))
            next.putAll(cur)
            if (video.id.isNotBlank()) next[video.id] = cleanTitle
            if (video.youtubeVideoId.isNotBlank()) next[video.youtubeVideoId] = cleanTitle
            if (next.size > 600) {
                next.keys.take(next.size - 600).forEach { next.remove(it) }
            }
            next
        }
        linkedLocalStore?.updateVideoTitle(video.id, cleanTitle)
    }

    fun backfillMissingTitleIfNeeded(video: VideoPost) {
        if (video.id.isBlank() || !YouTubeMetadataFetcher.isGenericPlaceholderTitle(video.title)) return
        val lookupKey = video.youtubeUrl.ifBlank { video.youtubeVideoId }
        if (lookupKey.isBlank()) return
        val cached = YouTubeMetadataFetcher.getCachedTitle(lookupKey)
        if (cached != null) {
            viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
                applyResolvedTitle(video, cached)
            }
            return
        }
        if (!isOnline()) return
        if (YouTubeLinkParser.parse(video.youtubeUrl) == null && video.youtubeVideoId.length != 11) return
        val attemptKey = video.youtubeVideoId.ifBlank { video.id }
        synchronized(titleBackfillAttemptedIds) {
            if (titleBackfillAttemptedIds.size >= 600) {
                titleBackfillAttemptedIds.clear()
            }
            if (!titleBackfillAttemptedIds.add(attemptKey)) return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val fetched = runCatching {
                YouTubeMetadataFetcher.fetchRealTitle(lookupKey, video.parsedType)
            }.getOrNull()?.takeIf { !YouTubeMetadataFetcher.isGenericPlaceholderTitle(it) }
                ?: return@launch
            applyResolvedTitle(video, fetched)
        }
    }

    fun publishVideo(
        youtubeUrl: String,
        title: String,
        description: String,
        category: String,
        durationText: String,
        videoType: VideoType,
        thumbnailUrl: String = "",
        creatorAdUrl: String = "",
        creatorAdTitle: String = "",
        onPublished: (String) -> Unit,
    ) {
        if (_isPublishing.value) return
        _publishError.value = null
        val profile = (userProfileState.value as? UiState.Success)?.data
        val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
        val myChannel = channels.firstOrNull { it.ownerId == currentUserId }

        viewModelScope.launch {
            _isPublishing.value = true
            try {
                val cleanedInput = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(youtubeUrl)
                var parsed = YouTubeLinkParser.parse(cleanedInput)
                var resolvedPairMeta: com.example.data.network.YouTubeVideoMetadata? = null

                if (parsed == null && YouTubeLinkParser.looksLikeYouTubeUrl(cleanedInput)) {
                    val resolved = withTimeoutOrNull(4500L) {
                        YouTubeMetadataFetcher.resolveYouTubeLink(cleanedInput, videoType)
                    }
                    if (resolved != null) {
                        parsed = resolved.first
                        resolvedPairMeta = resolved.second
                    }
                }

                val isValidSocialOrBlog = com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl(cleanedInput)
                if (parsed == null && !isValidSocialOrBlog) {
                    val msg = "Please paste a valid YouTube, video, or blog link."
                    _publishError.value = msg
                    _snackbarEvents.tryEmit(msg)
                    return@launch
                }

                val cachedMeta = parsed?.let { YouTubeMetadataFetcher.getCachedVideoMetadata(it.videoId) }
                val needsMetadata = title.isBlank() || durationText.isBlank() || cachedMeta == null
                val fetchedMeta = resolvedPairMeta ?: if (needsMetadata) {
                    withTimeoutOrNull(5000L) {
                        if (parsed != null) {
                            YouTubeMetadataFetcher.fetch(parsed.canonicalUrl, videoType)
                        } else {
                            YouTubeMetadataFetcher.fetchDownloadMetadata(cleanedInput, videoType)
                        }
                    } ?: cachedMeta
                } else {
                    cachedMeta
                }

                val effectiveUrl = fetchedMeta?.resolvedCanonicalUrl?.takeIf { it.isNotBlank() }
                    ?: parsed?.canonicalUrl
                    ?: cleanedInput
                val effectiveThumb = thumbnailUrl.trim().takeIf { it.startsWith("http") }
                    ?: fetchedMeta?.thumbnailUrl?.takeIf { it.startsWith("http") }
                    ?: parsed?.thumbnailUrl
                    ?: com.example.data.model.SocialMediaLinkHelper.fallbackThumbnailUrl(effectiveUrl)

                val platformLabel = parsed?.let { "YouTube" }
                    ?: com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(effectiveUrl)
                val safeMediaId = parsed?.videoId
                    ?: com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId(effectiveUrl)

                val defaultLabel = when {
                    parsed == null -> "$platformLabel Video"
                    videoType == VideoType.SHORT -> "YouTube Short"
                    videoType == VideoType.LIVE -> "YouTube Live"
                    else -> "YouTube Video"
                }

                val resolvedTitle = title.trim().ifBlank {
                    fetchedMeta?.title ?: "$defaultLabel ($safeMediaId)"
                }
                val resolvedDuration = durationText.trim().ifBlank {
                    fetchedMeta?.durationText.orEmpty().ifBlank {
                        if (videoType == VideoType.LIVE) "LIVE" else ""
                    }
                }
                val savedDefaultAd = userDefaultCreatorAdFlow.value
                val explicitAdCandidate = com.example.data.model.SocialMediaLinkHelper
                    .extractOrCleanUrl(creatorAdUrl.trim())
                    .take(300)
                val cleanCreatorAdUrl = when {
                    com.example.ads.AdScheduleController.isSafeWebNavigationUrl(explicitAdCandidate) -> explicitAdCandidate
                    creatorAdUrl.isBlank() && savedDefaultAd.isConfigured -> savedDefaultAd.adUrl
                    else -> ""
                }
                val cleanCreatorAdTitle = when {
                    cleanCreatorAdUrl.isBlank() -> ""
                    com.example.ads.AdScheduleController.isSafeWebNavigationUrl(explicitAdCandidate) ->
                        creatorAdTitle.trim().take(80)
                    else -> savedDefaultAd.adTitle
                }
                val resolvedCategory = category.trim().ifBlank {
                    fetchedMeta?.category ?: when {
                        parsed == null -> "General"
                        videoType == VideoType.LIVE -> "Live"
                        videoType == VideoType.SHORT -> "Mixes"
                        else -> "Music"
                    }
                }
                val resolvedDescription = description.trim().ifBlank {
                    fetchedMeta?.keywords.orEmpty()
                }

                val resolvedCanonicalKey = com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
                    youtubeUrl = effectiveUrl,
                    youtubeVideoId = safeMediaId,
                )
                val existingDuplicate = (
                    _optimisticPublishedVideos.value +
                        (videosState.value as? UiState.Success)?.data.orEmpty() +
                        latestRawVideosById.values
                    ).firstOrNull { existing ->
                    com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
                        youtubeUrl = existing.youtubeUrl,
                        youtubeVideoId = existing.youtubeVideoId,
                        fallbackId = existing.id,
                    ) == resolvedCanonicalKey
                }
                if (existingDuplicate != null) {
                    val dupMsg = "This link is already added! Only 1 link per video is allowed."
                    _publishError.value = dupMsg
                    _snackbarEvents.tryEmit(dupMsg)
                    onPublished(existingDuplicate.id)
                    return@launch
                }

                val unifiedVideoId = com.example.data.model.SocialMediaLinkHelper.canonicalVideoDocId(
                    youtubeUrl = effectiveUrl,
                    mediaId = safeMediaId,
                )
                val isGuest = activeFirebaseUser == null
                val ownerKey = if (isGuest) LinkedChannelLocalStore.GUEST_OWNER_ID else currentUserId
                val nowTs = Timestamp.now()
                val localPost = VideoPost(
                    id = unifiedVideoId,
                    ownerId = ownerKey,
                    channelId = ownerKey,
                    channelName = (myChannel?.name ?: profile?.displayName ?: "SnackLink Creator")
                        .trim().take(80).ifBlank { "Creator" },
                    channelHandle = (myChannel?.handle ?: profile?.handle ?: "@creator")
                        .trim().let { if (it.length < 2) "@creator" else it.take(40) },
                    channelAvatarUrl = (myChannel?.avatarUrl ?: profile?.photoUrl.orEmpty()).trim().take(500),
                    youtubeUrl = effectiveUrl,
                    youtubeVideoId = safeMediaId,
                    thumbnailUrl = effectiveThumb,
                    title = resolvedTitle,
                    description = resolvedDescription,
                    category = resolvedCategory,
                    durationText = resolvedDuration,
                    creatorAdUrl = cleanCreatorAdUrl,
                    creatorAdTitle = cleanCreatorAdTitle,
                    videoType = videoType.name,
                    visibility = "public",
                    viewsCount = 0L,
                    createdAt = nowTs,
                    updatedAt = nowTs,
                )

                // Always persist locally immediately so published links never disappear offline or at scale
                linkedLocalStore?.saveGuestVideo(localPost)
                _optimisticPublishedVideos.value = com.example.data.model.deduplicateVideosByCanonicalLink(
                    listOf(localPost) + _optimisticPublishedVideos.value
                ).take(50)

                if (isGuest) {
                    _publishError.value = null
                    _snackbarEvents.tryEmit("Published publicly to SnackLink!")
                    onPublished(localPost.id)
                    return@launch
                }

                repository.publishYouTubeVideo(
                    channel = myChannel,
                    userProfile = profile,
                    youtubeUrlInput = effectiveUrl,
                    titleInput = resolvedTitle,
                    descriptionInput = resolvedDescription,
                    categoryInput = resolvedCategory,
                    durationInput = resolvedDuration,
                    videoType = videoType,
                    thumbnailUrlOverride = effectiveThumb,
                    forcedVideoId = unifiedVideoId,
                    creatorAdUrl = cleanCreatorAdUrl,
                    creatorAdTitle = cleanCreatorAdTitle,
                ).onSuccess { publishedPost ->
                    _optimisticPublishedVideos.value = com.example.data.model.deduplicateVideosByCanonicalLink(
                        listOf(publishedPost) + _optimisticPublishedVideos.value
                    ).take(50)
                    _publishError.value = null
                    _snackbarEvents.tryEmit("Published permanently to your profile!")
                    onPublished(publishedPost.id)
                }.onFailure { _ ->
                    // Local copy is already saved & live; navigate smoothly without blocking user
                    _publishError.value = null
                    _snackbarEvents.tryEmit("Published to SnackLink (syncing to cloud)")
                    onPublished(localPost.id)
                }
            } finally {
                _isPublishing.value = false
            }
        }
    }

    fun linkAndSyncYouTubeChannel(
        channelUrlOrHandle: String,
        creatorAdUrl: String = "",
        creatorAdTitle: String = "",
        onLinked: (ChannelProfile, Int) -> Unit,
    ) {
        if (_isPublishing.value) return
        _publishError.value = null
        viewModelScope.launch {
            _isPublishing.value = true
            _isSyncingChannel.value = true
            try {
                val parsed = YouTubeLinkParser.parseChannel(channelUrlOrHandle)
                if (parsed == null) {
                    val msg = "Please paste a valid YouTube channel link (e.g. youtube.com/@channel)."
                    _publishError.value = msg
                    _snackbarEvents.tryEmit(msg)
                    return@launch
                }
                val savedDefaultAd = userDefaultCreatorAdFlow.value
                val rawAdUrl = creatorAdUrl.trim()
                val explicitCleanedAdUrl = if (rawAdUrl.isBlank()) {
                    ""
                } else {
                    com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(rawAdUrl).take(300)
                }
                if (rawAdUrl.isNotBlank() && !com.example.ads.AdScheduleController.isSafeWebNavigationUrl(explicitCleanedAdUrl)) {
                    val msg = "Please enter a valid http/https sponsor or Adsterra link (or leave it empty)."
                    _publishError.value = msg
                    _snackbarEvents.tryEmit(msg)
                    return@launch
                }
                val cleanedAdUrl = if (explicitCleanedAdUrl.isNotBlank()) {
                    explicitCleanedAdUrl
                } else if (savedDefaultAd.isConfigured) {
                    savedDefaultAd.adUrl
                } else {
                    ""
                }
                val cleanAdTitle = when {
                    cleanedAdUrl.isBlank() -> ""
                    explicitCleanedAdUrl.isNotBlank() -> creatorAdTitle.trim().take(80)
                    else -> savedDefaultAd.adTitle
                }

                val syncResult = withTimeoutOrNull(14_000L) {
                    YouTubeMetadataFetcher.fetchChannelAndVideos(parsed.canonicalUrl)
                }
                if (syncResult == null || syncResult.channelId.isBlank()) {
                    val msg = "Could not load channel details. Check internet & channel link."
                    _publishError.value = msg
                    _snackbarEvents.tryEmit(msg)
                    return@launch
                }

                val localPair = linkedLocalStore?.upsertLinkedYouTubeChannel(
                    syncResult = syncResult,
                    ownerId = effectiveUserKey,
                    defaultCreatorAdUrl = cleanedAdUrl,
                    defaultCreatorAdTitle = cleanAdTitle,
                )
                var finalChannel = localPair?.first
                var finalVideos = localPair?.second.orEmpty()

                if (activeFirebaseUser != null) {
                    repository.upsertLinkedYouTubeChannelAndVideos(
                        syncResult = syncResult,
                        defaultCreatorAdUrl = cleanedAdUrl,
                        defaultCreatorAdTitle = cleanAdTitle,
                    ).onSuccess { remotePair ->
                        finalChannel = remotePair.first
                        finalVideos = remotePair.second
                    }
                }

                val resolvedChannel = finalChannel ?: ChannelProfile(
                    id = "ytch_${syncResult.channelId}",
                    ownerId = effectiveUserKey,
                    name = syncResult.name,
                    handle = syncResult.handle,
                    avatarUrl = syncResult.avatarUrl,
                    bio = syncResult.bio,
                    subscribersCount = syncResult.subscribersCount,
                    videosCount = finalVideos.size.toLong(),
                    publicChannel = true,
                    youtubeChannelUrl = syncResult.canonicalChannelUrl,
                    youtubeChannelId = syncResult.channelId,
                    defaultCreatorAdUrl = cleanedAdUrl,
                    defaultCreatorAdTitle = cleanAdTitle,
                    lastSyncedAtMs = System.currentTimeMillis(),
                )
                if (finalVideos.isNotEmpty()) {
                    _optimisticPublishedVideos.update { cur ->
                        com.example.data.model.deduplicateVideosByCanonicalLink(finalVideos + cur).take(50)
                    }
                }
                _publishError.value = null
                val adSuffix = if (resolvedChannel.defaultCreatorAdUrl.isNotBlank()) " • Ad link paired" else ""
                _snackbarEvents.tryEmit(
                    "Linked ${resolvedChannel.name} • ${finalVideos.size} videos synced$adSuffix"
                )
                onLinked(resolvedChannel, finalVideos.size)
            } finally {
                _isSyncingChannel.value = false
                _isPublishing.value = false
            }
        }
    }

    fun syncAllLinkedYouTubeChannels(
        force: Boolean = false,
        specificChannelId: String? = null,
    ) {
        if (!isOnline()) return
        if (!_isSyncingChannel.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val now = System.currentTimeMillis()
                val candidates = buildList {
                    addAll(latestRawChannelsById.values)
                    addAll(linkedLocalStore?.channelsFlow?.value.orEmpty())
                }
                    .filter { it.youtubeChannelId.isNotBlank() || it.youtubeChannelUrl.isNotBlank() }
                    .filter { ch ->
                        specificChannelId == null ||
                            ch.id == specificChannelId ||
                            ch.youtubeChannelId == specificChannelId
                    }
                    .distinctBy { it.youtubeChannelId.ifBlank { it.id } }

                for (ch in candidates) {
                    if (!force && ch.lastSyncedAtMs > 0L && (now - ch.lastSyncedAtMs) < 60_000L) {
                        continue
                    }
                    val target = ch.youtubeChannelUrl.ifBlank {
                        if (ch.youtubeChannelId.startsWith("UC")) {
                            "https://www.youtube.com/channel/${ch.youtubeChannelId}"
                        } else {
                            ch.handle
                        }
                    }
                    if (target.isBlank()) continue
                    val result = withTimeoutOrNull(12_000L) {
                        YouTubeMetadataFetcher.fetchChannelAndVideos(target)
                    } ?: continue

                    val savedDefaultAd = userDefaultCreatorAdFlow.value
                    val isOwnChannel = ch.ownerId == effectiveUserKey ||
                        ch.ownerId == LinkedChannelLocalStore.GUEST_OWNER_ID ||
                        ch.ownerId.isBlank()
                    val effectiveChannelAdUrl = ch.defaultCreatorAdUrl.ifBlank {
                        if (isOwnChannel && savedDefaultAd.isConfigured) savedDefaultAd.adUrl else ""
                    }
                    val effectiveChannelAdTitle = ch.defaultCreatorAdTitle.ifBlank {
                        if (effectiveChannelAdUrl == savedDefaultAd.adUrl) savedDefaultAd.adTitle else ""
                    }
                    val pair = linkedLocalStore?.upsertLinkedYouTubeChannel(
                        syncResult = result,
                        ownerId = ch.ownerId.ifBlank { effectiveUserKey },
                        defaultCreatorAdUrl = effectiveChannelAdUrl,
                        defaultCreatorAdTitle = effectiveChannelAdTitle,
                    )
                    if (activeFirebaseUser != null) {
                        repository.upsertLinkedYouTubeChannelAndVideos(
                            syncResult = result,
                            defaultCreatorAdUrl = effectiveChannelAdUrl,
                            defaultCreatorAdTitle = effectiveChannelAdTitle,
                        )
                    }
                    if (force && specificChannelId != null && pair != null) {
                        _snackbarEvents.tryEmit(
                            "Synced ${pair.first.name}: ${pair.second.size} videos updated"
                        )
                    }
                }
            } finally {
                _isSyncingChannel.value = false
            }
        }
    }

    fun toggleLike(video: VideoPost) {
        if (video.id.isBlank() || !inFlightLikeIds.add(video.id)) return
        val library = (libraryState.value as? UiState.Success)?.data.orEmpty()
        val liked = library.any { it.parsedType == LibraryEntryType.LIKED && it.targetId == video.id }
        val disliked = library.any { it.parsedType == LibraryEntryType.DISLIKED && it.targetId == video.id }
        val nextLiked = !liked
        val likeDelta = if (nextLiked) 1L else -1L
        val dislikeDelta = if (nextLiked && disliked) -1L else 0L
        val token = optimisticTokenGen.incrementAndGet()

        val displayed = (videosState.value as? UiState.Success)?.data?.firstOrNull { it.id == video.id } ?: video
        val raw = latestRawVideosById[video.id] ?: video
        val desiredLikes = (displayed.likesCount + likeDelta).coerceAtLeast(0L)
        val desiredDislikes = (displayed.dislikesCount + dislikeDelta).coerceAtLeast(0L)

        _optimisticLibraryFlags.update { map ->
            val m = map.toMutableMap()
            m[LibraryEntryType.LIKED to video.id] = OptimisticLibraryFlag(nextLiked, token)
            if (nextLiked && disliked) {
                m[LibraryEntryType.DISLIKED to video.id] = OptimisticLibraryFlag(false, token)
            }
            m
        }
        _optimisticStatAdjustments.update { map ->
            val m = map.toMutableMap()
            val likeOffset = desiredLikes - raw.likesCount
            if (likeOffset != 0L) {
                m[video.id to VideoStatField.LIKES] = StatAdjustment(likeOffset, desiredLikes, token)
            } else {
                m.remove(video.id to VideoStatField.LIKES)
            }
            if (dislikeDelta != 0L) {
                val dislikeOffset = desiredDislikes - raw.dislikesCount
                if (dislikeOffset != 0L) {
                    m[video.id to VideoStatField.DISLIKES] = StatAdjustment(dislikeOffset, desiredDislikes, token)
                } else {
                    m.remove(video.id to VideoStatField.DISLIKES)
                }
            }
            m
        }

        _likedCountFloors.update { cur ->
            val next = if (nextLiked) {
                cur + (video.id to desiredLikes.coerceAtLeast(1L))
            } else {
                cur - video.id
            }
            saveCountFloorMapPref("liked_count_floors", next)
            next
        }
        if (nextLiked && disliked) {
            _dislikedCountFloors.update { cur ->
                val next = cur - video.id
                saveCountFloorMapPref("disliked_count_floors", next)
                next
            }
        }

        if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
            linkedLocalStore?.recordSyncedLibraryMirror(
                uid = currentUserId,
                entryType = LibraryEntryType.LIKED,
                targetId = video.id,
                active = nextLiked,
                title = video.title,
                subtitle = video.channelName,
                thumbnailUrl = video.thumbnailUrl,
            )
            if (nextLiked && disliked) {
                linkedLocalStore?.recordSyncedLibraryMirror(
                    uid = currentUserId,
                    entryType = LibraryEntryType.DISLIKED,
                    targetId = video.id,
                    active = false,
                )
            }
        }

        viewModelScope.launch {
            var succeeded = false
            try {
                if (activeFirebaseUser == null) {
                    linkedLocalStore?.toggleGuestLike(video)
                    succeeded = true
                } else {
                    repository.toggleLike(video, liked, disliked)
                        .onSuccess { succeeded = true }
                        .onFailure { err ->
                            Log.w("StreamTubeVM", "Remote toggleLike saved to local mirror", err)
                            succeeded = true
                        }
                }
            } finally {
                inFlightLikeIds.remove(video.id)
            }
            if (succeeded && activeFirebaseUser != null) {
                kotlinx.coroutines.delay(OPTIMISTIC_RETENTION_MS)
            }
            _optimisticLibraryFlags.update { map ->
                map.filterNot { (k, v) ->
                    k.second == video.id &&
                        (k.first == LibraryEntryType.LIKED || k.first == LibraryEntryType.DISLIKED) &&
                        v.token == token
                }
            }
            _optimisticStatAdjustments.update { map ->
                map.filterNot { (k, v) ->
                    k.first == video.id &&
                        (k.second == VideoStatField.LIKES || k.second == VideoStatField.DISLIKES) &&
                        v.token == token
                }
            }
        }
    }

    fun toggleDislike(video: VideoPost) {
        if (video.id.isBlank() || !inFlightLikeIds.add(video.id)) return
        val library = (libraryState.value as? UiState.Success)?.data.orEmpty()
        val liked = library.any { it.parsedType == LibraryEntryType.LIKED && it.targetId == video.id }
        val disliked = library.any { it.parsedType == LibraryEntryType.DISLIKED && it.targetId == video.id }
        val nextDisliked = !disliked
        val dislikeDelta = if (nextDisliked) 1L else -1L
        val likeDelta = if (nextDisliked && liked) -1L else 0L
        val token = optimisticTokenGen.incrementAndGet()

        val displayed = (videosState.value as? UiState.Success)?.data?.firstOrNull { it.id == video.id } ?: video
        val raw = latestRawVideosById[video.id] ?: video
        val desiredDislikes = (displayed.dislikesCount + dislikeDelta).coerceAtLeast(0L)
        val desiredLikes = (displayed.likesCount + likeDelta).coerceAtLeast(0L)

        _optimisticLibraryFlags.update { map ->
            val m = map.toMutableMap()
            m[LibraryEntryType.DISLIKED to video.id] = OptimisticLibraryFlag(nextDisliked, token)
            if (nextDisliked && liked) {
                m[LibraryEntryType.LIKED to video.id] = OptimisticLibraryFlag(false, token)
            }
            m
        }
        _optimisticStatAdjustments.update { map ->
            val m = map.toMutableMap()
            val dislikeOffset = desiredDislikes - raw.dislikesCount
            if (dislikeOffset != 0L) {
                m[video.id to VideoStatField.DISLIKES] = StatAdjustment(dislikeOffset, desiredDislikes, token)
            } else {
                m.remove(video.id to VideoStatField.DISLIKES)
            }
            if (likeDelta != 0L) {
                val likeOffset = desiredLikes - raw.likesCount
                if (likeOffset != 0L) {
                    m[video.id to VideoStatField.LIKES] = StatAdjustment(likeOffset, desiredLikes, token)
                } else {
                    m.remove(video.id to VideoStatField.LIKES)
                }
            }
            m
        }

        _dislikedCountFloors.update { cur ->
            val next = if (nextDisliked) {
                cur + (video.id to desiredDislikes.coerceAtLeast(1L))
            } else {
                cur - video.id
            }
            saveCountFloorMapPref("disliked_count_floors", next)
            next
        }
        if (nextDisliked && liked) {
            _likedCountFloors.update { cur ->
                val next = cur - video.id
                saveCountFloorMapPref("liked_count_floors", next)
                next
            }
        }

        if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
            linkedLocalStore?.recordSyncedLibraryMirror(
                uid = currentUserId,
                entryType = LibraryEntryType.DISLIKED,
                targetId = video.id,
                active = nextDisliked,
                title = video.title,
                subtitle = video.channelName,
                thumbnailUrl = video.thumbnailUrl,
            )
            if (nextDisliked && liked) {
                linkedLocalStore?.recordSyncedLibraryMirror(
                    uid = currentUserId,
                    entryType = LibraryEntryType.LIKED,
                    targetId = video.id,
                    active = false,
                )
            }
        }

        viewModelScope.launch {
            var succeeded = false
            try {
                if (activeFirebaseUser == null) {
                    linkedLocalStore?.toggleGuestDislike(video)
                    succeeded = true
                } else {
                    repository.toggleDislike(video, disliked, liked)
                        .onSuccess { succeeded = true }
                        .onFailure { err ->
                            Log.w("StreamTubeVM", "Remote toggleDislike saved to local mirror", err)
                            succeeded = true
                        }
                }
            } finally {
                inFlightLikeIds.remove(video.id)
            }
            if (succeeded && activeFirebaseUser != null) {
                kotlinx.coroutines.delay(OPTIMISTIC_RETENTION_MS)
            }
            _optimisticLibraryFlags.update { map ->
                map.filterNot { (k, v) ->
                    k.second == video.id &&
                        (k.first == LibraryEntryType.LIKED || k.first == LibraryEntryType.DISLIKED) &&
                        v.token == token
                }
            }
            _optimisticStatAdjustments.update { map ->
                map.filterNot { (k, v) ->
                    k.first == video.id &&
                        (k.second == VideoStatField.LIKES || k.second == VideoStatField.DISLIKES) &&
                        v.token == token
                }
            }
        }
    }

    fun recordVideoShare(video: VideoPost) {
        if (video.id.isBlank()) return
        val token = optimisticTokenGen.incrementAndGet()
        val displayed = (videosState.value as? UiState.Success)?.data?.firstOrNull { it.id == video.id } ?: video
        val raw = latestRawVideosById[video.id] ?: video
        val desiredShares = displayed.sharesCount + 1L
        val shareOffset = (desiredShares - raw.sharesCount).coerceAtLeast(1L)
        _optimisticStatAdjustments.update { map ->
            map + ((video.id to VideoStatField.SHARES) to StatAdjustment(shareOffset, desiredShares, token))
        }
        viewModelScope.launch {
            val res = repository.incrementVideoShare(video)
            if (res.isSuccess) {
                kotlinx.coroutines.delay(OPTIMISTIC_RETENTION_MS)
            }
            _optimisticStatAdjustments.update { map ->
                val key = video.id to VideoStatField.SHARES
                if (map[key]?.token == token) map - key else map
            }
        }
    }

    fun toggleWatchLater(video: VideoPost) {
        if (video.id.isBlank()) return
        val library = (libraryState.value as? UiState.Success)?.data.orEmpty()
        val saved = library.any { it.parsedType == LibraryEntryType.WATCH_LATER && it.targetId == video.id }
        val nextSaved = !saved
        val token = optimisticTokenGen.incrementAndGet()
        val key = LibraryEntryType.WATCH_LATER to video.id
        _optimisticLibraryFlags.update { it + (key to OptimisticLibraryFlag(nextSaved, token)) }
        if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
            linkedLocalStore?.recordSyncedLibraryMirror(
                uid = currentUserId,
                entryType = LibraryEntryType.WATCH_LATER,
                targetId = video.id,
                active = nextSaved,
                title = video.title,
                subtitle = video.channelName,
                thumbnailUrl = video.thumbnailUrl,
            )
        }
        viewModelScope.launch {
            if (activeFirebaseUser == null) {
                linkedLocalStore?.toggleGuestBookmark(video, LibraryEntryType.WATCH_LATER)
                _snackbarEvents.tryEmit(if (saved) "Removed from Watch later" else "Saved to Watch later")
            } else {
                val res = repository.toggleLibraryBookmark(video, LibraryEntryType.WATCH_LATER, saved)
                res.onSuccess {
                    _snackbarEvents.tryEmit(if (saved) "Removed from Watch later" else "Saved to Watch later")
                    kotlinx.coroutines.delay(OPTIMISTIC_RETENTION_MS)
                }.onFailure { err ->
                    Log.w("StreamTubeVM", "Remote Watch Later saved to local mirror", err)
                    _snackbarEvents.tryEmit(if (saved) "Removed from Watch later" else "Saved to Watch later")
                }
            }
            _optimisticLibraryFlags.update { map ->
                if (map[key]?.token == token) map - key else map
            }
        }
    }

    fun toggleSavedDownload(video: VideoPost) {
        if (video.id.isBlank()) return
        val library = (libraryState.value as? UiState.Success)?.data.orEmpty()
        val saved = library.any { it.parsedType == LibraryEntryType.SAVED && it.targetId == video.id }
        val nextSaved = !saved
        val token = optimisticTokenGen.incrementAndGet()
        val key = LibraryEntryType.SAVED to video.id
        _optimisticLibraryFlags.update { it + (key to OptimisticLibraryFlag(nextSaved, token)) }
        if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
            linkedLocalStore?.recordSyncedLibraryMirror(
                uid = currentUserId,
                entryType = LibraryEntryType.SAVED,
                targetId = video.id,
                active = nextSaved,
                title = video.title,
                subtitle = video.channelName,
                thumbnailUrl = video.thumbnailUrl,
            )
        }
        viewModelScope.launch {
            if (activeFirebaseUser == null) {
                linkedLocalStore?.toggleGuestBookmark(video, LibraryEntryType.SAVED)
                _snackbarEvents.tryEmit(if (saved) "Removed from Downloads" else "Added to Downloads & Saved")
            } else {
                val res = repository.toggleLibraryBookmark(video, LibraryEntryType.SAVED, saved)
                res.onSuccess {
                    _snackbarEvents.tryEmit(if (saved) "Removed from Downloads" else "Added to Downloads & Saved")
                    kotlinx.coroutines.delay(OPTIMISTIC_RETENTION_MS)
                }.onFailure { err ->
                    Log.w("StreamTubeVM", "Remote Saved saved to local mirror", err)
                    _snackbarEvents.tryEmit(if (saved) "Removed from Downloads" else "Added to Downloads & Saved")
                }
            }
            _optimisticLibraryFlags.update { map ->
                if (map[key]?.token == token) map - key else map
            }
        }
    }

    fun startVideoDownload(video: VideoPost, quality: DownloadQuality) {
        val manager = offlineDownloadManager ?: run {
            toggleSavedDownload(video)
            return
        }
        val existingSlot = activeDownloads.value.firstOrNull { it.videoId == video.id }
        if (existingSlot != null && existingSlot.isPaused && existingSlot.qualityOrdinal == quality.ordinal) {
            _snackbarEvents.tryEmit("Resuming ${video.title}...")
            manager.resumeDownload(video.id)
            return
        }
        if (existingSlot != null && (existingSlot.isPaused || existingSlot.isFailed)) {
            manager.dismissSlot(video.id)
        }
        if (existingSlot != null &&
            !existingSlot.isCompleted &&
            !existingSlot.isPaused &&
            !existingSlot.isFailed &&
            !manager.isDownloadJobActive(video.id)
        ) {
            manager.dismissSlot(video.id)
        }
        val running = activeDownloads.value.filter {
            !it.isCompleted && !it.isFailed && !it.isPaused && manager.isDownloadJobActive(it.videoId)
        }
        if (running.any { it.videoId == video.id }) {
            _snackbarEvents.tryEmit("Already downloading ${video.title}")
            return
        }
        if (running.size >= OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS) {
            _snackbarEvents.tryEmit(
                "Up to ${OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS} songs/videos can download together. Wait for 1 to finish."
            )
            return
        }
        val library = (libraryState.value as? UiState.Success)?.data.orEmpty()
        val alreadySavedInLibrary = library.any { it.parsedType == LibraryEntryType.SAVED && it.targetId == video.id }
        _snackbarEvents.tryEmit("Downloading ${video.title} (${quality.badge})...")
        manager.startDownloadAsync(video, quality) { result ->
            viewModelScope.launch {
                result.onSuccess { downloaded ->
                    if (!alreadySavedInLibrary) {
                        if (activeFirebaseUser != null) {
                            repository.toggleLibraryBookmark(video, LibraryEntryType.SAVED, currentlySaved = false)
                        } else {
                            linkedLocalStore?.toggleGuestBookmark(video, LibraryEntryType.SAVED)
                        }
                    }
                    val msg = if (downloaded.hasLocalVideoFile) {
                        "100% Downloaded (${downloaded.qualityLabel}) -> ${downloaded.storageLabel}!"
                    } else {
                        "100% Saved (${downloaded.qualityLabel}) -> ${downloaded.storageLabel}!"
                    }
                    _snackbarEvents.tryEmit(msg)
                }.onFailure { err ->
                    val slotAfter = manager.activeDownloadsFlow.value.firstOrNull { it.videoId == video.id }
                    if (slotAfter?.isPaused == true) {
                        _snackbarEvents.tryEmit(slotAfter.statusText)
                    } else {
                        _snackbarEvents.tryEmit(
                            err.localizedMessage ?: "Download failed. Try 720p HD or HD Audio."
                        )
                    }
                }
            }
        }
    }

    fun startInstantUrlDownload(
        rawUrl: String,
        quality: DownloadQuality? = null,
    ): Boolean {
        val cleanUrl = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(rawUrl)
        val parsedYt = YouTubeLinkParser.parse(cleanUrl)
        if (parsedYt == null && !com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl(cleanUrl)) {
            _snackbarEvents.tryEmit("Please paste a valid video link (YouTube, TikTok, Instagram, Facebook, etc.).")
            return false
        }
        val canonicalKey = com.example.data.model.SocialMediaLinkHelper.canonicalMediaKey(cleanUrl)
        val allVideos = (videosState.value as? UiState.Success)?.data.orEmpty()
        val matchedExisting = allVideos.firstOrNull { v ->
            (parsedYt != null && v.youtubeVideoId == parsedYt.videoId) ||
                (canonicalKey.isNotBlank() &&
                    com.example.data.model.SocialMediaLinkHelper.canonicalMediaKey(v.youtubeUrl) == canonicalKey)
        }
        val targetVideo = matchedExisting ?: if (parsedYt != null) {
            VideoPost(
                id = "dl_${parsedYt.videoId}",
                channelName = "YouTube Creator",
                youtubeUrl = parsedYt.canonicalUrl,
                youtubeVideoId = parsedYt.videoId,
                thumbnailUrl = parsedYt.thumbnailUrl,
                title = if (parsedYt.isShortsUrl) "YouTube Short" else "YouTube Video",
                category = "Downloads",
                durationText = "",
                videoType = if (parsedYt.isShortsUrl) VideoType.SHORT.name else VideoType.VIDEO.name,
            )
        } else {
            val platformLabel = com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(cleanUrl)
            val safeId = com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId(cleanUrl)
            VideoPost(
                id = "dl_$safeId",
                channelName = "$platformLabel Creator",
                youtubeUrl = cleanUrl,
                youtubeVideoId = safeId,
                thumbnailUrl = com.example.data.model.SocialMediaLinkHelper.fallbackThumbnailUrl(cleanUrl),
                title = "$platformLabel Video",
                category = "Downloads",
                durationText = "",
                videoType = VideoType.VIDEO.name,
            )
        }
        if (quality != null) {
            startVideoDownload(targetVideo, quality)
        } else if (!isOnline()) {
            startVideoDownload(targetVideo, DownloadQuality.FULL_HD_1080P)
        } else {
            val manager = offlineDownloadManager
            viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
                val resolvedQuality = runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(4500L) {
                        manager?.probeAvailableQualities(targetVideo.youtubeUrl, targetVideo.youtubeVideoId)
                            ?.recommendedQuality
                    }
                }.getOrNull() ?: DownloadQuality.FULL_HD_1080P
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    startVideoDownload(targetVideo, resolvedQuality)
                }
            }
        }
        return true
    }

    fun startWebsiteCapturedDownload(
        streamUrl: String,
        title: String,
        sourcePageUrl: String,
        audioOnly: Boolean = false,
        cookiesHeader: String? = null,
        userAgent: String? = null,
        refererUrl: String? = null,
    ) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            _snackbarEvents.tryEmit(
                "Saving ${title.ifBlank { "media" }} via Website Setup..."
            )
            manager.downloadDirectCapturedMedia(
                streamUrl = streamUrl,
                title = title,
                sourcePageUrl = sourcePageUrl,
                audioOnly = audioOnly,
                cookiesHeader = cookiesHeader,
                userAgent = userAgent,
                refererUrl = refererUrl,
            ).onSuccess { downloaded ->
                _snackbarEvents.tryEmit(
                    "100% Saved (${downloaded.qualityLabel}) -> ${downloaded.storageLabel}!"
                )
            }.onFailure { err ->
                _snackbarEvents.tryEmit(
                    err.localizedMessage ?: "Website download failed. Try another website tab."
                )
            }
        }
    }

    fun pauseDownload(videoId: String) {
        offlineDownloadManager?.pauseDownload(videoId)
    }

    fun resumeDownload(videoId: String) {
        val manager = offlineDownloadManager ?: return
        if (!isOnline()) {
            _snackbarEvents.tryEmit("Waiting for internet — will resume automatically when connected.")
        }
        manager.resumeDownload(videoId)
    }

    fun pauseAllDownloads() {
        offlineDownloadManager?.pauseAllActive()
    }

    fun resumeAllDownloads() {
        val manager = offlineDownloadManager ?: return
        if (!isOnline()) {
            _snackbarEvents.tryEmit("Waiting for internet — downloads will resume automatically.")
            return
        }
        manager.resumeAllPaused()
    }

    fun dismissDownloadSlot(videoId: String) {
        offlineDownloadManager?.dismissSlot(videoId)
    }

    fun openLiveTvChannel(channel: TvChannelItem) {
        if (!isOnline()) {
            _snackbarEvents.tryEmit("No internet connection. Turn on working Mobile Data or Wi-Fi to watch Live TV.")
            return
        }
        // Cancel background probing so 100% of bandwidth goes immediately to the tapped channel
        if (_isCheckingChannels.value) {
            tvHealthProbeJob?.cancel()
            _isCheckingChannels.value = false
        }
        _activeTvChannel.value = channel
    }

    fun closeLiveTvChannel() {
        _activeTvChannel.value = null
    }

    fun addCustomTvLinks(
        rawInput: String,
        optionalName: String = "",
        country: com.example.data.tv.TvCountry = com.example.data.tv.TvCountry.PAKISTAN,
    ): Int {
        val count = linkedLocalStore?.addCustomTvLinks(rawInput, optionalName, country) ?: 0
        if (count > 0) {
            _snackbarEvents.tryEmit("Added $count live TV link${if (count == 1) "" else "s"} to Saved Links")
        } else {
            _snackbarEvents.tryEmit("Paste a valid live TV link (.m3u8, .m3u, or stream URL)")
        }
        return count
    }

    fun removeCustomTvLink(channelId: String) {
        deleteTvChannel(channelId)
    }

    fun deleteTvChannel(channelId: String) {
        if (channelId.isBlank()) return
        linkedLocalStore?.removeCustomTvLink(channelId)
        _channelHealthMap.update { cur -> cur + (channelId to ChannelStreamHealth.OFFLINE) }
        recordDeletedTvChannels(listOf(channelId))
        _snackbarEvents.tryEmit("Channel deleted")
    }

    fun findExistingDownload(video: VideoPost): DownloadedVideoItem? {
        return offlineDownloadManager?.findExistingDownload(
            videoId = video.id,
            youtubeVideoId = video.youtubeVideoId,
            youtubeUrl = video.youtubeUrl,
        )
    }

    fun removeVideoDownload(video: VideoPost) {
        offlineDownloadManager?.removeDownload(video.id)
        val library = (libraryState.value as? UiState.Success)?.data.orEmpty()
        val savedInLibrary = library.any { it.parsedType == LibraryEntryType.SAVED && it.targetId == video.id }
        viewModelScope.launch {
            if (savedInLibrary) {
                repository.toggleLibraryBookmark(video, LibraryEntryType.SAVED, currentlySaved = true)
            }
            _snackbarEvents.tryEmit("Removed from Downloads folder")
        }
    }

    fun toggleSubscribe(
        channelId: String,
        channelName: String,
        channelAvatarUrl: String,
        fallbackOwnerId: String = "",
    ) {
        val cleanId = channelId.trim().ifBlank { fallbackOwnerId.trim() }.ifBlank { return }
        val cleanFallback = fallbackOwnerId.trim()
        val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
        val matchedChannel = com.example.data.model.resolveChannelForKeys(channels, cleanId, cleanFallback)
        val lockKey = matchedChannel?.id?.takeIf { it.isNotBlank() } ?: cleanId
        if (!inFlightSubIds.add(lockKey)) return

        val targetKeys = listOfNotNull(
            matchedChannel?.id?.takeIf { it.isNotBlank() },
            cleanId.takeIf { it.isNotBlank() },
            cleanFallback.takeIf { it.isNotBlank() },
            matchedChannel?.ownerId?.takeIf { it.isNotBlank() },
        ).distinct()

        val library = (libraryState.value as? UiState.Success)?.data.orEmpty()
        val subscribed = library.any {
            it.parsedType == LibraryEntryType.SUBSCRIPTION && it.targetId in targetKeys
        }
        val channelCount = matchedChannel?.subscribersCount ?: 0L

        val nextState = !subscribed
        val delta = if (nextState) 1L else -1L
        val expectedCount = (channelCount + delta).coerceAtLeast(0L)
        val token = optimisticTokenGen.incrementAndGet()

        val rawChannel = latestRawChannelsById[lockKey]
            ?: latestRawChannelsById[cleanId]
            ?: latestRawChannelsById[cleanFallback]
        val rawCount = rawChannel?.subscribersCount ?: 0L
        val effectiveDelta = expectedCount - rawCount
        _optimisticLibraryFlags.update { map ->
            val m = map.toMutableMap()
            targetKeys.forEach { k ->
                m[LibraryEntryType.SUBSCRIPTION to k] = OptimisticLibraryFlag(nextState, token)
            }
            m
        }
        if (matchedChannel == null) {
            val stubId = lockKey
            val safeHandle = "@" + channelName.replace(Regex("[^a-zA-Z0-9_]"), "").take(24).ifBlank { "creator" }
            _optimisticSubStubs.update { map ->
                map + (
                    stubId to (
                        ChannelProfile(
                            id = stubId,
                            ownerId = cleanFallback.ifBlank { stubId },
                            name = channelName.trim().ifBlank { "Creator" },
                            handle = safeHandle,
                            avatarUrl = channelAvatarUrl.trim(),
                            subscribersCount = expectedCount,
                            publicChannel = true,
                        ) to token
                        )
                    )
            }
        } else {
            _optimisticSubDelta.update { map ->
                val m = map.toMutableMap()
                targetKeys.forEach { k ->
                    m[k] = OptimisticSubDelta(effectiveDelta, nextState, expectedCount, token)
                }
                m
            }
        }

        val resolvedChannelName = matchedChannel?.name?.ifBlank { channelName } ?: channelName
        val resolvedChannelAvatar = matchedChannel?.avatarUrl?.ifBlank { channelAvatarUrl } ?: channelAvatarUrl
        if (activeFirebaseUser != null && currentUserId.isNotBlank()) {
            linkedLocalStore?.recordSyncedSubCount(
                uid = currentUserId,
                targetKeys = targetKeys,
                subscribersCount = expectedCount,
                isSubscribed = nextState,
                delta = delta,
                channelName = resolvedChannelName,
                channelAvatarUrl = resolvedChannelAvatar,
                fallbackOwnerId = cleanFallback.ifBlank { matchedChannel?.ownerId.orEmpty() },
            )
            if (nextState) {
                linkedLocalStore?.recordSyncedLibraryMirror(
                    uid = currentUserId,
                    entryType = LibraryEntryType.SUBSCRIPTION,
                    targetId = lockKey,
                    active = true,
                    title = resolvedChannelName,
                    subtitle = "Subscribed",
                    thumbnailUrl = resolvedChannelAvatar,
                )
            } else {
                targetKeys.forEach { k ->
                    linkedLocalStore?.recordSyncedLibraryMirror(
                        uid = currentUserId,
                        entryType = LibraryEntryType.SUBSCRIPTION,
                        targetId = k,
                        active = false,
                    )
                }
            }
        }

        viewModelScope.launch {
            var succeeded = false
            try {
                if (activeFirebaseUser == null) {
                    val (nowSub, count) = linkedLocalStore?.toggleGuestSubscription(
                        channelId = lockKey,
                        channelName = resolvedChannelName,
                        channelAvatarUrl = resolvedChannelAvatar,
                        fallbackOwnerId = cleanFallback,
                        currentSubsCount = channelCount,
                        matchedChannel = matchedChannel,
                    ) ?: (nextState to expectedCount)
                    succeeded = true
                    _snackbarEvents.tryEmit(
                        if (nowSub) {
                            "Subscribed to ${resolvedChannelName.ifBlank { "Creator" }} ($count)"
                        } else {
                            "Unsubscribed from ${resolvedChannelName.ifBlank { "Creator" }}"
                        }
                    )
                } else {
                    repository.toggleSubscription(
                        channelId = lockKey,
                        channelName = resolvedChannelName,
                        channelAvatarUrl = resolvedChannelAvatar,
                        currentSubsCount = channelCount,
                        currentlySubscribed = subscribed,
                        fallbackOwnerId = cleanFallback,
                    ).onSuccess { result ->
                        succeeded = true
                        val persistentCount = if (result.isSubscribed) {
                            maxOf(result.subscribersCount, expectedCount)
                        } else {
                            result.subscribersCount.coerceAtLeast(0L)
                        }
                        linkedLocalStore?.recordSyncedSubCount(
                            uid = currentUserId,
                            targetKeys = targetKeys,
                            subscribersCount = persistentCount,
                            isSubscribed = result.isSubscribed,
                            delta = if (result.isSubscribed) 1L else -1L,
                            channelName = resolvedChannelName,
                            channelAvatarUrl = resolvedChannelAvatar,
                            fallbackOwnerId = cleanFallback.ifBlank { matchedChannel?.ownerId.orEmpty() },
                        )
                        _snackbarEvents.tryEmit(
                            if (result.isSubscribed) {
                                "Subscribed to ${resolvedChannelName.ifBlank { "Creator" }} ($persistentCount)"
                            } else {
                                "Unsubscribed from ${resolvedChannelName.ifBlank { "Creator" }}"
                            }
                        )
                    }.onFailure { err ->
                        Log.w("StreamTubeVM", "Remote toggleSubscription saved to local mirror", err)
                        succeeded = true
                        _snackbarEvents.tryEmit(
                            if (nextState) {
                                "Subscribed to ${resolvedChannelName.ifBlank { "Creator" }} ($expectedCount)"
                            } else {
                                "Unsubscribed from ${resolvedChannelName.ifBlank { "Creator" }}"
                            }
                        )
                    }
                }
            } finally {
                inFlightSubIds.remove(lockKey)
            }

            if (succeeded) {
                kotlinx.coroutines.delay(if (activeFirebaseUser != null) OPTIMISTIC_RETENTION_MS else 400L)
            }
            _optimisticLibraryFlags.update { map ->
                map.filterNot { (k, v) ->
                    k.first == LibraryEntryType.SUBSCRIPTION && k.second in targetKeys && v.token == token
                }
            }
            _optimisticSubDelta.update { map ->
                map.filterNot { (k, v) -> k in targetKeys && v.token == token }
            }
            _optimisticSubStubs.update { map ->
                map.filterNot { (k, pair) -> (k in targetKeys || k == lockKey) && pair.second == token }
            }
        }
    }

    fun addComment(videoId: String, text: String) {
        val profile = (userProfileState.value as? UiState.Success)?.data
        val token = optimisticTokenGen.incrementAndGet()
        val rawComments = latestRawVideosById[videoId]?.commentsCount ?: 0L
        val displayedComments = (videosState.value as? UiState.Success)?.data
            ?.firstOrNull { it.id == videoId }?.commentsCount ?: rawComments
        val desiredComments = displayedComments + 1L
        val commentOffset = (desiredComments - rawComments).coerceAtLeast(1L)
        if (videoId.isNotBlank() && text.isNotBlank()) {
            _optimisticStatAdjustments.update { map ->
                map + ((videoId to VideoStatField.COMMENTS) to StatAdjustment(commentOffset, desiredComments, token))
            }
        }
        viewModelScope.launch {
            val res = repository.addComment(videoId, profile, text)
            res.onSuccess {
                _snackbarEvents.tryEmit("Comment posted")
                kotlinx.coroutines.delay(OPTIMISTIC_RETENTION_MS)
            }.onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to comment")
            }
            _optimisticStatAdjustments.update { map ->
                val key = videoId to VideoStatField.COMMENTS
                if (map[key]?.token == token) map - key else map
            }
        }
    }

    fun publishCommunityPost(content: String, linkedUrl: String) {
        val profile = (userProfileState.value as? UiState.Success)?.data
        val myChannel = (channelsState.value as? UiState.Success)?.data.orEmpty()
            .firstOrNull { it.ownerId == currentUserId }
        viewModelScope.launch {
            repository.publishCommunityPost(myChannel, profile, content, linkedUrl)
                .onSuccess { _snackbarEvents.tryEmit("Community post published") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to publish post") }
        }
    }

    fun updateChannel(
        name: String,
        handle: String,
        bio: String,
        avatarUrl: String? = null,
        onDone: () -> Unit,
    ) {
        val normalized = com.example.data.offline.AvatarStorageHelper
            .validateAndNormalizeProfileInput(name, handle, bio)
        if (normalized == null) {
            _snackbarEvents.tryEmit("Please enter your name")
            return
        }
        val (cleanName, cleanHandle, cleanBio) = normalized
        linkedLocalStore?.saveLocalProfileOverride(
            ownerKey = effectiveUserKey,
            name = cleanName,
            handle = cleanHandle,
            bio = cleanBio,
            avatarUrl = avatarUrl,
        )
        _snackbarEvents.tryEmit("Profile updated")
        onDone()

        if (activeFirebaseUser != null) {
            viewModelScope.launch {
                repository.updateChannelProfile(cleanName, cleanHandle, cleanBio, avatarUrl)
            }
        }
    }

    fun updatePreferences(
        language: String,
        quality: String,
        autoplay: Boolean,
        dataSaver: Boolean,
        notifications: Boolean,
    ) {
        if (activeFirebaseUser == null) {
            linkedLocalStore?.updateGuestPreferences(language, quality, autoplay, dataSaver, notifications)
            _snackbarEvents.tryEmit("Preferences saved")
            return
        }
        viewModelScope.launch {
            repository.updateUserPreferences(language, quality, autoplay, dataSaver, notifications)
                .onSuccess { _snackbarEvents.tryEmit("Preferences saved") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to save settings") }
        }
    }

    fun clearHistory() {
        if (activeFirebaseUser == null) {
            linkedLocalStore?.clearGuestWatchHistory()
            _snackbarEvents.tryEmit("Watch history cleared")
            return
        }
        val library = (libraryState.value as? UiState.Success)?.data.orEmpty()
        val historyEntries = library.filter { it.parsedType == LibraryEntryType.HISTORY }
        historyEntries.forEach { entry ->
            linkedLocalStore?.recordSyncedLibraryMirror(
                uid = currentUserId,
                entryType = LibraryEntryType.HISTORY,
                targetId = entry.targetId,
                active = false,
            )
        }
        val historyIds = historyEntries.map { it.id }
        viewModelScope.launch {
            repository.clearWatchHistory(historyIds)
                .onSuccess { _snackbarEvents.tryEmit("Watch history cleared") }
                .onFailure { _snackbarEvents.tryEmit("Watch history cleared") }
        }
    }

    fun deleteVideo(videoId: String) {
        linkedLocalStore?.deleteGuestVideo(videoId)
        _optimisticPublishedVideos.update { list -> list.filterNot { it.id == videoId } }
        if (activeFirebaseUser == null) {
            if (_activeVideoId.value == videoId) _activeVideoId.value = null
            _snackbarEvents.tryEmit("Video removed")
            return
        }
        viewModelScope.launch {
            repository.deleteVideo(videoId)
                .onSuccess {
                    if (_activeVideoId.value == videoId) _activeVideoId.value = null
                    _snackbarEvents.tryEmit("Video deleted")
                }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to delete video") }
        }
    }


    fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    override fun onCleared() {
        super.onCleared()
    }
}

internal fun sortVideosByViewsAndEngagement(videos: List<VideoPost>): List<VideoPost> {
    if (videos.size <= 1) return videos
    return videos.sortedWith(
        compareByDescending<VideoPost> { video ->
            video.viewsCount.coerceAtLeast(0L)
        }.thenByDescending { video ->
            (video.longFullViewsCount.coerceAtLeast(0L) * 3L) +
                (video.shortViewsCount.coerceAtLeast(0L) * 2L) +
                video.longHalfViewsCount.coerceAtLeast(0L) +
                (video.likesCount.coerceAtLeast(0L) * 2L) +
                video.sharesCount.coerceAtLeast(0L)
        }.thenByDescending { video ->
            video.createdAt ?: Timestamp(0, 0)
        }
    )
}


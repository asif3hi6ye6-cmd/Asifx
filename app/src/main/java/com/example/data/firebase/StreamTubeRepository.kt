package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.ChannelProfile
import com.example.data.model.CommunityPost
import com.example.data.model.EarningsCalculator
import com.example.data.model.LibraryEntryType
import com.example.data.model.SocialMediaLinkHelper
import com.example.data.model.UserLibraryEntry
import com.example.data.model.UserProfile
import com.example.data.model.VideoComment
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.model.WatchTier
import com.example.data.model.YouTubeLinkParser
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

data class SubscriptionToggleResult(
    val isSubscribed: Boolean,
    val subscribersCount: Long,
)

class StreamTubeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing Firestore.")
    }

    private fun sanitizeDocIdSegment(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96).ifBlank { "item" }

    private fun currentUserIdOrNull(): String? = auth.currentUser?.uid?.takeIf { it.isNotBlank() }

    private fun <T> Flow<T>.logFirestoreErrors(uid: String?, operation: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && (uid == null || auth.currentUser?.uid == uid)) {
                handleFirestoreError(exceptionToLog, operation, path)
            }
            throw error
        }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val activeUid = currentUserIdOrNull()
        if (userId.isBlank() || activeUid != userId) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logFirestoreErrors(userId, OperationType.GET, path)
        )
    }

    private inline fun <reified T> com.google.firebase.firestore.QuerySnapshot.safeToObjects(): List<T> =
        documents.mapNotNull { doc ->
            runCatching {
                doc.toObject(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull()
        }

    fun observePublicVideos(limitCount: Long = 120L): Flow<List<VideoPost>> = flow {
        val uid = currentUserIdOrNull()
        val path = "videos"
        emitAll(
            db.collection("videos")
                .whereEqualTo("visibility", "public")
                .limit(limitCount.coerceIn(5L, 200L))
                .snapshots()
                .map { snapshot -> snapshot.safeToObjects<VideoPost>() }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeUserVideos(userId: String, limitCount: Long = 150L): Flow<List<VideoPost>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "videos"
        emitAll(
            db.collection("videos")
                .whereEqualTo("ownerId", userId)
                .limit(limitCount.coerceIn(5L, 200L))
                .snapshots()
                .map { snapshot -> snapshot.safeToObjects<VideoPost>() }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observePublicChannels(limitCount: Long = 80L): Flow<List<ChannelProfile>> = flow {
        val uid = currentUserIdOrNull()
        val path = "channels"
        emitAll(
            db.collection("channels")
                .whereEqualTo("publicChannel", true)
                .limit(limitCount.coerceIn(20L, 120L))
                .snapshots()
                .map { snapshot -> snapshot.safeToObjects<ChannelProfile>() }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeUserLibrary(userId: String, limitCount: Long = 120L): Flow<List<UserLibraryEntry>> = flow {
        val activeUid = currentUserIdOrNull()
        if (userId.isBlank() || activeUid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/library"
        emitAll(
            db.collection("users").document(userId).collection("library")
                .limit(limitCount.coerceIn(25L, 200L))
                .snapshots()
                .map { snapshot -> snapshot.safeToObjects<UserLibraryEntry>() }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeVideoComments(videoId: String): Flow<List<VideoComment>> = flow {
        val uid = currentUserIdOrNull()
        val path = "videos/$videoId/comments"
        emitAll(
            db.collection("videos").document(videoId).collection("comments")
                .whereEqualTo("videoId", videoId)
                .limit(60)
                .snapshots()
                .map { snapshot -> snapshot.safeToObjects<VideoComment>() }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observePublicPosts(): Flow<List<CommunityPost>> = flow {
        val uid = currentUserIdOrNull()
        val path = "posts"
        emitAll(
            db.collection("posts")
                .whereEqualTo("visibility", "public")
                .limit(50)
                .snapshots()
                .map { snapshot -> snapshot.safeToObjects<CommunityPost>() }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }


    suspend fun enableNetworkSync() {
        runCatching {
            withTimeoutOrNull(2500L) {
                db.enableNetwork().await()
            }
        }
    }

    suspend fun ensureUserAndChannelInitialized(firebaseUser: FirebaseUser): Result<Unit> {
        val uid = firebaseUser.uid
        val userPath = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Authenticated user mismatch." }

            val (draftName, draftHandle) = com.example.ui.auth.PendingProfileDraftStore.consumeDraft()
            val phoneFallbackName = firebaseUser.phoneNumber?.takeIf { it.isNotBlank() }?.let { phone ->
                "Creator ${phone.takeLast(4)}"
            }
            val fallbackName = firebaseUser.displayName?.takeIf { it.isNotBlank() }
                ?: draftName?.takeIf { it.isNotBlank() }
                ?: firebaseUser.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                ?: phoneFallbackName
                ?: "SnackLink Creator"
            val sanitizedHandle = draftHandle?.takeIf { it.length >= 2 }
                ?: ("@" + fallbackName.replace(Regex("[^a-zA-Z0-9_]"), "").take(24).ifBlank { "creator" })
            val photoUrl = firebaseUser.photoUrl?.toString().orEmpty().take(500)

            val userRef = db.collection("users").document(uid)
            val userSnap = withTimeoutOrNull(3500L) { userRef.get().await() }
                ?: runCatching { userRef.get(Source.CACHE).await() }.getOrNull()
                ?: return Result.success(Unit)
            if (!userSnap.exists()) {
                val userPayload = mapOf(
                    "userId" to uid,
                    "displayName" to fallbackName.take(80),
                    "handle" to sanitizedHandle.take(40),
                    "photoUrl" to photoUrl,
                    "bio" to "Publishing YouTube links & creator channel on SnackLink",
                    "preferredLanguage" to "English",
                    "preferredQuality" to "Auto",
                    "autoplayEnabled" to true,
                    "dataSaverEnabled" to false,
                    "notificationsEnabled" to true,
                    "withdrawnPkr" to 0.0,
                    "bonusStarsPkr" to EarningsCalculator.NEW_USER_WELCOME_BONUS_PKR,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                withTimeoutOrNull(3500L) { userRef.set(userPayload).await() }
            } else {
                val repairUpdates = mutableMapOf<String, Any>()
                if (userSnap.getString("displayName").isNullOrBlank()) {
                    repairUpdates["displayName"] = fallbackName.take(80)
                }
                if (userSnap.getString("handle").isNullOrBlank() || (userSnap.getString("handle")?.length ?: 0) < 2) {
                    repairUpdates["handle"] = sanitizedHandle.take(40)
                }
                if (userSnap.getString("preferredLanguage") !in listOf("English", "Urdu")) {
                    repairUpdates["preferredLanguage"] = "English"
                }
                if (userSnap.getString("preferredQuality") !in listOf("Auto", "8K", "4K", "4K (2160p)", "2K (1440p)", "1080p", "720p", "480p")) {
                    repairUpdates["preferredQuality"] = "Auto"
                }
                if (userSnap.get("autoplayEnabled") !is Boolean) repairUpdates["autoplayEnabled"] = true
                if (userSnap.get("dataSaverEnabled") !is Boolean) repairUpdates["dataSaverEnabled"] = false
                if (userSnap.get("notificationsEnabled") !is Boolean) repairUpdates["notificationsEnabled"] = true
                if (userSnap.get("withdrawnPkr") !is Number) repairUpdates["withdrawnPkr"] = 0.0
                if (userSnap.get("bonusStarsPkr") !is Number) repairUpdates["bonusStarsPkr"] = 0.0
                if (repairUpdates.isNotEmpty()) {
                    repairUpdates["updatedAt"] = FieldValue.serverTimestamp()
                    withTimeoutOrNull(3500L) { userRef.update(repairUpdates).await() }
                }
            }

            val channelRef = db.collection("channels").document(uid)
            val channelSnap = withTimeoutOrNull(3500L) { channelRef.get().await() }
                ?: runCatching { channelRef.get(Source.CACHE).await() }.getOrNull()
                ?: return Result.success(Unit)
            if (!channelSnap.exists()) {
                val channelPayload = mapOf(
                    "ownerId" to uid,
                    "name" to fallbackName.take(80),
                    "handle" to sanitizedHandle.take(40),
                    "avatarUrl" to photoUrl,
                    "bio" to "Official SnackLink Creator Channel",
                    "subscribersCount" to 0L,
                    "videosCount" to 0L,
                    "publicChannel" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                withTimeoutOrNull(3500L) { channelRef.set(channelPayload).await() }
            } else {
                val channelRepairs = mutableMapOf<String, Any>()
                if (channelSnap.getString("name").isNullOrBlank()) {
                    channelRepairs["name"] = fallbackName.take(80)
                }
                if (channelSnap.getString("handle").isNullOrBlank() || (channelSnap.getString("handle")?.length ?: 0) < 2) {
                    channelRepairs["handle"] = sanitizedHandle.take(40)
                }
                if (channelSnap.get("publicChannel") !is Boolean) channelRepairs["publicChannel"] = true
                if (channelRepairs.isNotEmpty()) {
                    channelRepairs["updatedAt"] = FieldValue.serverTimestamp()
                    withTimeoutOrNull(3500L) { channelRef.update(channelRepairs).await() }
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                Result.success(Unit)
            } else {
                handleFirestoreError(e, OperationType.WRITE, userPath)
                Result.failure(e)
            }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    suspend fun publishYouTubeVideo(
        channel: ChannelProfile?,
        userProfile: UserProfile?,
        youtubeUrlInput: String,
        titleInput: String,
        descriptionInput: String,
        categoryInput: String,
        durationInput: String,
        videoType: VideoType,
        thumbnailUrlOverride: String = "",
        forcedVideoId: String? = null,
        creatorAdUrl: String = "",
        creatorAdTitle: String = "",
    ): Result<VideoPost> {
        var docPath = "videos"
        return try {
            val uid = requireUserId()
            val cleanedInput = SocialMediaLinkHelper.extractOrCleanUrl(youtubeUrlInput)
            val parsed = YouTubeLinkParser.parse(cleanedInput)
            if (parsed == null && !SocialMediaLinkHelper.isValidHttpUrl(cleanedInput)) {
                throw IllegalArgumentException("Please enter a valid video or blog link.")
            }

            val rawMediaId = parsed?.videoId ?: SocialMediaLinkHelper.buildSafeMediaId(cleanedInput)
            val effectiveMediaId = rawMediaId
                .filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                .take(20)
                .let { if (it.length < 6) it.padEnd(6, '0') else it }

            val platformLabel = if (parsed != null) "YouTube" else SocialMediaLinkHelper.detectPlatformLabel(cleanedInput)
            val defaultTitle = when {
                parsed == null -> "$platformLabel Video ($effectiveMediaId)"
                videoType == VideoType.SHORT -> "YouTube Short ($effectiveMediaId)"
                videoType == VideoType.LIVE -> "YouTube Live ($effectiveMediaId)"
                else -> "YouTube Video ($effectiveMediaId)"
            }
            val cleanTitle = titleInput.trim().take(140).ifBlank { defaultTitle }

            val canonicalUrl = (parsed?.canonicalUrl ?: cleanedInput).take(300)
            val videoId = forcedVideoId
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: SocialMediaLinkHelper.canonicalVideoDocId(canonicalUrl, effectiveMediaId)
            val videoRef = db.collection("videos").document(videoId)
            docPath = videoRef.path

            val channelName = (channel?.name ?: userProfile?.displayName ?: "SnackLink Creator")
                .trim().take(80).ifBlank { "Creator" }
            val channelHandle = (channel?.handle ?: userProfile?.handle ?: "@creator")
                .trim().let { if (it.length < 2) "@creator" else it.take(40) }
            val avatarUrl = (channel?.avatarUrl ?: userProfile?.photoUrl ?: "").trim().take(500)
            val defaultCat = when {
                parsed == null -> "General"
                videoType == VideoType.LIVE -> "Live"
                videoType == VideoType.SHORT -> "Mixes"
                else -> "Music"
            }
            val cleanCategory = categoryInput.trim().ifBlank { defaultCat }.take(40)
            val cleanDuration = if (videoType == VideoType.LIVE) {
                durationInput.trim().ifBlank { "LIVE" }.take(16)
            } else {
                durationInput.trim().take(16)
            }
            val cleanDescription = descriptionInput.trim().take(1000)
            val cleanCreatorAdUrl = creatorAdUrl.trim()
                .takeIf { com.example.ads.AdScheduleController.isSafeWebNavigationUrl(it) }
                ?.take(300)
                .orEmpty()
            val cleanCreatorAdTitle = if (cleanCreatorAdUrl.isNotBlank()) {
                creatorAdTitle.trim().take(80)
            } else {
                ""
            }
            val finalThumbUrl = thumbnailUrlOverride.trim()
                .takeIf { it.startsWith("http") && it.length in 5..500 }
                ?: parsed?.thumbnailUrl
                ?: SocialMediaLinkHelper.fallbackThumbnailUrl(cleanedInput).take(500)

            val payload = mapOf(
                "ownerId" to uid,
                "channelId" to uid,
                "channelName" to channelName,
                "channelHandle" to channelHandle,
                "channelAvatarUrl" to avatarUrl,
                "youtubeUrl" to canonicalUrl,
                "youtubeVideoId" to effectiveMediaId,
                "thumbnailUrl" to finalThumbUrl,
                "title" to cleanTitle,
                "description" to cleanDescription,
                "category" to cleanCategory,
                "durationText" to cleanDuration,
                "creatorAdUrl" to cleanCreatorAdUrl,
                "creatorAdTitle" to cleanCreatorAdTitle,
                "videoType" to videoType.name,
                "visibility" to "public",
                "viewsCount" to 0L,
                "shortViewsCount" to 0L,
                "longFullViewsCount" to 0L,
                "longHalfViewsCount" to 0L,
                "likesCount" to 0L,
                "dislikesCount" to 0L,
                "starsCount" to 0L,
                "commentsCount" to 0L,
                "sharesCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            // Ensure Firestore network sync is active before writing
            enableNetworkSync()

            // Write the video document (queued offline if slow/offline) without aborting on timeout
            val writeResult = runCatching {
                withTimeoutOrNull(5_000L) { videoRef.set(payload).await() }
            }
            val writeError = writeResult.exceptionOrNull()
            if (writeError != null) {
                val fsCode = (writeError as? FirebaseFirestoreException)?.code
                val isTransient = fsCode == FirebaseFirestoreException.Code.UNAVAILABLE ||
                    fsCode == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                    fsCode == FirebaseFirestoreException.Code.ABORTED
                if (!isTransient) throw writeError
            }

            // Update or initialize channel stats separately; never roll back an already saved video
            runCatching {
                withTimeoutOrNull(5000L) {
                    val channelRef = db.collection("channels").document(uid)
                    val snap = channelRef.get().await()
                    if (snap.exists()) {
                        channelRef.update(
                            mapOf(
                                "videosCount" to FieldValue.increment(1L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    } else {
                        channelRef.set(
                            mapOf(
                                "ownerId" to uid,
                                "name" to channelName,
                                "handle" to channelHandle,
                                "avatarUrl" to avatarUrl,
                                "bio" to "Official SnackLink Creator Channel",
                                "subscribersCount" to 0L,
                                "videosCount" to 1L,
                                "publicChannel" to true,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
            }

            val now = Timestamp.now()
            Result.success(
                VideoPost(
                    id = videoId,
                    ownerId = uid,
                    channelId = uid,
                    channelName = channelName,
                    channelHandle = channelHandle,
                    channelAvatarUrl = avatarUrl,
                    youtubeUrl = canonicalUrl,
                    youtubeVideoId = effectiveMediaId,
                    thumbnailUrl = finalThumbUrl,
                    title = cleanTitle,
                    description = cleanDescription,
                    category = cleanCategory,
                    durationText = cleanDuration,
                    creatorAdUrl = cleanCreatorAdUrl,
                    creatorAdTitle = cleanCreatorAdTitle,
                    videoType = videoType.name,
                    visibility = "public",
                    createdAt = now,
                    updatedAt = now,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertLinkedYouTubeChannelAndVideos(
        syncResult: com.example.data.network.YouTubeChannelSyncResult,
        defaultCreatorAdUrl: String = "",
        defaultCreatorAdTitle: String = "",
    ): Result<Pair<ChannelProfile, List<VideoPost>>> {
        val ytChannelId = syncResult.channelId.trim()
        val docPath = "channels/ytch_$ytChannelId"
        return try {
            val uid = requireUserId()
            require(ytChannelId.startsWith("UC") && ytChannelId.length >= 10) {
                "Invalid YouTube Channel ID"
            }
            val channelDocId = sanitizeDocIdSegment("ytch_$ytChannelId")
            val channelRef = db.collection("channels").document(channelDocId)

            enableNetworkSync()

            val existingChannel = withTimeoutOrNull(5000L) { channelRef.get().await() }
            val nowMs = System.currentTimeMillis()
            val safeName = syncResult.name.trim().ifBlank { "YouTube Creator" }.take(80)
            val safeHandle = syncResult.handle.trim()
                .let { if (it.startsWith("@")) it else "@$it" }
                .ifBlank { "@youtube" }
                .take(40)
            val safeAvatar = syncResult.avatarUrl.trim().take(500)
            val safeBio = syncResult.bio.trim().ifBlank { "Linked public YouTube channel" }.take(300)
            val safeSubs = syncResult.subscribersCount.coerceIn(0L, 2_000_000_000L)
            val safeUrl = syncResult.canonicalChannelUrl.trim().take(300)
            val videosCountLong = syncResult.videos.size.toLong().coerceAtLeast(0L)

            val prevChannelAdUrl = existingChannel?.getString("defaultCreatorAdUrl").orEmpty().trim()
            val prevChannelAdTitle = existingChannel?.getString("defaultCreatorAdTitle").orEmpty().trim()
            val (resolvedChannelAdUrl, resolvedChannelAdTitle) = com.example.data.offline.LinkedChannelLocalStore.resolveChannelDefaultAd(
                explicitAdUrl = defaultCreatorAdUrl,
                explicitAdTitle = defaultCreatorAdTitle,
                existingChannelAdUrl = prevChannelAdUrl,
                existingChannelAdTitle = prevChannelAdTitle,
            )

            var finalSubs = safeSubs
            val isChannelOwner = existingChannel == null || !existingChannel.exists() || existingChannel.getString("ownerId") == uid
            if (existingChannel == null || !existingChannel.exists()) {
                withTimeoutOrNull(10_000L) {
                    val createMap = mutableMapOf<String, Any>(
                        "ownerId" to uid,
                        "name" to safeName,
                        "handle" to safeHandle,
                        "avatarUrl" to safeAvatar,
                        "bio" to safeBio,
                        "subscribersCount" to safeSubs,
                        "videosCount" to videosCountLong,
                        "publicChannel" to true,
                        "youtubeChannelUrl" to safeUrl,
                        "youtubeChannelId" to ytChannelId,
                        "lastSyncedAtMs" to nowMs,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (resolvedChannelAdUrl.isNotBlank()) {
                        createMap["defaultCreatorAdUrl"] = resolvedChannelAdUrl
                        createMap["defaultCreatorAdTitle"] = resolvedChannelAdTitle
                    }
                    channelRef.set(createMap).await()
                }
            } else {
                val mergedSubs = maxOf(safeSubs, existingChannel.getLong("subscribersCount") ?: 0L)
                finalSubs = mergedSubs
                withTimeoutOrNull(8_000L) {
                    val updateMap = mutableMapOf<String, Any>(
                        "name" to safeName,
                        "handle" to safeHandle,
                        "avatarUrl" to safeAvatar,
                        "bio" to safeBio,
                        "videosCount" to maxOf(videosCountLong, existingChannel.getLong("videosCount") ?: 0L),
                        "youtubeChannelUrl" to safeUrl,
                        "lastSyncedAtMs" to nowMs,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (!isChannelOwner) {
                        updateMap["subscribersCount"] = mergedSubs
                    } else if (resolvedChannelAdUrl.isNotBlank()) {
                        updateMap["defaultCreatorAdUrl"] = resolvedChannelAdUrl
                        updateMap["defaultCreatorAdTitle"] = resolvedChannelAdTitle
                    }
                    channelRef.update(updateMap).await()
                }
            }

            val upsertedVideos = mutableListOf<VideoPost>()
            for (ytVideo in syncResult.videos.take(25)) {
                val safeYtVid = ytVideo.videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                if (safeYtVid.length < 6) continue
                val vidDocId = sanitizeDocIdSegment("yt_${ytChannelId.takeLast(8)}_$safeYtVid")
                val videoRef = db.collection("videos").document(vidDocId)
                val existingVid = withTimeoutOrNull(3500L) { videoRef.get().await() }
                val safeThumb = ytVideo.thumbnailUrl.ifBlank { "https://img.youtube.com/vi/$safeYtVid/hqdefault.jpg" }.take(500)
                val safeDuration = ytVideo.durationText.take(16)
                val publishedTs = Timestamp(java.util.Date(ytVideo.publishedAtMillis.coerceAtMost(System.currentTimeMillis() - 1000L)))

                val existingVidAdUrl = existingVid?.getString("creatorAdUrl").orEmpty().trim()
                val existingVidAdTitle = existingVid?.getString("creatorAdTitle").orEmpty().trim()
                val (resolvedVidAdUrl, resolvedVidAdTitle) = com.example.data.offline.LinkedChannelLocalStore.resolveSyncedVideoCreatorAd(
                    channelAdUrl = resolvedChannelAdUrl,
                    channelAdTitle = resolvedChannelAdTitle,
                    existingVideoAdUrl = existingVidAdUrl,
                    existingVideoAdTitle = existingVidAdTitle,
                )

                var finalViews = 0L
                if (existingVid == null || !existingVid.exists()) {
                    runCatching {
                        withTimeoutOrNull(6000L) {
                            val createVidMap = mutableMapOf<String, Any>(
                                "ownerId" to uid,
                                "channelId" to channelDocId,
                                "channelName" to safeName,
                                "channelHandle" to safeHandle,
                                "channelAvatarUrl" to safeAvatar,
                                "youtubeUrl" to ytVideo.canonicalUrl.take(300),
                                "youtubeVideoId" to safeYtVid.take(20),
                                "youtubeChannelId" to ytChannelId,
                                "thumbnailUrl" to safeThumb,
                                "title" to ytVideo.title.ifBlank { "YouTube Video ($safeYtVid)" }.take(140),
                                "description" to ytVideo.description.take(1000),
                                "category" to if (ytVideo.videoType == VideoType.SHORT) "Mixes" else "Music",
                                "durationText" to safeDuration,
                                "videoType" to ytVideo.videoType.name,
                                "visibility" to "public",
                                "viewsCount" to 0L,
                                "shortViewsCount" to 0L,
                                "longFullViewsCount" to 0L,
                                "longHalfViewsCount" to 0L,
                                "likesCount" to 0L,
                                "dislikesCount" to 0L,
                                "starsCount" to 0L,
                                "commentsCount" to 0L,
                                "sharesCount" to 0L,
                                "createdAt" to publishedTs,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                            if (resolvedVidAdUrl.isNotBlank()) {
                                createVidMap["creatorAdUrl"] = resolvedVidAdUrl
                                createVidMap["creatorAdTitle"] = resolvedVidAdTitle
                            }
                            videoRef.set(createVidMap).await()
                        }
                    }
                } else {
                    val realAppViews = ((existingVid.getLong("shortViewsCount") ?: 0L) +
                        (existingVid.getLong("longHalfViewsCount") ?: 0L) +
                        (existingVid.getLong("longFullViewsCount") ?: 0L)).coerceAtLeast(0L)
                    finalViews = realAppViews
                    val isVideoOwner = existingVid.getString("ownerId") == uid
                    runCatching {
                        withTimeoutOrNull(5000L) {
                            val updateVidMap = mutableMapOf<String, Any>(
                                "title" to ytVideo.title.ifBlank { existingVid.getString("title") ?: safeYtVid }.take(140),
                                "description" to ytVideo.description.take(1000),
                                "thumbnailUrl" to safeThumb,
                                "durationText" to safeDuration,
                                "videoType" to ytVideo.videoType.name,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                            if (isVideoOwner) {
                                if (resolvedVidAdUrl.isNotBlank()) {
                                    updateVidMap["creatorAdUrl"] = resolvedVidAdUrl
                                    updateVidMap["creatorAdTitle"] = resolvedVidAdTitle
                                }
                            } else {
                                updateVidMap["viewsCount"] = realAppViews
                            }
                            videoRef.update(updateVidMap).await()
                        }
                    }
                }

                upsertedVideos += VideoPost(
                    id = vidDocId,
                    ownerId = uid,
                    channelId = channelDocId,
                    channelName = safeName,
                    channelHandle = safeHandle,
                    channelAvatarUrl = safeAvatar,
                    youtubeUrl = ytVideo.canonicalUrl.take(300),
                    youtubeVideoId = safeYtVid.take(20),
                    youtubeChannelId = ytChannelId,
                    thumbnailUrl = safeThumb,
                    title = ytVideo.title.take(140),
                    description = ytVideo.description.take(1000),
                    category = if (ytVideo.videoType == VideoType.SHORT) "Mixes" else "Music",
                    durationText = safeDuration,
                    creatorAdUrl = resolvedVidAdUrl,
                    creatorAdTitle = resolvedVidAdTitle,
                    videoType = ytVideo.videoType.name,
                    visibility = "public",
                    viewsCount = finalViews,
                    createdAt = publishedTs,
                    updatedAt = Timestamp.now(),
                )
            }

            val resultChannel = ChannelProfile(
                id = channelDocId,
                ownerId = uid,
                name = safeName,
                handle = safeHandle,
                avatarUrl = safeAvatar,
                bio = safeBio,
                subscribersCount = finalSubs,
                videosCount = upsertedVideos.size.toLong(),
                publicChannel = true,
                youtubeChannelUrl = safeUrl,
                youtubeChannelId = ytChannelId,
                defaultCreatorAdUrl = resolvedChannelAdUrl,
                defaultCreatorAdTitle = resolvedChannelAdTitle,
                lastSyncedAtMs = nowMs,
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now(),
            )
            Result.success(resultChannel to upsertedVideos)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncSyncedChannelVideoViews(
        videoId: String,
        ytViews: Long,
    ): Result<Unit> = Result.success(Unit)

    suspend fun recordWatchHistory(video: VideoPost): Result<Unit> {
        if (currentUserIdOrNull() == null) return Result.success(Unit)
        var docPath = "users/library"
        return try {
            val uid = requireUserId()
            require(video.id.isNotBlank()) { "Video ID missing" }

            val safeVid = sanitizeDocIdSegment(video.id)
            val historyId = "history_$safeVid"
            val historyRef = db.collection("users").document(uid).collection("library").document(historyId)
            docPath = historyRef.path
            val existingSnap = historyRef.get().await()
            if (existingSnap.exists()) {
                historyRef.update(
                    mapOf(
                        "title" to video.title.take(140),
                        "subtitle" to video.channelName.take(80),
                        "thumbnailUrl" to video.thumbnailUrl.take(500),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                historyRef.set(
                    mapOf(
                        "entryType" to LibraryEntryType.HISTORY.name,
                        "targetId" to video.id,
                        "title" to video.title.take(140),
                        "subtitle" to video.channelName.take(80),
                        "thumbnailUrl" to video.thumbnailUrl.take(500),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Credits a real in-app watch view for every watch session (including repeat and self-watches).
     */
    suspend fun recordMonetizedView(
        video: VideoPost,
        deviceId: String,
        watchTier: WatchTier,
        watchedPercent: Int,
        sessionId: String = "default",
    ): Result<Boolean> {
        if (currentUserIdOrNull() == null) return Result.success(false)
        val videoPath = "videos/${video.id}"
        return try {
            val uid = requireUserId()
            require(video.id.isNotBlank()) { "Video ID missing" }
            require(deviceId.isNotBlank()) { "Device ID missing" }

            val safeVideoId = sanitizeDocIdSegment(video.id)
            val safeDeviceId = sanitizeDocIdSegment(deviceId)
            val safeSessionId = sanitizeDocIdSegment(sessionId).take(32)
            val recordId = "${safeDeviceId.take(60)}_$safeSessionId"
            val videoRef = db.collection("videos").document(safeVideoId)
            val deviceViewRef = videoRef.collection("device_views").document(recordId)
            val clampedPercent = watchedPercent.coerceIn(0, 100)

            val recordedOrUpgraded = withTimeoutOrNull(12_000L) {
                db.runTransaction { tx ->
                    val videoSnap = tx.get(videoRef)
                    if (!videoSnap.exists()) {
                        throw IllegalStateException("Video not synced yet")
                    }

                    val curViews = videoSnap.getLong("viewsCount") ?: 0L
                    val curShorts = videoSnap.getLong("shortViewsCount") ?: 0L
                    val curHalf = videoSnap.getLong("longHalfViewsCount") ?: 0L
                    val curFull = videoSnap.getLong("longFullViewsCount") ?: 0L

                    val deviceSnap = tx.get(deviceViewRef)
                    if (!deviceSnap.exists()) {
                        tx.set(
                            deviceViewRef,
                            mapOf(
                                "videoId" to safeVideoId,
                                "deviceId" to recordId,
                                "viewerUid" to uid,
                                "videoType" to video.parsedType.name,
                                "watchTier" to watchTier.name,
                                "watchedPercent" to clampedPercent,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                        val updates = mutableMapOf<String, Any>(
                            "viewsCount" to (curViews + 1L),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                        when (watchTier) {
                            WatchTier.SHORT -> updates["shortViewsCount"] = curShorts + 1L
                            WatchTier.HALF -> updates["longHalfViewsCount"] = curHalf + 1L
                            WatchTier.FULL -> updates["longFullViewsCount"] = curFull + 1L
                        }
                        tx.update(videoRef, updates)
                        true
                    } else {
                        val existingTier = deviceSnap.getString("watchTier").orEmpty()
                        val existingViewer = deviceSnap.getString("viewerUid").orEmpty()
                        if (existingTier == WatchTier.HALF.name &&
                            watchTier == WatchTier.FULL &&
                            existingViewer == uid
                        ) {
                            tx.update(
                                deviceViewRef,
                                mapOf(
                                    "watchTier" to WatchTier.FULL.name,
                                    "watchedPercent" to clampedPercent,
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            )
                            tx.update(
                                videoRef,
                                mapOf(
                                    "longHalfViewsCount" to (curHalf - 1L).coerceAtLeast(0L),
                                    "longFullViewsCount" to (curFull + 1L),
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            )
                            true
                        } else {
                            false
                        }
                    }
                }.await()
            } ?: throw IllegalStateException("Network timeout saving view")

            Result.success(recordedOrUpgraded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, videoPath)
            Result.failure(e)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun creditWatchEarning(amountPkr: Double): Result<Unit> = Result.success(Unit)

    suspend fun updateVideoDuration(videoId: String, durationText: String): Result<Unit> {
        val cleanId = videoId.trim()
        val cleanDuration = durationText.trim().take(16)
        if (cleanId.isBlank() || cleanDuration.isBlank() || currentUserIdOrNull() == null) {
            return Result.success(Unit)
        }
        return try {
            withTimeoutOrNull(4_000L) {
                db.collection("videos").document(sanitizeDocIdSegment(cleanId))
                    .update(
                        mapOf(
                            "durationText" to cleanDuration,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }

    suspend fun toggleLike(
        video: VideoPost,
        currentlyLiked: Boolean,
        currentlyDisliked: Boolean,
    ): Result<Unit> {
        val docPath = "videos/${video.id}"
        return try {
            val uid = requireUserId()
            val safeVid = sanitizeDocIdSegment(video.id)
            val videoRef = db.collection("videos").document(safeVid)
            val libCollection = db.collection("users").document(uid).collection("library")
            val likeDoc = libCollection.document("liked_$safeVid")
            val dislikeDoc = libCollection.document("disliked_$safeVid")

            val wasLiked = runCatching {
                withTimeoutOrNull(4000L) { likeDoc.get().await().exists() }
            }.getOrNull() ?: currentlyLiked
            val wasDisliked = runCatching {
                withTimeoutOrNull(3000L) { dislikeDoc.get().await().exists() }
            }.getOrNull() ?: currentlyDisliked

            if (wasLiked) {
                withTimeoutOrNull(8_000L) { likeDoc.delete().await() }
                    ?: throw IllegalStateException("Network timeout updating like.")
            } else {
                withTimeoutOrNull(8_000L) {
                    likeDoc.set(
                        mapOf(
                            "entryType" to LibraryEntryType.LIKED.name,
                            "targetId" to video.id,
                            "title" to video.title.take(140),
                            "subtitle" to video.channelName.take(80),
                            "thumbnailUrl" to video.thumbnailUrl.take(500),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                    if (wasDisliked) {
                        runCatching { dislikeDoc.delete().await() }
                    }
                } ?: throw IllegalStateException("Network timeout saving like.")
            }

            // Best-effort public likes counter update with atomic increment fallback
            val likeTxOk = runCatching {
                withTimeoutOrNull(6_000L) {
                    db.runTransaction { tx ->
                        val videoSnap = tx.get(videoRef)
                        if (videoSnap.exists()) {
                            val curLikes = videoSnap.getLong("likesCount") ?: 0L
                            val curDislikes = videoSnap.getLong("dislikesCount") ?: 0L
                            val nextLikes = if (wasLiked) (curLikes - 1L).coerceAtLeast(0L) else curLikes + 1L
                            val updates = mutableMapOf<String, Any>(
                                "likesCount" to nextLikes,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                            if (!wasLiked && wasDisliked) {
                                updates["dislikesCount"] = (curDislikes - 1L).coerceAtLeast(0L)
                            }
                            tx.update(videoRef, updates)
                        }
                    }.await()
                    true
                } ?: false
            }.onFailure { err ->
                handleFirestoreError(err, OperationType.UPDATE, docPath)
            }.getOrDefault(false)
            if (!likeTxOk && !wasLiked) {
                runCatching {
                    val fallbackUpdates = mutableMapOf<String, Any>(
                        "likesCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    videoRef.update(fallbackUpdates).await()
                }.onFailure { err ->
                    handleFirestoreError(err, OperationType.UPDATE, docPath)
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleDislike(
        video: VideoPost,
        currentlyDisliked: Boolean,
        currentlyLiked: Boolean,
    ): Result<Unit> {
        val docPath = "videos/${video.id}"
        return try {
            val uid = requireUserId()
            val safeVid = sanitizeDocIdSegment(video.id)
            val videoRef = db.collection("videos").document(safeVid)
            val libCollection = db.collection("users").document(uid).collection("library")
            val likeDoc = libCollection.document("liked_$safeVid")
            val dislikeDoc = libCollection.document("disliked_$safeVid")

            val wasDisliked = runCatching {
                withTimeoutOrNull(4000L) { dislikeDoc.get().await().exists() }
            }.getOrNull() ?: currentlyDisliked
            val wasLiked = runCatching {
                withTimeoutOrNull(3000L) { likeDoc.get().await().exists() }
            }.getOrNull() ?: currentlyLiked

            if (wasDisliked) {
                withTimeoutOrNull(8_000L) { dislikeDoc.delete().await() }
                    ?: throw IllegalStateException("Network timeout updating dislike.")
            } else {
                withTimeoutOrNull(8_000L) {
                    dislikeDoc.set(
                        mapOf(
                            "entryType" to LibraryEntryType.DISLIKED.name,
                            "targetId" to video.id,
                            "title" to video.title.take(140),
                            "subtitle" to video.channelName.take(80),
                            "thumbnailUrl" to video.thumbnailUrl.take(500),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                    if (wasLiked) {
                        runCatching { likeDoc.delete().await() }
                    }
                } ?: throw IllegalStateException("Network timeout saving dislike.")
            }

            val dislikeTxOk = runCatching {
                withTimeoutOrNull(6_000L) {
                    db.runTransaction { tx ->
                        val videoSnap = tx.get(videoRef)
                        if (videoSnap.exists()) {
                            val curDislikes = videoSnap.getLong("dislikesCount") ?: 0L
                            val curLikes = videoSnap.getLong("likesCount") ?: 0L
                            val nextDislikes = if (wasDisliked) (curDislikes - 1L).coerceAtLeast(0L) else curDislikes + 1L
                            val updates = mutableMapOf<String, Any>(
                                "dislikesCount" to nextDislikes,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                            if (!wasDisliked && wasLiked) {
                                updates["likesCount"] = (curLikes - 1L).coerceAtLeast(0L)
                            }
                            tx.update(videoRef, updates)
                        }
                    }.await()
                    true
                } ?: false
            }.onFailure { err ->
                handleFirestoreError(err, OperationType.UPDATE, docPath)
            }.getOrDefault(false)
            if (!dislikeTxOk && !wasDisliked) {
                runCatching {
                    videoRef.update(
                        mapOf(
                            "dislikesCount" to FieldValue.increment(1L),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }.onFailure { err ->
                    handleFirestoreError(err, OperationType.UPDATE, docPath)
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementVideoShare(video: VideoPost): Result<Unit> {
        if (video.id.isBlank() || video.id.startsWith("shared_") || currentUserIdOrNull() == null) {
            return Result.success(Unit)
        }
        val docPath = "videos/${video.id}"
        return try {
            requireUserId()
            db.collection("videos").document(video.id)
                .update(
                    mapOf(
                        "sharesCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleLibraryBookmark(
        video: VideoPost,
        entryType: LibraryEntryType,
        currentlySaved: Boolean,
    ): Result<Unit> {
        val prefix = when (entryType) {
            LibraryEntryType.WATCH_LATER -> "watchlater"
            LibraryEntryType.SAVED -> "saved"
            else -> entryType.name.lowercase()
        }
        var docPath = "users/library"
        return try {
            val uid = requireUserId()
            val safeVid = sanitizeDocIdSegment(video.id)
            val docRef = db.collection("users").document(uid)
                .collection("library").document("${prefix}_$safeVid")
            docPath = docRef.path
            if (currentlySaved) {
                docRef.delete().await()
            } else {
                docRef.set(
                    mapOf(
                        "entryType" to entryType.name,
                        "targetId" to video.id,
                        "title" to video.title.take(140),
                        "subtitle" to video.channelName.take(80),
                        "thumbnailUrl" to video.thumbnailUrl.take(500),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleSubscription(
        channelId: String,
        channelName: String,
        channelAvatarUrl: String,
        currentSubsCount: Long,
        currentlySubscribed: Boolean,
        fallbackOwnerId: String = "",
    ): Result<SubscriptionToggleResult> {
        val safeChannelId = sanitizeDocIdSegment(channelId)
            .takeIf { channelId.isNotBlank() }.orEmpty()
        val safeFallbackOwner = sanitizeDocIdSegment(fallbackOwnerId)
            .takeIf { fallbackOwnerId.isNotBlank() }.orEmpty()
        val canonicalChannelId = safeChannelId.ifBlank { safeFallbackOwner }
        if (canonicalChannelId.isBlank()) {
            return Result.failure(IllegalArgumentException("Channel ID missing."))
        }
        val docPath = "users/library/sub_$canonicalChannelId"
        return try {
            val uid = requireUserId()
            val libraryCol = db.collection("users").document(uid).collection("library")
            val subRef = libraryCol.document("sub_$canonicalChannelId")
            val altSubRef = if (safeFallbackOwner.isNotBlank() && safeFallbackOwner != canonicalChannelId) {
                libraryCol.document("sub_$safeFallbackOwner")
            } else {
                null
            }

            val wasSubscribed = runCatching {
                val primaryExists = withTimeoutOrNull(4500L) { subRef.get().await().exists() }
                val altExists = if (altSubRef != null) {
                    withTimeoutOrNull(3000L) { altSubRef.get().await().exists() }
                } else {
                    false
                }
                if (primaryExists == null) {
                    currentlySubscribed
                } else {
                    primaryExists || (altExists == true)
                }
            }.getOrDefault(currentlySubscribed)

            val nowSubscribed = !wasSubscribed
            if (wasSubscribed) {
                withTimeoutOrNull(10_000L) {
                    subRef.delete().await()
                    altSubRef?.delete()?.await()
                } ?: throw IllegalStateException("Network timeout updating subscription.")
            } else {
                val subPayload = mapOf(
                    "entryType" to LibraryEntryType.SUBSCRIPTION.name,
                    "targetId" to canonicalChannelId,
                    "title" to channelName.trim().ifBlank { "Creator" }.take(140),
                    "subtitle" to "Subscribed",
                    "thumbnailUrl" to channelAvatarUrl.trim().take(500),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                withTimeoutOrNull(10_000L) { subRef.set(subPayload).await() }
                    ?: throw IllegalStateException("Network timeout saving subscription.")
            }

            // Update creator's channel subscriber count (+1 / -1) atomically in Firestore
            val primaryChannelRef = db.collection("channels").document(canonicalChannelId)
            val fallbackChannelRef = if (safeFallbackOwner.isNotBlank() && safeFallbackOwner != canonicalChannelId) {
                db.collection("channels").document(safeFallbackOwner)
            } else {
                null
            }
            val stubChannelRef = db.collection("channels").document(canonicalChannelId)
            val sanitizedHandle = "@" + channelName
                .replace(Regex("[^a-zA-Z0-9_]"), "")
                .take(24)
                .ifBlank { "creator" }
            val delta = if (nowSubscribed) 1L else -1L
            val expectedFallbackCount = (currentSubsCount + delta).coerceAtLeast(if (nowSubscribed) 1L else 0L)

            var resolvedNextCount: Long? = try {
                withTimeoutOrNull(10_000L) {
                    db.runTransaction { tx ->
                        val primarySnap = tx.get(primaryChannelRef)
                        val fallbackSnap = fallbackChannelRef?.let { tx.get(it) }
                        val targetRef: com.google.firebase.firestore.DocumentReference?
                        val targetSnap: DocumentSnapshot?
                        when {
                            primarySnap.exists() -> {
                                targetRef = primaryChannelRef
                                targetSnap = primarySnap
                            }
                            fallbackSnap != null && fallbackSnap.exists() -> {
                                targetRef = fallbackChannelRef
                                targetSnap = fallbackSnap
                            }
                            else -> {
                                targetRef = null
                                targetSnap = null
                            }
                        }

                        if (targetRef != null && targetSnap != null) {
                            val snapCount = targetSnap.getLong("subscribersCount") ?: 0L
                            val baseCount = if (nowSubscribed) maxOf(snapCount, currentSubsCount) else maxOf(snapCount, currentSubsCount)
                            val nextCount = (baseCount + delta).coerceAtLeast(if (nowSubscribed) 1L else 0L)
                            tx.update(
                                targetRef,
                                mapOf(
                                    "subscribersCount" to nextCount,
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            )
                            nextCount
                        } else {
                            val initCount = if (nowSubscribed) 1L else 0L
                            tx.set(
                                stubChannelRef,
                                mapOf(
                                    "ownerId" to canonicalChannelId,
                                    "name" to channelName.trim().ifBlank { "Creator" }.take(80),
                                    "handle" to sanitizedHandle,
                                    "avatarUrl" to channelAvatarUrl.trim().take(500),
                                    "bio" to "Official SnackLink Creator Channel",
                                    "subscribersCount" to initCount,
                                    "videosCount" to 0L,
                                    "publicChannel" to true,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            )
                            initCount
                        }
                    }.await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, "channels/$canonicalChannelId")
                null
            }

            if (resolvedNextCount == null) {
                val directUpdated = runCatching {
                    val primarySnap = withTimeoutOrNull(4500L) { primaryChannelRef.get().await() }
                    val fallbackSnap = if (primarySnap?.exists() != true && fallbackChannelRef != null) {
                        withTimeoutOrNull(4000L) { fallbackChannelRef.get().await() }
                    } else {
                        null
                    }
                    val targetRef: com.google.firebase.firestore.DocumentReference?
                    val existingSnap: DocumentSnapshot?
                    when {
                        primarySnap?.exists() == true -> {
                            targetRef = primaryChannelRef
                            existingSnap = primarySnap
                        }
                        fallbackSnap?.exists() == true -> {
                            targetRef = fallbackChannelRef
                            existingSnap = fallbackSnap
                        }
                        else -> {
                            targetRef = null
                            existingSnap = null
                        }
                    }
                    if (targetRef != null && existingSnap != null) {
                        val snapCount = existingSnap.getLong("subscribersCount") ?: 0L
                        val base = maxOf(snapCount, currentSubsCount)
                        val clampedNext = (base + delta).coerceAtLeast(if (nowSubscribed) 1L else 0L)
                        val incOk = runCatching {
                            targetRef.update(
                                mapOf(
                                    "subscribersCount" to FieldValue.increment(delta),
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            ).await()
                            true
                        }.getOrDefault(false)
                        if (!incOk) {
                            targetRef.update(
                                mapOf(
                                    "subscribersCount" to clampedNext,
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            ).await()
                        }
                        clampedNext
                    } else {
                        val initCount = if (nowSubscribed) 1L else 0L
                        stubChannelRef.set(
                            mapOf(
                                "ownerId" to canonicalChannelId,
                                "name" to channelName.trim().ifBlank { "Creator" }.take(80),
                                "handle" to sanitizedHandle,
                                "avatarUrl" to channelAvatarUrl.trim().take(500),
                                "bio" to "Official SnackLink Creator Channel",
                                "subscribersCount" to initCount,
                                "videosCount" to 0L,
                                "publicChannel" to true,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                            com.google.firebase.firestore.SetOptions.merge(),
                        ).await()
                        initCount
                    }
                }
                directUpdated.onSuccess { count -> resolvedNextCount = count }
                directUpdated.onFailure { err ->
                    handleFirestoreError(err, OperationType.UPDATE, "channels/$canonicalChannelId")
                }
            }

            val finalCount = resolvedNextCount ?: expectedFallbackCount
            Result.success(SubscriptionToggleResult(isSubscribed = nowSubscribed, subscribersCount = finalCount))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addComment(
        videoId: String,
        userProfile: UserProfile?,
        commentText: String,
    ): Result<Unit> {
        var docPath = "videos/$videoId/comments"
        return try {
            val uid = requireUserId()
            val cleanText = commentText.trim().take(500)
            require(cleanText.isNotEmpty()) { "Comment cannot be empty." }

            val videoRef = db.collection("videos").document(videoId)
            val videoSnap = withTimeoutOrNull(10_000L) { videoRef.get().await() }
                ?: error("Timed out connecting to server.")
            require(videoSnap.exists()) { "This video is no longer available." }

            val commentId = "c_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val commentRef = videoRef.collection("comments").document(commentId)
            docPath = commentRef.path

            val authorName = (userProfile?.displayName ?: auth.currentUser?.displayName ?: "Viewer")
                .trim().take(80).ifBlank { "Viewer" }
            val avatarUrl = (userProfile?.photoUrl ?: auth.currentUser?.photoUrl?.toString() ?: "").take(500)

            withTimeoutOrNull(10_000L) {
                commentRef.set(
                    mapOf(
                        "videoId" to videoId,
                        "userId" to uid,
                        "authorName" to authorName,
                        "authorAvatarUrl" to avatarUrl,
                        "text" to cleanText,
                        "likesCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } ?: error("Timed out saving comment.")

            runCatching {
                withTimeoutOrNull(6_000L) {
                    videoRef.update(
                        mapOf(
                            "commentsCount" to FieldValue.increment(1L),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun publishCommunityPost(
        channel: ChannelProfile?,
        userProfile: UserProfile?,
        content: String,
        linkedYoutubeUrl: String,
    ): Result<Unit> {
        var docPath = "posts"
        return try {
            val uid = requireUserId()
            val cleanContent = content.trim().take(500)
            require(cleanContent.isNotEmpty()) { "Post content cannot be empty." }

            val postId = "post_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val postRef = db.collection("posts").document(postId)
            docPath = postRef.path

            val payload = mapOf(
                "ownerId" to uid,
                "channelName" to (channel?.name ?: userProfile?.displayName ?: "Creator").take(80).ifBlank { "Creator" },
                "channelAvatarUrl" to (channel?.avatarUrl ?: userProfile?.photoUrl ?: "").take(500),
                "content" to cleanContent,
                "linkedYoutubeUrl" to linkedYoutubeUrl.trim().take(300),
                "visibility" to "public",
                "likesCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            withTimeoutOrNull(10_000L) { postRef.set(payload).await() }
                ?: error("Timed out publishing post.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateChannelProfile(
        name: String,
        handle: String,
        bio: String,
        avatarUrl: String? = null,
    ): Result<Unit> {
        var docPath = "channels"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            val rawHandle = handle.trim().let { if (it.startsWith("@")) it else "@$it" }.take(40)
            val cleanBio = bio.trim().take(300)
            require(cleanName.isNotEmpty()) { "Channel name is required." }
            require(rawHandle.length >= 2) { "Handle must be at least 2 characters." }

            val remoteAvatar = avatarUrl
                ?.trim()
                ?.takeIf { it.isEmpty() || it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                ?.take(500)

            val channelRef = db.collection("channels").document(uid)
            docPath = channelRef.path
            val channelSnap = runCatching { withTimeoutOrNull(4_000L) { channelRef.get().await() } }.getOrNull()
            if (channelSnap?.exists() == true) {
                val updates = mutableMapOf<String, Any>(
                    "name" to cleanName,
                    "handle" to rawHandle,
                    "bio" to cleanBio,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (remoteAvatar != null) {
                    updates["avatarUrl"] = remoteAvatar
                }
                withTimeoutOrNull(10_000L) { channelRef.update(updates).await() }
            } else {
                withTimeoutOrNull(10_000L) {
                    channelRef.set(
                        mapOf(
                            "ownerId" to uid,
                            "name" to cleanName,
                            "handle" to rawHandle,
                            "avatarUrl" to (remoteAvatar ?: auth.currentUser?.photoUrl?.toString().orEmpty().take(500)),
                            "bio" to cleanBio,
                            "subscribersCount" to 0L,
                            "videosCount" to 0L,
                            "publicChannel" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                }
            }

            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val userSnap = runCatching { withTimeoutOrNull(4_000L) { userRef.get().await() } }.getOrNull()
            if (userSnap?.exists() == true) {
                val userUpdates = mutableMapOf<String, Any>(
                    "displayName" to cleanName,
                    "handle" to rawHandle,
                    "bio" to cleanBio,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (remoteAvatar != null) {
                    userUpdates["photoUrl"] = remoteAvatar
                }
                withTimeoutOrNull(10_000L) { userRef.update(userUpdates).await() }
            } else {
                withTimeoutOrNull(10_000L) {
                    userRef.set(
                        mapOf(
                            "userId" to uid,
                            "displayName" to cleanName,
                            "handle" to rawHandle,
                            "email" to auth.currentUser?.email.orEmpty(),
                            "photoUrl" to (remoteAvatar ?: auth.currentUser?.photoUrl?.toString().orEmpty().take(500)),
                            "bio" to cleanBio,
                            "preferredLanguage" to "English",
                            "preferredQuality" to "Auto",
                            "autoplayEnabled" to true,
                            "dataSaverEnabled" to false,
                            "notificationsEnabled" to true,
                            "withdrawnPkr" to 0.0,
                            "bonusStarsPkr" to 0.0,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserPreferences(
        preferredLanguage: String,
        preferredQuality: String,
        autoplayEnabled: Boolean,
        dataSaverEnabled: Boolean,
        notificationsEnabled: Boolean,
    ): Result<Unit> {
        var docPath = "users"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            withTimeoutOrNull(10_000L) {
                userRef.update(
                    mapOf(
                        "preferredLanguage" to preferredLanguage,
                        "preferredQuality" to preferredQuality,
                        "autoplayEnabled" to autoplayEnabled,
                        "dataSaverEnabled" to dataSaverEnabled,
                        "notificationsEnabled" to notificationsEnabled,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearWatchHistory(historyIds: List<String>): Result<Unit> {
        var docPath = "users/library"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("library")
            docPath = col.path
            val cleanIds = historyIds.filter { it.isNotBlank() }.distinct()
            cleanIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { entryId -> batch.delete(col.document(entryId)) }
                withTimeoutOrNull(10_000L) { batch.commit().await() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVideo(videoId: String): Result<Unit> {
        val docPath = "videos/$videoId"
        return try {
            val uid = requireUserId()
            withTimeoutOrNull(10_000L) {
                db.collection("videos").document(videoId).delete().await()
            } ?: error("Timed out deleting video.")
            val channelRef = db.collection("channels").document(uid)
            val snap = runCatching { withTimeoutOrNull(6_000L) { channelRef.get().await() } }.getOrNull()
            val currentCount = snap?.getLong("videosCount") ?: 0L
            if (snap?.exists() == true && currentCount > 0L) {
                runCatching {
                    withTimeoutOrNull(6_000L) {
                        channelRef.update(
                            mapOf(
                                "videosCount" to (currentCount - 1L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }


    suspend fun resetOwnedExternalYouTubeViews(): Result<Unit> {
        val uid = currentUserIdOrNull() ?: return Result.success(Unit)
        return try {
            val snaps = withTimeoutOrNull(8_000L) {
                db.collection("videos").whereEqualTo("ownerId", uid).limit(50).get().await()
            } ?: return Result.success(Unit)
            for (doc in snaps.documents) {
                val curViews = doc.getLong("viewsCount") ?: 0L
                val realAppViews = ((doc.getLong("shortViewsCount") ?: 0L) +
                    (doc.getLong("longHalfViewsCount") ?: 0L) +
                    (doc.getLong("longFullViewsCount") ?: 0L)).coerceAtLeast(0L)
                if (curViews > realAppViews) {
                    runCatching {
                        withTimeoutOrNull(4_000L) {
                            doc.reference.update(
                                mapOf(
                                    "viewsCount" to realAppViews,
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            ).await()
                        }
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

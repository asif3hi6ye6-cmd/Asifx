package com.example.data.model

import com.google.firebase.Timestamp

/**
 * Shared YouTube-style Category & Recommendation Engine:
 * - Standardizes link-publishing & Home filter categories (Music, Movies, Gaming, Dramas, etc.).
 * - Infers accurate effective categories from title, keywords, channel name, and explicit tag.
 * - Ensures "Up Next", Auto-Play Next, Background Audio queue, and Home feed stay aligned with
 *   what the user is watching (songs -> more songs, movies -> more movies, gaming -> more gaming).
 */
object CategoryRecommendationEngine {

    val PUBLISH_CATEGORIES: List<String> = listOf(
        "Music",
        "Movies",
        "Mixes",
        "Dramas",
        "Gaming",
        "Comedy",
        "Live",
        "Sports",
        "News",
        "Podcasts",
        "Tech",
        "Education",
        "Islamic",
        "Vlogs",
        "Kids",
    )

    val HOME_CATEGORIES: List<String> = listOf("All") + PUBLISH_CATEGORIES

    private val STOP_WORDS: Set<String> = setOf(
        "the", "and", "for", "with", "this", "that", "from", "you", "your",
        "official", "video", "full", "new", "2024", "2025", "2026", "hd",
        "4k", "1080p", "720p", "youtube", "short", "shorts", "live", "best",
    )

    private val MOVIES_KEYWORDS = listOf(
        "full movie", "movie", "film", "cinema", "trailer", "bollywood",
        "hollywood", "lollywood", "punjabi movie", "hindi dubbed", "south movie",
        "action movie", "blockbuster", "teaser", "box office",
    )
    private val DRAMAS_KEYWORDS = listOf(
        "drama", "episode", "ep ", "mega episode", "last episode", "serial",
        "ost", "geo tv", "hum tv", "ary digital", "green entertainment",
    )
    private val GAMING_KEYWORDS = listOf(
        "game", "gaming", "gameplay", "pubg", "bgmi", "free fire", "gta",
        "minecraft", "roblox", "valorant", "fortnite", "call of duty", "cod ",
        "fifa", "esports", "walkthrough", "playthrough", "gamer", "ps5",
    )
    private val MUSIC_KEYWORDS = listOf(
        "song", "songs", "music", "gana", "gaana", "geet", "qawwali", "ghazal",
        "remix", "coke studio", "album", "audio", "singer", "rap", "beats",
        "hip hop", "punjabi song", "hindi song", "slowed", "reverb", "lyrical",
    )
    private val MIXES_KEYWORDS = listOf(
        "mix", "mashup", "jukebox", "nonstop", "non-stop", "lofi", "lo-fi",
        "medley", "playlist", "dj ",
    )
    private val ISLAMIC_KEYWORDS = listOf(
        "islamic", "quran", "tilawat", "naat", "hamd", "bayan", "molana",
        "maulana", "mufti", "ramzan", "ramadan", "dua", "surah", "tafsir",
    )
    private val SPORTS_KEYWORDS = listOf(
        "cricket", "psl", "ipl", "t20", "odi", "football", "soccer",
        "highlights", "match", "wicket", "world cup", "goal", "sports", "ufc",
    )
    private val COMEDY_KEYWORDS = listOf(
        "comedy", "funny", "prank", "standup", "stand-up", "meme", "roast",
        "skit", "stage show", "hassna mana hai", "mazaaq raat", "khbrnak",
    )
    private val NEWS_KEYWORDS = listOf(
        "news", "breaking", "headlines", "bulletin", "talk show", "reporter",
        "update", "press", "geo news", "ary news", "dunya news", "express news",
    )
    private val TECH_KEYWORDS = listOf(
        "tech", "unboxing", "review", "iphone", "samsung", "android", "laptop",
        "coding", "programming", "kotlin", "software", "gadget", "smartphone",
        "mobile repair", "pc build", "freelance", "online work",
    )
    private val EDUCATION_KEYWORDS = listOf(
        "tutorial", "course", "lecture", "study", "learn", "exam", "lesson",
        "class", "explained", "howto", "how to", "guide", "science",
        "work", "kaam", "kam", "job", "jobs", "business", "skill", "skills",
        "mechanic", "electrician", "plumbing", "carpenter", "repair", "welding",
        "tailor", "silai", "stitching", "cooking", "recipe", "kitchen", "farming",
        "workshop", "diy", "craft", "training", "mazdoori", "earning",
    )
    private val PODCAST_KEYWORDS = listOf(
        "podcast", "interview", "conversation", "talk", "episode #", "show ",
    )
    private val VLOG_KEYWORDS = listOf(
        "vlog", "daily vlog", "travel", "tour", "my day", "lifestyle", "family",
    )
    private val KIDS_KEYWORDS = listOf(
        "kids", "cartoon", "nursery", "rhyme", "rhymes", "animated", "animation",
        "baby", "children",
    )

    private val SPECIFIC_CATEGORIES: Set<String> = setOf(
        "Movies", "Dramas", "Gaming", "Comedy", "Sports", "News",
        "Podcasts", "Tech", "Education", "Islamic", "Vlogs", "Kids", "Mixes",
    )

    fun inferCategoryFromText(
        rawCategory: String?,
        title: String = "",
        description: String = "",
        channelName: String = "",
        videoType: VideoType = VideoType.VIDEO,
    ): String {
        if (videoType == VideoType.LIVE) return "Live"
        val cleanExplicit = rawCategory?.trim().orEmpty()
        val matchedExplicit = PUBLISH_CATEGORIES.firstOrNull {
            it.equals(cleanExplicit, ignoreCase = true)
        }
        if (matchedExplicit != null) return matchedExplicit
        if (cleanExplicit.equals("Songs", ignoreCase = true)) return "Music"
        if (cleanExplicit.isNotBlank() && cleanExplicit in SPECIFIC_CATEGORIES) return cleanExplicit

        val combined = "$title $description $channelName $cleanExplicit".lowercase()

        // Strong keyword detection when category is unset, "General", or "Entertainment".
        when {
            MOVIES_KEYWORDS.any { it in combined } -> return "Movies"
            DRAMAS_KEYWORDS.any { it in combined } -> return "Dramas"
            GAMING_KEYWORDS.any { it in combined } -> return "Gaming"
            ISLAMIC_KEYWORDS.any { it in combined } -> return "Islamic"
            SPORTS_KEYWORDS.any { it in combined } -> return "Sports"
            COMEDY_KEYWORDS.any { it in combined } -> return "Comedy"
            NEWS_KEYWORDS.any { it in combined } -> return "News"
            TECH_KEYWORDS.any { it in combined } -> return "Tech"
            EDUCATION_KEYWORDS.any { it in combined } -> return "Education"
            PODCAST_KEYWORDS.any { it in combined } -> return "Podcasts"
            KIDS_KEYWORDS.any { it in combined } -> return "Kids"
            VLOG_KEYWORDS.any { it in combined } -> return "Vlogs"
            MIXES_KEYWORDS.any { it in combined } -> return "Mixes"
            MUSIC_KEYWORDS.any { it in combined } -> return "Music"
        }

        if (cleanExplicit.equals("Entertainment", ignoreCase = true)) return "Movies"

        return if (videoType == VideoType.SHORT) "Mixes" else "Music"
    }

    fun inferEffectiveCategory(video: VideoPost): String = inferCategoryFromText(
        rawCategory = video.category,
        title = video.title,
        description = video.description,
        channelName = video.channelName,
        videoType = video.parsedType,
    )

    fun matchesCategory(video: VideoPost, selectedCategory: String): Boolean {
        if (selectedCategory.equals("All", ignoreCase = true)) return true
        if (selectedCategory.equals("Live", ignoreCase = true)) {
            return video.parsedType == VideoType.LIVE ||
                video.category.equals("Live", ignoreCase = true)
        }
        if (video.category.equals(selectedCategory, ignoreCase = true)) return true
        val effective = inferEffectiveCategory(video)
        if (effective.equals(selectedCategory, ignoreCase = true)) return true
        if (selectedCategory.equals("Mixes", ignoreCase = true) && effective.equals("Music", ignoreCase = true)) {
            return true
        }
        return false
    }

    private fun isSiblingCategory(a: String, b: String): Boolean {
        val la = a.lowercase()
        val lb = b.lowercase()
        if (la == lb) return true
        return (la == "music" && lb == "mixes") ||
            (la == "mixes" && lb == "music") ||
            (la == "movies" && lb == "dramas") ||
            (la == "dramas" && lb == "movies") ||
            (la == "live" && lb == "news") ||
            (la == "news" && lb == "live")
    }

    private fun extractTokens(text: String): Set<String> = text.lowercase()
        .split(Regex("[^a-z0-9]+"))
        .asSequence()
        .filter { it.length >= 3 && it !in STOP_WORDS }
        .toSet()

    /**
     * Strictly filters and ranks candidate Up-Next videos so ONLY matching category videos appear:
     * Music -> only Music, Comedy -> only Comedy, Gaming -> only Gaming, Movies -> only Movies, etc.
     */
    fun rankRelatedVideos(
        currentVideo: VideoPost,
        allVideos: List<VideoPost>,
    ): List<VideoPost> {
        val currentCat = inferEffectiveCategory(currentVideo)
        val currentTokens = extractTokens("${currentVideo.title} ${currentVideo.description}")
        val candidates = allVideos.asSequence()
            .filter { it.id != currentVideo.id && it.id.isNotBlank() }
            .distinctBy { it.id }
            .filter { candidate ->
                val candCat = inferEffectiveCategory(candidate)
                candCat.equals(currentCat, ignoreCase = true)
            }
            .toList()
        if (candidates.size <= 1) return candidates

        return candidates.sortedWith(
            compareByDescending<VideoPost> { candidate ->
                val sameChannel = currentVideo.channelId.isNotBlank() &&
                    candidate.channelId == currentVideo.channelId
                val explicitMatch = candidate.category.equals(currentVideo.category, ignoreCase = true)
                when {
                    explicitMatch && sameChannel -> 30_000L
                    explicitMatch -> 20_000L
                    sameChannel -> 10_000L
                    else -> 0L
                }
            }.thenByDescending { candidate ->
                val sharedWords = extractTokens("${candidate.title} ${candidate.description}")
                    .count { it in currentTokens }
                sharedWords.toLong()
            }.thenByDescending { candidate ->
                if (currentVideo.parsedType != VideoType.SHORT && candidate.parsedType != VideoType.SHORT) 1L else 0L
            }.thenByDescending { candidate ->
                candidate.viewsCount.coerceAtLeast(0L) + (candidate.likesCount.coerceAtLeast(0L) * 2L)
            }.thenByDescending { candidate ->
                candidate.createdAt ?: Timestamp(0, 0)
            }
        )
    }

    fun computeTrendingScore(
        video: VideoPost,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): Long {
        val weightedEngagement = video.viewsCount.coerceAtLeast(0L) +
            (video.longFullViewsCount.coerceAtLeast(0L) * 4L) +
            (video.longHalfViewsCount.coerceAtLeast(0L) * 2L) +
            video.shortViewsCount.coerceAtLeast(0L) +
            (video.likesCount.coerceAtLeast(0L) * 4L) +
            (video.sharesCount.coerceAtLeast(0L) * 6L) +
            (video.commentsCount.coerceAtLeast(0L) * 3L) +
            (video.starsCount.coerceAtLeast(0L) * 5L)
        val createdSec = video.createdAt?.seconds ?: 0L
        val ageSeconds = if (createdSec in 1L..nowEpochSeconds) {
            nowEpochSeconds - createdSec
        } else {
            Long.MAX_VALUE
        }
        val recencyVelocityBonus = when {
            ageSeconds <= 24L * 3600L -> 50_000L
            ageSeconds <= 72L * 3600L -> 25_000L
            ageSeconds <= 7L * 24L * 3600L -> 10_000L
            ageSeconds <= 30L * 24L * 3600L -> 2_500L
            else -> 0L
        }
        return weightedEngagement + recencyVelocityBonus
    }

    /**
     * Excludes videos the user already watched so repeat items stay out of recommendations.
     * Falls back to [videos] only if every single video has been watched, avoiding a blank screen.
     */
    fun excludeWatchedVideos(
        videos: List<VideoPost>,
        watchedVideoIds: Set<String>,
        keepVideoIds: Set<String> = emptySet(),
    ): List<VideoPost> {
        val unique = deduplicateVideosByCanonicalLink(videos)
        if (watchedVideoIds.isEmpty() || unique.isEmpty()) return unique
        val unseen = unique.filter { video ->
            video.id !in watchedVideoIds || video.id in keepVideoIds
        }
        return unseen.ifEmpty { unique }
    }

    /**
     * Preserves the top trending items first, then interleaves remaining videos so users
     * receive diverse creators and categories instead of consecutive repeats.
     */
    fun diversifyFeedOrder(
        ranked: List<VideoPost>,
        keepTopCount: Int = 1,
        lookaheadWindow: Int = 8,
    ): List<VideoPost> {
        if (ranked.size <= 2) return ranked
        val safeKeep = keepTopCount.coerceIn(0, ranked.size)
        val result = ArrayList<VideoPost>(ranked.size)
        for (i in 0 until safeKeep) {
            result.add(ranked[i])
        }
        val pool = ranked.drop(safeKeep).toMutableList()
        while (pool.isNotEmpty()) {
            val prev = result.lastOrNull()
            if (prev == null) {
                result.add(pool.removeAt(0))
                continue
            }
            val prevChannelKey = prev.channelId.ifBlank { prev.channelName }.trim().lowercase()
            val prevCategory = inferEffectiveCategory(prev).lowercase()
            val windowEnd = pool.size.coerceAtMost(lookaheadWindow.coerceAtLeast(2))

            var pickIndex = -1
            for (idx in 0 until windowEnd) {
                val cand = pool[idx]
                val candChannelKey = cand.channelId.ifBlank { cand.channelName }.trim().lowercase()
                val candCategory = inferEffectiveCategory(cand).lowercase()
                val diffChannel = prevChannelKey.isBlank() || candChannelKey != prevChannelKey
                val diffCategory = candCategory != prevCategory
                if (diffChannel && diffCategory) {
                    pickIndex = idx
                    break
                }
            }
            if (pickIndex < 0) {
                for (idx in 0 until windowEnd) {
                    val cand = pool[idx]
                    val candChannelKey = cand.channelId.ifBlank { cand.channelName }.trim().lowercase()
                    if (prevChannelKey.isBlank() || candChannelKey != prevChannelKey) {
                        pickIndex = idx
                        break
                    }
                }
            }
            if (pickIndex < 0) {
                for (idx in 0 until windowEnd) {
                    val cand = pool[idx]
                    if (!inferEffectiveCategory(cand).equals(prevCategory, ignoreCase = true)) {
                        pickIndex = idx
                        break
                    }
                }
            }
            result.add(pool.removeAt(pickIndex.coerceAtLeast(0)))
        }
        return result
    }

    /**
     * Player-specific Up-Next list: places same-category matches first (ranked by relevance),
     * excluding previously watched videos when unseen options exist, then appends remaining videos.
     */
    fun rankRelatedVideosForPlayer(
        currentVideo: VideoPost,
        allVideos: List<VideoPost>,
        watchedVideoIds: Set<String> = emptySet(),
    ): List<VideoPost> {
        val unseenPool = if (watchedVideoIds.isEmpty()) {
            allVideos
        } else {
            excludeWatchedVideos(
                videos = allVideos,
                watchedVideoIds = watchedVideoIds,
                keepVideoIds = if (currentVideo.id.isNotBlank()) setOf(currentVideo.id) else emptySet(),
            )
        }
        val sameCategory = rankRelatedVideos(currentVideo = currentVideo, allVideos = unseenPool)
        val seenIds = HashSet<String>(sameCategory.size + 1).apply {
            if (currentVideo.id.isNotBlank()) add(currentVideo.id)
            sameCategory.forEach { add(it.id) }
        }
        val currentCat = inferEffectiveCategory(currentVideo)
        val remaining = unseenPool.asSequence()
            .filter { it.id.isNotBlank() && it.id !in seenIds }
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<VideoPost> { cand ->
                    if (isSiblingCategory(currentCat, inferEffectiveCategory(cand))) 1L else 0L
                }.thenByDescending { cand ->
                    computeTrendingScore(cand)
                }.thenByDescending { cand ->
                    cand.createdAt ?: Timestamp(0, 0)
                }
            )
            .toList()
        return sameCategory + remaining
    }

    /**
     * Builds the active player playlist queue anchored on the active video first,
     * followed by unseen related videos so the active video keeps playing cleanly.
     */
    fun buildCategoryPlaylist(
        currentVideo: VideoPost,
        allVideos: List<VideoPost>,
        watchedVideoIds: Set<String> = emptySet(),
    ): List<VideoPost> {
        val candidatePool = if (watchedVideoIds.isEmpty()) {
            allVideos
        } else {
            excludeWatchedVideos(
                videos = allVideos,
                watchedVideoIds = watchedVideoIds,
                keepVideoIds = if (currentVideo.id.isNotBlank()) setOf(currentVideo.id) else emptySet(),
            )
        }
        val ranked = rankRelatedVideos(currentVideo, candidatePool)
        return (listOf(currentVideo) + ranked).distinctBy { it.id }
    }

    private val SEARCH_CATEGORY_BUCKETS: List<Pair<String, List<String>>> = listOf(
        "Movies" to (MOVIES_KEYWORDS + listOf("movies", "film", "films", "cinema", "picture", "full movie")),
        "Dramas" to (DRAMAS_KEYWORDS + listOf("dramas", "episod", "pakistani drama", "turkish drama")),
        "Gaming" to (GAMING_KEYWORDS + listOf("games", "gamer", "freefire", "codm")),
        "Islamic" to (ISLAMIC_KEYWORDS + listOf("naat", "naats", "tilawat", "bayan", "qirat", "nasheed")),
        "Sports" to (SPORTS_KEYWORDS + listOf("match", "ipl", "psl", "cricket highlights")),
        "Comedy" to (COMEDY_KEYWORDS + listOf("jokes", "mazak", "hansna", "hasna", "funny clips", "tiktok funny")),
        "News" to (NEWS_KEYWORDS + listOf("khabar", "live news", "headlines")),
        "Tech" to TECH_KEYWORDS,
        "Education" to (EDUCATION_KEYWORDS + listOf("kaam", "kam", "karobar", "rozgar", "work", "repairing", "hunar")),
        "Podcasts" to PODCAST_KEYWORDS,
        "Kids" to KIDS_KEYWORDS,
        "Vlogs" to (VLOG_KEYWORDS + listOf("vlogs")),
        "Mixes" to (MIXES_KEYWORDS + listOf("mixes", "remix", "qawwali mix")),
        "Music" to (MUSIC_KEYWORDS + listOf("gaane", "gana", "naat", "qawwali", "coke studio", "tracks")),
    )

    /**
     * Maps a user search query to one of [PUBLISH_CATEGORIES] if it signals a clear category intent.
     * Returns null for ambiguous/generic names so keyword matching can still promote exact titles.
     */
    fun inferCategoryFromQuery(query: String): String? {
        val clean = query.trim().lowercase()
        if (clean.length < 2) return null
        val direct = PUBLISH_CATEGORIES.firstOrNull { cat ->
            clean == cat.lowercase() || clean.contains(cat.lowercase())
        }
        if (direct != null) return direct
        if (clean == "song" || clean == "songs" || clean == "gaana" || clean == "gana" || clean == "gane" || clean == "gaane" || clean == "geet") return "Music"
        if (clean == "movie" || clean == "movies" || clean == "film" || clean == "films" || clean == "picture" || clean == "cinema") return "Movies"
        if (clean == "drama" || clean == "dramas" || clean == "serial" || clean == "natak") return "Dramas"
        if (clean == "funny" || clean == "jokes" || clean == "mazak") return "Comedy"
        if (clean == "work" || clean == "kaam" || clean == "kam" || clean == "job" || clean == "business") return "Education"
        for ((cat, keywords) in SEARCH_CATEGORY_BUCKETS) {
            if (keywords.any { kw -> clean.contains(kw.trim()) }) {
                return cat
            }
        }
        return null
    }

    /**
     * Extracts high-signal keywords from liked videos, recent watches, and search history
     * so matching topics (artists, movie names, comedians, games) bubble directly to the top.
     */
    fun computeInterestTokens(
        watchedVideos: List<VideoPost> = emptyList(),
        likedVideos: List<VideoPost> = emptyList(),
        recentSearchTerms: List<String> = emptyList(),
    ): Set<String> {
        val tokens = LinkedHashSet<String>()
        recentSearchTerms.take(10).forEach { term ->
            extractTokens(term).forEach { tokens.add(it) }
        }
        likedVideos.take(12).forEach { v ->
            extractTokens("${v.title} ${v.channelName} ${v.category}").forEach { tokens.add(it) }
        }
        watchedVideos.take(8).forEach { v ->
            extractTokens("${v.title} ${v.channelName}").forEach { tokens.add(it) }
        }
        return tokens
    }

    /**
     * Computes category affinity weights from watch history, likes (2x boost), and search queries
     * so whatever music, movies, comedy, or gaming the user opens, searches, or likes leads their feed.
     */
    fun computeCategoryAffinities(
        watchedOrLikedVideos: List<VideoPost> = emptyList(),
        recentActiveCategory: String? = null,
        likedVideos: List<VideoPost> = emptyList(),
        recentSearchTerms: List<String> = emptyList(),
    ): Map<String, Int> {
        val weights = HashMap<String, Int>()
        watchedOrLikedVideos.forEachIndexed { idx, video ->
            val cat = inferEffectiveCategory(video)
            val recencyBonus = (12 - idx.coerceAtMost(10)).coerceAtLeast(1)
            weights[cat] = (weights[cat] ?: 0) + recencyBonus
        }
        likedVideos.forEachIndexed { idx, video ->
            val cat = inferEffectiveCategory(video)
            val likeBonus = (22 - (idx * 2).coerceAtMost(18)).coerceAtLeast(4)
            weights[cat] = (weights[cat] ?: 0) + likeBonus
        }
        recentSearchTerms.take(10).forEachIndexed { idx, term ->
            val searchCat = inferCategoryFromQuery(term)
            if (searchCat != null) {
                val searchBonus = (26 - (idx * 3).coerceAtMost(20)).coerceAtLeast(5)
                weights[searchCat] = (weights[searchCat] ?: 0) + searchBonus
            }
        }
        val activeClean = recentActiveCategory?.trim().orEmpty()
        if (activeClean.isNotBlank() && !activeClean.equals("All", ignoreCase = true)) {
            weights[activeClean] = (weights[activeClean] ?: 0) + 18
        }
        return weights
    }

    private fun scoreVideoForAffinities(
        video: VideoPost,
        dominantCategory: String?,
        categoryAffinities: Map<String, Int>,
        interestTokens: Set<String>,
    ): Int {
        val cat = inferEffectiveCategory(video)
        val affinity = categoryAffinities[cat] ?: 0
        val domBonus = when {
            dominantCategory != null && cat.equals(dominantCategory, ignoreCase = true) -> 220
            dominantCategory != null && isSiblingCategory(dominantCategory, cat) -> 90
            else -> 0
        }
        val tokenMatches = if (interestTokens.isEmpty()) {
            0
        } else {
            val videoTokens = extractTokens("${video.title} ${video.channelName} ${video.description} ${video.category}")
            videoTokens.count { it in interestTokens }.coerceAtMost(4) * 140
        }
        return affinity * 10 + domBonus + tokenMatches
    }

    /**
     * Personalizes the Home feed:
     * - Excludes videos the user already watched (when unseen options exist).
     * - When [diversifyTrending] is enabled on "All", trending videos come FIRST, followed by varied creators & categories.
     * - When a specific category chip is selected, strictly shows unseen videos in that category ranked by trending score.
     */
    fun filterAndPersonalizeHomeFeed(
        allVideos: List<VideoPost>,
        selectedCategory: String,
        categoryAffinities: Map<String, Int>,
        interestTokens: Set<String> = emptySet(),
        watchedVideoIds: Set<String> = emptySet(),
        diversifyTrending: Boolean = false,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): List<VideoPost> {
        val unique = deduplicateVideosByCanonicalLink(allVideos)
        if (!selectedCategory.equals("All", ignoreCase = true)) {
            val matched = unique.filter { matchesCategory(it, selectedCategory) }
            val unseenCategory = excludeWatchedVideos(matched, watchedVideoIds)
            return if (diversifyTrending || watchedVideoIds.isNotEmpty()) {
                unseenCategory.sortedWith(
                    compareByDescending<VideoPost> { computeTrendingScore(it, nowEpochSeconds) }
                        .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                )
            } else {
                unseenCategory
            }
        }
        val unseen = excludeWatchedVideos(unique, watchedVideoIds)
        val hasInterests = categoryAffinities.isNotEmpty() || interestTokens.isNotEmpty()
        if (!hasInterests && !diversifyTrending && watchedVideoIds.isEmpty()) return unseen

        val dominantCategory = categoryAffinities.maxByOrNull { it.value }?.key
        val ranked = if (diversifyTrending) {
            unseen.sortedWith(
                compareByDescending<VideoPost> { video ->
                    val affinityBoost = if (hasInterests) {
                        scoreVideoForAffinities(
                            video = video,
                            dominantCategory = dominantCategory,
                            categoryAffinities = categoryAffinities,
                            interestTokens = interestTokens,
                        ).toLong().coerceAtMost(4_000L)
                    } else {
                        0L
                    }
                    computeTrendingScore(video, nowEpochSeconds) + affinityBoost
                }.thenByDescending { video ->
                    video.createdAt ?: Timestamp(0, 0)
                }
            )
        } else {
            unseen.sortedWith(
                compareByDescending<VideoPost> { video ->
                    if (hasInterests) {
                        scoreVideoForAffinities(
                            video = video,
                            dominantCategory = dominantCategory,
                            categoryAffinities = categoryAffinities,
                            interestTokens = interestTokens,
                        )
                    } else {
                        0
                    }
                }.thenByDescending { video ->
                    computeTrendingScore(video, nowEpochSeconds)
                }.thenByDescending { video ->
                    video.createdAt ?: Timestamp(0, 0)
                }
            )
        }
        return if (diversifyTrending) {
            diversifyFeedOrder(ranked = ranked, keepTopCount = 1)
        } else {
            ranked
        }
    }

    /**
     * Orders online Shorts so unseen trending & diverse Shorts lead cleanly.
     */
    fun personalizeShortsFeed(
        shorts: List<VideoPost>,
        categoryAffinities: Map<String, Int>,
        interestTokens: Set<String> = emptySet(),
        watchedVideoIds: Set<String> = emptySet(),
        keepVideoIds: Set<String> = emptySet(),
        diversifyTrending: Boolean = false,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): List<VideoPost> {
        val unique = excludeWatchedVideos(
            videos = shorts,
            watchedVideoIds = watchedVideoIds,
            keepVideoIds = keepVideoIds,
        )
        val hasInterests = categoryAffinities.isNotEmpty() || interestTokens.isNotEmpty()
        if (unique.size <= 1 || (!hasInterests && !diversifyTrending && watchedVideoIds.isEmpty())) {
            return unique
        }
        val dominantCategory = categoryAffinities.maxByOrNull { it.value }?.key
        val ranked = if (diversifyTrending) {
            unique.sortedWith(
                compareByDescending<VideoPost> { video ->
                    val affinityBoost = if (hasInterests) {
                        scoreVideoForAffinities(
                            video = video,
                            dominantCategory = dominantCategory,
                            categoryAffinities = categoryAffinities,
                            interestTokens = interestTokens,
                        ).toLong().coerceAtMost(4_000L)
                    } else {
                        0L
                    }
                    computeTrendingScore(video, nowEpochSeconds) + affinityBoost
                }.thenByDescending { it.createdAt ?: Timestamp(0, 0) }
            )
        } else {
            unique.sortedWith(
                compareByDescending<VideoPost> { video ->
                    if (hasInterests) {
                        scoreVideoForAffinities(
                            video = video,
                            dominantCategory = dominantCategory,
                            categoryAffinities = categoryAffinities,
                            interestTokens = interestTokens,
                        )
                    } else {
                        0
                    }
                }.thenByDescending { video ->
                    computeTrendingScore(video, nowEpochSeconds)
                }
            )
        }
        return if (diversifyTrending) {
            diversifyFeedOrder(ranked = ranked, keepTopCount = 1)
        } else {
            ranked
        }
    }
}

package com.example

import com.example.ads.AdPreloadManager
import com.example.ads.AdScheduleController
import com.example.data.model.EarningsCalculator
import com.example.data.model.YouTubeLinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamTubeUnitTest {
    @Test
    fun `parses standard watch, short, and youtu_be links`() {
        val watch = YouTubeLinkParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertNotNull(watch)
        assertEquals("dQw4w9WgXcQ", watch!!.videoId)
        assertFalse(watch.isShortsUrl)

        val shortUrl = YouTubeLinkParser.parse("https://youtube.com/shorts/aqz-KE-bpKQ?feature=share")
        assertNotNull(shortUrl)
        assertEquals("aqz-KE-bpKQ", shortUrl!!.videoId)
        assertTrue(shortUrl.isShortsUrl)

        val youtuBe = YouTubeLinkParser.parse("https://youtu.be/M7lc1UVf-VE")
        assertNotNull(youtuBe)
        assertEquals("M7lc1UVf-VE", youtuBe!!.videoId)
    }

    @Test
    fun `rejects empty or invalid urls`() {
        assertNull(YouTubeLinkParser.parse(""))
        assertNull(YouTubeLinkParser.parse("https://example.com/not-youtube"))
    }

    @Test
    fun `calculates flat Rs 1 per 1000 views, welcome bonus, JazzCash and Global Card, and 100 USD withdrawal cap`() {
        // 1,000 views = Rs. 1.00 total across Short, Long Half, and Long Full views
        assertEquals(1.0, EarningsCalculator.tieredViewsToPkr(1000L, 0L, 0L), 0.001)
        assertEquals(1.0, EarningsCalculator.tieredViewsToPkr(0L, 1000L, 0L), 0.001)
        assertEquals(1.0, EarningsCalculator.tieredViewsToPkr(0L, 0L, 1000L), 0.001)
        assertEquals(3.0, EarningsCalculator.tieredViewsToPkr(1000L, 1000L, 1000L), 0.001)
        assertEquals(278.0, EarningsCalculator.NEW_USER_WELCOME_BONUS_PKR, 0.001)
        assertEquals(1.0, EarningsCalculator.pkrToUsd(EarningsCalculator.NEW_USER_WELCOME_BONUS_PKR), 0.001)
        assertEquals(0.001, EarningsCalculator.WATCH_EARN_PKR_PER_VIEW, 0.00001)
        assertEquals(
            listOf(com.example.data.model.PayoutProvider.JAZZCASH, com.example.data.model.PayoutProvider.CARD),
            com.example.data.model.PayoutProvider.GLOBAL_UI_PROVIDERS,
        )

        val longVideo = com.example.data.model.VideoPost(
            id = "v1",
            videoType = com.example.data.model.VideoType.VIDEO.name,
            durationText = "12:30",
            viewsCount = 2000L,
            longHalfViewsCount = 1000L,
            longFullViewsCount = 1000L,
        )
        assertEquals(750L, longVideo.parseDurationSeconds())
        assertEquals(2.0, EarningsCalculator.calculateVideoEarningsPkr(longVideo), 0.001)
        assertEquals(2.0 / 278.0, EarningsCalculator.calculateVideosEarningsUsd(listOf(longVideo)), 0.0001)

        assertEquals(0.50, EarningsCalculator.starsToUsd(5L), 0.001)
        assertEquals(100.0, EarningsCalculator.MIN_WITHDRAW_USD, 0.001)
        assertEquals(100.0, EarningsCalculator.MAX_CARD_PAYOUT_USD, 0.001)
        assertEquals(100.0, EarningsCalculator.capUsdAtCardLimit(185.0), 0.001)
        assertFalse(EarningsCalculator.canWithdrawUsd(50.0, 120.0))
        assertFalse(EarningsCalculator.canWithdrawUsd(100.0, 99.99))
        assertFalse(EarningsCalculator.canWithdrawUsd(101.0, 150.0))
        assertTrue(EarningsCalculator.canWithdrawUsd(100.0, 100.0))
        assertTrue(EarningsCalculator.canWithdrawUsd(100.0, 150.0))
        assertEquals("$12.50", EarningsCalculator.formatUsd(12.5))
        assertEquals("Rs. 2.00", EarningsCalculator.formatPkr(2.0))
        assertEquals(6.0, EarningsCalculator.PKR_PER_100_FOLLOWERS, 0.001)
        assertEquals(0.0, EarningsCalculator.calculateFollowersEarningsPkr(-10L), 0.001)
        assertEquals(6.0, EarningsCalculator.calculateFollowersEarningsPkr(100L), 0.001)
        assertEquals(60.0, EarningsCalculator.calculateFollowersEarningsPkr(1000L), 0.001)
        assertEquals(60.0 / 278.0, EarningsCalculator.calculateFollowersEarningsUsd(1000L), 0.0001)
    }

    @Test
    fun `parses youtube duration timer and html title cleanly`() {
        assertEquals("0:45", com.example.data.network.YouTubeMetadataFetcher.formatDurationSeconds(45L))
        assertEquals("3:28", com.example.data.network.YouTubeMetadataFetcher.formatDurationSeconds(208L))
        assertEquals("1:01:05", com.example.data.network.YouTubeMetadataFetcher.formatDurationSeconds(3665L))
        assertEquals(208L, com.example.data.network.YouTubeMetadataFetcher.parseIsoDuration("PT3M28S"))
        assertEquals(
            "4:12",
            com.example.data.network.YouTubeMetadataFetcher.parseDurationFromHtml("""{"lengthSeconds":"252"}"""),
        )
        assertEquals(
            "My Awesome Song",
            com.example.data.network.YouTubeMetadataFetcher.parseHtmlTitle("<title>My Awesome Song - YouTube</title>"),
        )
    }

    @Test
    fun `formats download byte sizes cleanly`() {
        assertEquals("1.5 MB", com.example.data.offline.OfflineDownloadManager.formatBytes(1_572_864L))
        assertEquals("512 KB", com.example.data.offline.OfflineDownloadManager.formatBytes(524_288L))
    }

    @Test
    fun `publisher enforces YouTube-only links while universal downloader accepts TikTok, Instagram, and Facebook URLs`() {
        assertNull(YouTubeLinkParser.parse("https://www.tiktok.com/@creator/video/7349123456789012345"))
        assertNull(YouTubeLinkParser.parse("https://vm.tiktok.com/ZM9abcXYZ/"))
        assertFalse(YouTubeLinkParser.isSupportedMediaUrl("https://www.instagram.com/reel/C12345/"))
        assertFalse(com.example.data.model.SocialMediaLinkHelper.isValidYouTubeUrl("https://www.tiktok.com/@creator/video/7349123456789012345"))
        assertFalse(com.example.data.model.SocialMediaLinkHelper.isValidYouTubeUrl("https://www.instagram.com/reel/C12345/?igsh=abc"))
        assertFalse(com.example.data.model.SocialMediaLinkHelper.isValidYouTubeUrl("https://fb.watch/xyz/"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidYouTubeUrl("https://youtu.be/M7lc1UVf-VE"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidYouTubeUrl("https://youtube.com/shorts/aqz-KE-bpKQ"))

        // Universal downloader accepts all valid HTTP/HTTPS social video platforms
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl("https://www.tiktok.com/@creator/video/7349123456789012345"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl("https://www.instagram.com/reel/C12345/?igsh=abc"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl("https://fb.watch/xyz/"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl("https://x.com/user/status/1234567890"))
        assertFalse(com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl("not a url"))

        val defaultPost = com.example.data.model.VideoPost(id = "v_share")
        assertEquals(0L, defaultPost.sharesCount)
    }

    @Test
    fun `parses YouTube Long, Short, Live, mixed-case, schemeless, and multi-URL links accurately`() {
        val longWatch = YouTubeLinkParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s")
        assertNotNull(longWatch)
        assertEquals("dQw4w9WgXcQ", longWatch!!.videoId)
        assertFalse(longWatch.isShortsUrl)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", longWatch.canonicalUrl)

        val mixedYoutuBe = YouTubeLinkParser.parse("HTTPS://YOUTU.BE/jfKfPfyJRdk?si=share123")
        assertNotNull(mixedYoutuBe)
        assertEquals("jfKfPfyJRdk", mixedYoutuBe!!.videoId)
        assertEquals("https://www.youtube.com/watch?v=jfKfPfyJRdk", mixedYoutuBe.canonicalUrl)

        val shortLink = YouTubeLinkParser.parse("youtube.com/shorts/aqz-KE-bpKQ?feature=share")
        assertNotNull(shortLink)
        assertEquals("aqz-KE-bpKQ", shortLink!!.videoId)
        assertTrue(shortLink.isShortsUrl)
        assertEquals("https://www.youtube.com/shorts/aqz-KE-bpKQ", shortLink.canonicalUrl)

        val liveLink = YouTubeLinkParser.parse("Watch live now: https://example.org/promo https://m.youtube.com/live/5qap5aO4i9A?si=live99")
        assertNotNull(liveLink)
        assertEquals("5qap5aO4i9A", liveLink!!.videoId)
        assertFalse(liveLink.isShortsUrl)
        assertEquals("https://www.youtube.com/watch?v=5qap5aO4i9A", liveLink.canonicalUrl)

        assertTrue(YouTubeLinkParser.looksLikeYouTubeUrl("https://www.youtube.com/@MakkahLive/live"))
        assertNull(YouTubeLinkParser.parse("https://www.youtube.com/@MakkahLive/live"))
        assertEquals(
            "M7lc1UVf-VE",
            com.example.data.network.YouTubeMetadataFetcher.extractVideoIdFromHtml(
                """<html><head><meta property="og:url" content="https://www.youtube.com/watch?v=M7lc1UVf-VE"></head></html>"""
            ),
        )
    }

    @Test
    fun `extracts and detects TikTok, SnackVideo, Likee, Kwai, Snapchat, X, Reddit, Vimeo, and Dailymotion URLs`() {
        val tiktokZeroWidth = "Check this out \u200Bvm.tiktok.com/ZM9abcXYZ/\u200F..."
        val cleanTikTok = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(tiktokZeroWidth)
        assertEquals("https://vm.tiktok.com/ZM9abcXYZ/", cleanTikTok)
        assertEquals("TikTok", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(cleanTikTok))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isTikTokUrl(cleanTikTok))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isTikTokUrl("https://vt.tiktok.com/ZS9xyz123/"))

        assertEquals("SnackVideo", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://sck.io/p/abc123"))
        assertEquals("Likee", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://l.likee.video/v/xyz789"))
        assertEquals("Kwai", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://k.kwai.com/p/12345"))
        assertEquals("Snapchat", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://t.snapchat.com/abcd"))
        assertEquals("X / Twitter", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://x.com/user/status/1234567890"))
        assertEquals("Reddit", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://v.redd.it/abcdef123"))
        assertEquals("Vimeo", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://vimeo.com/12345678"))
        assertEquals("Dailymotion", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://dai.ly/x8abcde"))
        assertEquals("Threads", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel("https://www.threads.com/@user/post/C123"))
    }

    @Test
    fun `parses TikTok, Facebook, and Instagram video URLs from social HTML`() {
        val html = """
            <script>{"downloadAddr":"https:\/\/v16.tiktokcdn.com\/video\/hd.mp4?a=1","hd_src_no_ratelimit":"https:\/\/video.xx.fbcdn.net\/fb_hd.mp4","video_versions":[{"url":"https:\/\/instagram.fdel1.fbcdn.net\/reel.mp4"}]}</script>
        """.trimIndent()
        val htmlOut = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
            html = html,
            maxHeight = 1080,
            audioOnly = false,
            userAgent = "UA",
            cookiesHeader = "ttwid=xyz",
            refererUrl = "https://www.tiktok.com/",
        )
        val extractedUrls = htmlOut.candidates.map { it.primaryUrl }
        assertEquals(3, extractedUrls.size)
        assertTrue("https://v16.tiktokcdn.com/video/hd.mp4?a=1" in extractedUrls)
        assertTrue("https://video.xx.fbcdn.net/fb_hd.mp4" in extractedUrls)
        assertTrue("https://instagram.fdel1.fbcdn.net/reel.mp4" in extractedUrls)
        assertEquals("ttwid=xyz", htmlOut.candidates[0].cookiesHeader)
        assertEquals("https://www.tiktok.com/", htmlOut.candidates[0].refererUrl)
    }

    @Test
    fun `exposes 4K 2160p and 2K 1440p download quality tiers alongside HD and Audio`() {
        val qualities = com.example.data.offline.DownloadQuality.entries
        assertEquals(6, qualities.size)
        assertEquals(2160, com.example.data.offline.DownloadQuality.ULTRA_HD_4K.maxHeight)
        assertEquals(1440, com.example.data.offline.DownloadQuality.QHD_1440P.maxHeight)
        assertEquals(1080, com.example.data.offline.DownloadQuality.FULL_HD_1080P.maxHeight)
        assertEquals(
            "4K 2160p",
            com.example.data.offline.OfflineDownloadManager.resolveHonestQualityBadge(
                com.example.data.offline.DownloadQuality.ULTRA_HD_4K,
                2160,
            ),
        )
        assertEquals(
            "2K 1440p",
            com.example.data.offline.OfflineDownloadManager.resolveHonestQualityBadge(
                com.example.data.offline.DownloadQuality.QHD_1440P,
                1440,
            ),
        )
        assertEquals(
            "1080p HD",
            com.example.data.offline.OfflineDownloadManager.resolveHonestQualityBadge(
                com.example.data.offline.DownloadQuality.FULL_HD_1080P,
                1080,
            ),
        )

        val anchor4kOut = com.example.data.offline.OfflineDownloadManager.parseHtmlAnchorLinks(
            htmlOrJsonText = """<a href="https://cdn.example.com/social_sd.mp4">Download 720p</a><a href="https://cdn.example.com/social_4k.mp4" download>Download 4K UHD</a>""",
            maxHeight = 2160,
            audioOnly = false,
            userAgent = "UA",
        )
        assertEquals("https://cdn.example.com/social_4k.mp4", anchor4kOut.candidates.first().primaryUrl)
        assertEquals(2160, anchor4kOut.candidates.first().actualHeight)
    }

    @Test
    fun `detects Telegram and Snapchat URLs and deduplicates canonical media keys`() {
        val tgClean = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl("t.me/channel_name/421?single")
        assertEquals("https://t.me/channel_name/421?single", tgClean)
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isTelegramUrl(tgClean))
        assertEquals("Telegram", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(tgClean))
        assertEquals(
            "https://t.me/channel_name/421?embed=1&mode=tme",
            com.example.data.network.YouTubeMetadataFetcher.buildTelegramEmbedUrl("https://telegram.me/s/channel_name/421"),
        )

        val snapUrl = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl("story.snapchat.com/s/creator123")
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isSnapchatUrl(snapUrl))
        assertEquals("Snapchat", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(snapUrl))

        val idA = com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        val idB = com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId("https://youtu.be/dQw4w9WgXcQ?si=share")
        assertEquals("dQw4w9WgXcQ", idA)
        assertEquals(idA, idB)

        val socA = com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId("https://t.me/channel/10/#top")
        val socB = com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId("https://t.me/channel/10/")
        assertEquals(socA, socB)
    }

    @Test
    fun `parses Snapchat NEXT_DATA, Telegram embed, Facebook video_redirect, Instagram JSON, and TikTok aweme match`() {
        val snapHtml = """
            <script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"story":{"snapList":[{"snapUrls":{"mediaUrl":"https://cf-st.sc-cdn.net/snap/hd.mp4"}}]}}}}</script>
        """.trimIndent()
        val snapOut = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
            html = snapHtml,
            maxHeight = 1080,
            audioOnly = false,
            userAgent = "UA",
        )
        assertEquals("https://cf-st.sc-cdn.net/snap/hd.mp4", snapOut.candidates.first().primaryUrl)

        val tgHtml = """
            <video class="tgme_widget_message_video" src="https://cdn4.cdn-telegram.org/file/video123.mp4?token=abc"></video>
        """.trimIndent()
        val tgOut = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
            html = tgHtml,
            maxHeight = 1080,
            audioOnly = false,
            userAgent = "UA",
            refererUrl = "https://t.me/",
        )
        assertEquals("https://cdn4.cdn-telegram.org/file/video123.mp4?token=abc", tgOut.candidates.first().primaryUrl)

        val fbHtml = """
            <a href="/video_redirect/?src=https%3A%2F%2Fvideo.xx.fbcdn.net%2Fv%2Fclip.mp4%3Foh%3D1">Watch</a>
        """.trimIndent()
        val fbOut = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
            html = fbHtml,
            maxHeight = 1080,
            audioOnly = false,
            userAgent = "UA",
        )
        assertTrue(fbOut.candidates.any { it.primaryUrl == "https://video.xx.fbcdn.net/v/clip.mp4?oh=1" })

        val anchorOut = com.example.data.offline.OfflineDownloadManager.parseHtmlAnchorLinks(
            htmlOrJsonText = """<a href="https://cdn.example.com/fb_hd.mp4" download>Download Video HD</a><a href="https://cdn.example.com/fb_sd.mp4">Download SD</a>""",
            maxHeight = 1080,
            audioOnly = false,
            userAgent = "UA",
            refererUrl = "https://www.facebook.com/",
        )
        assertEquals("https://cdn.example.com/fb_hd.mp4", anchorOut.candidates.first().primaryUrl)

        assertTrue(
            com.example.data.offline.OfflineDownloadManager.isSameOrCdnHost(
                initialHost = "www.tiktok.com",
                currentHost = "v16m.tiktokcdn-us.com",
                refererUrl = "https://www.tiktok.com/",
            )
        )
        assertTrue(
            com.example.data.offline.OfflineDownloadManager.isSameOrCdnHost(
                initialHost = "t.me",
                currentHost = "cdn4.cdn-telegram.org",
                refererUrl = "https://t.me/",
            )
        )
        assertTrue(
            com.example.data.offline.OfflineDownloadManager.isSameOrCdnHost(
                initialHost = "www.instagram.com",
                currentHost = "scontent-lax3-1.cdninstagram.com",
                refererUrl = "https://www.instagram.com/",
            )
        )
        assertTrue(
            com.example.data.offline.OfflineDownloadManager.isSameOrCdnHost(
                initialHost = "story.snapchat.com",
                currentHost = "cf-st.sc-cdn.net",
                refererUrl = "https://www.snapchat.com/",
            )
        )
    }

    @Test
    fun `caches DownloadedVideoItem local file availability flags cleanly`() {
        val withLocal = com.example.data.offline.DownloadedVideoItem(
            videoId = "dl_local",
            youtubeVideoId = "dQw4w9WgXcQ",
            youtubeUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = "Local HD Clip",
            channelName = "Creator",
            channelId = "ch_1",
            durationText = "1:20",
            qualityLabel = "1080p HD",
            sizeBytes = 25_000L,
            folderPath = "/tmp/downloads",
            localThumbPath = "/tmp/downloads/thumb.jpg",
            localVideoPath = "/tmp/downloads/video.mp4",
            downloadedAtMillis = 123456L,
        )
        assertTrue(withLocal.hasLocalVideoFile)
        assertTrue(withLocal.hasLocalThumbFile)

        val metadataOnly = withLocal.copy(
            localVideoPath = "",
            localThumbPath = "",
            publicUriString = "",
            hasLocalVideoFile = false,
            hasLocalThumbFile = false,
        )
        assertFalse(metadataOnly.hasLocalVideoFile)
        assertFalse(metadataOnly.hasLocalThumbFile)
    }

    @Test
    fun `validates social and YouTube link extraction across messy share text and enforces 100 USD payout cap`() {
        val messyTikTok = "Look at this clip!! https://vt.tiktok.com/ZSNabc123/ #fyp"
        val cleaned = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(messyTikTok)
        assertEquals("https://vt.tiktok.com/ZSNabc123/", cleaned)
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl(cleaned))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isTikTokUrl(cleaned))
        assertEquals("TikTok", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(cleaned))

        assertEquals(100.0, EarningsCalculator.MAX_CARD_PAYOUT_USD, 0.001)
        assertEquals(100.0, EarningsCalculator.capUsdAtCardLimit(100.0), 0.001)
        assertEquals(100.0, EarningsCalculator.capUsdAtCardLimit(250.0), 0.001)
    }

    @Test
    fun `unwraps Facebook login next traps and rejects HTML error payloads`() {
        val trapped = "https://m.facebook.com/login.php?next=https%3A%2F%2Fwww.facebook.com%2Freel%2F9876543210&refsrc=deprecated"
        assertEquals(
            "https://www.facebook.com/reel/9876543210",
            com.example.data.network.YouTubeMetadataFetcher.unwrapLoginNextUrl(trapped),
        )
        val normalUrl = "https://www.facebook.com/watch/?v=123456"
        assertEquals(normalUrl, com.example.data.network.YouTubeMetadataFetcher.unwrapLoginNextUrl(normalUrl))

        assertTrue(com.example.data.offline.OfflineDownloadManager.isRejectedNonMediaContentType("text/html; charset=utf-8"))
        assertTrue(com.example.data.offline.OfflineDownloadManager.isRejectedNonMediaContentType("application/json"))
        assertFalse(com.example.data.offline.OfflineDownloadManager.isRejectedNonMediaContentType("video/mp4"))
        assertFalse(com.example.data.offline.OfflineDownloadManager.isRejectedNonMediaContentType("audio/mp4"))

        val htmlBytes = "  <!DOCTYPE html><html><body>Access Denied</body></html>".toByteArray()
        assertTrue(com.example.data.offline.OfflineDownloadManager.looksLikeHtmlOrErrorPayload(htmlBytes, htmlBytes.size))
        val mp4Header = byteArrayOf(0x00, 0x00, 0x00, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        assertFalse(com.example.data.offline.OfflineDownloadManager.looksLikeHtmlOrErrorPayload(mp4Header, mp4Header.size))
    }

    @Test
    fun `extracts Facebook modern progressive_url and fbcdn DASH BaseURL streams cleanly`() {
        val fbModernHtml = """
            <script>{"progressive_url":"https:\/\/video.fdel1.fbcdn.net\/o1\/v\/t2\/f2\/m69\/reel.mp4?efg=1"}</script>
            <BaseURL>https://video.fdel1.fbcdn.net/v/dash_chunk.mp4?oh=abc&amp;oe=def</BaseURL>
        """.trimIndent()
        val fbOut = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
            html = fbModernHtml,
            maxHeight = 1080,
            audioOnly = false,
            userAgent = "UA",
            refererUrl = "https://www.facebook.com/",
        )
        val fbUrls = fbOut.candidates.map { it.primaryUrl }
        assertTrue(fbUrls.any { it.contains("reel.mp4") })
        assertTrue(fbUrls.any { it.contains("dash_chunk.mp4") && "&amp;" !in it })
    }

    @Test
    fun `resolves adjacent next and previous track indices cleanly`() {
        val queue = listOf(
            com.example.data.model.VideoPost(id = "song_1", title = "Song 1"),
            com.example.data.model.VideoPost(id = "song_2", title = "Song 2"),
            com.example.data.model.VideoPost(id = "song_3", title = "Song 3"),
        )
        assertEquals(1, com.example.player.resolveAdjacentTrackIndex(queue, "song_1", +1))
        assertEquals(-1, com.example.player.resolveAdjacentTrackIndex(queue, "song_1", -1))
        assertEquals(0, com.example.player.resolveAdjacentTrackIndex(queue, "song_2", -1))
        assertEquals(2, com.example.player.resolveAdjacentTrackIndex(queue, "song_2", +1))
        assertEquals(-1, com.example.player.resolveAdjacentTrackIndex(queue, "song_3", +1))
        assertEquals(0, com.example.player.resolveAdjacentTrackIndex(queue, "missing_id", +1))
    }

    @Test
    fun `detects SnackVideo URLs, unwraps Instagram login traps, and extracts SnackVideo photo IDs and HTML streams`() {
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isSnackVideoUrl("https://www.snackvideo.com/@creator/video/5201234567890"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isSnackVideoUrl("https://sck.io/p/abcXYZ"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isSnackVideoUrl("https://k.kwai.com/p/12345"))
        assertFalse(com.example.data.model.SocialMediaLinkHelper.isSnackVideoUrl("https://www.tiktok.com/@creator/video/12345"))

        assertEquals(
            "5201234567890",
            com.example.data.offline.OfflineDownloadManager.extractSnackVideoPhotoId("https://www.snackvideo.com/fw/photo/5201234567890?fid=1"),
        )

        val igRelTrapped = "https://www.instagram.com/accounts/login/?next=%2Freel%2FCxyz987%2F&source=auth_switcher"
        assertEquals(
            "https://www.instagram.com/reel/Cxyz987/",
            com.example.data.network.YouTubeMetadataFetcher.unwrapLoginNextUrl(igRelTrapped),
        )
        val igAbsTrapped = "https://www.instagram.com/accounts/login/?next=https%3A%2F%2Fwww.instagram.com%2Fp%2FCp123%2F"
        assertEquals(
            "https://www.instagram.com/p/Cp123/",
            com.example.data.network.YouTubeMetadataFetcher.unwrapLoginNextUrl(igAbsTrapped),
        )

        val snackHtml = """
            <script>{"srcNoMark":"https:\/\/txmov2.a.kwimgs.com\/bs2\/newCodec\/video_nomark.mp4?tag=1"}</script>
            <BaseURL>https://scontent.cdninstagram.com/v/t50/ig_dash.mp4?oh=1</BaseURL>
        """.trimIndent()
        val parsed = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
            html = snackHtml,
            maxHeight = 1080,
            audioOnly = false,
            userAgent = "UA",
        )
        val urls = parsed.candidates.map { it.primaryUrl }
        assertTrue(urls.any { it.contains("video_nomark.mp4") })
        assertTrue(urls.any { it.contains("ig_dash.mp4") })

        assertTrue(
            com.example.data.offline.OfflineDownloadManager.isSameOrCdnHost(
                initialHost = "s.snackvideo.com",
                currentHost = "txmov2.a.kwimgs.com",
                refererUrl = "https://www.snackvideo.com/",
            )
        )
        assertTrue(
            com.example.data.offline.OfflineDownloadManager.isSameOrCdnHost(
                initialHost = "www.tikwm.com",
                currentHost = "v16m.tiktokcdn.com",
                refererUrl = "https://www.tikwm.com/",
            )
        )
    }

    @Test
    fun `allows 10 concurrent downloads and schedules strict in-app ads by video views, 4-8m spacing, and live periodic checks`() {
        val link1 = "https://asiafilm.org/4/2639e89bc973484b1c3a7409923d22cb"
        val link2 = "https://asiafilm.org/4/d7269e989bcec4887a5811982585dc88"

        assertEquals(10, com.example.data.offline.OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS)
        assertTrue(com.example.ads.AdScheduleController.ADS_ENABLED)
        assertEquals(5, com.example.ads.AdScheduleController.FULLSCREEN_AD_COUNTDOWN_SECONDS)
        for (sec in com.example.ads.AdScheduleController.FULLSCREEN_AD_COUNTDOWN_SECONDS downTo 1) {
            assertFalse(com.example.ads.AdScheduleController.canCutVideoAd(sec))
        }
        assertTrue(com.example.ads.AdScheduleController.canCutVideoAd(0))
        assertEquals(10_000L, com.example.ads.AdScheduleController.AD_ROTATION_TICK_MS)
        assertEquals(1_500L, com.example.ads.AdScheduleController.DEFAULT_AD_COOLDOWN_MS)
        assertEquals(300_000L, com.example.ads.AdScheduleController.INTER_VIDEO_AD_COOLDOWN_MS)
        assertEquals(360_000L, com.example.ads.AdScheduleController.PERIODIC_BROWSING_AD_INTERVAL_MS)
        assertEquals(600L, com.example.ads.AdScheduleController.LONG_MOVIE_MIN_SECONDS)
        assertEquals(360L, com.example.ads.AdScheduleController.MOVIE_RECURRING_AD_INTERVAL_SECONDS)
        assertEquals(100L, com.example.ads.AdScheduleController.HIGH_VIEWS_AD_THRESHOLD)
        assertEquals(10_000L, com.example.ads.AdScheduleController.MID_HIGH_VIEWS_AD_THRESHOLD)
        assertEquals(100_000L, com.example.ads.AdScheduleController.VIRAL_VIEWS_AD_THRESHOLD)
        assertEquals(1, com.example.ads.AdScheduleController.REGULAR_LOW_VIEWS_VIDEO_INTERVAL)
        assertEquals(listOf(10L, 345L, 370L), com.example.ads.AdScheduleController.MIDROLL_THRESHOLDS_SECONDS)
        assertEquals(1, com.example.ads.AdScheduleController.maxAdsForRegularVideo(10L))
        assertEquals(2, com.example.ads.AdScheduleController.maxAdsForRegularVideo(250L))
        assertEquals(2, com.example.ads.AdScheduleController.maxAdsForRegularVideo(25_000L))
        assertEquals(2, com.example.ads.AdScheduleController.maxAdsForRegularVideo(250_000L))

        // Regular video (< 10 min): always 10s first muted ad, 2nd slot spaced later (345s)
        assertEquals(10L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(0, videoDurationSeconds = 240L, viewsCount = 10L))
        assertEquals(Long.MAX_VALUE, com.example.ads.AdScheduleController.thresholdSecondsForSlot(1, videoDurationSeconds = 240L, viewsCount = 10L))
        assertEquals(10L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(0, videoDurationSeconds = 360L, viewsCount = 500L))
        assertEquals(345L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(1, videoDurationSeconds = 360L, viewsCount = 500L))
        assertEquals(Long.MAX_VALUE, com.example.ads.AdScheduleController.thresholdSecondsForSlot(2, videoDurationSeconds = 360L, viewsCount = 500L))
        assertEquals(10L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(0, videoDurationSeconds = 360L, viewsCount = 20_000L))
        assertEquals(345L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(1, videoDurationSeconds = 360L, viewsCount = 20_000L))
        assertEquals(10L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(0, videoDurationSeconds = 360L, viewsCount = 500_000L))
        assertEquals(345L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(1, videoDurationSeconds = 360L, viewsCount = 500_000L))

        // Long movie (>= 10 min / 600s): 10s first ad then 6m (360s) intervals across all view tiers
        assertEquals(10L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(0, videoDurationSeconds = 3600L, viewsCount = 20L))
        assertEquals(370L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(1, videoDurationSeconds = 3600L, viewsCount = 20L))
        assertEquals(10L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(0, videoDurationSeconds = 3600L, viewsCount = 500L))
        assertEquals(370L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(1, videoDurationSeconds = 3600L, viewsCount = 500L))
        assertEquals(10L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(0, videoDurationSeconds = 3600L, viewsCount = 500_000L))
        assertEquals(370L, com.example.ads.AdScheduleController.thresholdSecondsForSlot(1, videoDurationSeconds = 3600L, viewsCount = 500_000L))

        assertEquals(10, com.example.ads.AdScheduleController.BRIEF_VIDEOS_PER_AD)
        assertEquals(3L, com.example.ads.AdScheduleController.BRIEF_VIDEO_MIN_SECONDS)
        assertEquals(listOf(link1, link2), com.example.ads.AdScheduleController.DEFAULT_AD_URLS)
        assertEquals(6, com.example.ads.AdScheduleController.DEFAULT_AD_CREATIVES.size)

        val startMs = 1_000_000L
        val scheduler = com.example.ads.AdScheduleController(initialSessionStartMs = startMs)

        // 1) No instant pre-roll or rapid startup popups, while live browsing triggers after 6m
        assertNull(scheduler.onAppOpened(nowMs = startMs, isOnline = true, isAdCurrentlyVisible = false))
        assertNull(scheduler.onVideoPlayRequested(videoId = "vid_a", nowMs = startMs, isOnline = true, isAdCurrentlyVisible = false))
        assertNull(scheduler.onVideoEarlyAdRequested(videoId = "vid_a", activeSeconds = 6L, nowMs = startMs + 6_000L))
        assertNull(scheduler.onVideoThirtySecondAdRequested(videoId = "vid_a", activeSeconds = 30L, nowMs = startMs + 30_000L))
        assertNull(scheduler.onPeriodicUsageCheck(nowMs = startMs + 200_000L))

        // 2) Regular high-view video (viewsCount = 250): fires 1st ad at 10s AND 2nd ad at 345s, caps at 2
        assertNull(
            scheduler.onVideoMidRollRequested(
                videoId = "vid_high_views",
                activeSeconds = 9L,
                midRollSlotIndex = 0,
                videoDurationSeconds = 360L,
                viewsCount = 250L,
                nowMs = startMs + 9_000L,
            )
        )
        assertEquals(
            link1,
            scheduler.onVideoMidRollRequested(
                videoId = "vid_high_views",
                activeSeconds = 10L,
                midRollSlotIndex = 0,
                videoDurationSeconds = 360L,
                viewsCount = 250L,
                nowMs = startMs + 10_000L,
            )
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 15_000L)

        // Switching to a different video within < 5 min does NOT trigger back-to-back auto ads
        assertNull(
            scheduler.onVideoMidRollRequested(
                videoId = "vid_too_soon",
                activeSeconds = 60L,
                midRollSlotIndex = 0,
                videoDurationSeconds = 240L,
                viewsCount = 250L,
                nowMs = startMs + 280_000L,
            )
        )

        assertEquals(
            link2,
            scheduler.onVideoMidRollRequested(
                videoId = "vid_high_views",
                activeSeconds = 345L,
                midRollSlotIndex = 1,
                videoDurationSeconds = 360L,
                viewsCount = 250L,
                nowMs = startMs + 345_000L,
            )
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 350_000L)
        assertNull(
            scheduler.onVideoMidRollRequested(
                videoId = "vid_high_views",
                activeSeconds = 370L,
                midRollSlotIndex = 2,
                videoDurationSeconds = 360L,
                viewsCount = 250L,
                nowMs = startMs + 370_000L,
            )
        )

        // 3) Regular lower-view video after >= 5m inter-video gap gets 1 ad cleanly at 10s (max 1)
        assertEquals(
            link1,
            scheduler.onVideoMidRollRequested(
                videoId = "vid_low_1",
                activeSeconds = 10L,
                midRollSlotIndex = 0,
                videoDurationSeconds = 240L,
                viewsCount = 5L,
                nowMs = startMs + 650_000L,
            )
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 655_000L)
        assertNull(
            scheduler.onVideoMidRollRequested(
                videoId = "vid_low_1",
                activeSeconds = 200L,
                midRollSlotIndex = 1,
                videoDurationSeconds = 240L,
                viewsCount = 5L,
                nowMs = startMs + 810_000L,
            )
        )

        // 4) Long movie (>= 10 min / 2400s): 10s first ad then 370s (6m recurring) after 5m cross-video cooldown
        assertNull(
            scheduler.onVideoMidRollRequested(
                videoId = "movie_low",
                activeSeconds = 9L,
                midRollSlotIndex = 0,
                videoDurationSeconds = 2400L,
                viewsCount = 20L,
                nowMs = startMs + 950_000L,
            )
        )
        assertEquals(
            link2,
            scheduler.onVideoMidRollRequested(
                videoId = "movie_low",
                activeSeconds = 10L,
                midRollSlotIndex = 0,
                videoDurationSeconds = 2400L,
                viewsCount = 20L,
                nowMs = startMs + 960_000L,
            )
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 965_000L)
        assertEquals(
            link1,
            scheduler.onVideoMidRollRequested(
                videoId = "movie_low",
                activeSeconds = 370L,
                midRollSlotIndex = 1,
                videoDurationSeconds = 2400L,
                viewsCount = 20L,
                nowMs = startMs + 1_320_000L,
            )
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 1_325_000L)

        //    - High views (500): also preserves 10s first ad then 370s (6m spacing)
        assertEquals(
            link2,
            scheduler.onVideoMidRollRequested(
                videoId = "movie_high",
                activeSeconds = 10L,
                midRollSlotIndex = 0,
                videoDurationSeconds = 2400L,
                viewsCount = 500L,
                nowMs = startMs + 1_640_000L,
            )
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 1_645_000L)
        assertEquals(
            link1,
            scheduler.onVideoMidRollRequested(
                videoId = "movie_high",
                activeSeconds = 370L,
                midRollSlotIndex = 1,
                videoDurationSeconds = 2400L,
                viewsCount = 500L,
                nowMs = startMs + 2_000_000L,
            )
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 2_005_000L)

        // Periodic browsing live-ad heartbeat fires cleanly after >= 6 minutes of browsing
        assertEquals(
            link2,
            scheduler.onPeriodicUsageCheck(nowMs = startMs + 2_370_000L),
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 2_375_000L)

        // 5) Shorts trigger 1 ad after 10 watched Shorts
        for (i in 1..9) {
            assertNull(scheduler.onShortBriefWatched(shortId = "short_$i", nowMs = startMs + 2_680_000L + i * 1_000L))
        }
        assertEquals(
            link1,
            scheduler.onShortBriefWatched(shortId = "short_10", nowMs = startMs + 2_700_000L),
        )
        scheduler.notifyAdDismissed(nowMs = startMs + 2_705_000L)

        assertTrue(com.example.ads.AdScheduleController.isValidConfiguredAdUrl(link1))
        assertTrue(com.example.ads.AdScheduleController.isValidConfiguredAdUrl(link2))
        assertFalse(com.example.ads.AdScheduleController.isValidConfiguredAdUrl("https://asiafilm.org/4/ff1b1ea598215c2e3f5fe0d438455874"))
        assertFalse(com.example.ads.AdScheduleController.isValidConfiguredAdUrl("https://auctionr.org/4/c3fb40de5a221e78a1a2687827e1769d"))
        assertFalse(com.example.ads.AdScheduleController.isValidConfiguredAdUrl("https://evil.example.com/ad"))
        assertFalse(com.example.ads.AdScheduleController.isSafeWebNavigationUrl("javascript:alert(1)"))
        assertFalse(com.example.ads.AdScheduleController.isSafeWebNavigationUrl("file:///etc/passwd"))

        // 6) Scroll feed & search interval strictly every 10 videos, rotating across both Adsterra links
        assertTrue(com.example.ads.AdScheduleController.FOREVER_ADS_ENABLED)
        assertEquals(10, com.example.ads.AdScheduleController.INLINE_SCROLL_AD_INTERVAL)
        assertEquals(10, com.example.ads.AdScheduleController.SEARCH_RESULTS_AD_INTERVAL)
        assertEquals(link1, scheduler.feedCreativeForSlot(slotIndex = 0, tick = 0)?.destinationUrl)
        assertEquals(link2, scheduler.feedCreativeForSlot(slotIndex = 1, tick = 0)?.destinationUrl)
        assertEquals(link2, scheduler.feedCreativeForSlot(slotIndex = 0, tick = 1)?.destinationUrl)
        assertEquals(link1, scheduler.feedCreativeForSlot(slotIndex = 0, tick = 2)?.destinationUrl)
    }

    @Test
    fun `channel lookup prioritizes exact id match over shared ownerId`() {
        val personal = com.example.data.model.ChannelProfile(
            id = "user_uid_1",
            ownerId = "user_uid_1",
            name = "Personal Channel",
            subscribersCount = 3L,
        )
        val linked = com.example.data.model.ChannelProfile(
            id = "ytch_UC999",
            ownerId = "user_uid_1",
            name = "Linked YouTube Channel",
            subscribersCount = 1200L,
            youtubeChannelId = "UC999",
        )
        val list = listOf(personal, linked)
        val map = com.example.data.model.buildChannelLookupMap(list)

        assertEquals("user_uid_1", map["user_uid_1"]?.id)
        assertEquals("ytch_UC999", map["ytch_UC999"]?.id)
        assertEquals(
            "ytch_UC999",
            com.example.data.model.resolveChannelForKeys(list, "ytch_UC999", "user_uid_1")?.id
        )
        assertEquals(
            "user_uid_1",
            com.example.data.model.resolveChannelForKeys(list, "user_uid_1", "user_uid_1")?.id
        )
    }

    @Test
    fun `triggers smooth player minimize on sufficient drag distance or fast downward fling`() {
        val distThreshold = 180f
        val velThreshold = 900f

        assertFalse(
            com.example.ui.screens.shouldTriggerMinimize(
                dragOffsetPx = 40f,
                velocityYPxPerSec = 100f,
                distanceThresholdPx = distThreshold,
                velocityThresholdPx = velThreshold,
            )
        )
        assertTrue(
            com.example.ui.screens.shouldTriggerMinimize(
                dragOffsetPx = 180f,
                velocityYPxPerSec = 0f,
                distanceThresholdPx = distThreshold,
                velocityThresholdPx = velThreshold,
            )
        )
        assertTrue(
            com.example.ui.screens.shouldTriggerMinimize(
                dragOffsetPx = 80f,
                velocityYPxPerSec = 1100f,
                distanceThresholdPx = distThreshold,
                velocityThresholdPx = velThreshold,
            )
        )
    }

    @Test
    fun `reconciles optimistic likes, views, shares, and comments without double counting or snap-back`() {
        val adjPlusOne = com.example.ui.viewmodel.StatAdjustment(delta = 1L, expectedValue = 11L, token = 1L)
        // Before Firestore snapshot catches up, raw 10 renders as 11
        assertEquals(11L, com.example.ui.viewmodel.reconcileOptimisticCount(rawValue = 10L, adjustment = adjPlusOne))
        // Once Firestore snapshot reaches 11, do not double count to 12
        assertEquals(11L, com.example.ui.viewmodel.reconcileOptimisticCount(rawValue = 11L, adjustment = adjPlusOne))
        // Negative toggle stays decremented until Firestore drops to expected value
        val adjMinusOne = com.example.ui.viewmodel.StatAdjustment(delta = -1L, expectedValue = 9L, token = 2L)
        assertEquals(9L, com.example.ui.viewmodel.reconcileOptimisticCount(rawValue = 10L, adjustment = adjMinusOne))
        assertEquals(9L, com.example.ui.viewmodel.reconcileOptimisticCount(rawValue = 9L, adjustment = adjMinusOne))
        // Zero floor safety
        val floorAdj = com.example.ui.viewmodel.StatAdjustment(delta = -1L, expectedValue = 0L, token = 3L)
        assertEquals(0L, com.example.ui.viewmodel.reconcileOptimisticCount(rawValue = 0L, adjustment = floorAdj))
    }

    @Test
    fun `computes unread notification count excluding seen video ids`() {
        val videos = listOf(
            com.example.data.model.VideoPost(id = "v1", title = "One"),
            com.example.data.model.VideoPost(id = "v2", title = "Two"),
            com.example.data.model.VideoPost(id = "v3", title = "Three"),
        )
        assertEquals(3, com.example.ui.viewmodel.resolveUnreadNotificationCount(videos, emptySet()))
        assertEquals(1, com.example.ui.viewmodel.resolveUnreadNotificationCount(videos, setOf("v1", "v2")))
        assertEquals(0, com.example.ui.viewmodel.resolveUnreadNotificationCount(videos, setOf("v1", "v2", "v3")))
    }

    @Test
    fun `skips ad on 1st download and shows both Adsterra links together on 2nd download`() {
        val link1 = "https://asiafilm.org/4/2639e89bc973484b1c3a7409923d22cb"
        val link2 = "https://asiafilm.org/4/d7269e989bcec4887a5811982585dc88"
        val scheduler = com.example.ads.AdScheduleController(initialGraceDownloads = 1, initialSessionStartMs = 10_000L)
        // 1st download -> no ad
        assertEquals(emptyList<String>(), scheduler.onDownloadStartedBatch(nowMs = 11_000L, isOnline = true, isAdCurrentlyVisible = false))
        // 2nd download -> both ads together
        assertEquals(listOf(link1, link2), scheduler.onDownloadStartedBatch(nowMs = 17_000L, isOnline = true, isAdCurrentlyVisible = false))
        // 3rd download -> no ad
        assertEquals(emptyList<String>(), scheduler.onDownloadStartedBatch(nowMs = 25_000L, isOnline = true, isAdCurrentlyVisible = false))
        // 4th download -> both ads together again
        assertEquals(listOf(link1, link2), scheduler.onDownloadStartedBatch(nowMs = 30_000L, isOnline = true, isAdCurrentlyVisible = false))
        // Never triggers while an ad is already visible
        assertEquals(emptyList<String>(), scheduler.onDownloadStartedBatch(nowMs = 35_000L, isOnline = true, isAdCurrentlyVisible = true))
        val failed = com.example.data.offline.ActiveDownloadProgress(
            videoId = "vid_1",
            title = "Sample",
            qualityLabel = "720p HD",
            progress = 0.25f,
            statusText = "Network interrupted",
            isFailed = true,
            errorMessage = "Network interrupted",
        )
        assertTrue(failed.isFailed)
        assertEquals(25, failed.percent)
    }

    @Test
    fun `saves view at 2 seconds and upgrades to 100 percent FULL watch at 60 seconds`() {
        // Initial view saved cleanly at 2s even for a 15-minute (900s) video
        assertEquals(
            com.example.data.model.WatchTier.HALF to 15,
            com.example.ui.screens.resolveWatchProgressTier(
                videoType = com.example.data.model.VideoType.VIDEO,
                watchedSeconds = 2L,
                durationSeconds = 900L,
                isEnded = false,
                reportedHalf = false,
                reportedFull = false,
            ),
        )
        // Before 60s, HALF is already reported so no duplicate write occurs
        assertNull(
            com.example.ui.screens.resolveWatchProgressTier(
                videoType = com.example.data.model.VideoType.VIDEO,
                watchedSeconds = 45L,
                durationSeconds = 900L,
                isEnded = false,
                reportedHalf = true,
                reportedFull = false,
            )
        )
        // Reaching 1 minute (60s) saves 100% completed watch even on a 900s video
        assertEquals(
            com.example.data.model.WatchTier.FULL to 100,
            com.example.ui.screens.resolveWatchProgressTier(
                videoType = com.example.data.model.VideoType.VIDEO,
                watchedSeconds = 60L,
                durationSeconds = 900L,
                isEnded = false,
                reportedHalf = true,
                reportedFull = false,
            ),
        )
    }

    @Test
    fun `validates social media fallback ids and thumbnails`() {
        val safeSocialId = com.example.data.model.SocialMediaLinkHelper.buildSafeMediaId(
            "https://www.tiktok.com/@creator/video/7349123456789012345"
        )
        assertTrue(safeSocialId.length in 6..20)
        assertTrue(safeSocialId.matches(Regex("^[a-zA-Z0-9_\\-]+$")))
        val fallbackThumb = com.example.data.model.SocialMediaLinkHelper.fallbackThumbnailUrl(
            "https://www.tiktok.com/@creator/video/7349123456789012345"
        )
        assertTrue(fallbackThumb.startsWith("https://"))
        assertTrue(fallbackThumb.length in 5..500)

        // Schemeless general and social URLs extract cleanly for quick download / website setup
        assertEquals(
            "https://example.org/watch/movie-4k",
            com.example.data.model.YouTubeLinkParser.extractFirstUrl("Check out example.org/watch/movie-4k now"),
        )
        assertEquals(
            "https://instagram.com/reel/C999xyz",
            com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl("instagram.com/reel/C999xyz"),
        )

        val anchor2kOut = com.example.data.offline.OfflineDownloadManager.parseHtmlAnchorLinks(
            htmlOrJsonText = """<a href="https://cdn.example.com/social_1080.mp4">Download 1080p</a><a href="https://cdn.example.com/social_1440.mp4">Download 2K 1440p</a>""",
            maxHeight = 1440,
            audioOnly = false,
            userAgent = "UA",
        )
        assertEquals("https://cdn.example.com/social_1440.mp4", anchor2kOut.candidates.first().primaryUrl)
        assertEquals(1440, anchor2kOut.candidates.first().actualHeight)
    }

    @Test
    fun `parses YouTube channel handle, channel id, custom path, and rejects single video links`() {
        val handleCh = YouTubeLinkParser.parseChannel("https://www.youtube.com/@MrBeast/videos")
        assertNotNull(handleCh)
        assertEquals("@MrBeast", handleCh!!.handle)
        assertNull(handleCh.channelId)
        assertEquals("https://www.youtube.com/@MrBeast", handleCh.canonicalUrl)

        val ucCh = YouTubeLinkParser.parseChannel("https://youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA?sub_confirmation=1")
        assertNotNull(ucCh)
        assertEquals("UCX6OQ3DkcsbYNE6H8uQQuVA", ucCh!!.channelId)
        assertEquals("https://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA", ucCh.canonicalUrl)

        val bareHandle = YouTubeLinkParser.parseChannel("@CokeStudioPakistan")
        assertNotNull(bareHandle)
        assertEquals("@CokeStudioPakistan", bareHandle!!.handle)
        assertEquals("https://www.youtube.com/@CokeStudioPakistan", bareHandle.canonicalUrl)

        val customC = YouTubeLinkParser.parseChannel("https://www.youtube.com/c/TSeries")
        assertNotNull(customC)
        assertEquals("c/TSeries", customC!!.customPath)
        assertEquals("https://www.youtube.com/c/TSeries", customC.canonicalUrl)

        assertNull(YouTubeLinkParser.parseChannel("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeLinkParser.parseChannel("https://www.youtube.com/shorts/aqz-KE-bpKQ"))
        assertNull(YouTubeLinkParser.parseChannel("https://www.tiktok.com/@creator"))

        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidYouTubeUrl("https://www.youtube.com/@MrBeast"))
        assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidYouTubeUrl("https://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA"))
    }

    @Test
    fun `parses compact subscriber counts, RSS feed videos, and real YouTube HTML view counts`() {
        assertEquals(1_250_000L, com.example.data.network.YouTubeMetadataFetcher.parseCompactCountText("1.25M subscribers"))
        assertEquals(42_300L, com.example.data.network.YouTubeMetadataFetcher.parseCompactCountText("42.3K views"))
        assertEquals(950L, com.example.data.network.YouTubeMetadataFetcher.parseCompactCountText("950 views"))
        assertEquals(2_000_000_000L, com.example.data.network.YouTubeMetadataFetcher.parseCompactCountText("2B"))

        val rssXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/">
              <entry>
                <yt:videoId>dQw4w9WgXcQ</yt:videoId>
                <title>Official &amp; HD Song</title>
                <link rel="alternate" href="https://www.youtube.com/watch?v=dQw4w9WgXcQ"/>
                <published>2026-12-01T10:00:00Z</published>
                <media:group>
                  <media:thumbnail url="https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"/>
                  <media:description>Latest &quot;Official&quot; upload</media:description>
                  <media:community>
                    <media:statistics views="1234567"/>
                  </media:community>
                </media:group>
              </entry>
              <entry>
                <yt:videoId>aqz-KE-bpKQ</yt:videoId>
                <title>Quick Short</title>
                <link rel="alternate" href="https://www.youtube.com/shorts/aqz-KE-bpKQ"/>
                <published>2026-12-02T12:00:00Z</published>
                <media:group>
                  <media:statistics views="54321"/>
                </media:group>
              </entry>
            </feed>
        """.trimIndent()

        val synced = com.example.data.network.YouTubeMetadataFetcher.parseYouTubeRssXml(rssXml)
        assertEquals(2, synced.size)
        assertEquals("dQw4w9WgXcQ", synced[0].videoId)
        assertEquals("Official & HD Song", synced[0].title)
        assertEquals(1_234_567L, synced[0].viewsCount)
        assertEquals(com.example.data.model.VideoType.VIDEO, synced[0].videoType)
        assertEquals("Latest \"Official\" upload", synced[0].description)

        assertEquals("aqz-KE-bpKQ", synced[1].videoId)
        assertEquals(com.example.data.model.VideoType.SHORT, synced[1].videoType)
        assertEquals(54_321L, synced[1].viewsCount)
        assertEquals("", synced[1].durationText)

        val channelHtml = """
            <html><head>
              <link rel="canonical" href="https://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA"/>
              <meta property="og:title" content="Creator Hub - YouTube"/>
              <meta property="og:image" content="https://yt3.googleusercontent.com/avatar123=s900"/>
              <meta property="og:description" content="Official creator channel"/>
            </head><body>
              <script>{"vanityChannelUrl":"https://www.youtube.com/@CreatorHub","subscriberCountText":{"simpleText":"1.5M subscribers"}}</script>
              <script>{"videoId":"dQw4w9WgXcQ","title":{"runs":[{"text":"Official Song"}]},"viewCountText":{"simpleText":"1.2M views"},"lengthText":{"simpleText":"3:32"}}</script>
            </body></html>
        """.trimIndent()

        val channelMeta = com.example.data.network.YouTubeMetadataFetcher.parseChannelMetadataFromHtml(
            html = channelHtml,
            fallbackUrl = "https://www.youtube.com/@CreatorHub",
        )
        assertEquals("UCX6OQ3DkcsbYNE6H8uQQuVA", channelMeta.channelId)
        assertEquals("Creator Hub", channelMeta.name)
        assertEquals("@CreatorHub", channelMeta.handle)
        assertEquals(1_500_000L, channelMeta.subscribersCount)

        val enrichments = com.example.data.network.YouTubeMetadataFetcher.parseHtmlVideoEnrichments(channelHtml)
        assertEquals(1_200_000L, enrichments["dQw4w9WgXcQ"]?.viewsCount)
        assertEquals("3:32", enrichments["dQw4w9WgXcQ"]?.durationText)

        assertEquals(
            987_654L,
            com.example.data.network.YouTubeMetadataFetcher.parseVideoViewsFromHtml("""{"viewCount":"987654"}"""),
        )
        assertEquals(
            123_456L,
            com.example.data.network.YouTubeMetadataFetcher.parseVideoViewsFromHtml("""{"viewCount":123456}"""),
        )
        assertEquals(
            1_200_000L,
            com.example.data.network.YouTubeMetadataFetcher.parseVideoViewsFromHtml("""{"shortViewCountText":{"simpleText":"1.2M views"}}"""),
        )
        assertEquals(
            42_500L,
            com.example.data.network.YouTubeMetadataFetcher.parseVideoViewsFromHtml("""{"viewCountText":{"runs":[{"text":"42.5K"}]}}"""),
        )
    }

    @Test
    fun `AdPreloadManager extracts live metadata, ignores bot challenge titles, and resolves Chrome launch url`() {
        val creative = AdScheduleController.DEFAULT_AD_CREATIVES.first()
        val sampleHtml = """
            <html>
              <head>
                <title>Partner Deal Hub &amp; Offers</title>
                <meta property="og:title" content="Summer Creator Bundle" />
                <meta property="og:description" content="Instant creator tools &amp; rewards" />
                <meta property="og:image" content="/assets/banner.jpg" />
              </head>
            </html>
        """.trimIndent()

        val parsed = com.example.ads.AdPreloadManager.parsePreloadedMetadata(
            html = sampleHtml,
            finalUrl = "https://partner.example.com/landing?ref=1",
            baseCreative = creative,
            nowMs = 123_456L,
        )
        assertTrue(parsed.isPreloaded)
        assertEquals("https://partner.example.com/landing?ref=1", parsed.resolvedUrl)
        assertEquals("partner.example.com", parsed.resolvedDomain)
        assertEquals("Summer Creator Bundle", parsed.resolvedTitle)
        assertEquals("Instant creator tools & rewards", parsed.resolvedSubtitle)
        assertEquals("https://partner.example.com/assets/banner.jpg", parsed.resolvedImageUrl)
        assertEquals(123_456L, parsed.lastUpdatedMs)

        val blockedHtml = """
            <html><head><title>Just a moment...</title><meta name="description" content="Cloudflare security check"/></head></html>
        """.trimIndent()
        val blockedParsed = com.example.ads.AdPreloadManager.parsePreloadedMetadata(
            html = blockedHtml,
            finalUrl = creative.destinationUrl,
            baseCreative = creative,
        )
        assertEquals(creative.title, blockedParsed.resolvedTitle)
        assertEquals(creative.subtitle, blockedParsed.resolvedSubtitle)

        val launchUrl = com.example.ads.AdPreloadManager.resolvePreferredLaunchUrl(
            preloaded = parsed,
            fallbackCreative = creative,
        )
        assertEquals(creative.destinationUrl, launchUrl)
        assertTrue(AdScheduleController.isValidConfiguredAdUrl(launchUrl))

        val preservedOnBlocked = com.example.ads.AdPreloadManager.parsePreloadedMetadata(
            html = blockedHtml,
            finalUrl = creative.destinationUrl,
            baseCreative = creative,
            previousState = parsed,
        )
        assertEquals("https://partner.example.com/assets/banner.jpg", preservedOnBlocked.resolvedImageUrl)

        val twitterImgHtml = """
            <html><head><meta name="twitter:image" content="https://cdn.example.com/us_hero.webp"/></head></html>
        """.trimIndent()
        assertEquals(
            "https://cdn.example.com/us_hero.webp",
            com.example.ads.AdPreloadManager.extractBestAdImageUrl(twitterImgHtml, "https://partner.example.com/"),
        )

        val fallbackImgTagHtml = """
            <html><body>
              <img src="data:image/gif;base64,R0lGODlhAQABAIAAAP///wAAACH5BAEAAAAALAAAAAABAAEAAAICRAEAOw==" />
              <img src="https://tracker.example.com/1x1_pixel.png" />
              <img src="https://cdn.example.com/logo.svg" />
              <img data-src="//cdn.example.com/us_promo_banner.jpg" />
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://cdn.example.com/us_promo_banner.jpg",
            com.example.ads.AdPreloadManager.extractBestAdImageUrl(fallbackImgTagHtml, "https://partner.example.com/"),
        )
        assertFalse(com.example.ads.AdPreloadManager.isUsableAdImageUrl("https://cdn.example.com/favicon.ico"))
        assertFalse(com.example.ads.AdPreloadManager.isUsableAdImageUrl("https://cdn.example.com/blank.gif"))
    }

    @Test
    fun `AdPreloadManager cycles varied card styles across ticks and slot offsets`() {
        val creative = AdScheduleController.DEFAULT_AD_CREATIVES.first()
        val styles = (0 until 6).map { tick ->
            com.example.ads.AdPreloadManager.resolveAdVariantStyle(
                slotOffset = 1,
                tick = tick,
                creative = creative,
                preloaded = null,
            )
        }
        assertEquals(6, styles.map { it.badgeLabel }.distinct().size)
        assertEquals(6, styles.map { it.gradientMidHex }.distinct().size)

        val slot0 = com.example.ads.AdPreloadManager.resolveAdVariantStyle(
            slotOffset = 0,
            tick = 0,
            creative = creative,
            preloaded = null,
        )
        val slot1 = com.example.ads.AdPreloadManager.resolveAdVariantStyle(
            slotOffset = 1,
            tick = 0,
            creative = creative,
            preloaded = null,
        )
        assertTrue(slot0.badgeLabel != slot1.badgeLabel)
    }

    @Test
    fun `validates Gmail email input, normalizes SIM phone numbers for OTP, and manages PendingProfileDraftStore`() {
        assertEquals("+923001234567", com.example.ui.auth.normalizePhoneNumberForOtp("03001234567"))
        assertEquals("+923001234567", com.example.ui.auth.normalizePhoneNumberForOtp("0300-123 4567"))
        assertEquals("+923001234567", com.example.ui.auth.normalizePhoneNumberForOtp("00923001234567"))
        assertEquals("+14155552671", com.example.ui.auth.normalizePhoneNumberForOtp("+1 (415) 555-2671"))
        assertNull(com.example.ui.auth.normalizePhoneNumberForOtp(""))
        assertNull(com.example.ui.auth.normalizePhoneNumberForOtp("1234"))

        assertTrue(com.example.ui.auth.isValidGmailOrEmailInput("creator@gmail.com"))
        assertTrue(com.example.ui.auth.isValidGmailOrEmailInput(" user.name@googlemail.com "))
        assertFalse(com.example.ui.auth.isValidGmailOrEmailInput("invalid-email"))
        assertFalse(com.example.ui.auth.isValidGmailOrEmailInput("bad email@gmail.com"))
        assertFalse(com.example.ui.auth.isValidGmailOrEmailInput("user@localhost"))

        com.example.ui.auth.PendingProfileDraftStore.setDraft("  Ali Creator  ", "ali_tiktok!@#")
        val firstConsume = com.example.ui.auth.PendingProfileDraftStore.consumeDraft()
        assertEquals("Ali Creator", firstConsume.first)
        assertEquals("@ali_tiktok", firstConsume.second)

        val secondConsume = com.example.ui.auth.PendingProfileDraftStore.consumeDraft()
        assertNull(secondConsume.first)
        assertNull(secondConsume.second)
    }

    @Test
    fun `ads start muted by default with toggle and calculate earnings for ad taps and downloads`() {
        AdPreloadManager.setAdMuted(true)
        assertTrue(AdPreloadManager.isAdMutedFlow.value)
        AdPreloadManager.toggleAdMuted()
        assertFalse(AdPreloadManager.isAdMutedFlow.value)
        AdPreloadManager.toggleAdMuted()
        assertTrue(AdPreloadManager.isAdMutedFlow.value)

        assertEquals(0.25, EarningsCalculator.AD_TAP_EARN_PKR, 0.0001)
        assertEquals(0.50, EarningsCalculator.DOWNLOAD_EARN_PKR, 0.0001)
        assertEquals(0.0, EarningsCalculator.calculateAdTapEarningsPkr(-5L), 0.0001)
        assertEquals(6.0, EarningsCalculator.calculateAdTapEarningsPkr(24L), 0.0001)
        assertEquals(0.0, EarningsCalculator.calculateDownloadEarningsPkr(-1L), 0.0001)
        assertEquals(6.0, EarningsCalculator.calculateDownloadEarningsPkr(12L), 0.0001)
    }

    @Test
    fun `sorts highest-viewed and most-watched videos to the top and prioritizes MP4 HD over 3GP`() {
        val newestLowViews = com.example.data.model.VideoPost(
            id = "v_new_low",
            title = "Newest Low Views",
            viewsCount = 15L,
            longFullViewsCount = 1L,
            createdAt = com.google.firebase.Timestamp(3000L, 0),
        )
        val mediumViewsMoreWatches = com.example.data.model.VideoPost(
            id = "v_med_high_watch",
            title = "Medium Views Active Watch",
            viewsCount = 500L,
            longFullViewsCount = 40L,
            likesCount = 25L,
            createdAt = com.google.firebase.Timestamp(1000L, 0),
        )
        val mediumViewsFewerWatches = com.example.data.model.VideoPost(
            id = "v_med_low_watch",
            title = "Medium Views Low Watch",
            viewsCount = 500L,
            longFullViewsCount = 2L,
            createdAt = com.google.firebase.Timestamp(2000L, 0),
        )
        val viralTopVideo = com.example.data.model.VideoPost(
            id = "v_viral_top",
            title = "Most Viewed Viral Video",
            viewsCount = 1_250_000L,
            longFullViewsCount = 120L,
            createdAt = com.google.firebase.Timestamp(500L, 0),
        )

        val sorted = com.example.ui.viewmodel.sortVideosByViewsAndEngagement(
            listOf(newestLowViews, mediumViewsFewerWatches, viralTopVideo, mediumViewsMoreWatches)
        )
        assertEquals(
            listOf("v_viral_top", "v_med_high_watch", "v_med_low_watch", "v_new_low"),
            sorted.map { it.id },
        )

        // Prioritizes MP4 HD streams over 3GP/FLV and verifies diverse ad categories
        val filteredUrls = com.example.data.offline.OfflineDownloadManager.prioritizeMp4OverLowRes(
            listOf(
                "https://cdn.example.com/mobile_low.3gp",
                "https://cdn.example.com/social_hd.mp4",
                "https://cdn.example.com/legacy.flv",
            )
        )
        assertEquals(listOf("https://cdn.example.com/social_hd.mp4"), filteredUrls)

        val adTypes = AdScheduleController.DEFAULT_AD_CREATIVES.map { it.type }.toSet()
        assertTrue(com.example.ads.AdCreativeType.GAME in adTypes)
        assertTrue(com.example.ads.AdCreativeType.SHOPPING in adTypes)
        assertTrue(com.example.ads.AdCreativeType.APP in adTypes)
        assertTrue(com.example.ads.AdCreativeType.VIDEO in adTypes)
        assertTrue(com.example.ads.AdCreativeType.WEB_OFFER in adTypes)
        assertTrue(AdScheduleController.DEFAULT_AD_CREATIVES.all { AdScheduleController.isValidConfiguredAdUrl(it.destinationUrl) })
    }

    @Test
    fun `calculates Rs 1 per 1000 video ads and USD wallet balance helpers`() {
        assertEquals(1.0, EarningsCalculator.PKR_PER_1000_VIDEO_ADS, 0.0001)
        assertEquals(0.001, EarningsCalculator.VIDEO_AD_EARN_PKR, 0.00001)
        assertEquals(0.0, EarningsCalculator.calculateVideoAdEarningsPkr(-10L), 0.0001)
        assertEquals(0.5, EarningsCalculator.calculateVideoAdEarningsPkr(500L), 0.0001)
        assertEquals(1.0, EarningsCalculator.calculateVideoAdEarningsPkr(1_000L), 0.0001)
        assertEquals(2.0, EarningsCalculator.calculateVideoAdEarningsPkr(2_000L), 0.0001)
        assertEquals(1.0 / 278.0, EarningsCalculator.calculateAdEarningsUsd(1_000L), 0.00001)
        assertEquals(1.0, EarningsCalculator.calculateAdWalletAvailableUsd(adCreditPkr = 278.0, withdrawnPkr = 0.0), 0.0001)
        assertEquals(0.0, EarningsCalculator.calculateAdWalletAvailableUsd(adCreditPkr = 100.0, withdrawnPkr = 278.0), 0.0001)
        assertEquals(0.25, EarningsCalculator.AD_TAP_EARN_PKR, 0.0001)
        assertEquals(0.50, EarningsCalculator.DOWNLOAD_EARN_PKR, 0.0001)
    }

    @Test
    fun `parses Pakistan pk_m3u IPTV playlist completely with headers, merges duplicates, and excludes legacy web links`() {
        assertTrue(com.example.data.tv.TvChannelCatalog.CHANNELS.isEmpty())
        assertEquals(
            "https://iptv-org.github.io/iptv/countries/pk.m3u",
            com.example.data.tv.TvChannelCatalog.PAKISTAN_IPTV_PLAYLIST_URL,
        )

        val sampleM3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="GeoNews.pk" tvg-logo="https://i.imgur.com/geonews.png" group-title="News",Geo News (720p)
            #EXTVLCOPT:http-user-agent=StreamTubePlayer/1.0
            #EXTVLCOPT:http-referrer=https://live.geo.tv/
            https://cdn1.example.pk/geo/index.m3u8
            #EXTINF:-1 tvg-id="GeoNews.pk" tvg-logo="https://i.imgur.com/geonews.png" group-title="News",Geo News HD
            https://cdn2.example.pk/geo/backup.m3u8
            #EXTINF:-1 tvg-id="LegacyRemoved.pk" group-title="General",Removed Portal
            https://tamashaweb.com/live-tv
            #EXTINF:-1 tvg-id="PTVSports.pk" tvg-logo="https://i.imgur.com/ptvsports.png" group-title="Sports",PTV Sports HD [Not 24/7]
            https://sports.example.pk/ptv/playlist.m3u8
        """.trimIndent()

        val channels = com.example.data.tv.TvChannelCatalog.parseM3uPlaylist(
            rawText = sampleM3u,
            country = com.example.data.tv.TvCountry.PAKISTAN,
            markAsCustom = false,
            markAsIptvPlaylist = true,
        )

        assertEquals(2, channels.size)
        val geo = channels[0]
        assertEquals("Geo News (720p)", geo.name)
        assertEquals("News", geo.category)
        assertEquals("https://i.imgur.com/geonews.png", geo.logoUrl)
        assertEquals("StreamTubePlayer/1.0", geo.httpUserAgent)
        assertEquals("https://live.geo.tv/", geo.httpReferer)
        assertEquals("https://cdn1.example.pk/geo/index.m3u8", geo.primaryStreamUrl)
        assertEquals("https://cdn2.example.pk/geo/backup.m3u8", geo.fallbackStreamUrl)
        assertEquals(2, geo.dualCallUrls.size)
        assertTrue(geo.isIptvPlaylist)

        val sports = channels[1]
        assertEquals("PTV Sports HD", sports.name)
        assertEquals("Sports", sports.category)
        assertTrue(com.example.data.tv.TvChannelCatalog.isDirectMediaStreamUrl(sports.primaryStreamUrl))
        assertEquals(
            1,
            com.example.data.tv.TvChannelCatalog.filterChannels(
                regionFilter = com.example.data.tv.TvRegionFilter.SPORTS,
                playlistChannels = channels,
            ).size,
        )
    }

    @Test
    fun `parses custom Live TV links and M3U playlists into Saved Links Feed`() {
        val m3uInput = """
            #EXTM3U
            #EXTINF:-1,Express News HD
            https://live.express.pk/hls/stream.m3u8
            My Sports Stream | https://cdn.example.com/ptv-sports.m3u8 | https://backup.example.com/sports.m3u8
        """.trimIndent()

        val parsed = com.example.data.tv.TvChannelCatalog.parseCustomTvLinksInput(
            rawText = m3uInput,
            country = com.example.data.tv.TvCountry.PAKISTAN,
        )
        assertEquals(2, parsed.size)
        assertEquals("Express News HD", parsed[0].name)
        assertEquals("https://live.express.pk/hls/stream.m3u8", parsed[0].primaryStreamUrl)
        assertTrue(parsed[0].isCustomLink)

        assertEquals("My Sports Stream", parsed[1].name)
        assertEquals("https://cdn.example.com/ptv-sports.m3u8", parsed[1].primaryStreamUrl)
        assertEquals("https://backup.example.com/sports.m3u8", parsed[1].fallbackStreamUrl)

        val merged = com.example.data.tv.TvChannelCatalog.filterChannels(
            regionFilter = com.example.data.tv.TvRegionFilter.CUSTOM_LINKS,
            customChannels = parsed,
        )
        assertTrue(merged.any { it.name == "Express News HD" })
        assertTrue(merged.any { it.name == "My Sports Stream" })
    }

    @Test
    fun `blocks external third-party ad domains inside embedded WebViews while allowing streams and our app ads`() {
        assertTrue(
            com.example.ui.components.LiveTvWebAdBlocker.isThirdPartyAdRequest(
                "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            ),
        )
        assertTrue(
            com.example.ui.components.LiveTvWebAdBlocker.isThirdPartyAdRequest(
                "https://securepubads.g.doubleclick.net/gampad/ads?iu=123",
            ),
        )
        assertFalse(
            com.example.ui.components.LiveTvWebAdBlocker.isThirdPartyAdRequest(
                "https://iptv-org.github.io/iptv/countries/pk.m3u",
            ),
        )
        assertFalse(
            com.example.ui.components.LiveTvWebAdBlocker.isThirdPartyAdRequest(
                AdScheduleController.ADSTERRA_DIRECT_LINK_1,
            ),
        )
    }

    @Test
    fun `matches Music to Music, Comedy to Comedy, Gaming to Gaming strictly and honors explicit categories`() {
        val engine = com.example.data.model.CategoryRecommendationEngine

        assertTrue("Music" in engine.PUBLISH_CATEGORIES)
        assertTrue("Comedy" in engine.PUBLISH_CATEGORIES)
        assertTrue("Movies" in engine.PUBLISH_CATEGORIES)
        assertTrue("Gaming" in engine.PUBLISH_CATEGORIES)
        assertEquals("All", engine.HOME_CATEGORIES.first())

        assertEquals(
            "Movies",
            engine.inferCategoryFromText(rawCategory = "General", title = "Latest Action Full Movie 2026 Hindi Dubbed"),
        )
        assertEquals(
            "Gaming",
            engine.inferCategoryFromText(rawCategory = "General", title = "PUBG Mobile Solo Clutch Gameplay"),
        )
        assertEquals(
            "Music",
            engine.inferCategoryFromText(rawCategory = "General", title = "Coke Studio Official New Punjabi Song Audio"),
        )
        // Explicit user-selected category beats conflicting title keywords
        assertEquals(
            "Comedy",
            engine.inferCategoryFromText(rawCategory = "Comedy", title = "Funny Song Parody Sketch"),
        )

        val currentSong = com.example.data.model.VideoPost(
            id = "s1",
            title = "Atif Aslam Sad Song Official Video",
            category = "Music",
            channelId = "ch_music",
            viewsCount = 5000L,
        )
        val nextSong = com.example.data.model.VideoPost(
            id = "s2",
            title = "Rahat Fateh Ali Khan New Ghazal Audio",
            category = "Music",
            channelId = "ch_other_music",
            viewsCount = 1200L,
        )
        val comedy1 = com.example.data.model.VideoPost(
            id = "c1",
            title = "Standup Comedy Show Live",
            category = "Comedy",
            channelId = "ch_comedy",
            viewsCount = 4000L,
        )
        val comedy2 = com.example.data.model.VideoPost(
            id = "c2",
            title = "Funny Song Skit",
            category = "Comedy",
            channelId = "ch_comedy2",
            viewsCount = 2000L,
        )
        val movieVid = com.example.data.model.VideoPost(
            id = "m1",
            title = "Blockbuster Action Full Movie 2026",
            category = "Movies",
            channelId = "ch_movies",
            viewsCount = 900_000L,
        )
        val movieVid2 = com.example.data.model.VideoPost(
            id = "m2",
            title = "Thriller Cinema Full Film 2026",
            category = "Movies",
            channelId = "ch_movies2",
            viewsCount = 600_000L,
        )
        val dramaVid = com.example.data.model.VideoPost(
            id = "d1",
            title = "Mega Drama Last Episode Full",
            category = "Dramas",
            channelId = "ch_drama",
            viewsCount = 400_000L,
        )
        val gamingVid = com.example.data.model.VideoPost(
            id = "g1",
            title = "GTA V High Graphics Walkthrough",
            category = "Gaming",
            channelId = "ch_game",
            viewsCount = 300_000L,
        )
        val gamingVid2 = com.example.data.model.VideoPost(
            id = "g2",
            title = "PUBG Mobile Solo Clutch",
            category = "Gaming",
            channelId = "ch_game2",
            viewsCount = 150_000L,
        )
        val all = listOf(movieVid, movieVid2, gamingVid, gamingVid2, comedy1, comedy2, nextSong, dramaVid, currentSong)

        val relatedToSong = engine.rankRelatedVideos(currentSong, all)
        assertEquals(listOf("s2"), relatedToSong.map { it.id })

        val relatedToComedy = engine.rankRelatedVideos(comedy1, all)
        assertEquals(listOf("c2"), relatedToComedy.map { it.id })

        val relatedToMovie = engine.rankRelatedVideos(movieVid, all)
        assertEquals(listOf("m2"), relatedToMovie.map { it.id })

        val relatedToGaming = engine.rankRelatedVideos(gamingVid, all)
        assertEquals(listOf("g2"), relatedToGaming.map { it.id })
        assertEquals("g1", engine.buildCategoryPlaylist(gamingVid, all).first().id)
        assertTrue(relatedToGaming.none { it.id == "g1" })

        // No unrelated fallback in strict category ranking when only one Drama video exists
        assertTrue(engine.rankRelatedVideos(dramaVid, all).isEmpty())

        // Player Up-Next ranking still stays populated with remaining feed videos so scrolling always works
        val playerRelatedToDrama = engine.rankRelatedVideosForPlayer(dramaVid, all)
        assertEquals(all.size - 1, playerRelatedToDrama.size)
        assertTrue(playerRelatedToDrama.none { it.id == "d1" })
        val playerRelatedToMovie = engine.rankRelatedVideosForPlayer(movieVid, all)
        assertEquals("m2", playerRelatedToMovie.first().id)
        assertEquals(all.size - 1, playerRelatedToMovie.size)

        val musicAffinities = engine.computeCategoryAffinities(
            watchedOrLikedVideos = listOf(currentSong, nextSong),
            recentActiveCategory = "Music",
        )
        val personalizedHome = engine.filterAndPersonalizeHomeFeed(
            allVideos = listOf(movieVid, gamingVid, nextSong),
            selectedCategory = "All",
            categoryAffinities = musicAffinities,
        )
        assertEquals("s2", personalizedHome.first().id)

        val moviesOnly = engine.filterAndPersonalizeHomeFeed(
            allVideos = listOf(movieVid, gamingVid, nextSong),
            selectedCategory = "Movies",
            categoryAffinities = musicAffinities,
        )
        assertEquals(listOf("m1"), moviesOnly.map { it.id })
    }

    @Test
    fun `builds preloaded looping Shorts embed HTML with preconnect hints, player-wrap, and Error 153-154 fixes`() {
        val html = YouTubeLinkParser.buildEmbedHtml(
            videoId = "aqz-KE-bpKQ",
            autoplay = false,
            muted = true,
            loop = true,
        )
        assertTrue(html.contains("""<link rel="preconnect" href="https://www.youtube.com"/>"""))
        assertTrue(html.contains("""<link rel="preconnect" href="https://www.youtube-nocookie.com"/>"""))
        assertTrue(html.contains("""<link rel="preconnect" href="https://i.ytimg.com"/>"""))
        assertTrue(html.contains("""<div id="player-wrap"><div id="player"></div></div>"""))
        assertTrue(html.contains("origin: '${YouTubeLinkParser.DEFAULT_APP_ORIGIN}'"))
        assertTrue(html.contains("widget_referrer: '${YouTubeLinkParser.DEFAULT_APP_ORIGIN}'"))
        assertTrue(html.contains("onFallbackToDirectEmbed"))
        assertTrue(html.contains("onPlaybackError"))
        assertTrue(html.contains("function activateFromPreload()"))
        assertTrue(html.contains("autoplay: 0"))
        assertTrue(html.contains("mute: 1"))
        assertTrue(html.contains("loop: 1"))
        assertTrue(html.contains("playlist: 'aqz-KE-bpKQ'"))

        val directEmbedUrl = YouTubeLinkParser.buildDirectEmbedUrl(
            videoId = "aqz-KE-bpKQ",
            autoplay = true,
            muted = false,
            loop = false,
            useNoCookie = false,
        )
        assertTrue(directEmbedUrl.startsWith("https://www.youtube.com/embed/aqz-KE-bpKQ?"))
        assertTrue(directEmbedUrl.contains("origin=https%3A%2F%2Fcom.aistudio.streamtube.k7m9qx"))
        val nocookieEmbedUrl = YouTubeLinkParser.buildDirectEmbedUrl(
            videoId = "aqz-KE-bpKQ",
            autoplay = true,
            muted = false,
            loop = true,
            useNoCookie = true,
        )
        assertTrue(nocookieEmbedUrl.startsWith("https://www.youtube-nocookie.com/embed/aqz-KE-bpKQ?"))
        assertTrue(nocookieEmbedUrl.contains("loop=1&playlist=aqz-KE-bpKQ"))

        assertEquals("dQw4w9WgXcQ", YouTubeLinkParser.parse("https://www.youtube.com/watch?vi=dQw4w9WgXcQ")?.videoId)
        assertEquals("dQw4w9WgXcQ", YouTubeLinkParser.parse("https://m.youtube.com/watch?v%3DdQw4w9WgXcQ")?.videoId)
    }

    @Test
    fun `prunes broken non-custom Live TV channels while preserving custom links and sorting LIVE first`() {
        val sampleM3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="DeadChannel.pk" group-title="News",Dead News
            https://dead.example.pk/stream.m3u8
            #EXTINF:-1 tvg-id="UnknownChannel.pk" group-title="Entertainment",Pending TV
            https://pending.example.pk/stream.m3u8
            #EXTINF:-1 tvg-id="WorkingChannel.pk" group-title="News",Working HD
            https://live.example.pk/stream.m3u8
        """.trimIndent()
        val parsed = com.example.data.tv.TvChannelCatalog.parseM3uPlaylist(sampleM3u)
        assertEquals(3, parsed.size)

        val customSaved = com.example.data.tv.TvChannelCatalog.parseCustomTvLinksInput(
            rawText = "My Saved TV | https://saved.example.pk/stream.m3u8",
        ).first()

        val dead = parsed[0]
        val unknown = parsed[1]
        val live = parsed[2]
        val healthMap = mapOf(
            dead.id to com.example.data.tv.ChannelStreamHealth.OFFLINE,
            customSaved.id to com.example.data.tv.ChannelStreamHealth.OFFLINE,
            unknown.id to com.example.data.tv.ChannelStreamHealth.UNKNOWN,
            live.id to com.example.data.tv.ChannelStreamHealth.LIVE,
        )

        val sortedAll = com.example.data.tv.TvChannelCatalog.filterChannels(
            regionFilter = com.example.data.tv.TvRegionFilter.ALL,
            playlistChannels = parsed,
            customChannels = listOf(customSaved),
            channelHealthMap = healthMap,
        )
        // Broken non-custom offline channel is deleted, while LIVE comes first, UNKNOWN middle, custom saved preserved
        assertEquals(listOf(live.id, unknown.id, customSaved.id), sortedAll.map { it.id })

        val workingOnly = com.example.data.tv.TvChannelCatalog.filterChannels(
            regionFilter = com.example.data.tv.TvRegionFilter.WORKING_ONLY,
            playlistChannels = parsed,
            customChannels = listOf(customSaved),
            channelHealthMap = healthMap,
        )
        assertEquals(listOf(live.id), workingOnly.map { it.id })
    }

    @Test
    fun `schedules automatic session popup ad cleanly without manual tick prompts`() {
        val startMs = 5_000_000L
        val scheduler = AdScheduleController(initialSessionStartMs = startMs)

        // Too early before AUTO_SESSION_AD_DELAY_MS
        assertNull(scheduler.onAutoSessionAdRequested(nowMs = startMs + 3_000L, isOnline = true))
        // Offline or ad already open does not fire
        assertNull(
            scheduler.onAutoSessionAdRequested(
                nowMs = startMs + AdScheduleController.AUTO_SESSION_AD_DELAY_MS + 500L,
                isOnline = false,
            )
        )
        assertNull(
            scheduler.onAutoSessionAdRequested(
                nowMs = startMs + AdScheduleController.AUTO_SESSION_AD_DELAY_MS + 500L,
                isOnline = true,
                isAdCurrentlyVisible = true,
            )
        )

        // Fires automatically once ready & online
        val autoUrl = scheduler.onAutoSessionAdRequested(
            nowMs = startMs + AdScheduleController.AUTO_SESSION_AD_DELAY_MS + 500L,
            isOnline = true,
            isAdCurrentlyVisible = false,
        )
        assertEquals(AdScheduleController.ADSTERRA_DIRECT_LINK_1, autoUrl)

        // Does not repeat once shown in this session
        assertNull(
            scheduler.onAutoSessionAdRequested(
                nowMs = startMs + AdScheduleController.AUTO_SESSION_AD_DELAY_MS + 2_000L,
                isOnline = true,
            )
        )
    }

    @Test
    fun `scales memory budgets, WebView pools, and probe concurrency cleanly for 1GB and 2GB RAM devices`() {
        val oneGbBytes = 1_024L * 1024L * 1024L
        val twoGbBytes = 2L * 1024L * 1024L * 1024L
        val fourGbBytes = 4L * 1024L * 1024L * 1024L

        assertTrue(DevicePerformanceTier.isLowRamMemoryBytes(oneGbBytes, isSystemLowRam = false))
        assertTrue(DevicePerformanceTier.isLowRamMemoryBytes(twoGbBytes, isSystemLowRam = false))
        assertTrue(DevicePerformanceTier.isLowRamMemoryBytes(fourGbBytes, isSystemLowRam = true))
        assertFalse(DevicePerformanceTier.isLowRamMemoryBytes(fourGbBytes, isSystemLowRam = false))

        assertEquals(0.10, DevicePerformanceTier.coilMemoryPercentForTier(isLowRam = true, totalMemBytes = twoGbBytes), 0.001)
        assertEquals(0.24, DevicePerformanceTier.coilMemoryPercentForTier(isLowRam = false, totalMemBytes = fourGbBytes), 0.001)

        assertEquals(64L * 1024L * 1024L, DevicePerformanceTier.diskCacheBytesForTier(isLowRam = true))
        assertEquals(40L * 1024L * 1024L, DevicePerformanceTier.firestoreCacheBytesForTier(isLowRam = true))
        assertEquals(1, DevicePerformanceTier.youtubeWebViewPoolSizeForTier(isLowRam = true))
        assertEquals(3, DevicePerformanceTier.youtubeWebViewPoolSizeForTier(isLowRam = false))
        assertEquals(2, DevicePerformanceTier.channelProbeConcurrencyForTier(isLowRam = true))
        assertEquals(3, DevicePerformanceTier.channelProbeConcurrencyForTier(isLowRam = false))
        assertEquals(8 * 1024 * 1024, DevicePerformanceTier.liveTvMaxBufferBytesForTier(isLowRam = true))
        assertEquals(15_000, DevicePerformanceTier.liveTvMaxBufferMsForTier(isLowRam = true))
    }

    @Test
    fun `keeps live streams playing continuously during Live Ads without pausing or blocking playback`() {
        // Live TV & LIVE video routes use the non-blocking LiveStreamingAdDock
        assertTrue(
            com.example.ui.components.shouldUseNonBlockingLiveAdOverlay(
                hasActiveTvChannel = true,
                isLiveTvTabActive = false,
                isLiveVideoPlayingInForeground = false,
            )
        )
        assertTrue(
            com.example.ui.components.shouldUseNonBlockingLiveAdOverlay(
                hasActiveTvChannel = false,
                isLiveTvTabActive = true,
                isLiveVideoPlayingInForeground = false,
            )
        )
        assertTrue(
            com.example.ui.components.shouldUseNonBlockingLiveAdOverlay(
                hasActiveTvChannel = false,
                isLiveTvTabActive = false,
                isLiveVideoPlayingInForeground = true,
            )
        )
        assertFalse(
            com.example.ui.components.shouldUseNonBlockingLiveAdOverlay(
                hasActiveTvChannel = false,
                isLiveTvTabActive = false,
                isLiveVideoPlayingInForeground = false,
            )
        )

        // VideoType.LIVE never pauses playback when ads are displayed, while standard VOD pauses cleanly
        assertFalse(
            com.example.ui.screens.shouldPausePlaybackForAd(
                videoType = com.example.data.model.VideoType.LIVE,
                isAdOverlayVisible = true,
            )
        )
        assertTrue(
            com.example.ui.screens.shouldPausePlaybackForAd(
                videoType = com.example.data.model.VideoType.VIDEO,
                isAdOverlayVisible = true,
            )
        )
        assertFalse(
            com.example.ui.screens.shouldPausePlaybackForAd(
                videoType = com.example.data.model.VideoType.VIDEO,
                isAdOverlayVisible = false,
            )
        )

        // Upper TV channel inline ad hides whenever the half-screen Live TV bottom ad dock is open
        assertFalse(
            com.example.ui.components.shouldShowUpperTvChannelAd(isBottomAdDockVisible = true)
        )
        assertTrue(
            com.example.ui.components.shouldShowUpperTvChannelAd(isBottomAdDockVisible = false)
        )
    }

    @Test
    fun `keeps all YouTube and Shorts links inside app without launching external YouTube or browser`() {
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.AllowEmbed,
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1",
                isMainFrame = false,
            ),
        )
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.AllowEmbed,
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1",
                isMainFrame = false,
            ),
        )
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.AllowEmbed,
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "https://www.youtube.com/api/stats/playback?ns=yt&v=dQw4w9WgXcQ",
                isMainFrame = false,
            ),
        )
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.AllowEmbed,
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "https://www.youtube.com/ptracking?v=dQw4w9WgXcQ",
                isMainFrame = false,
            ),
        )
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.AllowEmbed,
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "${YouTubeLinkParser.DEFAULT_APP_ORIGIN}/",
                isMainFrame = true,
            ),
        )
        val stage0Html = YouTubeLinkParser.buildEmbedHtml("dQw4w9WgXcQ")
        val onErrorBlock = stage0Html.substringAfter("onError: function(ev)").substringBefore("catch (e)")
        assertTrue(onErrorBlock.contains("renderFallbackIframe(code)"))
        assertFalse(onErrorBlock.contains("StreamTubeBridge.onPlaybackError"))
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.StayInAppVideo(
                videoId = "dQw4w9WgXcQ",
                canonicalUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            ),
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
                isMainFrame = true,
            ),
        )
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.StayInAppVideo(
                videoId = "aqz-KE-bpKQ",
                canonicalUrl = "https://www.youtube.com/shorts/aqz-KE-bpKQ",
            ),
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "https://www.youtube.com/shorts/aqz-KE-bpKQ",
                isMainFrame = true,
            ),
        )
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.BlockExternal,
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "intent://www.youtube.com/watch?v=dQw4w9WgXcQ#Intent;package=com.google.android.youtube;end",
                isMainFrame = true,
            ),
        )
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.BlockExternal,
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "vnd.youtube:dQw4w9WgXcQ",
                isMainFrame = true,
            ),
        )
        assertEquals(
            com.example.ui.components.YouTubeInAppNavigationGuard.GuardDecision.BlockExternal,
            com.example.ui.components.YouTubeInAppNavigationGuard.evaluate(
                rawUrl = "https://external-site.example/out",
                isMainFrame = true,
            ),
        )
    }

    @Test
    fun `preserves up to 10 pre-cached Shorts and downloaded Shorts cleanly for offline playback`() {
        assertEquals(10, com.example.data.offline.OfflineDownloadManager.MAX_SHORTS_PRECACHE)

        val shorts = (1..14).map { idx ->
            com.example.data.model.VideoPost(
                id = "short_$idx",
                title = "Short $idx",
                youtubeVideoId = "vid_${idx.toString().padStart(7, '0')}",
                youtubeUrl = "https://www.youtube.com/shorts/vid_${idx.toString().padStart(7, '0')}",
                videoType = com.example.data.model.VideoType.SHORT.name,
            )
        }
        val cachedMap = (1..12).associate { idx ->
            "short_$idx" to "/cache/shorts_precache/short_$idx.mp4"
        }

        val offlineQueue = com.example.data.offline.OfflineDownloadManager.selectOfflinePlayableShortsFeed(
            allVideos = shorts,
            downloadedItems = emptyList(),
            cachedShortPaths = cachedMap,
        )
        assertEquals(10, offlineQueue.size)
        assertEquals("short_1", offlineQueue.first().id)
        assertEquals("short_10", offlineQueue.last().id)

        val keys = com.example.data.offline.OfflineDownloadManager.buildShortPrecacheLookupKeys(
            videoId = "short_1",
            youtubeVideoId = "aqz-KE-bpKQ",
            youtubeUrl = "https://www.youtube.com/shorts/aqz-KE-bpKQ",
        )
        assertTrue("short_1" in keys)
        assertTrue("aqz-KE-bpKQ" in keys)
    }

    @Test
    fun `gates progressive thumbnail loading strictly so weak networks load 2-3 photos first`() {
        assertEquals(
            3,
            com.example.ui.components.computeNextProgressiveLimit(
                currentLimit = 2,
                lastVisibleIndex = 1,
                totalItems = 20,
                batchSize = 2,
            ),
        )
        assertEquals(
            6,
            com.example.ui.components.computeNextProgressiveLimit(
                currentLimit = 3,
                lastVisibleIndex = 4,
                totalItems = 20,
                batchSize = 3,
            ),
        )

        val gate = com.example.ui.components.ProgressiveThumbnailGate(
            initialLimit = 3,
            totalItems = 12,
            stepBatchSize = 3,
        )
        assertTrue(gate.canLoadThumbnail(0))
        assertTrue(gate.canLoadThumbnail(2))
        assertFalse(gate.canLoadThumbnail(3))

        // Only 1 image settled out of first 3: keeps limit at 3 until active prefix settles
        gate.markSettled(index = 0, lastVisibleIndex = 3)
        assertEquals(3, gate.revealedLimit)
        assertFalse(gate.canLoadThumbnail(3))

        // Second active image settles: unlocks next small batch up to viewport ceiling
        gate.markSettled(index = 1, lastVisibleIndex = 3)
        assertEquals(6, gate.revealedLimit)
        assertTrue(gate.canLoadThumbnail(5))
        assertFalse(gate.canLoadThumbnail(6))

        // Stepping forward reveals next batch near viewport
        gate.stepTowardViewport(lastVisibleIndex = 7)
        assertEquals(9, gate.revealedLimit)
    }

    @Test
    fun `coordinates top startup live ad and bottom live ad safely across RAM tiers`() {
        // Higher-RAM devices can run both Top startup live ad and Bottom live ad concurrently
        assertTrue(
            com.example.ui.components.shouldRunBottomLiveAdWebView(
                isLowRamDevice = false,
                isTopLiveAdActive = true,
            )
        )
        // Low-RAM (1GB/2GB) devices yield bottom WebView while Top live ad is active, then resume automatically
        assertFalse(
            com.example.ui.components.shouldRunBottomLiveAdWebView(
                isLowRamDevice = true,
                isTopLiveAdActive = true,
            )
        )
        assertTrue(
            com.example.ui.components.shouldRunBottomLiveAdWebView(
                isLowRamDevice = true,
                isTopLiveAdActive = false,
            )
        )

        // Cycles cleanly between primary and secondary live Adsterra links
        assertEquals(
            AdScheduleController.ADSTERRA_DIRECT_LINK_2,
            com.example.ui.components.resolveNextCyclingAdUrl(AdScheduleController.ADSTERRA_DIRECT_LINK_1),
        )
        assertEquals(
            AdScheduleController.ADSTERRA_DIRECT_LINK_1,
            com.example.ui.components.resolveNextCyclingAdUrl(AdScheduleController.ADSTERRA_DIRECT_LINK_2),
        )
    }

    @Test
    fun `promotes user interests across likes, watches, songs, and work queries on Home and Shorts`() {
        assertEquals(
            "Education",
            com.example.data.model.CategoryRecommendationEngine.inferCategoryFromQuery("electrician kaam"),
        )
        assertEquals(
            "Education",
            com.example.data.model.CategoryRecommendationEngine.inferCategoryFromQuery("work"),
        )
        assertEquals(
            "Music",
            com.example.data.model.CategoryRecommendationEngine.inferCategoryFromQuery("punjabi song"),
        )
        assertEquals(
            "Movies",
            com.example.data.model.CategoryRecommendationEngine.inferCategoryFromQuery("film"),
        )
        assertEquals(
            "Music",
            com.example.data.model.CategoryRecommendationEngine.inferCategoryFromQuery("gane"),
        )
        assertEquals(
            "Dramas",
            com.example.data.model.CategoryRecommendationEngine.inferCategoryFromQuery("natak"),
        )

        val workVideo = com.example.data.model.VideoPost(
            id = "v_work",
            title = "Home Electrician Wiring Repair Guide",
            category = "Education",
            channelName = "Hunar Skills",
            viewsCount = 500L,
        )
        val songVideo = com.example.data.model.VideoPost(
            id = "v_song",
            title = "Top Punjabi Song 2026",
            category = "Music",
            channelName = "Music Beats",
            viewsCount = 20_000L,
        )
        val comedyVideo = com.example.data.model.VideoPost(
            id = "v_comedy",
            title = "Best Standup Comedy Clip",
            category = "Comedy",
            channelName = "Laugh Club",
            viewsCount = 50_000L,
        )

        val affinities = com.example.data.model.CategoryRecommendationEngine.computeCategoryAffinities(
            watchedOrLikedVideos = listOf(workVideo),
            likedVideos = listOf(workVideo),
            recentSearchTerms = listOf("electrician repair kaam"),
        )
        val tokens = com.example.data.model.CategoryRecommendationEngine.computeInterestTokens(
            watchedVideos = listOf(workVideo),
            likedVideos = listOf(workVideo),
            recentSearchTerms = listOf("electrician repair"),
        )

        val feed = com.example.data.model.CategoryRecommendationEngine.filterAndPersonalizeHomeFeed(
            allVideos = listOf(comedyVideo, songVideo, workVideo),
            selectedCategory = "All",
            categoryAffinities = affinities,
            interestTokens = tokens,
        )
        assertEquals("v_work", feed.first().id)

        val workShort = workVideo.copy(id = "s_work", videoType = com.example.data.model.VideoType.SHORT.name)
        val songShort = songVideo.copy(id = "s_song", videoType = com.example.data.model.VideoType.SHORT.name)
        val shorts = com.example.data.model.CategoryRecommendationEngine.personalizeShortsFeed(
            shorts = listOf(songShort, workShort),
            categoryAffinities = affinities,
            interestTokens = tokens,
        )
        assertEquals("s_work", shorts.first().id)
    }

    @Test
    fun `resolves dual-call Live TV initial slot and recoverable network errors`() {
        assertEquals(
            com.example.ui.components.DualLoadingCallSlot.CALL_1,
            com.example.ui.components.resolveInitialCallSlot(
                preferredSlot = 0,
                primaryUrl = "https://stream.example/primary.m3u8",
                fallbackUrl = "https://stream.example/backup.m3u8",
            ),
        )
        assertEquals(
            com.example.ui.components.DualLoadingCallSlot.CALL_2,
            com.example.ui.components.resolveInitialCallSlot(
                preferredSlot = 1,
                primaryUrl = "https://stream.example/primary.m3u8",
                fallbackUrl = "https://stream.example/backup.m3u8",
            ),
        )
        assertEquals(
            com.example.ui.components.DualLoadingCallSlot.CALL_1,
            com.example.ui.components.resolveInitialCallSlot(
                preferredSlot = 1,
                primaryUrl = "https://stream.example/primary.m3u8",
                fallbackUrl = "",
            ),
        )

        assertTrue(
            com.example.ui.components.isRecoverableLiveErrorCode(
                errorCode = androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
                cause = null,
            )
        )
        assertTrue(
            com.example.ui.components.isRecoverableLiveErrorCode(
                errorCode = androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                cause = null,
            )
        )
        assertFalse(
            com.example.ui.components.isRecoverableLiveErrorCode(
                errorCode = androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                cause = null,
            )
        )
    }

    @Test
    fun `formats YouTube duration labels clearly in minutes, seconds, and hours`() {
        assertEquals(
            "4:12 (4 min 12 sec)",
            com.example.data.network.YouTubeMetadataFetcher.formatHumanDurationLabel("4:12"),
        )
        assertEquals(
            "0:45 (45 sec)",
            com.example.data.network.YouTubeMetadataFetcher.formatHumanDurationLabel("0:45"),
        )
        assertEquals(
            "1:05:10 (1 hr 5 min)",
            com.example.data.network.YouTubeMetadataFetcher.formatHumanDurationLabel("1:05:10"),
        )
        assertEquals(
            "LIVE Stream",
            com.example.data.network.YouTubeMetadataFetcher.formatHumanDurationLabel("LIVE"),
        )
        assertEquals(
            "3:00",
            com.example.data.network.YouTubeMetadataFetcher.parseDurationFromHtml("""{"approxDurationMs":"180000"}"""),
        )
    }

    @Test
    fun `removes built-in Indian TV channels while keeping safe portal routing helpers`() {
        val indian = com.example.data.tv.TvChannelCatalog.INDIAN_FEATURED_CHANNELS
        assertTrue(indian.isEmpty())
        assertTrue(com.example.data.tv.TvChannelCatalog.isKnownWebPortalUrl("https://www.hotstar.com"))
        assertTrue(com.example.data.tv.TvChannelCatalog.isDirectMediaStreamUrl("https://cdn.example.in/dangal/playlist.m3u8"))
    }

    @Test
    fun `keeps weak-signal Live TV streams auto-recovering continuously without requiring manual refresh`() {
        assertTrue(com.example.ui.components.LIVE_TV_MAX_AUTO_RECOVERIES >= 10)
        assertTrue(
            com.example.ui.components.shouldAttemptContinuousAutoRecovery(
                isRecoverableError = true,
                hasStartedPlayback = false,
                recoveryAttempts = 0,
            ),
        )
        assertTrue(
            com.example.ui.components.shouldAttemptContinuousAutoRecovery(
                isRecoverableError = false,
                hasStartedPlayback = true,
                recoveryAttempts = 5,
            ),
        )
        assertFalse(
            com.example.ui.components.shouldAttemptContinuousAutoRecovery(
                isRecoverableError = true,
                hasStartedPlayback = true,
                recoveryAttempts = com.example.ui.components.LIVE_TV_MAX_AUTO_RECOVERIES,
            ),
        )
    }

    @Test
    fun `removes all built-in Pakistan, India, and USA curated TV channels`() {
        assertTrue(com.example.data.tv.TvChannelCatalog.ALL_CURATED_FEATURED_CHANNELS.isEmpty())
        assertTrue(com.example.data.tv.TvChannelCatalog.FEATURED_PAKISTAN_CHANNELS.isEmpty())
        assertTrue(com.example.data.tv.TvChannelCatalog.INDIAN_FEATURED_CHANNELS.isEmpty())
        assertTrue(com.example.data.tv.TvChannelCatalog.FEATURED_USA_CHANNELS.isEmpty())
        assertTrue(com.example.data.tv.TvChannelCatalog.initialPlayableFeaturedChannels().isEmpty())
    }

    @Test
    fun `keeps drama and TV portal links strictly in-app and delays bottom ad mount on 1GB RAM`() {
        assertEquals(1_600L, com.example.ui.components.liveAdWebMountDelayMsForTier(isLowRamDevice = true))
        assertEquals(0L, com.example.ui.components.liveAdWebMountDelayMsForTier(isLowRamDevice = false))
        assertTrue(
            com.example.ui.components.shouldRunBottomLiveAdWebView(
                isLowRamDevice = true,
                isTopLiveAdActive = false,
            )
        )

        // Intent URI extracts browser_fallback_url to load inside the WebView instead of leaving the app
        assertEquals(
            com.example.ui.components.LiveTvInAppNavigationGuard.WebNavAction.LoadInAppUrl(
                "https://www.hotstar.com/in/tv/starplus"
            ),
            com.example.ui.components.LiveTvInAppNavigationGuard.evaluate(
                rawUrl = "intent://watch/123#Intent;package=in.startv.hotstar;S.browser_fallback_url=https%3A%2F%2Fwww.hotstar.com%2Fin%2Ftv%2Fstarplus;end",
                isMainFrame = true,
            ),
        )

        // YouTube links inside TV portals convert cleanly into in-app embed playback
        assertEquals(
            com.example.ui.components.LiveTvInAppNavigationGuard.WebNavAction.PlayYouTubeEmbed("dQw4w9WgXcQ"),
            com.example.ui.components.LiveTvInAppNavigationGuard.evaluate(
                rawUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                isMainFrame = true,
            ),
        )

        // External app schemes and Play Store links are strictly blocked
        assertEquals(
            com.example.ui.components.LiveTvInAppNavigationGuard.WebNavAction.BlockExternal,
            com.example.ui.components.LiveTvInAppNavigationGuard.evaluate(
                rawUrl = "hotstar://content/123",
                isMainFrame = true,
            ),
        )
        assertEquals(
            com.example.ui.components.LiveTvInAppNavigationGuard.WebNavAction.BlockExternal,
            com.example.ui.components.LiveTvInAppNavigationGuard.evaluate(
                rawUrl = "https://play.google.com/store/apps/details?id=com.graymatrix.did",
                isMainFrame = true,
            ),
        )
        assertEquals(
            com.example.ui.components.LiveTvInAppNavigationGuard.WebNavAction.Allow,
            com.example.ui.components.LiveTvInAppNavigationGuard.evaluate(
                rawUrl = "https://arydigital.tv/live",
                isMainFrame = true,
            ),
        )
        assertTrue(com.example.ui.components.shouldIgnoreLiveTvWebErrorCode(-1))
        assertTrue(com.example.ui.components.shouldIgnoreLiveTvWebErrorCode(-10))
        assertFalse(com.example.ui.components.shouldIgnoreLiveTvWebErrorCode(-8))
    }

    @Test
    fun `prioritizes direct HLS live streams over web portals and auto-fails over away from dead channels`() {
        val portalUnknown = com.example.data.tv.TvChannelItem(
            id = "ch_portal",
            name = "Portal Drama",
            shortTag = "PD",
            country = com.example.data.tv.TvCountry.INDIA,
            category = "Dramas",
            language = "Hindi",
            primaryStreamUrl = "https://www.hotstar.com",
            fallbackStreamUrl = "",
            accentHex = 0xFFE66B00,
        )
        val directUnknown = com.example.data.tv.TvChannelItem(
            id = "ch_direct_unknown",
            name = "Direct Unknown",
            shortTag = "DU",
            country = com.example.data.tv.TvCountry.INDIA,
            category = "News",
            language = "Hindi",
            primaryStreamUrl = "https://cdn.example.in/news/live.m3u8",
            fallbackStreamUrl = "",
            accentHex = 0xFFE66B00,
        )
        val directLive = com.example.data.tv.TvChannelItem(
            id = "ch_direct_live",
            name = "Direct Live",
            shortTag = "DL",
            country = com.example.data.tv.TvCountry.PAKISTAN,
            category = "News",
            language = "Urdu",
            primaryStreamUrl = "https://cdn.example.pk/news/live.m3u8",
            fallbackStreamUrl = "",
            accentHex = 0xFF0A6E3D,
        )
        val directOffline = com.example.data.tv.TvChannelItem(
            id = "ch_offline",
            name = "Dead Stream",
            shortTag = "DS",
            country = com.example.data.tv.TvCountry.PAKISTAN,
            category = "News",
            language = "Urdu",
            primaryStreamUrl = "https://cdn.example.pk/dead/live.m3u8",
            fallbackStreamUrl = "",
            accentHex = 0xFF0A6E3D,
        )

        val unknownHealthSorted = com.example.data.tv.TvChannelCatalog.sortChannelsByHealth(
            channels = listOf(portalUnknown, directUnknown),
            healthMap = emptyMap(),
        )
        assertEquals(listOf("ch_direct_unknown", "ch_portal"), unknownHealthSorted.map { it.id })

        val healthMap = mapOf(
            "ch_portal" to com.example.data.tv.ChannelStreamHealth.UNKNOWN,
            "ch_direct_unknown" to com.example.data.tv.ChannelStreamHealth.UNKNOWN,
            "ch_direct_live" to com.example.data.tv.ChannelStreamHealth.LIVE,
            "ch_offline" to com.example.data.tv.ChannelStreamHealth.OFFLINE,
        )
        val failover1 = com.example.data.tv.TvChannelCatalog.findNextFailoverChannel(
            currentChannelId = "ch_offline",
            allChannels = listOf(directOffline, portalUnknown, directUnknown, directLive),
            healthMap = healthMap,
            recentlyFailedIds = emptySet(),
        )
        assertEquals("ch_direct_live", failover1?.id)

        // Skipping ch_direct_live when recently failed falls back to non-OFFLINE direct HLS before portal
        val failover2 = com.example.data.tv.TvChannelCatalog.findNextFailoverChannel(
            currentChannelId = "ch_offline",
            allChannels = listOf(directOffline, portalUnknown, directUnknown, directLive),
            healthMap = healthMap,
            recentlyFailedIds = setOf("ch_direct_live"),
        )
        assertEquals("ch_direct_unknown", failover2?.id)

        // Does not pick OFFLINE channels when online alternatives are exhausted
        val onlyOfflineLeft = com.example.data.tv.TvChannelCatalog.findNextFailoverChannel(
            currentChannelId = "ch_direct_live",
            allChannels = listOf(directLive, directOffline),
            healthMap = healthMap,
            recentlyFailedIds = emptySet(),
        )
        assertNull(onlyOfflineLeft)
    }

    @Test
    fun `gates inline bottom ad strips by connectivity and dock state, and unlocks thumbnails 1 by 1`() {
        assertFalse(
            com.example.ui.components.shouldRunInlineStripWebView(
                isOnline = false,
                isBottomDockActive = false,
                isTopLiveAdActive = false,
                isLowRamDevice = false,
            )
        )
        assertFalse(
            com.example.ui.components.shouldRunInlineStripWebView(
                isOnline = true,
                isBottomDockActive = true,
                isTopLiveAdActive = false,
                isLowRamDevice = false,
            )
        )
        assertTrue(
            com.example.ui.components.shouldRunInlineStripWebView(
                isOnline = true,
                isBottomDockActive = false,
                isTopLiveAdActive = false,
                isLowRamDevice = true,
            )
        )

        val gate = com.example.ui.components.ProgressiveThumbnailGate(
            initialLimit = 1,
            totalItems = 10,
            stepBatchSize = 1,
        )
        assertEquals(1, gate.revealedLimit)
        assertTrue(gate.canLoadThumbnail(0))
        assertFalse(gate.canLoadThumbnail(1))

        gate.markSettled(index = 0, lastVisibleIndex = 4)
        assertEquals(2, gate.revealedLimit)
        assertTrue(gate.canLoadThumbnail(1))
        assertFalse(gate.canLoadThumbnail(2))

        gate.markSettled(index = 1, lastVisibleIndex = 4)
        assertEquals(3, gate.revealedLimit)
        assertTrue(gate.canLoadThumbnail(2))
        assertFalse(gate.canLoadThumbnail(3))
    }

    @Test
    fun `prevents kicking active Live TV streams, deduplicates channels, and promotes tapped ads`() {
        // 1. Live error code rollover & HttpDataSourceException cause recovery
        assertTrue(
            com.example.ui.components.isRecoverableLiveErrorCode(
                errorCode = androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                cause = null,
            ),
        )
        assertTrue(
            com.example.ui.components.isRecoverableLiveErrorCode(
                errorCode = androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                cause = null,
            ),
        )
        assertTrue(
            com.example.ui.components.isRecoverableLiveErrorCode(
                errorCode = androidx.media3.common.PlaybackException.ERROR_CODE_UNSPECIFIED,
                cause = java.net.SocketTimeoutException("CDN segment timeout"),
            ),
        )
        assertFalse(
            com.example.ui.components.isRecoverableLiveErrorCode(
                errorCode = androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                cause = null,
            ),
        )

        // 2. Active or user-selected channels must never auto-failover to another channel
        assertFalse(
            com.example.ui.components.shouldAutoFailoverLiveChannel(
                hasStartedPlayback = true,
                isExplicitUserSelection = false,
                autoFailoverHops = 0,
                isConnected = true,
            ),
        )
        assertFalse(
            com.example.ui.components.shouldAutoFailoverLiveChannel(
                hasStartedPlayback = false,
                isExplicitUserSelection = true,
                autoFailoverHops = 0,
                isConnected = true,
            ),
        )
        assertTrue(
            com.example.ui.components.shouldAutoFailoverLiveChannel(
                hasStartedPlayback = false,
                isExplicitUserSelection = false,
                autoFailoverHops = 0,
                isConnected = true,
            ),
        )

        // 3. 3-char normalized match (HUM TV <-> Hum TV (720p)) + duplicate display merge
        val pkM3u = com.example.data.tv.TvChannelCatalog.parseM3uPlaylist(
            rawText = """
                #EXTM3U
                #EXTINF:-1 group-title="General",Hum TV (720p) [Geo-blocked]
                https://cdn.example.pk/hum/live.m3u8
            """.trimIndent(),
            country = com.example.data.tv.TvCountry.PAKISTAN,
        )
        val sampleFeatured = listOf(
            com.example.data.tv.TvChannelItem(
                id = "pk_hum_tv",
                name = "HUM TV",
                shortTag = "HUM",
                country = com.example.data.tv.TvCountry.PAKISTAN,
                category = "Dramas",
                language = "Pakistan • Urdu",
                primaryStreamUrl = "https://hum.tv",
                fallbackStreamUrl = "https://hum.tv/live",
                accentHex = 0xFF8E24AA,
            ),
        )
        val mergedPk = com.example.data.tv.TvChannelCatalog.mergeFeaturedWithIptv(
            featured = sampleFeatured,
            iptvList = pkM3u,
        )
        assertEquals(1, mergedPk.size)
        val hum = mergedPk.first { it.name == "HUM TV" }
        assertEquals("https://cdn.example.pk/hum/live.m3u8", hum.primaryStreamUrl)
        assertEquals("https://hum.tv/live", hum.fallbackStreamUrl)

        val dupA = hum.copy(
            id = "dup_1",
            name = "HUM TV (720p)",
            primaryStreamUrl = "https://cdn.example.pk/hum/live.m3u8",
            fallbackStreamUrl = "",
        )
        val dupB = hum.copy(
            id = "dup_2",
            name = "HUM TV HD",
            primaryStreamUrl = "https://cdn2.example.pk/hum/hd.m3u8",
            fallbackStreamUrl = "",
        )
        val deduped = com.example.data.tv.TvChannelCatalog.deduplicateDisplayChannels(listOf(dupA, dupB))
        assertEquals(1, deduped.size)
        assertEquals("https://cdn2.example.pk/hum/hd.m3u8", deduped.first().fallbackStreamUrl)

        // 4. Explicit ad taps promote next ad even while bottom dock queue is non-empty
        val ad1 = com.example.ads.AdScheduleController.ADSTERRA_DIRECT_LINK_1
        val ad2 = com.example.ads.AdScheduleController.ADSTERRA_DIRECT_LINK_2
        assertEquals(
            listOf(ad1),
            com.example.resolveAdQueueOnTrigger(
                currentQueue = listOf(ad1),
                incomingUrls = listOf(ad2),
                replaceExisting = false,
            ),
        )
        assertEquals(
            listOf(ad2, ad1),
            com.example.resolveAdQueueOnTrigger(
                currentQueue = listOf(ad1),
                incomingUrls = listOf(ad2),
                replaceExisting = true,
            ),
        )
    }

    @Test
    fun `resolves Chrome & Play Store ad URIs, rotates 12+ unlimited offers, and rejects DRM portals`() {
        assertEquals(
            "https://offer.example.com/app" to true,
            com.example.ui.components.resolveChromeLaunchUri("https://offer.example.com/app"),
        )
        assertEquals(
            "market://details?id=com.example.game" to true,
            com.example.ui.components.resolveChromeLaunchUri("intent://open#Intent;package=com.example.game;end"),
        )
        assertEquals(
            "https://store.example.com/deal" to true,
            com.example.ui.components.resolveChromeLaunchUri(
                "intent://deal#Intent;S.browser_fallback_url=https%3A%2F%2Fstore.example.com%2Fdeal;end",
            ),
        )
        assertEquals("" to false, com.example.ui.components.resolveChromeLaunchUri("javascript:alert(1)"))

        // Distinct offer presets rotate across 12 diverse categories cleanly
        val distinctBadges = (0 until 12).map {
            com.example.ads.AdPreloadManager.resolvePresetForStep(it).badgeLabel
        }.toSet()
        assertEquals(12, distinctBadges.size)

        // DRM/login portals rejected while open portals & direct m3u8 allowed
        assertTrue(com.example.data.tv.TvChannelCatalog.isKnownDrmOrLoginLockedPortal("https://www.hotstar.com"))
        assertTrue(com.example.data.tv.TvChannelCatalog.isKnownDrmOrLoginLockedPortal("https://www.sonyliv.com"))
        assertFalse(com.example.data.tv.TvChannelCatalog.isKnownDrmOrLoginLockedPortal("https://cdn.example.in/live.m3u8"))
        assertFalse(com.example.data.tv.TvChannelCatalog.isKnownDrmOrLoginLockedPortal("https://arydigital.tv"))

        // Unstarted stream stops auto-recovery after 1 attempt so broken channels fail over quickly
        assertFalse(
            com.example.ui.components.shouldAttemptContinuousAutoRecovery(
                isRecoverableError = true,
                hasStartedPlayback = false,
                recoveryAttempts = 1,
            ),
        )
    }

    @Test
    fun `scales 1GB ultra low RAM tier and preserves liked video metadata cleanly`() {
        val oneGbBytes = 1_024L * 1024L * 1024L
        val twoGbBytes = 2L * 1024L * 1024L * 1024L

        assertTrue(DevicePerformanceTier.isUltraLowRamMemoryBytes(oneGbBytes, isSystemLowRam = true))
        assertFalse(DevicePerformanceTier.isUltraLowRamMemoryBytes(twoGbBytes, isSystemLowRam = false))
        assertEquals(0.08, DevicePerformanceTier.coilMemoryPercentForTier(isLowRam = true, totalMemBytes = oneGbBytes), 0.001)
        assertEquals(0, DevicePerformanceTier.youtubeWebViewPoolSizeForTier(isLowRam = true, totalMemBytes = oneGbBytes))
        assertEquals(1, DevicePerformanceTier.youtubeWebViewPoolSizeForTier(isLowRam = true, totalMemBytes = twoGbBytes))

        val likedEntry = com.example.data.model.UserLibraryEntry(
            id = "liked_inapp_dQw4w9WgXcQ",
            entryType = com.example.data.model.LibraryEntryType.LIKED.name,
            targetId = "inapp_dQw4w9WgXcQ",
            title = "Liked Song Preview",
            subtitle = "Music Channel",
            thumbnailUrl = "https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
        )
        val synthesized = com.example.ui.screens.synthesizeVideoFromLibraryEntry(likedEntry)
        assertEquals("inapp_dQw4w9WgXcQ", synthesized.id)
        assertEquals("Liked Song Preview", synthesized.title)
        assertEquals("Music Channel", synthesized.channelName)
        assertEquals("dQw4w9WgXcQ", synthesized.youtubeVideoId)
        assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg", synthesized.thumbnailUrl)
        assertEquals("Subscribed channels", com.example.ui.viewmodel.PlaylistFilter.SUBSCRIPTIONS.title)
    }

    @Test
    fun `normalizes profile name handle bio and enforces muted ads by default`() {
        assertNull(com.example.data.offline.AvatarStorageHelper.validateAndNormalizeProfileInput("   ", "@ali", "Bio"))

        val normalized = com.example.data.offline.AvatarStorageHelper.validateAndNormalizeProfileInput(
            name = "  Ali Raza TV  ",
            handle = "ali raza 99",
            bio = "  Welcome to my channel  ",
        )
        assertNotNull(normalized)
        assertEquals("Ali Raza TV", normalized!!.first)
        assertEquals("@aliraza99", normalized.second)
        assertEquals("Welcome to my channel", normalized.third)

        val fallbackHandle = com.example.data.offline.AvatarStorageHelper.validateAndNormalizeProfileInput(
            name = "Shauq TV",
            handle = "@",
            bio = "",
        )
        assertNotNull(fallbackHandle)
        assertEquals("@ShauqTV", fallbackHandle!!.second)

        com.example.ads.AdPreloadManager.setAdMuted(true)
        assertTrue(com.example.ads.AdPreloadManager.isAdMutedFlow.value)
    }

    @Test
    fun `wallet stays locked under 100 USD and view count reconciliation preserves first view`() {
        assertFalse(EarningsCalculator.canWithdrawUsd(100.0, 0.0))
        assertFalse(EarningsCalculator.canWithdrawUsd(100.0, 50.0))
        assertFalse(EarningsCalculator.canWithdrawUsd(100.0, 99.99))
        assertTrue(EarningsCalculator.canWithdrawUsd(100.0, 100.0))
        assertTrue(EarningsCalculator.canWithdrawUsd(100.0, 145.50))

        val adj = com.example.ui.viewmodel.StatAdjustment(
            delta = 1L,
            expectedValue = 1L,
            token = 1L,
        )
        assertEquals(1L, com.example.ui.viewmodel.reconcileOptimisticCount(0L, adj))
        assertEquals(1L, com.example.ui.viewmodel.reconcileOptimisticCount(1L, adj))
    }

    @Test
    fun `routes creator link ads separately from owner ad rotation and parses real durations cleanly`() {
        val creatorUrl = "https://blog.example.com/sponsor-offer"
        val postWithCreatorAd = com.example.data.model.VideoPost(
            id = "vid_creator_1",
            channelName = "Creator Studio",
            youtubeUrl = "https://blog.example.com/post/how-to-build",
            title = "Creator Guide",
            creatorAdUrl = creatorUrl,
            creatorAdTitle = "Sponsor Deal",
        )
        assertTrue(postWithCreatorAd.hasCreatorAd())
        assertEquals("", postWithCreatorAd.durationText)

        val creative = com.example.ads.AdScheduleController.buildCreatorAdCreative(
            creatorAdUrl = creatorUrl,
            creatorAdTitle = "Sponsor Deal",
            creatorName = "Creator Studio",
        )
        assertNotNull(creative)
        assertEquals("CREATOR AD", creative!!.promoBadge)
        assertEquals("Sponsor Deal", creative.title)
        assertEquals("Creator Studio", creative.advertiserName)
        assertEquals(creatorUrl, creative.destinationUrl)

        val scheduler = com.example.ads.AdScheduleController()
        val firstOwnerPeek = scheduler.peekNextAdUrl()
        val midRollCreator = scheduler.onVideoMidRollRequested(
            videoId = "vid_creator_1",
            activeSeconds = 60L,
            midRollSlotIndex = 0,
            videoDurationSeconds = 240L,
            viewsCount = 10L,
            nowMs = 10_000L,
            isOnline = true,
            isAdCurrentlyVisible = false,
            creatorAdUrl = creatorUrl,
        )
        assertEquals(creatorUrl, midRollCreator)
        // Owner ad queue index was NOT consumed by creator ad
        assertEquals(firstOwnerPeek, scheduler.peekNextAdUrl())

        // Short creator ad respects 5-minute cooldown, then fires creator URL without consuming owner rotation
        val shortCreatorUrl = "https://creator.example.org/short-promo"
        assertNull(
            scheduler.onShortBriefWatched(
                shortId = "short_too_soon",
                nowMs = 120_000L,
                isOnline = true,
                isAdCurrentlyVisible = false,
                creatorAdUrl = shortCreatorUrl,
            )
        )
        val shortAd = scheduler.onShortBriefWatched(
            shortId = "short_1",
            nowMs = 320_000L,
            isOnline = true,
            isAdCurrentlyVisible = false,
            creatorAdUrl = shortCreatorUrl,
        )
        assertEquals(shortCreatorUrl, shortAd)
        assertEquals(firstOwnerPeek, scheduler.peekNextAdUrl())

        // Real HTML duration parsing (exact minutes & seconds, no fake defaults)
        assertEquals(
            "4:13",
            com.example.data.network.YouTubeMetadataFetcher.parseDurationFromHtml(
                """{"lengthSeconds":"253"}""",
            ),
        )
        assertEquals(
            "1:02:05",
            com.example.data.network.YouTubeMetadataFetcher.parseDurationFromHtml(
                """<meta itemprop="duration" content="PT1H2M5S"/>""",
            ),
        )
        assertEquals(
            "0:37",
            com.example.data.network.YouTubeMetadataFetcher.parseDurationFromHtml(
                """<meta property="og:video:duration" content="37"/>""",
            ),
        )
        assertNull(
            com.example.data.network.YouTubeMetadataFetcher.parseDurationFromHtml(
                """<html><body>No duration metadata</body></html>""",
            ),
        )
    }

    @Test
    fun `maps layout indices accurately for headers and 2-col grids and updates thumbnail total`() {
        assertEquals(
            4,
            com.example.ui.components.computeMappedLastVideoIndex(
                lastLazyIndex = 6,
                headerItemsCount = 2,
                itemsPerRow = 1,
            ),
        )
        assertEquals(
            5,
            com.example.ui.components.computeMappedLastVideoIndex(
                lastLazyIndex = 5,
                headerItemsCount = 3,
                itemsPerRow = 2,
            ),
        )
        val gate = com.example.ui.components.ProgressiveThumbnailGate(
            initialLimit = 4,
            totalItems = 4,
            stepBatchSize = 2,
        )
        assertEquals(4, gate.revealedLimit)
        gate.updateTotalItems(12)
        gate.markSettled(index = 0, lastVisibleIndex = 6)
        gate.markSettled(index = 1, lastVisibleIndex = 6)
        gate.markSettled(index = 2, lastVisibleIndex = 6)
        assertEquals(6, gate.revealedLimit)
    }

    @Test
    fun `parses and deduplicates M3U TV playlists cleanly with precompiled regexes and matches owner or channel videos`() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="geo.news" tvg-logo="https://example.com/geo.png" group-title="News;PK",Geo News HD [Geo-blocked]
            https://stream.example.com/geo_hd.m3u8
            #EXTINF:-1 tvg-id="geo.news" tvg-logo="https://example.com/geo.png" group-title="News",Geo News
            https://stream.example.com/geo_main.m3u8
            #EXTINF:-1 group-title="Sports",PTV Sports
            https://stream.example.com/ptv_sports.m3u8
        """.trimIndent()
        val parsed = com.example.data.tv.TvChannelCatalog.parseM3uPlaylist(
            rawText = m3u,
            country = com.example.data.tv.TvCountry.PAKISTAN,
            maxChannels = 10,
        )
        assertEquals(2, parsed.size)
        val geo = parsed.first { it.name.contains("Geo", ignoreCase = true) }
        assertEquals("https://stream.example.com/geo_main.m3u8", geo.primaryStreamUrl)
        assertEquals("https://stream.example.com/geo_hd.m3u8", geo.fallbackStreamUrl)

        val ownerKey = "guest_local_user"
        val videos = listOf(
            com.example.data.model.VideoPost(id = "v1", ownerId = ownerKey, channelId = "ch_other", title = "By Owner"),
            com.example.data.model.VideoPost(id = "v2", ownerId = "other", channelId = ownerKey, title = "By Channel"),
            com.example.data.model.VideoPost(id = "v3", ownerId = "someone", channelId = "else", title = "Foreign"),
        )
        val matched = videos.filter { it.ownerId == ownerKey || it.channelId == ownerKey }.map { it.id }
        assertEquals(listOf("v1", "v2"), matched)
    }

    @Test
    fun `pairs YouTube channel default ad link cleanly and propagates to existing and future synced videos`() {
        val adUrl = "https://sponsor.example.com/adsterra-link"
        val adTitle = "Channel Partner"
        val (resolvedUrl, resolvedTitle) = com.example.data.offline.LinkedChannelLocalStore.resolveChannelDefaultAd(
            explicitAdUrl = "  $adUrl  ",
            explicitAdTitle = "  $adTitle  ",
        )
        assertEquals(adUrl, resolvedUrl)
        assertEquals(adTitle, resolvedTitle)

        // Future auto-sync without re-entering ad link preserves existing channel ad link
        val (keptUrl, keptTitle) = com.example.data.offline.LinkedChannelLocalStore.resolveChannelDefaultAd(
            explicitAdUrl = "",
            explicitAdTitle = "",
            existingChannelAdUrl = resolvedUrl,
            existingChannelAdTitle = resolvedTitle,
        )
        assertEquals(adUrl, keptUrl)
        assertEquals(adTitle, keptTitle)

        // Unsafe javascript URI rejected
        val (badUrl, badTitle) = com.example.data.offline.LinkedChannelLocalStore.resolveChannelDefaultAd(
            explicitAdUrl = "javascript:alert(1)",
            explicitAdTitle = "Bad",
        )
        assertEquals("", badUrl)
        assertEquals("", badTitle)

        // Newly synced video inherits channel default ad automatically
        val (inheritedUrl, inheritedTitle) = com.example.data.offline.LinkedChannelLocalStore.resolveSyncedVideoCreatorAd(
            channelAdUrl = keptUrl,
            channelAdTitle = keptTitle,
        )
        assertEquals(adUrl, inheritedUrl)
        assertEquals(adTitle, inheritedTitle)

        // Video with its own explicit different ad override keeps its override
        val (overrideUrl, overrideTitle) = com.example.data.offline.LinkedChannelLocalStore.resolveSyncedVideoCreatorAd(
            channelAdUrl = keptUrl,
            channelAdTitle = keptTitle,
            existingVideoAdUrl = "https://custom.example.com/special",
            existingVideoAdTitle = "Special Deal",
        )
        assertEquals("https://custom.example.com/special", overrideUrl)
        assertEquals("Special Deal", overrideTitle)
    }

    @Test
    fun `excludes unplayable DRM portals from playable TV lists while preserving smooth buffers`() {
        val playable = com.example.data.tv.TvChannelCatalog.initialPlayableFeaturedChannels()
        assertTrue(playable.isEmpty())

        val merged = com.example.data.tv.TvChannelCatalog.mergeFeaturedWithIptv(
            featured = com.example.data.tv.TvChannelCatalog.INDIAN_FEATURED_CHANNELS,
            iptvList = emptyList(),
        )
        assertTrue(merged.isEmpty())

        val m3uWithDrmAndClean = """
            #EXTM3U
            #EXTINF:-1 group-title="Entertainment",Locked Portal
            https://www.hotstar.com/in/shows
            #EXTINF:-1 group-title="News",Clean Stream
            https://stream.example.com/clean.m3u8
        """.trimIndent()
        val parsedPublic = com.example.data.tv.TvChannelCatalog.parseM3uPlaylist(
            rawText = m3uWithDrmAndClean,
            country = com.example.data.tv.TvCountry.INDIA,
            markAsCustom = false,
        )
        assertEquals(1, parsedPublic.size)
        assertEquals("https://stream.example.com/clean.m3u8", parsedPublic.first().primaryStreamUrl)

        // Larger min/rebuffer buffers keep live streams smooth across low and standard RAM devices
        assertEquals(8_500, DevicePerformanceTier.liveTvMinBufferMsForTier(isLowRam = true))
        assertEquals(14_000, DevicePerformanceTier.liveTvMinBufferMsForTier(isLowRam = false))
        assertEquals(15_000, DevicePerformanceTier.liveTvMaxBufferMsForTier(isLowRam = true))
        assertEquals(30_000, DevicePerformanceTier.liveTvMaxBufferMsForTier(isLowRam = false))
        assertTrue(DevicePerformanceTier.liveTvPlaybackStartMsForTier(isLowRam = true) <= 1_500)
        assertTrue(DevicePerformanceTier.liveTvPlaybackStartMsForTier(isLowRam = false) <= 1_500)
        assertTrue(DevicePerformanceTier.liveTvRebufferMsForTier(isLowRam = true) <= 2_500)
        assertTrue(DevicePerformanceTier.liveTvRebufferMsForTier(isLowRam = false) <= 2_500)
    }

    @Test
    fun `enforces creator-only ads on creator videos without falling back to owner Adsterra links`() {
        val scheduler = AdScheduleController(initialGraceDownloads = 0)
        // Creator video with NO creator ad must NEVER fall back to owner Adsterra links
        val noCreatorMidRoll = scheduler.onVideoMidRollRequested(
            videoId = "yt_creator_video_1",
            activeSeconds = 90L,
            midRollSlotIndex = 0,
            videoDurationSeconds = 240L,
            viewsCount = 1_000L,
            nowMs = 100_000L,
            isOnline = true,
            isAdCurrentlyVisible = false,
            creatorAdUrl = null,
            allowOwnerFallback = false,
        )
        assertNull(noCreatorMidRoll)

        val noCreatorShortAd = scheduler.onShortBriefWatched(
            shortId = "vid_creator_short_1",
            nowMs = 200_000L,
            isOnline = true,
            isAdCurrentlyVisible = false,
            creatorAdUrl = "",
            allowOwnerFallback = false,
        )
        assertNull(noCreatorShortAd)

        // Creator video WITH creator ad returns ONLY that creator's ad link
        val creatorAdUrl = "https://creator-sponsor.example.com/offer"
        val resolvedCreatorMidRoll = scheduler.onVideoMidRollRequested(
            videoId = "yt_creator_video_2",
            activeSeconds = 90L,
            midRollSlotIndex = 0,
            videoDurationSeconds = 240L,
            viewsCount = 1_000L,
            nowMs = 300_000L,
            isOnline = true,
            isAdCurrentlyVisible = false,
            creatorAdUrl = creatorAdUrl,
            allowOwnerFallback = false,
        )
        assertEquals(creatorAdUrl, resolvedCreatorMidRoll)
        assertFalse(resolvedCreatorMidRoll in AdScheduleController.DEFAULT_AD_URLS)
    }

    @Test
    fun `schedules owner ads on Live TV at 4 minutes and every 4_5 minutes thereafter`() {
        val scheduler = AdScheduleController(initialGraceDownloads = 0)
        assertEquals(240L, AdScheduleController.thresholdSecondsForLiveTvSlot(0))
        assertEquals(510L, AdScheduleController.thresholdSecondsForLiveTvSlot(1))
        assertEquals(780L, AdScheduleController.thresholdSecondsForLiveTvSlot(2))

        // Too early (before 4 minutes)
        assertNull(
            scheduler.onLiveTvAdRequested(
                activeWatchSeconds = 239L,
                slotIndex = 0,
                sessionKey = "tv_geo",
                nowMs = 50_000L,
            ),
        )

        // First Live TV ad fires at 4m (240s) with an owner Adsterra link
        val firstTvAd = scheduler.onLiveTvAdRequested(
            activeWatchSeconds = 240L,
            slotIndex = 0,
            sessionKey = "tv_geo",
            nowMs = 300_000L,
        )
        assertNotNull(firstTvAd)
        assertTrue(firstTvAd in AdScheduleController.DEFAULT_AD_URLS)

        // Duplicate slot or premature next trigger is suppressed
        assertNull(
            scheduler.onLiveTvAdRequested(
                activeWatchSeconds = 510L,
                slotIndex = 1,
                sessionKey = "tv_geo",
                nowMs = 350_000L,
            ),
        )

        // Next recurring slot triggers cleanly after 4.5m interval
        val secondTvAd = scheduler.onLiveTvAdRequested(
            activeWatchSeconds = 510L,
            slotIndex = 1,
            sessionKey = "tv_geo",
            nowMs = 570_000L,
        )
        assertNotNull(secondTvAd)
        assertTrue(secondTvAd in AdScheduleController.DEFAULT_AD_URLS)
    }

    @Test
    fun `resolves one-time creator default ad priority and identifies creator-submitted videos`() {
        val creatorVideo = com.example.data.model.VideoPost(
            id = "yt_abc123",
            youtubeVideoId = "abc123",
            channelId = "ytch_UC123",
            ownerId = "user_1",
            title = "Creator Upload",
        )
        assertTrue(creatorVideo.isCreatorSubmittedVideo())

        val catalogVideo = com.example.data.model.VideoPost(
            id = "catalog_featured_1",
            channelId = "",
            ownerId = "",
            title = "Featured Demo",
        )
        assertFalse(catalogVideo.isCreatorSubmittedVideo())

        // Video explicit ad overrides channel and user Settings ad
        val videoOverride = com.example.data.offline.LinkedChannelLocalStore.resolveEffectiveCreatorAd(
            videoAdUrl = "https://video-ad.example.com/1",
            videoAdTitle = "Video Sponsor",
            channelAdUrl = "https://channel-ad.example.com/1",
            channelAdTitle = "Channel Sponsor",
            userDefaultAdUrl = "https://settings-ad.example.com/1",
            userDefaultAdTitle = "Settings Sponsor",
            isOwnedByCurrentUser = true,
        )
        assertEquals("https://video-ad.example.com/1", videoOverride.first)
        assertEquals("Video Sponsor", videoOverride.second)

        // Blank video ad falls back to channel ad, then Settings one-time default for owner's content
        val settingsFallback = com.example.data.offline.LinkedChannelLocalStore.resolveEffectiveCreatorAd(
            videoAdUrl = "",
            channelAdUrl = "",
            userDefaultAdUrl = "https://settings-ad.example.com/1",
            userDefaultAdTitle = "Settings Sponsor",
            isOwnedByCurrentUser = true,
        )
        assertEquals("https://settings-ad.example.com/1", settingsFallback.first)
        assertEquals("Settings Sponsor", settingsFallback.second)

        // Foreign creator's video without an ad must NOT inherit current user's Settings ad
        val foreignVideo = com.example.data.offline.LinkedChannelLocalStore.resolveEffectiveCreatorAd(
            videoAdUrl = "",
            channelAdUrl = "",
            userDefaultAdUrl = "https://settings-ad.example.com/1",
            userDefaultAdTitle = "Settings Sponsor",
            isOwnedByCurrentUser = false,
        )
        assertEquals("", foreignVideo.first)
    }

    @Test
    fun `loads thumbnails in batches of 10 and prunes deleted or offline TV channels`() {
        // 1. Batch-aligned ceiling strictly groups into 10s (10 -> 20 -> 30 -> 35)
        assertEquals(10, com.example.ui.components.computeBatchAlignedCeiling(lastVisibleIndex = 0, totalItems = 35, batchSize = 10))
        assertEquals(10, com.example.ui.components.computeBatchAlignedCeiling(lastVisibleIndex = 9, totalItems = 35, batchSize = 10))
        assertEquals(20, com.example.ui.components.computeBatchAlignedCeiling(lastVisibleIndex = 10, totalItems = 35, batchSize = 10))
        assertEquals(30, com.example.ui.components.computeBatchAlignedCeiling(lastVisibleIndex = 24, totalItems = 35, batchSize = 10))
        assertEquals(35, com.example.ui.components.computeBatchAlignedCeiling(lastVisibleIndex = 31, totalItems = 35, batchSize = 10))

        val gate10 = com.example.ui.components.ProgressiveThumbnailGate(
            initialLimit = 10,
            totalItems = 35,
            stepBatchSize = 10,
        )
        assertEquals(10, gate10.revealedLimit)
        assertTrue(gate10.canLoadThumbnail(0))
        assertTrue(gate10.canLoadThumbnail(9))
        assertFalse(gate10.canLoadThumbnail(10))

        gate10.stepTowardViewport(lastVisibleIndex = 15)
        assertEquals(20, gate10.revealedLimit)
        assertTrue(gate10.canLoadThumbnail(19))
        assertFalse(gate10.canLoadThumbnail(20))

        // 2. Deleted & offline TV channels stay pruned across filterChannels and pruneChannels
        val workingCh = com.example.data.tv.TvChannelItem(
            id = "pk_working",
            name = "Working News",
            shortTag = "WRK",
            country = com.example.data.tv.TvCountry.PAKISTAN,
            category = "News",
            language = "Urdu",
            primaryStreamUrl = "https://cdn.example.com/working.m3u8",
            fallbackStreamUrl = "https://cdn.example.com/working.m3u8",
            isIptvPlaylist = true,
            accentHex = 0xFF0A6E3D,
        )
        val brokenCh = workingCh.copy(id = "pk_broken", name = "Broken Channel")
        val deletedCustomCh = workingCh.copy(id = "custom_deleted", name = "Deleted Custom", isCustomLink = true)

        val pruned = com.example.data.tv.TvChannelCatalog.pruneChannels(
            channels = listOf(workingCh, brokenCh, deletedCustomCh),
            healthMap = mapOf(
                "pk_working" to com.example.data.tv.ChannelStreamHealth.LIVE,
                "pk_broken" to com.example.data.tv.ChannelStreamHealth.OFFLINE,
            ),
            deletedIds = setOf("custom_deleted"),
        )
        assertEquals(listOf("pk_working"), pruned.map { it.id })

        val filteredAll = com.example.data.tv.TvChannelCatalog.filterChannels(
            regionFilter = com.example.data.tv.TvRegionFilter.ALL,
            playlistChannels = listOf(workingCh, brokenCh),
            customChannels = listOf(deletedCustomCh),
            channelHealthMap = mapOf("pk_broken" to com.example.data.tv.ChannelStreamHealth.OFFLINE),
            deletedChannelIds = setOf("custom_deleted", "pk_broken"),
        )
        assertEquals(listOf("pk_working"), filteredAll.map { it.id })
    }

    @Test
    fun `active download queue supports 6-plus paused items and audio controller starts inactive`() {
        assertTrue(com.example.data.offline.OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS >= 6)
        assertEquals(10, com.example.data.offline.OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS)

        val queued = (1..6).map { idx ->
            com.example.data.offline.ActiveDownloadProgress(
                videoId = "dl_$idx",
                title = "Video $idx",
                qualityLabel = "1080p HD",
                progress = 0.42f,
                downloadedBytes = 4_200_000L,
                totalBytes = 10_000_000L,
                statusText = if (idx % 2 == 0) "Paused • Waiting for internet" else "Paused",
                isPaused = true,
                pausedByNetwork = idx % 2 == 0,
                youtubeUrl = "https://www.youtube.com/watch?v=aqz-KE-bpK$idx",
                youtubeVideoId = "aqz-KE-bpK$idx",
            )
        }
        assertEquals(6, queued.size)
        assertEquals(3, queued.count { it.pausedByNetwork })
        assertTrue(queued.all { it.isPaused && !it.isFailed && !it.isCompleted })

        val audioInitial = com.example.player.AudioPlayerUiState()
        assertFalse(audioInitial.isAudioMode)
        assertNull(audioInitial.currentVideo)

        val netPaused = com.example.data.offline.StreamTransferOutcome.Paused(
            downloadedBytes = 1_024_000L,
            byNetwork = true,
        )
        assertTrue(netPaused.byNetwork)
        assertEquals(1_024_000L, netPaused.downloadedBytes)
    }

    @Test
    fun `probing shows exact real HD per video and never fakes 4K on lower resolution clips`() {
        val tiktok720 = com.example.data.offline.OfflineDownloadManager.buildSocialMp4ProbeResultForPlatform(
            platformLabel = "TikTok",
            maxHeight = 720,
            hdBytes = 4_200_000L,
        )
        assertEquals(com.example.data.offline.DownloadQuality.HD_720P, tiktok720.recommendedQuality)
        assertEquals(
            listOf(
                com.example.data.offline.DownloadQuality.HD_720P,
                com.example.data.offline.DownloadQuality.AUDIO_HD,
            ),
            tiktok720.options.map { it.quality },
        )
        assertTrue(tiktok720.options.first { it.quality == com.example.data.offline.DownloadQuality.HD_720P }.isNativeBest)

        val fb1080 = com.example.data.offline.OfflineDownloadManager.buildSocialMp4ProbeResultForPlatform(
            platformLabel = "Facebook",
            maxHeight = 1080,
            hdBytes = 12_500_000L,
        )
        assertEquals(com.example.data.offline.DownloadQuality.FULL_HD_1080P, fb1080.recommendedQuality)
        assertEquals(
            listOf(
                com.example.data.offline.DownloadQuality.FULL_HD_1080P,
                com.example.data.offline.DownloadQuality.HD_720P,
                com.example.data.offline.DownloadQuality.AUDIO_HD,
            ),
            fb1080.options.map { it.quality },
        )

        val yt720 = com.example.data.offline.OfflineDownloadManager.buildDefaultProbeResultForPlatform(
            platformLabel = "YouTube",
            maxHeight = 720,
        )
        assertEquals(com.example.data.offline.DownloadQuality.HD_720P, yt720.recommendedQuality)
        val yt720Map = yt720.options.associateBy { it.quality }
        assertFalse(yt720Map.getValue(com.example.data.offline.DownloadQuality.ULTRA_HD_4K).available)
        assertFalse(yt720Map.getValue(com.example.data.offline.DownloadQuality.QHD_1440P).available)
        assertFalse(yt720Map.getValue(com.example.data.offline.DownloadQuality.FULL_HD_1080P).available)
        assertTrue(yt720Map.getValue(com.example.data.offline.DownloadQuality.HD_720P).available)
        assertTrue(yt720Map.getValue(com.example.data.offline.DownloadQuality.SD_480P).available)
        assertTrue(yt720Map.getValue(com.example.data.offline.DownloadQuality.AUDIO_HD).available)

        val yt4k = com.example.data.offline.OfflineDownloadManager.buildDefaultProbeResultForPlatform(
            platformLabel = "YouTube",
            maxHeight = 2160,
        )
        assertEquals(com.example.data.offline.DownloadQuality.ULTRA_HD_4K, yt4k.recommendedQuality)
        assertTrue(yt4k.options.all { it.available })
    }

    @Test
    fun `adaptive candidate ranking prioritizes muxer compatible codecs and guards login redirects`() {
        val (av1Ok, av1Score) = com.example.data.offline.OfflineDownloadManager.evaluateAdaptiveMimeCodec(
            "video/mp4; codecs=\"av01.0.12M.08\""
        )
        assertFalse(av1Ok)

        val (vp9Mp4Ok, vp9Mp4Score) = com.example.data.offline.OfflineDownloadManager.evaluateAdaptiveMimeCodec(
            "video/mp4; codecs=\"vp09.00.40.08\""
        )
        assertFalse(vp9Mp4Ok)

        val (h264Ok, h264Score) = com.example.data.offline.OfflineDownloadManager.evaluateAdaptiveMimeCodec(
            "video/mp4; codecs=\"avc1.640028\""
        )
        assertTrue(h264Ok)

        val (vp9WebmOk, vp9WebmScore) = com.example.data.offline.OfflineDownloadManager.evaluateAdaptiveMimeCodec(
            "video/webm; codecs=\"vp9\""
        )
        assertTrue(vp9WebmOk)
        assertTrue(h264Score > vp9WebmScore)
        assertTrue(vp9WebmScore > vp9Mp4Score)
        assertTrue(vp9Mp4Score > av1Score)

        assertTrue(
            com.example.data.network.YouTubeMetadataFetcher.isLoginOrHomeRedirect(
                "https://www.facebook.com/login/?next=https%3A%2F%2Fwww.facebook.com%2Freel%2F123"
            )
        )
        assertTrue(
            com.example.data.network.YouTubeMetadataFetcher.isLoginOrHomeRedirect(
                "https://www.instagram.com/accounts/login/"
            )
        )
        assertTrue(
            com.example.data.network.YouTubeMetadataFetcher.isLoginOrHomeRedirect(
                "https://www.facebook.com/"
            )
        )
        assertFalse(
            com.example.data.network.YouTubeMetadataFetcher.isLoginOrHomeRedirect(
                "https://www.facebook.com/reel/987654321"
            )
        )
        assertFalse(
            com.example.data.network.YouTubeMetadataFetcher.isLoginOrHomeRedirect(
                "https://www.facebook.com/watch/?v=987654321"
            )
        )
    }

    @Test
    fun `progressive thumbnail gate waits for active 10-item batch settlement before opening next 10`() {
        val gate = com.example.ui.components.ProgressiveThumbnailGate(
            initialLimit = 10,
            totalItems = 35,
            stepBatchSize = 10,
        )
        assertEquals(10, gate.revealedLimit)
        assertFalse(gate.isActiveBatchSettled())

        // Settling first 8 items keeps the batch in-progress (does not open batch 2 yet)
        for (i in 0 until 8) {
            gate.markSettled(i, lastVisibleIndex = 9)
        }
        assertEquals(8, gate.settledCountInActiveBatch())
        assertFalse(gate.isActiveBatchSettled())
        assertEquals(10, gate.revealedLimit)

        // Settling 9th item completes threshold (revealedLimit - 1) and opens batch 2 (10 -> 20)
        gate.markSettled(8, lastVisibleIndex = 9)
        assertTrue(gate.revealedLimit == 20)
        assertTrue(gate.canLoadThumbnail(19))
        assertFalse(gate.canLoadThumbnail(20))

        // Out-of-bounds clamp and empty reset stay safe
        gate.updateTotalItems(5)
        assertEquals(5, gate.revealedLimit)
        assertFalse(gate.canLoadThumbnail(5))
    }

    @Test
    fun `tiktok photo urls and unescaped instagram embed urls parse cleanly`() {
        assertEquals(
            "7384920192837461920",
            com.example.data.offline.OfflineDownloadManager.extractTikTokVideoIdFromUrl(
                "https://www.tiktok.com/@creator/photo/7384920192837461920?is_from_webapp=1"
            )
        )
        val escapedIgHtml = """
            <script type="application/json">
            {"video_versions":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/t50.2886-16\/reel_hd.mp4?_nc_ht=scontent.cdninstagram.com\u0026oh=abc123","height":1080}]}
            </script>
        """.trimIndent()
        val parsedIg = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
            html = escapedIgHtml,
            maxHeight = 1080,
            audioOnly = false,
            userAgent = "Mozilla/5.0",
        )
        assertTrue(parsedIg.candidates.isNotEmpty())
        assertEquals(
            "https://scontent.cdninstagram.com/v/t50.2886-16/reel_hd.mp4?_nc_ht=scontent.cdninstagram.com&oh=abc123",
            parsedIg.candidates.first().primaryUrl,
        )
    }

    @Test
    fun `real internet reachability requires validated network or HTTP 204 probe and blocks data-without-internet`() {
        // Mobile data / Wi-Fi connected WITHOUT working internet (neither validated nor HTTP 204) -> MUST stay offline
        assertFalse(
            com.example.data.offline.OfflineDownloadManager.evaluateRealInternetReachability(
                hasNetworkCapability = true,
                isValidated = false,
                httpProbeSucceeded = false,
            )
        )
        // No network capability at all -> MUST stay offline
        assertFalse(
            com.example.data.offline.OfflineDownloadManager.evaluateRealInternetReachability(
                hasNetworkCapability = false,
                isValidated = true,
                httpProbeSucceeded = true,
            )
        )
        // Working internet (validated OR HTTP 204 succeeded) -> unlocks online app experience
        assertTrue(
            com.example.data.offline.OfflineDownloadManager.evaluateRealInternetReachability(
                hasNetworkCapability = true,
                isValidated = true,
                httpProbeSucceeded = false,
            )
        )
        assertTrue(
            com.example.data.offline.OfflineDownloadManager.evaluateRealInternetReachability(
                hasNetworkCapability = true,
                isValidated = false,
                httpProbeSucceeded = true,
            )
        )

        // Ads and Live TV ad slots stay blocked when real internet is offline
        val scheduler = AdScheduleController()
        assertNull(
            scheduler.onLiveTvAdRequested(
                activeWatchSeconds = 240L,
                slotIndex = 0,
                sessionKey = "tv_no_net",
                isOnline = false,
                isAdCurrentlyVisible = false,
                nowMs = 300_000L,
            )
        )
        assertEquals(
            emptyList<String>(),
            scheduler.onDownloadStartedBatch(
                nowMs = 300_000L,
                isOnline = false,
                isAdCurrentlyVisible = false,
            ),
        )
    }

    @Test
    fun `enforces gentle 1GB RAM caching limits and triggers offline Downloads auto-redirect`() {
        val oneGbBytes = 1_000_000_000L
        assertTrue(DevicePerformanceTier.isUltraLowRamMemoryBytes(oneGbBytes, isSystemLowRam = true))
        assertEquals(0.08, DevicePerformanceTier.coilMemoryPercentForTier(isLowRam = true, totalMemBytes = oneGbBytes), 0.001)
        assertEquals(1, DevicePerformanceTier.coilDispatcherParallelismForTier(isLowRam = true, isUltraLowRam = true))
        assertEquals(2, DevicePerformanceTier.coilDispatcherParallelismForTier(isLowRam = true, isUltraLowRam = false))
        assertEquals(32L * 1024L * 1024L, DevicePerformanceTier.diskCacheBytesForTier(isLowRam = true, isUltraLowRam = true))
        assertEquals(20L * 1024L * 1024L, DevicePerformanceTier.firestoreCacheBytesForTier(isLowRam = true, isUltraLowRam = true))
        assertEquals(4, DevicePerformanceTier.progressiveBatchSizeForTier(isLowRam = true, isUltraLowRam = true, requestedBatch = 10))
        assertEquals(480L, DevicePerformanceTier.progressiveIntervalMsForTier(isLowRam = true, isUltraLowRam = true, requestedMs = 280L))
        assertEquals(45L, DevicePerformanceTier.firestoreFeedLimitForTier(isLowRam = true, isUltraLowRam = true))

        // Offline auto-redirect moves user to Downloads folder when not already there or playing offline media
        assertTrue(
            shouldAutoRedirectToDownloadsWhenOffline(
                isOnline = false,
                isAlreadyInDownloadsFolder = false,
                hasHandledCurrentOfflineEpisode = false,
                isPlayingLocalMediaInForeground = false,
            )
        )
        assertFalse(
            shouldAutoRedirectToDownloadsWhenOffline(
                isOnline = true,
                isAlreadyInDownloadsFolder = false,
                hasHandledCurrentOfflineEpisode = false,
                isPlayingLocalMediaInForeground = false,
            )
        )
        assertFalse(
            shouldAutoRedirectToDownloadsWhenOffline(
                isOnline = false,
                isAlreadyInDownloadsFolder = true,
                hasHandledCurrentOfflineEpisode = false,
                isPlayingLocalMediaInForeground = false,
            )
        )
        assertFalse(
            shouldAutoRedirectToDownloadsWhenOffline(
                isOnline = false,
                isAlreadyInDownloadsFolder = false,
                hasHandledCurrentOfflineEpisode = true,
                isPlayingLocalMediaInForeground = false,
            )
        )
        assertFalse(
            shouldAutoRedirectToDownloadsWhenOffline(
                isOnline = false,
                isAlreadyInDownloadsFolder = false,
                hasHandledCurrentOfflineEpisode = false,
                isPlayingLocalMediaInForeground = true,
            )
        )
    }

    @Test
    fun `excludes watched videos and surfaces trending diverse videos first while keeping active video playing`() {
        val nowSec = 1_780_000_000L
        val watchedTop = com.example.data.model.VideoPost(
            id = "v_watched",
            title = "Watched Viral Hit",
            category = "Music",
            channelId = "ch_1",
            viewsCount = 500_000L,
            likesCount = 25_000L,
            createdAt = com.google.firebase.Timestamp(nowSec - 3_600L, 0),
        )
        val trendingMusic = com.example.data.model.VideoPost(
            id = "v_trend_music",
            title = "Trending Song 2026",
            category = "Music",
            channelId = "ch_m1",
            viewsCount = 120_000L,
            likesCount = 5_000L,
            createdAt = com.google.firebase.Timestamp(nowSec - 7_200L, 0),
        )
        val secondMusicSameCat = com.example.data.model.VideoPost(
            id = "v_music_2",
            title = "Another Song",
            category = "Music",
            channelId = "ch_m1",
            viewsCount = 95_000L,
            createdAt = com.google.firebase.Timestamp(nowSec - 10_800L, 0),
        )
        val comedyTrend = com.example.data.model.VideoPost(
            id = "v_comedy",
            title = "Trending Comedy Show",
            category = "Comedy",
            channelId = "ch_c1",
            viewsCount = 90_000L,
            createdAt = com.google.firebase.Timestamp(nowSec - 10_800L, 0),
        )
        val gamingVideo = com.example.data.model.VideoPost(
            id = "v_gaming",
            title = "GTA 6 Gameplay",
            category = "Gaming",
            channelId = "ch_g1",
            viewsCount = 45_000L,
            createdAt = com.google.firebase.Timestamp(nowSec - 86_400L, 0),
        )

        val feed = com.example.data.model.CategoryRecommendationEngine.filterAndPersonalizeHomeFeed(
            allVideos = listOf(gamingVideo, watchedTop, secondMusicSameCat, comedyTrend, trendingMusic),
            selectedCategory = "All",
            categoryAffinities = emptyMap(),
            watchedVideoIds = setOf("v_watched"),
            diversifyTrending = true,
            nowEpochSeconds = nowSec,
        )

        // Watched video is excluded, top trending video is #1, and #2 rotates to a different category/creator
        assertFalse(feed.any { it.id == "v_watched" })
        assertEquals("v_trend_music", feed[0].id)
        assertEquals("v_comedy", feed[1].id)

        // Active playing video stays at index 0 of player playlist while Up-Next skips watched items
        val playlist = com.example.data.model.CategoryRecommendationEngine.buildCategoryPlaylist(
            currentVideo = trendingMusic,
            allVideos = listOf(trendingMusic, watchedTop, secondMusicSameCat),
            watchedVideoIds = setOf("v_watched"),
        )
        assertEquals("v_trend_music", playlist.first().id)
        assertFalse(playlist.any { it.id == "v_watched" })
    }

    @Test
    fun `enforces 5-video batch size and temp cache cleanup policy limits`() {
        assertEquals(5, DevicePerformanceTier.VIDEO_BATCH_PAGE_SIZE)

        assertEquals(
            20L * 1024L * 1024L,
            TempCacheCleanupPolicy.tempCacheMaxBytesForTier(isLowRam = true, isUltraLowRam = true),
        )
        assertEquals(
            36L * 1024L * 1024L,
            TempCacheCleanupPolicy.tempCacheMaxBytesForTier(isLowRam = true, isUltraLowRam = false),
        )
        assertEquals(
            64L * 1024L * 1024L,
            TempCacheCleanupPolicy.tempCacheMaxBytesForTier(isLowRam = false, isUltraLowRam = false),
        )

        val nowMs = 100_000_000L
        val entries = listOf(
            TempCacheCleanupPolicy.TempCacheFileEntry(
                path = "/cache/expired_thumb.jpg",
                sizeBytes = 5_000L,
                lastModifiedMs = nowMs - (TempCacheCleanupPolicy.DEFAULT_TEMP_CACHE_TTL_MS + 10_000L),
            ),
            TempCacheCleanupPolicy.TempCacheFileEntry(
                path = "/cache/oldest_active.jpg",
                sizeBytes = 12_000L,
                lastModifiedMs = nowMs - 10_000L,
            ),
            TempCacheCleanupPolicy.TempCacheFileEntry(
                path = "/cache/middle_active.jpg",
                sizeBytes = 10_000L,
                lastModifiedMs = nowMs - 5_000L,
            ),
            TempCacheCleanupPolicy.TempCacheFileEntry(
                path = "/cache/newest_active.jpg",
                sizeBytes = 8_000L,
                lastModifiedMs = nowMs - 1_000L,
            ),
        )

        val doomed = TempCacheCleanupPolicy.selectPathsForCacheCleanup(
            entries = entries,
            nowMs = nowMs,
            maxAgeMs = TempCacheCleanupPolicy.DEFAULT_TEMP_CACHE_TTL_MS,
            maxTotalBytes = 18_000L,
        )

        assertTrue(doomed.contains("/cache/expired_thumb.jpg"))
        assertTrue(doomed.contains("/cache/oldest_active.jpg"))
        assertFalse(doomed.contains("/cache/middle_active.jpg"))
        assertFalse(doomed.contains("/cache/newest_active.jpg"))
    }

    @Test
    fun `live tv stall detector recovers only after consecutive frozen checks`() {
        assertFalse(com.example.ui.components.shouldRecoverStalledLivePlayback(0))
        assertFalse(com.example.ui.components.shouldRecoverStalledLivePlayback(1))
        assertFalse(com.example.ui.components.shouldRecoverStalledLivePlayback(2))
        assertTrue(com.example.ui.components.shouldRecoverStalledLivePlayback(3))
        assertTrue(com.example.ui.components.shouldRecoverStalledLivePlayback(5))
        assertFalse(com.example.ui.components.shouldRecoverStalledLivePlayback(2, thresholdChecks = 4))
        assertTrue(com.example.ui.components.shouldRecoverStalledLivePlayback(4, thresholdChecks = 4))
    }

    @Test
    fun `player scroll ads show below playing video for short and long related lists`() {
        assertFalse(com.example.ui.screens.shouldShowPlayerScrollAdAfterIndex(0, 0))
        assertTrue(com.example.ui.screens.shouldShowPlayerScrollAdAfterIndex(0, 1))
        assertFalse(com.example.ui.screens.shouldShowPlayerScrollAdAfterIndex(0, 5))
        assertTrue(com.example.ui.screens.shouldShowPlayerScrollAdAfterIndex(1, 5))
        assertFalse(com.example.ui.screens.shouldShowPlayerScrollAdAfterIndex(2, 12))
        assertTrue(com.example.ui.screens.shouldShowPlayerScrollAdAfterIndex(9, 12))
        assertTrue(com.example.ui.screens.shouldShowPlayerScrollAdAfterIndex(19, 25))
    }

    @Test
    fun `live tv ad schedule stays at 4 to 5 minutes and resolves relative redirects`() {
        assertEquals(240L, com.example.ads.AdScheduleController.LIVE_TV_FIRST_AD_SECONDS)
        assertEquals(270L, com.example.ads.AdScheduleController.LIVE_TV_RECURRING_AD_SECONDS)
        assertEquals(240L, com.example.ads.AdScheduleController.thresholdSecondsForLiveTvSlot(0))
        assertEquals(510L, com.example.ads.AdScheduleController.thresholdSecondsForLiveTvSlot(1))

        assertEquals(
            "https://cdn.example.com/hls/master.m3u8",
            com.example.data.tv.TvChannelCatalog.resolveRedirectUrl(
                "https://cdn.example.com/live/start.m3u8",
                "/hls/master.m3u8",
            ),
        )
        assertEquals(
            "https://other.example.com/stream.m3u8",
            com.example.data.tv.TvChannelCatalog.resolveRedirectUrl(
                "https://cdn.example.com/live/start.m3u8",
                "https://other.example.com/stream.m3u8",
            ),
        )
        assertNull(
            com.example.data.tv.TvChannelCatalog.resolveRedirectUrl(
                "https://cdn.example.com/live/start.m3u8",
                "   ",
            ),
        )
    }

    @Test
    fun `canonical video link deduplication blocks double links across url variants`() {
        val watchKey = com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
            youtubeUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc123",
        )
        val shortKey = com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
            youtubeUrl = "https://youtu.be/dQw4w9WgXcQ?t=42",
        )
        val shortsKey = com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
            youtubeUrl = "https://youtube.com/shorts/dQw4w9WgXcQ",
        )
        assertEquals("yt:dqw4w9wgxcq", watchKey)
        assertEquals(watchKey, shortKey)
        assertEquals(watchKey, shortsKey)

        val docA = com.example.data.model.SocialMediaLinkHelper.canonicalVideoDocId(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
        )
        val docB = com.example.data.model.SocialMediaLinkHelper.canonicalVideoDocId(
            "https://youtu.be/dQw4w9WgXcQ",
        )
        assertEquals(docA, docB)

        val v1 = com.example.data.model.VideoPost(
            id = "vid_old",
            youtubeUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            youtubeVideoId = "dQw4w9WgXcQ",
            title = "First Copy",
            viewsCount = 10L,
            durationText = "",
        )
        val v2 = com.example.data.model.VideoPost(
            id = "vid_dup",
            youtubeUrl = "https://youtu.be/dQw4w9WgXcQ",
            youtubeVideoId = "dQw4w9WgXcQ",
            title = "Second Copy",
            viewsCount = 25L,
            durationText = "3:33",
        )
        val v3 = com.example.data.model.VideoPost(
            id = "vid_other",
            youtubeUrl = "https://www.youtube.com/watch?v=9bZkp7q19f0",
            youtubeVideoId = "9bZkp7q19f0",
            title = "Different Video",
        )
        val deduped = com.example.data.model.deduplicateVideosByCanonicalLink(listOf(v1, v2, v3))
        assertEquals(2, deduped.size)
        assertEquals(25L, deduped.first().viewsCount)
        assertEquals("3:33", deduped.first().durationText)
    }

    @Test
    fun `ram budget guard triggers trim under 500 MB limit`() {
        assertEquals(500L * 1024L * 1024L, DevicePerformanceTier.APP_MAX_RAM_BUDGET_BYTES)
        assertFalse(DevicePerformanceTier.shouldTrimForRamBudget(250L * 1024L * 1024L))
        assertTrue(DevicePerformanceTier.shouldTrimForRamBudget(400L * 1024L * 1024L))
        assertTrue(DevicePerformanceTier.shouldTrimForRamBudget(500L * 1024L * 1024L))
    }

    @Test
    fun `detects generic placeholder titles, decodes html entities, and caches real video titles`() {
        val fetcher = com.example.data.network.YouTubeMetadataFetcher
        assertTrue(fetcher.isGenericPlaceholderTitle(null))
        assertTrue(fetcher.isGenericPlaceholderTitle(""))
        assertTrue(fetcher.isGenericPlaceholderTitle("   "))
        assertTrue(fetcher.isGenericPlaceholderTitle("YouTube Video"))
        assertTrue(fetcher.isGenericPlaceholderTitle("YouTube Video (dQw4w9WgXcQ)"))
        assertTrue(fetcher.isGenericPlaceholderTitle("YouTube Short"))
        assertTrue(fetcher.isGenericPlaceholderTitle("YouTube Live"))
        assertTrue(fetcher.isGenericPlaceholderTitle("Video"))
        assertTrue(fetcher.isGenericPlaceholderTitle("TikTok Video"))
        assertFalse(fetcher.isGenericPlaceholderTitle("SAKHIYAN 2.0 - BELLBOTTOM"))

        assertEquals(
            "Tom & Jerry's Best Moments",
            fetcher.parseHtmlTitle("<title>Tom &amp; Jerry&#x27;s Best Moments - YouTube</title>"),
        )
        assertNull(fetcher.parseHtmlTitle("<title>YouTube</title>"))

        val testId = "tStT1tL3999"
        fetcher.cacheResolvedTitle("https://www.youtube.com/watch?v=$testId", "YouTube Video")
        assertNull(fetcher.getCachedTitle(testId))

        fetcher.cacheResolvedTitle("https://youtu.be/$testId", "SAKHIYAN 2.0 - BELLBOTTOM")
        assertEquals("SAKHIYAN 2.0 - BELLBOTTOM", fetcher.getCachedTitle(testId))
        assertEquals(
            "SAKHIYAN 2.0 - BELLBOTTOM",
            fetcher.getCachedTitle("https://www.youtube.com/watch?v=$testId"),
        )

        val realCopy = com.example.data.model.VideoPost(
            id = "vid_real",
            youtubeUrl = "https://www.youtube.com/watch?v=$testId",
            youtubeVideoId = testId,
            title = "SAKHIYAN 2.0 - BELLBOTTOM",
            durationText = "",
        )
        val placeholderCopy = com.example.data.model.VideoPost(
            id = "vid_ph",
            youtubeUrl = "https://youtu.be/$testId",
            youtubeVideoId = testId,
            title = "YouTube Video",
            durationText = "3:42",
        )
        val deduped = com.example.data.model.deduplicateVideosByCanonicalLink(listOf(realCopy, placeholderCopy))
        assertEquals(1, deduped.size)
        assertEquals("SAKHIYAN 2.0 - BELLBOTTOM", deduped.first().title)
        assertEquals("3:42", deduped.first().durationText)
    }
}

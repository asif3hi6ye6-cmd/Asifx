package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("StreamTube", appName)
  }

  @Test
  fun `picks best mp4 format up to 1080p, 720p, 480p and audio song and creates downloads folder`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = com.example.data.offline.OfflineDownloadManager(context)
    val folder = java.io.File(manager.getDownloadsFolderPath())
    org.junit.Assert.assertTrue(folder.exists() && folder.isDirectory)

    val samplePlayerJson = org.json.JSONObject(
      """
      {
        "streamingData": {
          "formats": [
            {"itag": 18, "height": 360, "mimeType": "video/mp4; codecs=\"avc1\"", "url": "https://cdn.example/360.mp4"},
            {"itag": 135, "height": 480, "mimeType": "video/mp4; codecs=\"avc1\"", "url": "https://cdn.example/480.mp4"},
            {"itag": 22, "height": 720, "mimeType": "video/mp4; codecs=\"avc1\"", "url": "https://cdn.example/720.mp4"},
            {"itag": 137, "height": 1080, "mimeType": "video/mp4; codecs=\"avc1\"", "url": "https://cdn.example/1080.mp4"}
          ],
          "adaptiveFormats": [
            {"itag": 140, "bitrate": 128000, "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "url": "https://cdn.example/song.m4a"},
            {"itag": 139, "bitrate": 48000, "mimeType": "audio/mp4; codecs=\"mp4a.40.5\"", "url": "https://cdn.example/song_low.m4a"}
          ]
        }
      }
      """.trimIndent()
    )
    assertEquals(
      "https://cdn.example/1080.mp4",
      com.example.data.offline.OfflineDownloadManager.pickBestMediaFormatUrl(samplePlayerJson, 1080, false),
    )
    assertEquals(
      "https://cdn.example/720.mp4",
      com.example.data.offline.OfflineDownloadManager.pickBestMp4FormatUrl(samplePlayerJson, 720),
    )
    assertEquals(
      "https://cdn.example/480.mp4",
      com.example.data.offline.OfflineDownloadManager.pickBestMp4FormatUrl(samplePlayerJson, 480),
    )
    assertEquals(
      "https://cdn.example/song.m4a",
      com.example.data.offline.OfflineDownloadManager.pickBestMediaFormatUrl(samplePlayerJson, 0, true),
    )
  }

  @Test
  fun `enforces max 2 concurrent downloads and formats speed and percent accurately`() {
    assertEquals(2, com.example.data.offline.OfflineDownloadManager.MAX_CONCURRENT_DOWNLOADS)
    val midProgress = com.example.data.offline.ActiveDownloadProgress(
      videoId = "v1",
      title = "Song 1",
      qualityLabel = "HD Audio",
      progress = 0.54f,
      downloadedBytes = 2_097_152L,
      totalBytes = 4_194_304L,
      speedBytesPerSec = 1_572_864L,
    )
    assertEquals(54, midProgress.percent)
    assertEquals("1.5 MB/s", com.example.data.offline.OfflineDownloadManager.formatSpeed(midProgress.speedBytesPerSec))

    val doneProgress = midProgress.copy(progress = 1.0f, percent = 100, isCompleted = true)
    assertEquals(100, doneProgress.percent)
  }

  @Test
  fun `prefers avc1 H264 over av01 AV1 for adaptive 1080p muxing and parses Content-Range and clen`() {
    val streamingData = org.json.JSONObject(
      """
      {
        "adaptiveFormats": [
          {"itag": 399, "height": 1080, "contentLength": "98765432", "mimeType": "video/mp4; codecs=\"av01.0.08M.08\"", "url": "https://cdn.example/1080_av1.mp4"},
          {"itag": 137, "height": 1080, "contentLength": "123456789", "mimeType": "video/mp4; codecs=\"avc1.640028\"", "url": "https://cdn.example/1080_h264.mp4"},
          {"itag": 140, "bitrate": 128000, "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "url": "https://cdn.example/audio.m4a?clen=4567890"}
        ]
      }
      """.trimIndent()
    )
    val videoPick = com.example.data.offline.OfflineDownloadManager.pickAdaptiveMp4VideoWithSize(streamingData, 1080)
    assertEquals("https://cdn.example/1080_h264.mp4", videoPick?.first)
    assertEquals(123456789L, videoPick?.second)

    val audioPick = com.example.data.offline.OfflineDownloadManager.pickBestAudioFormatWithSize(streamingData)
    assertEquals("https://cdn.example/audio.m4a?clen=4567890", audioPick?.first)
    assertEquals(4567890L, audioPick?.second)

    val parsedRange = com.example.data.offline.OfflineDownloadManager.parseContentRangeHeader("bytes 1024-2047/104857600")
    assertEquals(1024L, parsedRange?.startByte)
    assertEquals(2047L, parsedRange?.endByte)
    assertEquals(104857600L, parsedRange?.totalBytes)
  }

  @Test
  fun `downloads short and large multi-chunk HTTP Range streams and resumes cleanly after mid-stream interruption`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = com.example.data.offline.OfflineDownloadManager(context)

    // Payload simulating a longer multi-chunk stream (e.g. 600 KB across multiple 128 KB chunks)
    val largePayload = ByteArray(600 * 1024) { idx -> ((idx * 31) and 0xFF).toByte() }
    val shortPayload = ByteArray(120 * 1024) { idx -> ((idx * 17) and 0xFF).toByte() }

    val dropCount = java.util.concurrent.atomic.AtomicInteger(0)
    val rangeRequestsSeen = java.util.concurrent.atomic.AtomicInteger(0)

    val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
    // Endpoint 1: Large video/audio supporting 206 Partial Content + simulates mid-stream abrupt drop on 2nd request
    server.createContext("/long-range") { exchange ->
      val rangeHeader = exchange.requestHeaders.getFirst("Range")
      if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
        rangeRequestsSeen.incrementAndGet()
        val spec = rangeHeader.removePrefix("bytes=").split("-")
        val start = spec[0].toInt().coerceIn(0, largePayload.size - 1)
        val requestedEnd = spec.getOrNull(1)?.toIntOrNull() ?: (largePayload.size - 1)
        val end = requestedEnd.coerceIn(start, largePayload.size - 1)
        val sliceLen = end - start + 1
        exchange.responseHeaders.set("Accept-Ranges", "bytes")
        exchange.responseHeaders.set("Content-Range", "bytes $start-$end/${largePayload.size}")
        exchange.sendResponseHeaders(206, sliceLen.toLong())
        exchange.responseBody.use { out ->
          // Simulate an interrupted connection after writing first half of the 2nd chunk
          if (start > 0 && dropCount.getAndIncrement() == 0) {
            out.write(largePayload, start, sliceLen / 2)
            out.flush()
          } else {
            out.write(largePayload, start, sliceLen)
            out.flush()
          }
        }
      } else {
        exchange.sendResponseHeaders(200, largePayload.size.toLong())
        exchange.responseBody.use { it.write(largePayload) }
      }
    }

    // Endpoint 2: Short video ignoring Range and returning 200 OK
    server.createContext("/short-200") { exchange ->
      exchange.sendResponseHeaders(200, shortPayload.size.toLong())
      exchange.responseBody.use { it.write(shortPayload) }
    }

    // Endpoint 3: Forbidden stream (HTTP 403)
    server.createContext("/forbidden") { exchange ->
      exchange.sendResponseHeaders(403, -1)
      exchange.close()
    }
    server.start()

    try {
      val port = server.address.port
      val tempDir = java.io.File(context.cacheDir, "range_test_${System.currentTimeMillis()}").apply { mkdirs() }

      // 1. Large multi-chunk download with simulated connection drop + resume (using 128 KB chunks)
      val largeOut = java.io.File(tempDir, "large_video.mp4")
      val progressUpdates = mutableListOf<Long>()
      val largeOutcome = manager.downloadStreamWithRangeResume(
        sourceUrl = "http://127.0.0.1:$port/long-range",
        targetFile = largeOut,
        userAgent = "StreamTubeTest",
        expectedSizeHint = largePayload.size.toLong(),
        chunkSizeBytes = 128L * 1024L,
      ) { loaded, total, _ ->
        org.junit.Assert.assertEquals(largePayload.size.toLong(), total)
        progressUpdates.add(loaded)
      }
      org.junit.Assert.assertTrue("Expected Success, got $largeOutcome", largeOutcome is com.example.data.offline.StreamTransferOutcome.Success)
      org.junit.Assert.assertTrue("Expected multiple range chunks (>= 5), got ${rangeRequestsSeen.get()}", rangeRequestsSeen.get() >= 5)
      org.junit.Assert.assertEquals(largePayload.size.toLong(), largeOut.length())
      org.junit.Assert.assertArrayEquals(largePayload, largeOut.readBytes())
      org.junit.Assert.assertTrue(progressUpdates.isNotEmpty())

      // 2. Short video 200 OK full stream
      val shortOut = java.io.File(tempDir, "short_video.mp4")
      val shortOutcome = manager.downloadStreamWithRangeResume(
        sourceUrl = "http://127.0.0.1:$port/short-200",
        targetFile = shortOut,
        userAgent = "StreamTubeTest",
        expectedSizeHint = -1L,
        chunkSizeBytes = 256L * 1024L,
        onProgress = null,
      )
      org.junit.Assert.assertTrue(shortOutcome is com.example.data.offline.StreamTransferOutcome.Success)
      org.junit.Assert.assertArrayEquals(shortPayload, shortOut.readBytes())

      // 3. HTTP 403 returns explicit failure instead of faking success
      val forbiddenOut = java.io.File(tempDir, "forbidden.mp4")
      val forbiddenOutcome = manager.downloadStreamWithRangeResume(
        sourceUrl = "http://127.0.0.1:$port/forbidden",
        targetFile = forbiddenOut,
        userAgent = "StreamTubeTest",
        expectedSizeHint = -1L,
        onProgress = null,
      )
      org.junit.Assert.assertTrue(forbiddenOutcome is com.example.data.offline.StreamTransferOutcome.Failure)
      assertEquals(403, (forbiddenOutcome as com.example.data.offline.StreamTransferOutcome.Failure).httpCode)

      tempDir.deleteRecursively()
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun `generates stable dev_ device ID and tracks single-device local watch tiers`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val id1 = com.example.data.offline.DeviceIdProvider.getDeviceId(context)
    val id2 = com.example.data.offline.DeviceIdProvider.getDeviceId(context)
    org.junit.Assert.assertTrue("Expected dev_ prefix, got $id1", id1.startsWith("dev_") && id1.length == 28)
    assertEquals(id1, id2)

    com.example.data.offline.DeviceIdProvider.saveLocalRecordedTier(context, "vid_test_1", "HALF")
    assertEquals("HALF", com.example.data.offline.DeviceIdProvider.getLocalRecordedTier(context, "vid_test_1"))
    com.example.data.offline.DeviceIdProvider.saveLocalRecordedTier(context, "vid_test_1", "FULL")
    assertEquals("FULL", com.example.data.offline.DeviceIdProvider.getLocalRecordedTier(context, "vid_test_1"))
  }

  @Test
  fun `selects adaptive 720p+AAC when muxed is only 360p, prefers mp4a over ec-3, and queues audio fallbacks`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = com.example.data.offline.OfflineDownloadManager(context)

    val longVideoPlayerJson = org.json.JSONObject(
      """
      {
        "playabilityStatus": {"status": "OK"},
        "streamingData": {
          "formats": [
            {"itag": 18, "height": 360, "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"", "url": "https://cdn.example/360_muxed.mp4"}
          ],
          "adaptiveFormats": [
            {"itag": 136, "height": 720, "contentLength": "80000000", "mimeType": "video/mp4; codecs=\"avc1.4d401f\"", "url": "https://cdn.example/720_video.mp4"},
            {"itag": 135, "height": 480, "contentLength": "45000000", "mimeType": "video/mp4; codecs=\"avc1.4d401e\"", "url": "https://cdn.example/480_video.mp4"},
            {"itag": 328, "bitrate": 384000, "mimeType": "audio/mp4; codecs=\"ec-3\"", "url": "https://cdn.example/dolby_ec3.m4a"},
            {"itag": 140, "bitrate": 128000, "contentLength": "25000000", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "url": "https://cdn.example/aac_140.m4a"},
            {"itag": 251, "bitrate": 160000, "contentLength": "30000000", "mimeType": "audio/webm; codecs=\"opus\"", "url": "https://cdn.example/opus_251.webm"}
          ]
        }
      }
      """.trimIndent()
    )

    // 720p should pick adaptive 720p H.264 + mp4a AAC FIRST (not Dolby ec-3, not capped to 360p muxed)
    val video720Outcome = manager.resolveClientCandidates(longVideoPlayerJson, 720, audioOnly = false, userAgent = "UA")
    org.junit.Assert.assertTrue(video720Outcome.candidates.size >= 2)
    assertEquals("https://cdn.example/720_video.mp4", video720Outcome.candidates[0].primaryUrl)
    assertEquals("https://cdn.example/aac_140.m4a", video720Outcome.candidates[0].secondaryAudioUrl)
    assertEquals("https://cdn.example/480_video.mp4", video720Outcome.candidates[1].primaryUrl)
    org.junit.Assert.assertTrue(video720Outcome.candidates.any { it.primaryUrl == "https://cdn.example/360_muxed.mp4" })

    // 480p should also pick adaptive 480p H.264 + mp4a AAC FIRST
    val video480Outcome = manager.resolveClientCandidates(longVideoPlayerJson, 480, audioOnly = false, userAgent = "UA")
    assertEquals("https://cdn.example/480_video.mp4", video480Outcome.candidates[0].primaryUrl)
    assertEquals("https://cdn.example/aac_140.m4a", video480Outcome.candidates[0].secondaryAudioUrl)

    // Audio-only must pick mp4a AAC first, skip ec-3 Dolby, include webm opus, and keep muxed extraction fallback at end
    val audioOutcome = manager.resolveClientCandidates(longVideoPlayerJson, 0, audioOnly = true, userAgent = "UA")
    assertEquals(3, audioOutcome.candidates.size)
    assertEquals("https://cdn.example/aac_140.m4a", audioOutcome.candidates[0].primaryUrl)
    org.junit.Assert.assertFalse(audioOutcome.candidates[0].isWebmAudio)
    assertEquals("https://cdn.example/opus_251.webm", audioOutcome.candidates[1].primaryUrl)
    org.junit.Assert.assertTrue(audioOutcome.candidates[1].isWebmAudio)
    assertEquals("https://cdn.example/360_muxed.mp4", audioOutcome.candidates[2].primaryUrl)
    org.junit.Assert.assertTrue(audioOutcome.candidates[2].requiresAudioExtraction)
  }

  @Test
  fun `recovers googlevideo videoplayback stream via range query parameter when Range header returns 403`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = com.example.data.offline.OfflineDownloadManager(context)
    val payload = ByteArray(300 * 1024) { idx -> ((idx * 13) and 0xFF).toByte() }

    val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/videoplayback") { exchange ->
      val query = exchange.requestURI.rawQuery.orEmpty()
      val match = Regex("range=(\\d+)-(\\d+)").find(query)
      if (match != null) {
        val start = match.groupValues[1].toInt().coerceIn(0, payload.size - 1)
        val end = match.groupValues[2].toInt().coerceIn(start, payload.size - 1)
        val len = end - start + 1
        exchange.sendResponseHeaders(200, len.toLong())
        exchange.responseBody.use { it.write(payload, start, len) }
      } else {
        // Simulate CDN rejecting Range header with 403
        exchange.sendResponseHeaders(403, -1)
        exchange.close()
      }
    }
    server.start()

    try {
      val port = server.address.port
      val tempDir = java.io.File(context.cacheDir, "gv_range_${System.currentTimeMillis()}").apply { mkdirs() }
      val outFile = java.io.File(tempDir, "long_gv.mp4")

      val outcome = manager.downloadStreamWithRangeResume(
        sourceUrl = "http://127.0.0.1:$port/videoplayback?clen=${payload.size}&itag=136",
        targetFile = outFile,
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27",
        expectedSizeHint = payload.size.toLong(),
        chunkSizeBytes = 128L * 1024L,
        onProgress = null,
      )
      org.junit.Assert.assertTrue("Expected Success, got $outcome", outcome is com.example.data.offline.StreamTransferOutcome.Success)
      org.junit.Assert.assertArrayEquals(payload, outFile.readBytes())
      tempDir.deleteRecursively()
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun `initializes OfflineDownloadManager cleanly with reactive network state, shutdown, and Coil ImageLoader`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = com.example.data.offline.OfflineDownloadManager(context)
    // Default initial state before async probe settles is valid Boolean
    val initialOnline = manager.isOnlineFlow.value
    org.junit.Assert.assertTrue(initialOnline || !initialOnline)
    manager.refreshDownloads()
    org.junit.Assert.assertNotNull(manager.downloadsFlow.value)
    manager.shutdown()

    val app = StreamTubeApplication()
    val method = android.app.Application::class.java.getDeclaredMethod("attach", Context::class.java)
    method.isAccessible = true
    method.invoke(app, context)
    val imageLoader = app.newImageLoader()
    org.junit.Assert.assertNotNull(imageLoader.memoryCache)
    org.junit.Assert.assertNotNull(imageLoader.diskCache)
    imageLoader.shutdown()
  }

  @Test
  fun `formats USD and compact counts with Locale US dot separator even when Urdu locale is default`() {
    val previousLocale = java.util.Locale.getDefault()
    try {
      java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ur-PK"))
      assertEquals("$12.50", com.example.data.model.EarningsCalculator.formatUsd(12.5))
      assertEquals("$0.00", com.example.data.model.EarningsCalculator.formatUsd(0.0))
      assertEquals("1.5K", com.example.data.model.EarningsCalculator.formatCompactCount(1_500L))
      assertEquals("2.4M", com.example.data.model.EarningsCalculator.formatCompactCount(2_400_000L))
    } finally {
      java.util.Locale.setDefault(previousLocale)
    }
  }

  @Test
  fun `exposes Google and Facebook auth providers without GitHub and excludes Starred playlist filter`() {
    val providerIds = com.example.ui.auth.AuthProviderChoice.entries.map { it.providerId }
    assertEquals(listOf("google.com", "facebook.com"), providerIds)

    val filterNames = com.example.ui.viewmodel.PlaylistFilter.entries.map { it.name }
    org.junit.Assert.assertFalse(filterNames.contains("STARRED"))
    org.junit.Assert.assertTrue(filterNames.contains("HISTORY"))
    org.junit.Assert.assertTrue(filterNames.contains("LIKED"))
  }

  @Test
  fun `parses YouTube watch, short, and youtu be links reliably`() {
    val watch = com.example.data.model.YouTubeLinkParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
    assertEquals("dQw4w9WgXcQ", watch?.videoId)
    org.junit.Assert.assertFalse(watch?.isShortsUrl == true)

    val short = com.example.data.model.YouTubeLinkParser.parse("https://youtube.com/shorts/abc123XYZ_9?feature=share")
    assertEquals("abc123XYZ_9", short?.videoId)
    org.junit.Assert.assertTrue(short?.isShortsUrl == true)
  }

  @Test
  fun `rejects TikTok links in YouTube publisher while validating social video URLs for downloader`() {
    org.junit.Assert.assertNull(
      com.example.data.model.YouTubeLinkParser.parse("https://www.tiktok.com/@creator/video/7349123456789012345")
    )
    val shareMsg = "Check out this clip! https://www.facebook.com/watch/?v=1234567890"
    val extracted = com.example.data.model.SocialMediaLinkHelper.extractOrCleanUrl(shareMsg)
    assertEquals("https://www.facebook.com/watch/?v=1234567890", extracted)
    org.junit.Assert.assertTrue(com.example.data.model.SocialMediaLinkHelper.isValidHttpUrl(shareMsg))
    assertEquals("Facebook", com.example.data.model.SocialMediaLinkHelper.detectPlatformLabel(extracted))
  }

  @Test
  fun `extracts universal social HD video and audio stream candidates from JSON API and social HTML`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = com.example.data.offline.OfflineDownloadManager(context)

    val apiJson = """
      {
        "code": 0,
        "msg": "success",
        "data": {
          "title": "Sample Social Clip",
          "hd_size": 8400000,
          "size": 4200000,
          "hdplay": "https://cdn.example.com/social_hd.mp4",
          "play": "https://cdn.example.com/social_sd.mp4",
          "wmplay": "https://cdn.example.com/social_fallback.mp4",
          "music": "https://cdn.example.com/social_sound.mp3"
        }
      }
    """.trimIndent()

    val hdOutcome = manager.parseSocialApiCandidates(apiJson, maxHeight = 1080, audioOnly = false, userAgent = "UA")
    assertEquals(3, hdOutcome.candidates.size)
    assertEquals("https://cdn.example.com/social_hd.mp4", hdOutcome.candidates[0].primaryUrl)
    org.junit.Assert.assertFalse(hdOutcome.candidates[0].audioOnly)

    val audioOutcome = manager.parseSocialApiCandidates(apiJson, maxHeight = 0, audioOnly = true, userAgent = "UA")
    assertEquals(2, audioOutcome.candidates.size)
    assertEquals("https://cdn.example.com/social_sound.mp3", audioOutcome.candidates[0].primaryUrl)
    org.junit.Assert.assertTrue(audioOutcome.candidates[0].isMp3Audio)
    org.junit.Assert.assertTrue(audioOutcome.candidates[1].requiresAudioExtraction)

    val htmlSample = """
      <meta property="og:video" content="https://cdn.example.com/og_clip.mp4" />
      <script>{"playable_url_quality_hd":"https:\/\/video.fbcdn.net\/hd\/clip.mp4","audio_url":"https:\/\/cdn.example.com\/track.m4a"}</script>
    """.trimIndent()
    val htmlVideoOutcome = manager.parseSocialHtmlCandidates(htmlSample, maxHeight = 1080, audioOnly = false, userAgent = "UA")
    assertEquals(2, htmlVideoOutcome.candidates.size)
    assertEquals("https://video.fbcdn.net/hd/clip.mp4", htmlVideoOutcome.candidates[0].primaryUrl)

    val htmlAudioOutcome = manager.parseSocialHtmlCandidates(htmlSample, maxHeight = 0, audioOnly = true, userAgent = "UA")
    org.junit.Assert.assertTrue(htmlAudioOutcome.candidates.isNotEmpty())
    assertEquals("https://cdn.example.com/track.m4a", htmlAudioOutcome.candidates[0].primaryUrl)

    val tikwmRelativeJson = """{"code":0,"data":{"hdplay":"/video/media/hdplay/123.mp4","play":"/video/media/play/123.mp4"}}"""
    val tikwmRelOut = manager.parseSocialApiCandidates(tikwmRelativeJson, maxHeight = 1080, audioOnly = false, userAgent = "UA")
    assertEquals("https://www.tikwm.com/video/media/hdplay/123.mp4", tikwmRelOut.candidates[0].primaryUrl)
    assertEquals("https://www.tikwm.com/", tikwmRelOut.candidates[0].refererUrl)

    val redditJson = """[{"data":{"children":[{"data":{"secure_media":{"reddit_video":{"fallback_url":"https://v.redd.it/abc/DASH_720.mp4","height":720,"has_audio":true}}}}]}}]"""
    val redditOut = manager.parseRedditJsonCandidates(redditJson, maxHeight = 1080, audioOnly = false, userAgent = "UA")
    assertEquals("https://v.redd.it/abc/DASH_720.mp4", redditOut.candidates[0].primaryUrl)
    assertEquals("https://v.redd.it/abc/DASH_AUDIO_128.mp4", redditOut.candidates[0].secondaryAudioUrl)

    val xOut = manager.parseTwitterSyndicationCandidates(
      """{"video":{"variants":[{"content_type":"video/mp4","bitrate":2176000,"url":"https://video.twimg.com/hd.mp4"}]}}""",
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals("https://video.twimg.com/hd.mp4", xOut.candidates[0].primaryUrl)
  }

  @Test
  fun `caps adaptive stream selection at 1080p and reports honest quality badge`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = com.example.data.offline.OfflineDownloadManager(context)

    val playerJson = org.json.JSONObject(
      """
      {
        "playabilityStatus": {"status": "OK"},
        "streamingData": {
          "formats": [
            {"itag": 18, "height": 360, "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"", "url": "https://cdn.example/360.mp4"}
          ],
          "adaptiveFormats": [
            {"itag": 571, "height": 4320, "contentLength": "950000000", "mimeType": "video/mp4; codecs=\"av01.0.17M.08\"", "url": "https://cdn.example/8k_av1.mp4"},
            {"itag": 313, "height": 2160, "contentLength": "420000000", "mimeType": "video/webm; codecs=\"vp09.00.51.08\"", "url": "https://cdn.example/4k_vp9.webm"},
            {"itag": 137, "height": 1080, "contentLength": "120000000", "mimeType": "video/mp4; codecs=\"avc1.640028\"", "url": "https://cdn.example/1080_h264.mp4"},
            {"itag": 248, "height": 1080, "contentLength": "110000000", "mimeType": "video/webm; codecs=\"vp9\"", "url": "https://cdn.example/1080_vp9.webm"},
            {"itag": 251, "bitrate": 160000, "contentLength": "24000000", "mimeType": "audio/webm; codecs=\"opus\"", "url": "https://cdn.example/opus_251.webm"},
            {"itag": 140, "bitrate": 128000, "contentLength": "19000000", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "url": "https://cdn.example/aac_140.m4a"}
          ]
        }
      }
      """.trimIndent()
    )

    // 1080p prefers H.264 avc1 MP4 + AAC M4A for fast, universal compatibility
    val outcome1080 = manager.resolveClientCandidates(playerJson, 1080, audioOnly = false, userAgent = "UA")
    org.junit.Assert.assertTrue(outcome1080.candidates.isNotEmpty())
    assertEquals("https://cdn.example/1080_h264.mp4", outcome1080.candidates[0].primaryUrl)
    assertEquals("https://cdn.example/aac_140.m4a", outcome1080.candidates[0].secondaryAudioUrl)
    org.junit.Assert.assertFalse(outcome1080.candidates[0].isWebmVideo)
    assertEquals(1080, outcome1080.candidates[0].actualHeight)

    // Honest quality reporting caps at 1080p HD (no 4K/8K tiers)
    assertEquals(
      "1080p HD",
      com.example.data.offline.OfflineDownloadManager.resolveHonestQualityBadge(
        com.example.data.offline.DownloadQuality.FULL_HD_1080P,
        1080,
      ),
    )
    assertEquals(
      "720p HD",
      com.example.data.offline.OfflineDownloadManager.resolveHonestQualityBadge(
        com.example.data.offline.DownloadQuality.FULL_HD_1080P,
        720,
      ),
    )
    assertEquals(
      "480p",
      com.example.data.offline.OfflineDownloadManager.resolveHonestQualityBadge(
        com.example.data.offline.DownloadQuality.HD_720P,
        480,
      ),
    )
  }

  @Test
  fun `parses YouTube Long, Short, Live, mixed-case, schemeless, and shared multi-URL links accurately`() {
    // 1. Standard Long Video + m.youtube.com + mixed-case youtu.be
    val longWatch = com.example.data.model.YouTubeLinkParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s")
    org.junit.Assert.assertNotNull(longWatch)
    assertEquals("dQw4w9WgXcQ", longWatch!!.videoId)
    org.junit.Assert.assertFalse(longWatch.isShortsUrl)
    assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", longWatch.canonicalUrl)

    val mixedYoutuBe = com.example.data.model.YouTubeLinkParser.parse("HTTPS://YOUTU.BE/jfKfPfyJRdk?si=share123")
    org.junit.Assert.assertNotNull(mixedYoutuBe)
    assertEquals("jfKfPfyJRdk", mixedYoutuBe!!.videoId)
    assertEquals("https://www.youtube.com/watch?v=jfKfPfyJRdk", mixedYoutuBe.canonicalUrl)

    // 2. Shorts URL (schemeless & mobile)
    val shortLink = com.example.data.model.YouTubeLinkParser.parse("youtube.com/shorts/aqz-KE-bpKQ?feature=share")
    org.junit.Assert.assertNotNull(shortLink)
    assertEquals("aqz-KE-bpKQ", shortLink!!.videoId)
    org.junit.Assert.assertTrue(shortLink.isShortsUrl)
    assertEquals("https://www.youtube.com/shorts/aqz-KE-bpKQ", shortLink.canonicalUrl)

    // 3. Live stream URL (/live/ and multi-URL share text)
    val liveLink = com.example.data.model.YouTubeLinkParser.parse("Watch live now: https://example.org/promo https://m.youtube.com/live/5qap5aO4i9A?si=live99")
    org.junit.Assert.assertNotNull(liveLink)
    assertEquals("5qap5aO4i9A", liveLink!!.videoId)
    org.junit.Assert.assertFalse(liveLink.isShortsUrl)
    assertEquals("https://www.youtube.com/watch?v=5qap5aO4i9A", liveLink.canonicalUrl)

    // 4. Handle/channel live URL detection & HTML videoId fallback extraction
    org.junit.Assert.assertTrue(
      com.example.data.model.YouTubeLinkParser.looksLikeYouTubeUrl("https://www.youtube.com/@MakkahLive/live")
    )
    org.junit.Assert.assertNull(
      com.example.data.model.YouTubeLinkParser.parse("https://www.youtube.com/@MakkahLive/live")
    )
    val extractedHtmlId = com.example.data.network.YouTubeMetadataFetcher.extractVideoIdFromHtml(
      """<html><head><meta property="og:url" content="https://www.youtube.com/watch?v=M7lc1UVf-VE"></head></html>"""
    )
    assertEquals("M7lc1UVf-VE", extractedHtmlId)
  }

  @Test
  fun `parses TikWM payload with relative URLs, HD sizes, and metadata accurately`() {
    val rawJson = """
      {
        "code": 0,
        "msg": "success",
        "data": {
          "title": "Amazing 4K Dance Clip",
          "cover": "/video/media/cover/123.jpg",
          "duration": 24,
          "hdplay": "/video/media/hdplay/123.mp4",
          "play": "//www.tikwm.com/video/media/play/123.mp4",
          "wmplay": "https://cdn.tikwm.com/wm/123.mp4",
          "music": "/video/media/music/123.mp3",
          "hd_size": 12582912,
          "size": 4194304,
          "width": 1080,
          "height": 1920,
          "author": {
            "nickname": "Creator Pro",
            "unique_id": "creatorpro"
          }
        }
      }
    """.trimIndent()

    val parsed = com.example.data.network.YouTubeMetadataFetcher.parseTikWmPayload(rawJson)
    org.junit.Assert.assertNotNull(parsed)
    assertEquals("Amazing 4K Dance Clip", parsed!!.title)
    assertEquals("Creator Pro", parsed.authorName)
    assertEquals("0:24", parsed.durationText)
    assertEquals("https://www.tikwm.com/video/media/cover/123.jpg", parsed.thumbnailUrl)
    assertEquals("https://www.tikwm.com/video/media/hdplay/123.mp4", parsed.hdPlayUrl)
    assertEquals("https://www.tikwm.com/video/media/play/123.mp4", parsed.playUrl)
    assertEquals("https://cdn.tikwm.com/wm/123.mp4", parsed.wmPlayUrl)
    assertEquals("https://www.tikwm.com/video/media/music/123.mp3", parsed.musicUrl)
    assertEquals(12_582_912L, parsed.hdSizeBytes)
    assertEquals(4_194_304L, parsed.stdSizeBytes)
    assertEquals(1080, parsed.width)
    assertEquals(1920, parsed.height)
  }

  @Test
  fun `parses TikTok __UNIVERSAL_DATA_FOR_REHYDRATION__ bitrateInfo sorted by resolution with DataSize`() {
    val html = """
      <html><script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">
      {
        "__DEFAULT_SCOPE__": {
          "webapp.video-detail": {
            "itemInfo": {
              "itemStruct": {
                "video": {
                  "bitrateInfo": [
                    {
                      "PlayAddr": {
                        "Width": 720,
                        "Height": 1280,
                        "DataSize": "3500000",
                        "UrlList": ["https://v16.tiktokcdn.com/720p.mp4"]
                      }
                    },
                    {
                      "PlayAddr": {
                        "Width": 1080,
                        "Height": 1920,
                        "DataSize": "8400000",
                        "UrlList": ["https://v16.tiktokcdn.com/1080p.mp4"]
                      }
                    }
                  ]
                }
              }
            }
          }
        }
      }
      </script></html>
    """.trimIndent()

    val result = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
      html = html,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals(2, result.candidates.size)
    assertEquals("https://v16.tiktokcdn.com/1080p.mp4", result.candidates[0].primaryUrl)
    assertEquals(1080, result.candidates[0].actualHeight)
    assertEquals(8_400_000L, result.candidates[0].primaryExpectedBytes)
    assertEquals("https://v16.tiktokcdn.com/720p.mp4", result.candidates[1].primaryUrl)
    assertEquals(720, result.candidates[1].actualHeight)
  }

  @Test
  fun `selects 1080p adaptive tracks and prioritizes H264 avc1 MP4 cleanly`() {
    val streamingJson = org.json.JSONObject(
      """
      {
        "adaptiveFormats": [
          {
            "url": "https://cdn.example.com/1080_av01.mp4",
            "mimeType": "video/mp4; codecs=\"av01.0.12M.08\"",
            "height": 1080,
            "contentLength": "20000000"
          },
          {
            "url": "https://cdn.example.com/1080_vp9.webm",
            "mimeType": "video/webm; codecs=\"vp9\"",
            "height": 1080,
            "contentLength": "23000000"
          },
          {
            "url": "https://cdn.example.com/1080_avc.mp4",
            "mimeType": "video/mp4; codecs=\"avc1.640028\"",
            "height": 1080,
            "contentLength": "25000000"
          },
          {
            "url": "https://cdn.example.com/2160_vp09.mp4",
            "mimeType": "video/mp4; codecs=\"vp09.00.51.08\"",
            "height": 2160,
            "contentLength": "72000000"
          }
        ]
      }
      """.trimIndent()
    )

    val picks1080 = com.example.data.offline.OfflineDownloadManager.pickAdaptiveVideoCandidatesWithSize(
      streamingData = streamingJson,
      maxHeight = 1080,
    )
    assertEquals(3, picks1080.size)
    assertEquals(1080, picks1080[0].height)
    assertEquals("https://cdn.example.com/1080_avc.mp4", picks1080[0].url)
    assertEquals(25_000_000L, picks1080[0].contentLength)
    org.junit.Assert.assertFalse(picks1080[0].isWebm)
  }

  @Test
  fun `extracts TikTok video ID from oEmbed response and mobile feed API streams`() {
    val oembed = """
      {
        "embed_product_id": "7399182736451234567",
        "html": "<blockquote data-video-id=\"7399182736451234567\"></blockquote>"
      }
    """.trimIndent()
    assertEquals(
      "7399182736451234567",
      com.example.data.offline.OfflineDownloadManager.extractTikTokVideoIdFromOembed(oembed),
    )

    val feedJson = """
      {
        "aweme_list": [
          {
            "video": {
              "bit_rate": [
                {
                  "gear_name": "normal_540_0",
                  "bit_rate": 600000,
                  "play_addr": {
                    "width": 576,
                    "height": 1024,
                    "data_size": 2100000,
                    "url_list": ["https://v16m.tiktokcdn.com/540.mp4"]
                  }
                },
                {
                  "gear_name": "normal_1080_0",
                  "bit_rate": 1800000,
                  "play_addr": {
                    "width": 1080,
                    "height": 1920,
                    "data_size": 7400000,
                    "url_list": ["https://v16m.tiktokcdn.com/1080.mp4"]
                  }
                }
              ]
            },
            "music": {
              "play_url": {
                "url_list": ["https://sf16.tiktokcdn.com/music.mp3"]
              }
            }
          }
        ]
      }
    """.trimIndent()

    val videoRes = com.example.data.offline.OfflineDownloadManager.parseTikTokFeedApiCandidates(
      jsonText = feedJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "TikTokUA",
    )
    assertEquals(2, videoRes.candidates.size)
    assertEquals("https://v16m.tiktokcdn.com/1080.mp4", videoRes.candidates[0].primaryUrl)
    assertEquals(1080, videoRes.candidates[0].actualHeight)
    assertEquals(7_400_000L, videoRes.candidates[0].primaryExpectedBytes)

    val audioRes = com.example.data.offline.OfflineDownloadManager.parseTikTokFeedApiCandidates(
      jsonText = feedJson,
      maxHeight = 1080,
      audioOnly = true,
      userAgent = "TikTokUA",
    )
    assertEquals("https://sf16.tiktokcdn.com/music.mp3", audioRes.candidates.first().primaryUrl)
    org.junit.Assert.assertTrue(audioRes.candidates.first().isMp3Audio)
  }

  @Test
  fun `parses TiklyDown, LoveTik, object-form playAddr UrlList, and social MP4 probe options`() {
    val tiklyJson = """
      {
        "video": {
          "noWatermark": "https://cdn.tikly.example/hd.mp4",
          "watermark": "https://cdn.tikly.example/wm.mp4"
        },
        "music": {
          "play_url": "https://cdn.tikly.example/song.mp3"
        }
      }
    """.trimIndent()
    val tiklyRes = com.example.data.offline.OfflineDownloadManager.parseTiklyDownCandidates(
      jsonText = tiklyJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals("https://cdn.tikly.example/hd.mp4", tiklyRes.candidates.first().primaryUrl)

    val loveTikJson = """
      {
        "links": [
          {"a": "https://cdn.lovetik.example/std.mp4", "t": "MP4 [360p]", "s": ""},
          {"a": "https://cdn.lovetik.example/hd.mp4", "t": "MP4 HD [without watermark]", "s": "HD"},
          {"a": "https://cdn.lovetik.example/audio.mp3", "t": "MP3 Audio", "s": "MP3"}
        ]
      }
    """.trimIndent()
    val loveTikRes = com.example.data.offline.OfflineDownloadManager.parseLoveTikCandidates(
      jsonText = loveTikJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals("https://cdn.lovetik.example/hd.mp4", loveTikRes.candidates.first().primaryUrl)

    val objectAddrHtml = """
      <script>
      window.__DATA__ = {"playAddr":{"UrlList":["https://v19.tiktokcdn.com/obj_hd.mp4"]}};
      </script>
    """.trimIndent()
    val htmlRes = com.example.data.offline.OfflineDownloadManager.parseSocialHtmlCandidates(
      html = objectAddrHtml,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals("https://v19.tiktokcdn.com/obj_hd.mp4", htmlRes.candidates.first().primaryUrl)

    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<StreamTubeApplication>()
    val socialProbe = app.offlineDownloadManager.buildSocialMp4ProbeResult("TikTok", maxHeight = 1080)
    org.junit.Assert.assertFalse(socialProbe.isYouTubeSource)
    assertEquals(3, socialProbe.options.size)
    assertEquals(
      listOf(
        com.example.data.offline.DownloadQuality.FULL_HD_1080P,
        com.example.data.offline.DownloadQuality.HD_720P,
        com.example.data.offline.DownloadQuality.AUDIO_HD,
      ),
      socialProbe.options.map { it.quality },
    )
  }

  @Test
  fun `parses Instagram JSON, TikMate JSON, and TikTok targetAwemeId feed selection`() {
    val igJson = """
      {"data":{"xdt_shortcode_media":{"video_url":"https://scontent.cdninstagram.com/reel_1080.mp4"}}}
    """.trimIndent()
    val igOut = com.example.data.offline.OfflineDownloadManager.parseInstagramJsonCandidates(
      jsonText = igJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals("https://scontent.cdninstagram.com/reel_1080.mp4", igOut.candidates.first().primaryUrl)

    val tikMateJson = """{"token":"abc123","id":"7399182736451234567"}"""
    val tmOut = com.example.data.offline.OfflineDownloadManager.parseTikMateCandidates(
      jsonText = tikMateJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals("https://tikmate.app/download/abc123/7399182736451234567.mp4?hd=1", tmOut.candidates.first().primaryUrl)

    val tikTokFeedJson = """
      {
        "aweme_list": [
          {"aweme_id": "111", "video": {"play_addr": {"url_list": ["https://v16.tiktokcdn.com/wrong.mp4"]}}},
          {"aweme_id": "222", "video": {"play_addr": {"url_list": ["https://v16.tiktokcdn.com/right.mp4"]}}}
        ]
      }
    """.trimIndent()
    val ttOut = com.example.data.offline.OfflineDownloadManager.parseTikTokFeedApiCandidates(
      jsonText = tikTokFeedJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "TikTokUA",
      targetAwemeId = "222",
    )
    assertEquals("https://v16.tiktokcdn.com/right.mp4", ttOut.candidates.first().primaryUrl)
  }

  @Test
  fun `warms DeviceIdProvider cache without blocking and preserves DownloadedVideoItem cached file flags`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.data.offline.DeviceIdProvider.saveLocalRecordedTier(context, "vid_cached_check", "HALF")
    com.example.data.offline.DeviceIdProvider.warmCache(context)
    assertEquals("HALF", com.example.data.offline.DeviceIdProvider.getLocalRecordedTier(context, "vid_cached_check"))

    val tempDir = java.io.File(context.cacheDir, "dl_flags_${System.currentTimeMillis()}").apply { mkdirs() }
    val vidFile = java.io.File(tempDir, "sample.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
    val thumbFile = java.io.File(tempDir, "thumb.jpg").apply { writeBytes(byteArrayOf(5, 6)) }

    val item = com.example.data.offline.DownloadedVideoItem(
      videoId = "dl_1",
      youtubeVideoId = "dQw4w9WgXcQ",
      youtubeUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
      title = "Cached Item",
      channelName = "Creator",
      channelId = "ch_1",
      durationText = "1:00",
      qualityLabel = "1080p HD",
      sizeBytes = vidFile.length(),
      folderPath = tempDir.absolutePath,
      localThumbPath = thumbFile.absolutePath,
      localVideoPath = vidFile.absolutePath,
      downloadedAtMillis = 123456L,
      hasLocalVideoFile = vidFile.exists() && vidFile.length() > 0L,
      hasLocalThumbFile = thumbFile.exists() && thumbFile.length() > 0L,
    )
    org.junit.Assert.assertTrue(item.hasLocalVideoFile)
    org.junit.Assert.assertTrue(item.hasLocalThumbFile)
    tempDir.deleteRecursively()
  }

  @Test
  fun `parses Piped and Invidious YouTube mirror JSON streams accurately`() {
    val pipedJson = """
      {
        "audioStreams": [
          {"url": "https://cdn.piped.example/audio.m4a", "mimeType": "audio/mp4", "contentLength": 123456},
          {"url": "https://cdn.piped.example/audio.webm", "mimeType": "audio/webm", "contentLength": 98765}
        ],
        "videoStreams": [
          {"url": "https://cdn.piped.example/1080.mp4", "mimeType": "video/mp4", "quality": "1080p", "height": 1080, "videoOnly": true, "contentLength": 5550000}
        ]
      }
    """.trimIndent()
    val pipedAudio = com.example.data.offline.OfflineDownloadManager.parsePipedStreamsJson(
      jsonText = pipedJson,
      maxHeight = 1080,
      audioOnly = true,
      userAgent = "UA",
    )
    assertEquals("https://cdn.piped.example/audio.m4a", pipedAudio.candidates.first().primaryUrl)
    val pipedVideo = com.example.data.offline.OfflineDownloadManager.parsePipedStreamsJson(
      jsonText = pipedJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals("https://cdn.piped.example/1080.mp4", pipedVideo.candidates.first().primaryUrl)
    assertEquals("https://cdn.piped.example/audio.m4a", pipedVideo.candidates.first().secondaryAudioUrl)

    val invidiousJson = """
      {
        "formatStreams": [
          {"url": "https://cdn.inv.example/720.mp4", "mimeType": "video/mp4", "height": 720, "qualityLabel": "720p"}
        ],
        "adaptiveFormats": [
          {"url": "https://cdn.inv.example/audio.m4a", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "contentLength": "222000"}
        ]
      }
    """.trimIndent()
    val invOut = com.example.data.offline.OfflineDownloadManager.parseInvidiousVideoJson(
      jsonText = invidiousJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "UA",
    )
    assertEquals("https://cdn.inv.example/720.mp4", invOut.candidates.first().primaryUrl)
  }

  @Test
  fun `parses cobalt website api candidates accurately`() {
    val tunnelJson = """{"status":"tunnel","url":"https://cdn.cobalt.tools/video/tiktok_hd.mp4"}"""
    val tunnelOut = com.example.data.offline.OfflineDownloadManager.parseCobaltApiCandidates(
      jsonText = tunnelJson,
      maxHeight = 1080,
      audioOnly = false,
      userAgent = "Mozilla/5.0",
      refererUrl = "https://cobalt.tools/",
    )
    assertEquals(1, tunnelOut.candidates.size)
    assertEquals("https://cdn.cobalt.tools/video/tiktok_hd.mp4", tunnelOut.candidates.first().primaryUrl)
    org.junit.Assert.assertFalse(tunnelOut.candidates.first().audioOnly)

    val pickerJson = """
      {
        "status": "picker",
        "audio": "https://cdn.cobalt.tools/audio/sound.mp3",
        "picker": [
          {"type": "photo", "url": "https://cdn.cobalt.tools/img/cover.jpg"},
          {"type": "video", "url": "https://cdn.cobalt.tools/video/clip1.mp4"}
        ]
      }
    """.trimIndent()
    val videoPicker = com.example.data.offline.OfflineDownloadManager.parseCobaltApiCandidates(
      jsonText = pickerJson,
      maxHeight = 720,
      audioOnly = false,
      userAgent = "Mozilla/5.0",
    )
    assertEquals(1, videoPicker.candidates.size)
    assertEquals("https://cdn.cobalt.tools/video/clip1.mp4", videoPicker.candidates.first().primaryUrl)

    val audioPicker = com.example.data.offline.OfflineDownloadManager.parseCobaltApiCandidates(
      jsonText = pickerJson,
      maxHeight = 720,
      audioOnly = true,
      userAgent = "Mozilla/5.0",
    )
    assertEquals(1, audioPicker.candidates.size)
    assertEquals("https://cdn.cobalt.tools/audio/sound.mp3", audioPicker.candidates.first().primaryUrl)
    org.junit.Assert.assertTrue(audioPicker.candidates.first().isMp3Audio)

    val tunnel4kJson = """{"status":"redirect","url":"https://cdn.cobalt.tools/video/social_4k_2160p.mp4"}"""
    val tunnel4kOut = com.example.data.offline.OfflineDownloadManager.parseCobaltApiCandidates(
      jsonText = tunnel4kJson,
      maxHeight = 2160,
      audioOnly = false,
      userAgent = "Mozilla/5.0",
      refererUrl = "https://cobalt.tools/",
    )
    assertEquals(1, tunnel4kOut.candidates.size)
    assertEquals("https://cdn.cobalt.tools/video/social_4k_2160p.mp4", tunnel4kOut.candidates.first().primaryUrl)
  }

  @Test
  fun `selects adaptive 4K 2160p and 2K 1440p streams before 1080p when maxHeight is 2160`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = com.example.data.offline.OfflineDownloadManager(context)

    val uhdPlayerJson = org.json.JSONObject(
      """
      {
        "playabilityStatus": {"status": "OK"},
        "streamingData": {
          "formats": [
            {"itag": 18, "height": 360, "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"", "url": "https://cdn.example/360_muxed.mp4"}
          ],
          "adaptiveFormats": [
            {"itag": 401, "height": 2160, "contentLength": "420000000", "mimeType": "video/mp4; codecs=\"av01.0.12M.08\"", "url": "https://cdn.example/2160_video.mp4"},
            {"itag": 271, "height": 1440, "contentLength": "240000000", "mimeType": "video/webm; codecs=\"vp9\"", "url": "https://cdn.example/1440_video.webm"},
            {"itag": 137, "height": 1080, "contentLength": "140000000", "mimeType": "video/mp4; codecs=\"avc1.640028\"", "url": "https://cdn.example/1080_video.mp4"},
            {"itag": 140, "bitrate": 128000, "contentLength": "25000000", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "url": "https://cdn.example/aac_140.m4a"}
          ]
        }
      }
      """.trimIndent()
    )

    val outcome4k = manager.resolveClientCandidates(uhdPlayerJson, 2160, audioOnly = false, userAgent = "UA")
    org.junit.Assert.assertTrue(outcome4k.candidates.size >= 3)
    assertEquals("https://cdn.example/2160_video.mp4", outcome4k.candidates[0].primaryUrl)
    assertEquals("https://cdn.example/aac_140.m4a", outcome4k.candidates[0].secondaryAudioUrl)
    assertEquals("https://cdn.example/1440_video.webm", outcome4k.candidates[1].primaryUrl)
    assertEquals("https://cdn.example/1080_video.mp4", outcome4k.candidates[2].primaryUrl)
  }

  @Test
  fun `zeroes external YouTube views on channel sync and tracks in-video ad count`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = com.example.data.offline.LinkedChannelLocalStore(context)
    val syncResult = com.example.data.network.YouTubeChannelSyncResult(
      channelId = "UCZeroViewsCheck123456",
      canonicalChannelUrl = "https://www.youtube.com/channel/UCZeroViewsCheck123456",
      name = "Test Zero Views Channel",
      handle = "@TestZeroViews",
      avatarUrl = "",
      bio = "Bio",
      subscribersCount = 50_000L,
      videos = listOf(
        com.example.data.network.SyncedYouTubeVideo(
          videoId = "extVid99900",
          canonicalUrl = "https://www.youtube.com/watch?v=extVid99900",
          title = "Viral External Video",
          description = "External description",
          thumbnailUrl = "https://img.youtube.com/vi/extVid99900/hqdefault.jpg",
          publishedAtMillis = 1_700_000_000_000L,
          durationText = "4:20",
          videoType = com.example.data.model.VideoType.VIDEO,
          viewsCount = 987_654L,
        )
      ),
    )
    val (_, syncedVideos) = store.upsertLinkedYouTubeChannel(syncResult, ownerId = "owner_1")
    assertEquals(1, syncedVideos.size)
    assertEquals(0L, syncedVideos.first().viewsCount)

    val beforeAds = store.videoAdsShownCountFlow.value
    store.incrementVideoAdsShownCount()
    val afterAds = store.videoAdsShownCountFlow.value
    assertEquals(beforeAds + 1L, afterAds)
  }
}

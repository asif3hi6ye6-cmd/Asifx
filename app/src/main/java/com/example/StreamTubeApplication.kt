package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import com.example.ads.AdPreloadManager
import com.example.data.offline.DeviceIdProvider
import com.example.data.offline.OfflineDownloadManager
import com.example.ui.components.AdWebViewWarmPool
import com.example.ui.components.YouTubeWebPlayerPool
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object TempCacheCleanupPolicy {
    const val DEFAULT_TEMP_CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours max temp cache lifetime
    const val ORPHAN_PART_TTL_MS = 30L * 60L * 1000L

    data class TempCacheFileEntry(
        val path: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
    )

    fun tempCacheMaxBytesForTier(isLowRam: Boolean, isUltraLowRam: Boolean): Long = when {
        isUltraLowRam -> 20L * 1024L * 1024L
        isLowRam -> 36L * 1024L * 1024L
        else -> 64L * 1024L * 1024L
    }

    fun selectPathsForCacheCleanup(
        entries: List<TempCacheFileEntry>,
        nowMs: Long,
        maxAgeMs: Long = DEFAULT_TEMP_CACHE_TTL_MS,
        maxTotalBytes: Long,
    ): List<String> {
        if (entries.isEmpty()) return emptyList()
        val doomed = ArrayList<String>()
        val surviving = ArrayList<TempCacheFileEntry>(entries.size)
        for (entry in entries) {
            val ageMs = (nowMs - entry.lastModifiedMs).coerceAtLeast(0L)
            if (ageMs > maxAgeMs) {
                doomed.add(entry.path)
            } else {
                surviving.add(entry)
            }
        }
        var totalSurvivingBytes = surviving.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        if (totalSurvivingBytes > maxTotalBytes.coerceAtLeast(0L)) {
            val oldestFirst = surviving.sortedBy { it.lastModifiedMs }
            for (entry in oldestFirst) {
                if (totalSurvivingBytes <= maxTotalBytes) break
                doomed.add(entry.path)
                totalSurvivingBytes -= entry.sizeBytes.coerceAtLeast(0L)
            }
        }
        return doomed
    }
}

object DevicePerformanceTier {
    const val LOW_RAM_THRESHOLD_BYTES = 2_400_000_000L
    const val ULTRA_LOW_RAM_THRESHOLD_BYTES = 1_350_000_000L
    const val VIDEO_BATCH_PAGE_SIZE = 5
    const val APP_MAX_RAM_BUDGET_BYTES = 500L * 1024L * 1024L
    const val APP_SOFT_RAM_TRIM_BYTES = 400L * 1024L * 1024L

    fun shouldTrimForRamBudget(usedRamBytes: Long): Boolean =
        usedRamBytes >= APP_SOFT_RAM_TRIM_BYTES

    @Volatile
    private var cachedIsLowRam: Boolean? = null

    @Volatile
    private var cachedTotalMemBytes: Long = 0L

    fun isLowRamMemoryBytes(totalMemBytes: Long, isSystemLowRam: Boolean): Boolean =
        isSystemLowRam || (totalMemBytes in 1L..LOW_RAM_THRESHOLD_BYTES)

    fun isUltraLowRamMemoryBytes(totalMemBytes: Long, isSystemLowRam: Boolean = false): Boolean =
        (isSystemLowRam && totalMemBytes <= LOW_RAM_THRESHOLD_BYTES) ||
            (totalMemBytes in 1L..ULTRA_LOW_RAM_THRESHOLD_BYTES)

    fun coilMemoryPercentForTier(isLowRam: Boolean, totalMemBytes: Long): Double = when {
        totalMemBytes in 1L..ULTRA_LOW_RAM_THRESHOLD_BYTES -> 0.08
        isLowRam -> 0.10
        totalMemBytes >= 3_500_000_000L -> 0.24
        else -> 0.18
    }

    fun coilDispatcherParallelismForTier(isLowRam: Boolean, isUltraLowRam: Boolean): Int = when {
        isUltraLowRam -> 1
        isLowRam -> 2
        else -> 4
    }

    fun diskCacheBytesForTier(isLowRam: Boolean): Long =
        if (isLowRam) 64L * 1024L * 1024L else 192L * 1024L * 1024L

    fun diskCacheBytesForTier(isLowRam: Boolean, isUltraLowRam: Boolean): Long = when {
        isUltraLowRam -> 32L * 1024L * 1024L
        else -> diskCacheBytesForTier(isLowRam)
    }

    fun firestoreCacheBytesForTier(isLowRam: Boolean): Long =
        if (isLowRam) 40L * 1024L * 1024L else 100L * 1024L * 1024L

    fun firestoreCacheBytesForTier(isLowRam: Boolean, isUltraLowRam: Boolean): Long = when {
        isUltraLowRam -> 20L * 1024L * 1024L
        else -> firestoreCacheBytesForTier(isLowRam)
    }

    fun progressiveBatchSizeForTier(
        isLowRam: Boolean,
        isUltraLowRam: Boolean,
        requestedBatch: Int = 10,
    ): Int = when {
        isUltraLowRam -> requestedBatch.coerceAtMost(4).coerceAtLeast(1)
        isLowRam -> requestedBatch.coerceAtMost(6).coerceAtLeast(1)
        else -> requestedBatch.coerceAtLeast(1)
    }

    fun progressiveIntervalMsForTier(
        isLowRam: Boolean,
        isUltraLowRam: Boolean,
        requestedMs: Long = 280L,
    ): Long = when {
        isUltraLowRam -> maxOf(requestedMs, 480L)
        isLowRam -> maxOf(requestedMs, 360L)
        else -> requestedMs.coerceAtLeast(120L)
    }

    fun firestoreFeedLimitForTier(isLowRam: Boolean, isUltraLowRam: Boolean): Long = when {
        isUltraLowRam -> 45L
        isLowRam -> 80L
        else -> 120L
    }

    fun youtubeWebViewPoolSizeForTier(isLowRam: Boolean): Int =
        if (isLowRam) 1 else 3

    fun youtubeWebViewPoolSizeForTier(isLowRam: Boolean, totalMemBytes: Long): Int = when {
        totalMemBytes in 1L..ULTRA_LOW_RAM_THRESHOLD_BYTES -> 0
        isLowRam -> 1
        else -> 3
    }

    fun channelProbeConcurrencyForTier(isLowRam: Boolean): Int =
        if (isLowRam) 2 else 3

    fun liveTvMaxBufferBytesForTier(isLowRam: Boolean): Int =
        if (isLowRam) 8 * 1024 * 1024 else 24 * 1024 * 1024

    fun liveTvMaxBufferMsForTier(isLowRam: Boolean): Int =
        if (isLowRam) 15_000 else 30_000

    fun liveTvMinBufferMsForTier(isLowRam: Boolean): Int =
        if (isLowRam) 8_500 else 14_000

    fun liveTvPlaybackStartMsForTier(isLowRam: Boolean): Int =
        if (isLowRam) 1_000 else 1_200

    fun liveTvRebufferMsForTier(isLowRam: Boolean): Int =
        if (isLowRam) 2_000 else 2_400

    fun isLowRamDevice(context: Context): Boolean {
        cachedIsLowRam?.let { return it }
        val resolved = runCatching {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@runCatching false
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            cachedTotalMemBytes = memInfo.totalMem
            isLowRamMemoryBytes(memInfo.totalMem, am.isLowRamDevice)
        }.getOrDefault(false)
        cachedIsLowRam = resolved
        return resolved
    }

    fun isUltraLowRamDevice(context: Context): Boolean {
        val lowRam = isLowRamDevice(context)
        val total = totalMemoryBytes(context)
        return isUltraLowRamMemoryBytes(totalMemBytes = total, isSystemLowRam = lowRam && total == 0L)
    }

    fun totalMemoryBytes(context: Context): Long {
        if (cachedTotalMemBytes > 0L) return cachedTotalMemBytes
        isLowRamDevice(context)
        return cachedTotalMemBytes
    }
}

class StreamTubeApplication : Application(), ImageLoaderFactory {

    val offlineDownloadManager: OfflineDownloadManager by lazy(LazyThreadSafetyMode.NONE) {
        OfflineDownloadManager(this)
    }

    @Volatile
    private var cachedImageLoader: ImageLoader? = null

    private val maintenanceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private val cleanupRunning = AtomicBoolean(false)

    fun clearRuntimeCaches() {
        runCatching { YouTubeWebPlayerPool.clearPool() }
        runCatching { AdWebViewWarmPool.clearPool() }
        runCatching { cachedImageLoader?.memoryCache?.clear() }
        cleanupTemporaryCachesAsync()
    }

    fun enforceRamBudgetIfNeeded() {
        runCatching {
            val runtime = Runtime.getRuntime()
            val javaUsed = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
            val nativeUsed = android.os.Debug.getNativeHeapAllocatedSize().coerceAtLeast(0L)
            val totalUsed = javaUsed + nativeUsed
            if (DevicePerformanceTier.shouldTrimForRamBudget(totalUsed)) {
                clearRuntimeCaches()
            }
        }
    }

    fun cleanupTemporaryCachesAsync() {
        if (!cleanupRunning.compareAndSet(false, true)) return
        maintenanceScope.launch {
            try {
                performTemporaryCacheCleanup()
            } finally {
                cleanupRunning.set(false)
            }
        }
    }

    private fun performTemporaryCacheCleanup() {
        runCatching {
            val nowMs = System.currentTimeMillis()
            val lowRam = DevicePerformanceTier.isLowRamDevice(this)
            val ultraLowRam = DevicePerformanceTier.isUltraLowRamDevice(this)
            val maxTempBytes = TempCacheCleanupPolicy.tempCacheMaxBytesForTier(lowRam, ultraLowRam)
            val targetDirs = listOf(
                File(cacheDir, "shorts_precache"),
                File(cacheDir, "coil_image_cache"),
                File(cacheDir, "temp_media"),
                File(cacheDir, "image_manager_disk_cache"),
            )
            val entries = ArrayList<TempCacheCleanupPolicy.TempCacheFileEntry>()
            for (dir in targetDirs) {
                if (!dir.exists() || !dir.isDirectory) continue
                dir.walkTopDown()
                    .filter { it.isFile }
                    .forEach { file ->
                        val nameLower = file.name.lowercase()
                        if ((nameLower.endsWith(".part") || nameLower.endsWith(".tmp")) &&
                            (nowMs - file.lastModified()) > TempCacheCleanupPolicy.ORPHAN_PART_TTL_MS
                        ) {
                            runCatching { file.delete() }
                        } else {
                            entries.add(
                                TempCacheCleanupPolicy.TempCacheFileEntry(
                                    path = file.absolutePath,
                                    sizeBytes = file.length(),
                                    lastModifiedMs = file.lastModified(),
                                )
                            )
                        }
                    }
            }
            val doomedPaths = TempCacheCleanupPolicy.selectPathsForCacheCleanup(
                entries = entries,
                nowMs = nowMs,
                maxAgeMs = TempCacheCleanupPolicy.DEFAULT_TEMP_CACHE_TTL_MS,
                maxTotalBytes = maxTempBytes,
            )
            doomedPaths.forEach { path ->
                runCatching { File(path).delete() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        installBackgroundCrashShield()
        configureFirestoreCache()
        DeviceIdProvider.warmCacheAsync(this)
        com.example.data.network.YouTubeMetadataFetcher.initPersistentCache(this)
        // Start background pre-loading & continuous rotation of configured ads immediately on IO
        AdPreloadManager.start(this)
        // Trigger lightweight non-blocking initialization; disk/network registration runs asynchronously on Dispatchers.IO.
        offlineDownloadManager
        // Periodic automatic temporary cache cleanup & 500 MB RAM budget guard
        maintenanceScope.launch {
            delay(4_500L)
            while (isActive) {
                enforceRamBudgetIfNeeded()
                cleanupTemporaryCachesAsync()
                delay(4L * 60L * 1000L)
            }
        }
    }

    private fun installBackgroundCrashShield() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val isMain = android.os.Looper.getMainLooper().thread === thread
            if (!isMain) {
                android.util.Log.e("StreamTubeCrashShield", "Caught background thread exception on ${thread.name}", throwable)
                if (throwable is OutOfMemoryError) {
                    clearRuntimeCaches()
                }
                return@setDefaultUncaughtExceptionHandler
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_UI_HIDDEN ||
            level == TRIM_MEMORY_RUNNING_LOW ||
            level == TRIM_MEMORY_RUNNING_CRITICAL
        ) {
            runCatching { YouTubeWebPlayerPool.clearPool() }
            runCatching { AdWebViewWarmPool.clearPool() }
            cleanupTemporaryCachesAsync()
        }
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_MODERATE ||
            level == TRIM_MEMORY_RUNNING_LOW ||
            level == TRIM_MEMORY_RUNNING_CRITICAL
        ) {
            runCatching { cachedImageLoader?.memoryCache?.clear() }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        clearRuntimeCaches()
    }

    private fun configureFirestoreCache() {
        runCatching {
            val databaseId = getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            val lowRam = DevicePerformanceTier.isLowRamDevice(this)
            val ultraLowRam = DevicePerformanceTier.isUltraLowRamDevice(this)
            val cacheBytes = DevicePerformanceTier.firestoreCacheBytesForTier(lowRam, ultraLowRam)
            db.firestoreSettings = firestoreSettings {
                setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder()
                        .setSizeBytes(cacheBytes)
                        .build()
                )
            }
        }
    }

    private fun resolveCoilMemoryPercent(): Double {
        val lowRam = DevicePerformanceTier.isLowRamDevice(this)
        val totalMem = DevicePerformanceTier.totalMemoryBytes(this)
        return DevicePerformanceTier.coilMemoryPercentForTier(lowRam, totalMem)
    }

    override fun newImageLoader(): ImageLoader {
        val lowRam = DevicePerformanceTier.isLowRamDevice(this)
        val ultraLowRam = DevicePerformanceTier.isUltraLowRamDevice(this)
        val loaderParallelism = DevicePerformanceTier.coilDispatcherParallelismForTier(lowRam, ultraLowRam)
        val loader = ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(resolveCoilMemoryPercent())
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizeBytes(DevicePerformanceTier.diskCacheBytesForTier(lowRam, ultraLowRam))
                    .build()
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED)
            .allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ultraLowRam)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(false)
            .respectCacheHeaders(false)
            .fetcherDispatcher(Dispatchers.IO.limitedParallelism(loaderParallelism))
            .dispatcher(Dispatchers.IO.limitedParallelism(loaderParallelism))
            .build()
        cachedImageLoader = loader
        return loader
    }
}

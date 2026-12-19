package com.example.data.offline

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import androidx.core.content.edit
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object DeviceIdProvider {
    private const val PREFS_NAME = "streamtube_device_identity"
    private const val KEY_DEVICE_HASH = "device_hash_v1"
    private const val KEY_VIEW_TIERS_PREFIX = "device_view_tier_"

    @Volatile
    private var cachedDeviceId: String? = null

    @Volatile
    private var tierCacheWarmed: Boolean = false

    private val tierCache = ConcurrentHashMap<String, String>()
    private val warmupExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "st-device-prefs-warm").apply { isDaemon = true }
    }

    fun warmCacheAsync(context: Context) {
        if (cachedDeviceId != null && tierCacheWarmed) return
        val appCtx = context.applicationContext
        warmupExecutor.execute {
            runCatching { warmCache(appCtx) }
        }
    }

    fun warmCache(context: Context) {
        val appCtx = context.applicationContext
        getDeviceId(appCtx)
        if (!tierCacheWarmed) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.all.forEach { (key, value) ->
                if (key.startsWith(KEY_VIEW_TIERS_PREFIX) && value is String) {
                    val videoId = key.removePrefix(KEY_VIEW_TIERS_PREFIX)
                    if (videoId.isNotBlank()) {
                        tierCache.putIfAbsent(videoId, value)
                    }
                }
            }
            tierCacheWarmed = true
        }
    }

    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        cachedDeviceId?.let { return it }
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_HASH, null)
        if (!existing.isNullOrBlank() && existing.matches(Regex("^dev_[a-f0-9]{24}$"))) {
            cachedDeviceId = existing
            return existing
        }

        val androidId = runCatching {
            Settings.Secure.getString(appCtx.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()

        val rawSeed = if (androidId.isNotBlank() && androidId != "9774d56d682e549c") {
            "st_android_$androidId"
        } else {
            "st_install_${UUID.randomUUID()}"
        }

        val hashed = sha256Hex(rawSeed).take(24)
        val finalId = "dev_$hashed"
        prefs.edit { putString(KEY_DEVICE_HASH, finalId) }
        cachedDeviceId = finalId
        return finalId
    }

    fun getLocalRecordedTier(context: Context, videoId: String): String? {
        if (videoId.isBlank()) return null
        tierCache[videoId]?.let { return it }
        if (tierCacheWarmed) return null
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString("$KEY_VIEW_TIERS_PREFIX$videoId", null)
        if (stored != null) {
            tierCache[videoId] = stored
        }
        return stored
    }

    fun saveLocalRecordedTier(context: Context, videoId: String, tier: String) {
        if (videoId.isBlank()) return
        tierCache[videoId] = tier
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString("$KEY_VIEW_TIERS_PREFIX$videoId", tier) }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

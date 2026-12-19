package com.example.data.offline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

object AvatarStorageHelper {
    private const val AVATARS_DIR = "avatars"
    private const val MAX_AVATAR_DIMENSION_PX = 512

    fun savePickedAvatarToInternalStorage(
        context: Context,
        sourceUri: Uri,
        ownerKey: String,
    ): String? {
        val safeOwner = ownerKey.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(64).ifBlank { "user" }
        val appCtx = context.applicationContext
        val resolver = appCtx.contentResolver

        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            val origW = boundsOpts.outWidth
            val origH = boundsOpts.outHeight
            if (origW <= 0 || origH <= 0) return@runCatching null

            var sampleSize = 1
            while ((origW / sampleSize) > MAX_AVATAR_DIMENSION_PX * 2 ||
                (origH / sampleSize) > MAX_AVATAR_DIMENSION_PX * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@runCatching null

            val maxSide = maxOf(decoded.width, decoded.height)
            val scaledBitmap = if (maxSide > MAX_AVATAR_DIMENSION_PX && maxSide > 0) {
                val scale = MAX_AVATAR_DIMENSION_PX.toFloat() / maxSide.toFloat()
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val dir = File(appCtx.filesDir, AVATARS_DIR).apply { if (!exists()) mkdirs() }
            dir.listFiles { file ->
                file.isFile && file.name.startsWith("${safeOwner}_")
            }?.forEach { old -> runCatching { old.delete() } }

            val outFile = File(dir, "${safeOwner}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                fos.flush()
            }
            scaledBitmap.recycle()

            if (outFile.exists() && outFile.length() > 0L) {
                "file://${outFile.absolutePath}"
            } else {
                null
            }
        }.getOrNull()
    }

    fun clearSavedAvatarFiles(context: Context, ownerKey: String) {
        val safeOwner = ownerKey.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(64).ifBlank { "user" }
        val dir = File(context.applicationContext.filesDir, AVATARS_DIR)
        if (!dir.exists()) return
        dir.listFiles { file ->
            file.isFile && file.name.startsWith("${safeOwner}_")
        }?.forEach { old -> runCatching { old.delete() } }
    }

    fun validateAndNormalizeProfileInput(
        name: String,
        handle: String,
        bio: String,
    ): Triple<String, String, String>? {
        val cleanName = name.trim().take(80)
        if (cleanName.isEmpty()) return null
        val sanitizedHandleBody = handle.trim()
            .removePrefix("@")
            .replace(Regex("\\s+"), "")
            .ifBlank { cleanName.replace(Regex("[^a-zA-Z0-9_]"), "") }
        val cleanHandle = ("@" + sanitizedHandleBody.ifBlank { "creator" }).take(40)
        if (cleanHandle.length < 2) return null
        val cleanBio = bio.trim().take(300)
        return Triple(cleanName, cleanHandle, cleanBio)
    }
}

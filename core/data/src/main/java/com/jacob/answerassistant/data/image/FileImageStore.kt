package com.jacob.answerassistant.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Stores screenshots as WebP files under `filesDir/history/<id>.webp`.
 * The long side is downscaled to [MAX_LONG_SIDE] px before compression.
 */
class FileImageStore(
    context: Context,
    private val removeHistory: (File) -> Boolean = File::deleteRecursively,
) : ImageStore {

    private val filesDir: File = context.filesDir

    /** The history directory path; reading it never creates the directory. */
    private val historyDirPath: File
        get() = File(filesDir, HISTORY_DIR)

    private val historyDir: File
        get() = historyDirPath.apply { mkdirs() }

    override suspend fun saveScreenshot(bitmap: Bitmap, id: String): String =
        withContext(Dispatchers.IO) {
            val file = File(historyDir, "$id.webp")
            val scaled = downscaleLongSide(bitmap, MAX_LONG_SIDE)
            try {
                FileOutputStream(file).use { output ->
                    @Suppress("DEPRECATION")
                    val compressed = scaled.compress(Bitmap.CompressFormat.WEBP, QUALITY, output)
                    check(compressed) { "Failed to encode screenshot" }
                }
            } finally {
                if (scaled !== bitmap) scaled.recycle()
            }
            file.absolutePath
        }

    override suspend fun load(path: String): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isBlank() || !File(path).isFile) {
            null
        } else {
            BitmapFactory.decodeFile(path)
        }
    }

    override suspend fun delete(path: String) {
        withContext(Dispatchers.IO) {
            if (path.isNotBlank()) {
                File(path).delete()
            }
        }
    }

    override suspend fun deleteAll() {
        withContext(Dispatchers.IO) {
            val dir = historyDirPath
            if (dir.exists() && !removeHistory(dir) && dir.exists()) {
                throw IOException("Could not remove all history screenshots")
            }
        }
    }

    override suspend fun totalBytes(): Long = withContext(Dispatchers.IO) {
        val dir = historyDirPath
        if (!dir.isDirectory) {
            0L
        } else {
            dir.walkTopDown()
                .filter { it.isFile }
                .sumOf { it.length() }
        }
    }

    private fun downscaleLongSide(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longSide = maxOf(bitmap.width, bitmap.height)
        if (longSide <= maxSide) return bitmap
        val scale = maxSide.toFloat() / longSide
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private companion object {
        const val HISTORY_DIR = "history"
        const val MAX_LONG_SIDE = 1600
        const val QUALITY = 85
    }
}

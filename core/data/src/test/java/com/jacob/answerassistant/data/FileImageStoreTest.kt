package com.jacob.answerassistant.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.image.FileImageStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileImageStoreTest {

    private lateinit var context: Context
    private lateinit var store: FileImageStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        store = FileImageStore(context)
    }

    private fun decodeSize(path: String): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        return options.outWidth to options.outHeight
    }

    @Test
    fun saveScreenshot_writesWebpUnderHistoryDirectory() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)

        val path = store.saveScreenshot(bitmap, "shot-small")

        val file = File(path)
        assertThat(file.isAbsolute).isTrue()
        assertThat(file.exists()).isTrue()
        assertThat(file.name).isEqualTo("shot-small.webp")
        assertThat(file.parentFile?.name).isEqualTo("history")
        assertThat(file.parentFile?.parentFile).isEqualTo(context.filesDir)
    }

    @Test
    fun saveScreenshot_downscalesLongSideTo1600() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(3200, 800, Bitmap.Config.ARGB_8888)

        val path = store.saveScreenshot(bitmap, "shot-wide")

        assertThat(decodeSize(path)).isEqualTo(1600 to 400)
    }

    @Test
    fun saveScreenshot_downscalesTallImagesOnLongSide() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(800, 4000, Bitmap.Config.ARGB_8888)

        val path = store.saveScreenshot(bitmap, "shot-tall")

        assertThat(decodeSize(path)).isEqualTo(320 to 1600)
    }

    @Test
    fun saveScreenshot_keepsSmallImagesUnscaled() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)

        val path = store.saveScreenshot(bitmap, "shot-kept")

        assertThat(decodeSize(path)).isEqualTo(800 to 600)
    }

    @Test
    fun load_decodesSavedBitmap() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) }
        val path = store.saveScreenshot(bitmap, "shot-load")

        val restored = store.load(path)

        assertThat(restored).isNotNull()
        assertThat(restored!!.width).isEqualTo(64)
        assertThat(restored.height).isEqualTo(48)
    }

    @Test
    fun load_returnsNullForMissingFile() = runBlocking<Unit> {
        assertThat(store.load(File(context.filesDir, "history/missing.webp").absolutePath)).isNull()
    }

    @Test
    fun delete_removesFile() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        val path = store.saveScreenshot(bitmap, "shot-rm")

        store.delete(path)

        assertThat(File(path).exists()).isFalse()
        assertThat(store.load(path)).isNull()
    }

    @Test
    fun totalBytes_isZeroWhenHistoryDirectoryIsMissing() = runBlocking<Unit> {
        File(context.filesDir, "history").deleteRecursively()

        assertThat(store.totalBytes()).isEqualTo(0L)
    }

    @Test
    fun totalBytes_sumsSavedScreenshots() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        val first = store.saveScreenshot(bitmap, "usage-a")
        val second = store.saveScreenshot(bitmap, "usage-b")
        val expected = File(first).length() + File(second).length()

        assertThat(expected).isGreaterThan(0L)
        assertThat(store.totalBytes()).isEqualTo(expected)
    }

    @Test
    fun deleteAll_reports_a_failed_removal_and_allows_retry() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        val path = store.saveScreenshot(bitmap, "retained")
        val failing = FileImageStore(context) { false }
        val result = runCatching { failing.deleteAll() }
        assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(File(path).exists()).isTrue()
        store.deleteAll()
        failing.deleteAll()
        assertThat(store.totalBytes()).isEqualTo(0L)
    }

    @Test
    fun deleteAll_clearsHistoryDirectory() = runBlocking<Unit> {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        val first = store.saveScreenshot(bitmap, "shot-a")
        val second = store.saveScreenshot(bitmap, "shot-b")

        store.deleteAll()

        assertThat(File(first).exists()).isFalse()
        assertThat(File(second).exists()).isFalse()
    }
}

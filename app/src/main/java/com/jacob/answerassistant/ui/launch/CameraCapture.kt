package com.jacob.answerassistant.ui.launch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.LifecycleCameraController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Read the full JPEG plane, never the preview viewport or the decorative guide. */
internal suspend fun LifecycleCameraController.capturePhoto(): Bitmap {
    val (jpeg, rotation) = suspendCancellableCoroutine<Pair<ByteArray, Int>> { result ->
        takePicture(Dispatchers.Default.asExecutor(), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    if (!result.isActive) return
                    val buffer = image.planes.first().buffer
                    result.resume(ByteArray(buffer.remaining()).also { buffer.get(it) } to image.imageInfo.rotationDegrees)
                } catch (failure: Exception) {
                    result.resumeWithException(failure)
                } catch (failure: OutOfMemoryError) {
                    result.resumeWithException(failure)
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                result.resumeWithException(exception)
            }
        })
    }
    return withContext(Dispatchers.Default) { decodeCameraJpeg(jpeg, rotation) }
}

/** CameraX reports sensor rotation separately. BitmapFactory ignores EXIF, avoiding double rotation. */
internal fun decodeCameraJpeg(bytes: ByteArray, rotation: Int): Bitmap {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    require(options.outWidth > 0 && options.outHeight > 0)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 4096) {
        options.inSampleSize *= 2
    }
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
    if (rotation == 0) return bitmap
    val transform = Matrix().apply { setRotate(rotation.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
}

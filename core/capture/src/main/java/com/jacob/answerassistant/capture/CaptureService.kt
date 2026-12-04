package com.jacob.answerassistant.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Foreground service that owns the [MediaProjection] for the lifetime of a capture session (R26,
 * R27). It is started with the result of [MediaProjectionManager.createScreenCaptureIntent], shows
 * an ongoing notification with a stop action, and releases the projection in [onDestroy].
 */
@AndroidEntryPoint
class CaptureService : Service() {

    @Inject
    lateinit var holder: CaptureSessionHolder

    @Inject
    lateinit var captureEngine: MediaProjectionScreenCaptureEngine

    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        // Android 14 requires the mediaProjection FGS to run before the projection is obtained.
        startForeground(NOTIFICATION_ID, buildNotification())

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_DATA)
        }
        if (resultCode != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(MediaProjectionManager::class.java)
        val newProjection = manager.getMediaProjection(resultCode, data)
        if (newProjection == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        // A second start replaces the previous session cleanly.
        releaseProjection()
        registerProjection(newProjection)
        return START_NOT_STICKY
    }

    private fun registerProjection(newProjection: MediaProjection) {
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                // The user revoked screen sharing: drop the session and leave the foreground.
                holder.clear()
                stopSelf()
            }
        }
        newProjection.registerCallback(callback, Handler(Looper.getMainLooper()))
        projection = newProjection
        projectionCallback = callback
        holder.start(newProjection)
    }

    override fun onDestroy() {
        releaseProjection()
        super.onDestroy()
    }

    /** Detaches and stops the current projection and clears the shared holder. */
    private fun releaseProjection() {
        // Unregister first so stop() does not re-enter the callback.
        projectionCallback?.let { callback ->
            projection?.let { runCatching { it.unregisterCallback(callback) } }
        }
        projectionCallback = null
        projection?.let { runCatching { captureEngine.release(it) } }
        projection?.let { runCatching { it.stop() } }
        projection = null
        holder.clear()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.capture_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.capture_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_capture)
            .setContentTitle(getString(R.string.capture_notification_title))
            .setContentText(getString(R.string.capture_notification_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    getString(R.string.capture_notification_stop),
                    stopIntent,
                ).build(),
            )
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.jacob.answerassistant.capture.action.STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA = "extra_data"

        private const val CHANNEL_ID = "capture"
        private const val NOTIFICATION_ID = 1001

        /**
         * Starts the foreground service with the screen-capture permission result.
         * Returns false when the platform rejects the start instead of throwing on the caller.
         */
        fun start(context: Context, resultCode: Int, data: Intent): Boolean {
            val intent = Intent(context, CaptureService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            return runCatching { context.startForegroundService(intent) }.isSuccess
        }

        /** Asks the running service to stop and release the projection. */
        fun stop(context: Context) {
            // stopService destroys the service, and onDestroy releases the projection.
            context.stopService(Intent(context, CaptureService::class.java))
        }
    }
}

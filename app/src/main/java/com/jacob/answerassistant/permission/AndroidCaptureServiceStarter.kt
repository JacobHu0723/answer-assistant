package com.jacob.answerassistant.permission

import android.content.Context
import android.content.Intent
import com.jacob.answerassistant.capture.CaptureService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** [CaptureServiceStarter] that delegates to the foreground [CaptureService]. */
class AndroidCaptureServiceStarter @Inject constructor(
    @ApplicationContext private val context: Context,
) : CaptureServiceStarter {

    override fun start(resultCode: Int, data: Intent): Boolean =
        CaptureService.start(context, resultCode, data)

    override fun stop() {
        CaptureService.stop(context)
    }
}

package com.jacob.answerassistant

import android.app.Application
import com.jacob.answerassistant.session.di.ApplicationScope
import com.jacob.answerassistant.update.UpdateController
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class AnswerApplication : Application() {

    @Inject
    lateinit var updateController: UpdateController

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // At most once per day: UpdateController applies the stored throttle.
        applicationScope.launch { updateController.checkOnStartup() }
    }
}

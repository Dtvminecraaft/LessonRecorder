package com.example.lessonrecorder

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.service.RecordingNotification
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.util.Perf
import com.example.lessonrecorder.util.RecoveryManager
import com.example.lessonrecorder.worker.CleanupWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class LessonRecorderApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var repo: SettingsRepository
    @Inject lateinit var dao: LessonDao
    @Inject lateinit var recovery: RecoveryManager

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        RecordingNotification.ensureChannels(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { repo.snapshot.collect { Perf.update(it) } }   // переключатель скорости — вживую
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val root = FileUtils.root(this@LessonRecorderApp)
            FileUtils.resetStuck(root, System.currentTimeMillis())
            recovery.recover()
            FileUtils.syncDb(this@LessonRecorderApp, dao)
            val delay = CleanupWorker.nextDelayMs(repo.current()[K.CLEANUP_SCHEDULE])
            val req = PeriodicWorkRequestBuilder<CleanupWorker>(CleanupWorker.PERIOD_HOURS, TimeUnit.HOURS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(this@LessonRecorderApp)
                .enqueueUniquePeriodicWork("cleanup", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

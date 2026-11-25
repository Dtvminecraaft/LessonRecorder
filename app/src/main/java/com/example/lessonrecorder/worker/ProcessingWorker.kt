package com.example.lessonrecorder.worker

import android.content.Context
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.os.SystemClock
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.model.StageStatus
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.di.PipelineStages
import com.example.lessonrecorder.di.ProcessingGate
import com.example.lessonrecorder.domain.pipeline.LessonContext
import com.example.lessonrecorder.domain.pipeline.ProcessingState
import com.example.lessonrecorder.domain.pipeline.StageResult
import com.example.lessonrecorder.service.RecordingNotification
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.ui.home.STAGE_FULL
import com.example.lessonrecorder.util.ThermalMonitor
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.*
import java.io.File

@HiltWorker
class ProcessingWorker @AssistedInject constructor(
    @Assisted app: Context,
    @Assisted params: WorkerParameters,
    private val repo: SettingsRepository,
    private val dao: LessonDao,
    private val stages: PipelineStages,
    private val gate: ProcessingGate,
    private val thermal: ThermalMonitor
) : CoroutineWorker(app, params) {

    private fun fg(text: String = applicationContext.getString(R.string.proc_notif)) = ForegroundInfo(RecordingNotification.ID_PROC,
        RecordingNotification.processing(applicationContext, text),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    override suspend fun getForegroundInfo() = fg()

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.failure()
        val dir = File(FileUtils.root(applicationContext), id)
        val meta = FileUtils.readMeta(dir) ?: return Result.failure()
        val cfg = repo.current()
        runCatching { setForeground(fg()) }
        val permits = MAX_PERMITS + 1 - cfg[K.CONCURRENCY]      // concurrency=1 -> эксклюзив
        runInterruptible(Dispatchers.IO) { gate.sem.acquire(permits) }
        // экран выключен — процессор не должен засыпать, пока идёт обработка
        val wake = applicationContext.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lessonrecorder:proc").apply { acquire(WAKE_MAX_MS) }
        try {
            val ctx = LessonContext(applicationContext, id, dir,
                meta.copy(processingStartedAt = System.currentTimeMillis(), error = "", warning = ""), FileUtils.models(applicationContext))
            save(ctx)
            for (st in stages.all) {
                if (StageStatus.of(ctx.meta.stages[st.name]) == StageStatus.DONE) continue   // идемпотентность
                thermal.awaitOk(cfg)
                setStage(ctx, st.name, StageStatus.RUNNING)
                val sname = st.name
                var lastNotif = 0L
                ctx.report = { f ->
                    ProcessingState.update(id, sname, f, ctx.meta.stages)
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastNotif > NOTIF_MS) {        // уведомление с процентом виден и при выключенном экране
                        lastNotif = now
                        val pc = ((ProcessingState.map.value[id]?.overall ?: 0f) * 100).toInt()
                        applicationContext.getSystemService(NotificationManager::class.java).notify(RecordingNotification.ID_PROC,
                            RecordingNotification.processing(applicationContext, applicationContext.getString(R.string.proc_notif_stage,
                                applicationContext.getString(STAGE_FULL.getValue(sname)), pc), pc))
                    }
                }
                ctx.cool = { thermal.awaitOk(cfg) }
                ProcessingState.update(id, sname, 0f, ctx.meta.stages)
                val pct = ((ProcessingState.map.value[id]?.overall ?: 0f) * 100).toInt()
                runCatching { setForeground(fg(applicationContext.getString(R.string.proc_notif_stage,
                    applicationContext.getString(STAGE_FULL.getValue(sname)), pct))) }
                val res = try { st.run(ctx, cfg) }
                catch (e: CancellationException) { setStage(ctx, st.name, StageStatus.PENDING); throw e }
                catch (e: Throwable) { StageResult.Failed(e.message ?: e.javaClass.simpleName) }
                when (res) {
                    is StageResult.Done -> setStage(ctx, st.name, StageStatus.DONE)
                    is StageResult.Skipped -> setStage(ctx, st.name, StageStatus.SKIPPED)
                    is StageResult.Failed -> {
                        ctx.meta = ctx.meta.copy(processingStartedAt = 0L, error = res.msg)
                        setStage(ctx, st.name, StageStatus.FAILED)
                        return Result.failure(workDataOf("error" to res.msg))
                    }
                }
            }
            ctx.meta = ctx.meta.copy(processingStartedAt = 0L)
            ctx.meta = FileUtils.refreshSizes(Lesson(id, dir, ctx.meta))
            save(ctx)
            return Result.success()
        } finally { ProcessingState.clear(id); if (wake.isHeld) wake.release(); gate.sem.release(permits) }
    }

    private suspend fun setStage(ctx: LessonContext, name: String, s: StageStatus) {
        ctx.meta = ctx.meta.copy(stages = ctx.meta.stages + (name to s.wire))
        withContext(NonCancellable) { save(ctx) }
    }

    private suspend fun save(ctx: LessonContext) = FileUtils.persist(dao, Lesson(ctx.id, ctx.dir, ctx.meta))

    companion object {
        const val KEY_ID = "id"
        const val TAG = "processing"
        const val MAX_PERMITS = 2
        private const val WAKE_MAX_MS = 8L * 60 * 60 * 1000
        private const val NOTIF_MS = 3_000L
        fun enqueue(wm: WorkManager, id: String) = wm.enqueueUniqueWork("process_$id", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ProcessingWorker>().setInputData(workDataOf(KEY_ID to id))
                .addTag(TAG).addTag("lesson:$id").build())
    }
}

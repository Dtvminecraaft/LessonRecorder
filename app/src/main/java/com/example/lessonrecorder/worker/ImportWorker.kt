package com.example.lessonrecorder.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.PowerManager
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.db.LessonEntity
import com.example.lessonrecorder.data.model.Meta
import com.example.lessonrecorder.data.model.Stats
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.service.RecordingNotification
import com.example.lessonrecorder.util.AudioDecoder
import com.example.lessonrecorder.util.FileUtils
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

/** Фоновая загрузка аудио: декодирование в raw.wav, создание урока и постановка в очередь обработки. */
@HiltWorker
class ImportWorker @AssistedInject constructor(
    @Assisted app: Context,
    @Assisted params: WorkerParameters,
    private val repo: SettingsRepository,
    private val dao: LessonDao,
    private val wm: WorkManager
) : CoroutineWorker(app, params) {

    private fun fg() = ForegroundInfo(RecordingNotification.ID_IMPORT,
        RecordingNotification.processing(applicationContext, applicationContext.getString(R.string.import_decoding)),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    override suspend fun getForegroundInfo() = fg()

    override suspend fun doWork(): Result {
        val uri = Uri.parse(inputData.getString(KEY_URI) ?: return Result.failure())
        val subject = inputData.getString(KEY_SUBJECT).orEmpty().ifBlank { applicationContext.getString(R.string.default_subject) }
        runCatching { setForeground(fg()) }
        val wake = applicationContext.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lessonrecorder:import").apply { acquire(WAKE_MAX_MS) }
        var dir: File? = null
        try {
            val now = System.currentTimeMillis()
            val d = FileUtils.newBase(applicationContext, subject, now, repo.current()[K.FILENAME_PATTERN]).also { it.mkdirs() }
            dir = d
            val raw = File(d, "raw.wav")
            var last = -1
            val sec = withContext(Dispatchers.IO) {
                AudioDecoder.decodeToWav(applicationContext, uri, raw, { p ->
                    val pc = (p * 100).toInt()
                    if (pc != last) { last = pc; setProgressAsync(workDataOf(KEY_PROGRESS to p)) }
                }, { isActive })
            }
            val meta = Meta(subject, now, sec, stats = Stats(rawSizeMb = FileUtils.sizeMb(raw)))
            FileUtils.writeMeta(d, meta)
            val id = FileUtils.idOf(FileUtils.root(applicationContext), d)
            dao.upsert(LessonEntity.of(id, meta))
            ProcessingWorker.enqueue(wm, id)
            return Result.success()
        } catch (e: CancellationException) {
            dir?.deleteRecursively(); throw e
        } catch (e: Throwable) {
            dir?.deleteRecursively()
            return Result.failure(workDataOf("error" to (e.message ?: e.javaClass.simpleName)))
        } finally { if (wake.isHeld) wake.release() }
    }

    companion object {
        const val TAG = "import"
        const val KEY_URI = "uri"
        const val KEY_SUBJECT = "subject"
        const val KEY_PROGRESS = "progress"
        private const val WAKE_MAX_MS = 2L * 60 * 60 * 1000
    }
}

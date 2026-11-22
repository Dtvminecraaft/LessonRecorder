package com.example.lessonrecorder.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.util.FileUtils
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import java.util.Calendar

@HiltWorker
class CleanupWorker @AssistedInject constructor(
    @Assisted private val app: Context,
    @Assisted params: WorkerParameters,
    private val repo: SettingsRepository,
    private val dao: LessonDao
) : CoroutineWorker(app, params) {

    override suspend fun doWork(): Result {
        val cfg = repo.current()
        val root = FileUtils.root(app)
        val now = System.currentTimeMillis()
        FileUtils.resetStuck(root, now)                       // «зависшие» -> failed, папку не трогаем
        var freed = 0L
        if (cfg[K.AUTO_CLEANUP]) freed += expire(cfg, root, now)
        if (FileUtils.freeMb(root) < cfg[K.LOW_SPACE_MB]) freed += lowSpace(cfg, root)
        FileUtils.syncDb(app, dao)
        val msg = "освобождено %.1f МБ".format(freed / 1048576f)
        Log.i(TAG, msg)
        runCatching { File(app.filesDir, "cleanup.log").appendText("$now $msg\n") }
        return Result.success()
    }

    private fun skip(cfg: SettingsSnapshot, l: Lesson) =
        (cfg[K.KEEP_BLOCKS] && l.meta.keep) || l.meta.stages.containsValue("running")

    private fun del(f: File?): Long {
        if (f == null || !f.exists()) return 0
        val s = f.length()
        return if (f.delete()) s else 0
    }

    private fun expire(cfg: SettingsSnapshot, root: File, now: Long): Long {
        var freed = 0L
        for (l in FileUtils.scan(root)) {
            if (skip(cfg, l)) continue
            val age = now - l.meta.createdAt
            if (age > cfg[K.TEXT_DAYS] * DAY_MS) {            // тексты — только по textRetentionDays
                freed += l.dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                l.dir.deleteRecursively(); continue
            }
            if (age > cfg[K.RAW_HOURS] * HOUR_MS) freed += del(l.raw)                          // сначала raw
            if (age > cfg[K.DENOISED_HOURS] * HOUR_MS) freed += del(FileUtils.denoisedOf(l.dir)) // потом denoised
            FileUtils.refreshSizes(l)
        }
        return freed
    }

    /** Нехватка места: raw самых старых, затем denoised. Тексты не трогаем. */
    private fun lowSpace(cfg: SettingsSnapshot, root: File): Long {
        var freed = 0L
        val cand = FileUtils.scan(root).filter { !skip(cfg, it) }.sortedBy { it.meta.createdAt }
        fun low() = FileUtils.freeMb(root) < cfg[K.LOW_SPACE_MB]
        for (l in cand) { if (!low()) break; freed += del(l.raw); FileUtils.refreshSizes(l) }
        for (l in cand) { if (!low()) break; freed += del(FileUtils.denoisedOf(l.dir)); FileUtils.refreshSizes(l) }
        return freed
    }

    companion object {
        const val TAG = "Cleanup"
        const val PERIOD_HOURS = 6L
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 24 * HOUR_MS

        /** Задержка до ближайшего времени из cleanupSchedule ("03:00,15:00"). */
        fun nextDelayMs(schedule: String): Long {
            val c = Calendar.getInstance()
            val nowMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
            val times = schedule.split(',').mapNotNull {
                runCatching { val (h, m) = it.trim().split(':').map(String::toInt); h * 60 + m }.getOrNull()
            }.sorted()
            if (times.isEmpty()) return 0
            val next = times.firstOrNull { it > nowMin } ?: (times.first() + 24 * 60)
            return (next - nowMin) * 60_000L
        }
    }
}

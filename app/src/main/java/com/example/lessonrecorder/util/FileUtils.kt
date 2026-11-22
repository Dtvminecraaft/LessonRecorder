package com.example.lessonrecorder.util

import android.content.Context
import android.os.StatFs
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.db.LessonEntity
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.model.Meta
import com.example.lessonrecorder.data.model.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileUtils {
    const val STUCK_MS = 6L * 60 * 60 * 1000
    private const val MB = 1048576L

    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun root(ctx: Context) = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "lessons").apply { mkdirs() }
    fun models(ctx: Context) = File(ctx.filesDir, "models").apply { mkdirs() }
    fun idOf(root: File, dir: File) = dir.relativeTo(root).path.replace('\\', '/')
    fun denoisedOf(dir: File): File? = dir.listFiles()?.firstOrNull { it.name.startsWith("denoised.") }
    fun freeMb(f: File) = StatFs(f.path).availableBytes / MB
    fun sizeMb(f: File?) = (f?.takeIf { it.exists() }?.length() ?: 0L).toFloat() / MB
    fun sanitize(s: String) = s.replace(Regex("[/\\\\:*?\"<>|]"), "").trim().ifEmpty { "Урок" }

    fun readMeta(dir: File): Meta? = runCatching {
        json.decodeFromString(Meta.serializer(), File(dir, "meta.json").readText())
    }.getOrNull()

    fun writeMeta(dir: File, m: Meta) {
        val tmp = File(dir, "meta.json.tmp")
        tmp.writeText(json.encodeToString(m))
        tmp.renameTo(File(dir, "meta.json"))
    }

    suspend fun persist(dao: LessonDao, l: Lesson) = withContext(Dispatchers.IO) {
        writeMeta(l.dir, l.meta); dao.upsert(LessonEntity.of(l.id, l.meta))
    }

    fun scan(root: File): List<Lesson> =
        root.walkTopDown().filter { it.isFile && it.name == "meta.json" }.mapNotNull { f ->
            val d = f.parentFile ?: return@mapNotNull null
            readMeta(d)?.let { Lesson(idOf(root, d), d, it) }
        }.toList()

    /** Пересчитывает размеры в stats по факту наличия файлов и пишет meta.json. */
    fun refreshSizes(l: Lesson): Meta {
        val m = l.meta.copy(stats = l.meta.stats.copy(rawSizeMb = sizeMb(l.raw), denoisedSizeMb = sizeMb(denoisedOf(l.dir))))
        writeMeta(l.dir, m)
        return m
    }

    /** База пути без расширения по filenamePattern; {subject} подставляется отдельно (буквы — спецсимволы SimpleDateFormat). */
    fun newBase(ctx: Context, subject: String, now: Long, pattern: String): File {
        val name = pattern.split("{subject}").joinToString(sanitize(subject)) {
            if (it.isEmpty()) "" else SimpleDateFormat(it, Locale.getDefault()).format(Date(now))
        }
        val root = root(ctx)
        var base = File(root, name); var i = 2
        while (base.exists() || File(base.path + ".wav").exists() || File(base.path + WavUtils.REC_SUFFIX).exists())
            base = File(root, "${name}_${i++}")
        base.parentFile?.mkdirs()
        return base
    }

    /** <name>.wav -> <name>/raw.wav + meta.json. */
    fun adopt(root: File, wav: File, subject: String, createdAt: Long, durationSec: Int): Lesson {
        val dir = File(wav.parentFile, wav.nameWithoutExtension).apply { mkdirs() }
        val raw = File(dir, "raw.wav")
        wav.renameTo(raw)
        val meta = Meta(subject, createdAt, durationSec, stats = Stats(rawSizeMb = sizeMb(raw)))
        writeMeta(dir, meta)
        return Lesson(idOf(root, dir), dir, meta)
    }

    suspend fun syncDb(ctx: Context, dao: LessonDao) = withContext(Dispatchers.IO) {
        val found = scan(root(ctx))
        found.forEach { dao.upsert(LessonEntity.of(it.id, it.meta)) }
        val ids = found.map { it.id }.toSet()
        dao.all().filter { it.id !in ids }.forEach { dao.delete(it.id) }
    }

    /** running + processing_started_at старше 6 ч -> failed. Папка остаётся. */
    fun resetStuck(root: File, now: Long): Int {
        var n = 0
        scan(root).forEach { l ->
            val m = l.meta
            if (m.stages.containsValue("running") && m.processingStartedAt > 0 && now - m.processingStartedAt > STUCK_MS) {
                writeMeta(l.dir, m.copy(processingStartedAt = 0L,
                    stages = m.stages.mapValues { if (it.value == "running") "failed" else it.value }))
                n++
            }
        }
        return n
    }

    fun deleteAll(ctx: Context) {
        root(ctx).deleteRecursively(); root(ctx)
        ctx.cacheDir.deleteRecursively()
    }
}

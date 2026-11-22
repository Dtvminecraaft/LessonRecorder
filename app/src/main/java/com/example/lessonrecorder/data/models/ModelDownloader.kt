package com.example.lessonrecorder.data.models

import android.content.Context
import com.example.lessonrecorder.util.FileUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Загрузка моделей по кнопке: докачка (Range), распаковка tar.bz2, проверка. Единственное место с сетью в приложении. */
@Singleton
class ModelDownloader @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val dir get() = FileUtils.models(ctx)

    val state = MutableStateFlow(ModelCatalog.ALL.associate { it.id to DlState(if (installed(it)) DlStatus.DONE else DlStatus.IDLE) })

    fun installed(s: ModelSpec): Boolean {
        val t = File(dir, s.target)
        return if (s.archive) File(t, "tokens.txt").exists() && t.listFiles()?.any { it.extension == "onnx" } == true
        else t.length() > 0
    }

    private fun set(id: String, st: DlState) = state.update { it + (id to st) }

    fun start(s: ModelSpec) {
        if (jobs[s.id]?.isActive == true) return
        jobs[s.id] = scope.launch {
            try {
                download(s)
                if (s.archive) extract(s)
                set(s.id, DlState(DlStatus.DONE, 1f))
            } catch (e: CancellationException) { set(s.id, DlState()); throw e }
            catch (e: Throwable) { set(s.id, DlState(DlStatus.ERROR, 0f, e.message ?: e.javaClass.simpleName)) }
        }
    }

    /** Отмена оставляет .part: следующая загрузка продолжится с того же места. */
    fun cancel(id: String) { jobs[id]?.cancel() }

    fun delete(s: ModelSpec) {
        cancel(s.id)
        File(dir, s.target).deleteRecursively()
        File(dir, s.id + ".part").delete(); File(dir, s.id + ".tar.bz2").delete()
        set(s.id, DlState())
    }

    private suspend fun download(s: ModelSpec) {
        val part = File(dir, s.id + ".part")
        val done = if (s.archive) File(dir, s.id + ".tar.bz2") else File(dir, s.target)
        var have = part.length()
        val c = URL(s.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
        try {
            c.connect()
            val code = c.responseCode
            if (code == 416) { part.delete(); throw IOException("Файл на сервере изменился, повторите загрузку") }
            if (code != 200 && code != 206) throw IOException("HTTP $code")
            val append = code == 206
            if (!append) have = 0
            val len = c.contentLengthLong
            val total = if (len > 0) have + len else -1L
            if (total > 0) {
                val need = (if (s.archive) total * 5 / 2 else total) / 1048576
                if (FileUtils.freeMb(dir) < need) throw IOException("Недостаточно места: нужно ≈ $need МБ")
            }
            c.inputStream.use { inp ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(64 * 1024); var got = have; var last = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = inp.read(buf); if (n < 0) break
                        out.write(buf, 0, n); got += n
                        val now = System.nanoTime()
                        if (now - last > 300_000_000L) {
                            last = now
                            set(s.id, DlState(DlStatus.DOWNLOADING, if (total > 0) got.toFloat() / total else 0f))
                        }
                    }
                }
            }
            if (total > 0 && part.length() != total) throw IOException("Файл скачан не полностью")
        } finally { c.disconnect() }
        done.delete()
        if (!part.renameTo(done)) throw IOException("Не удалось сохранить файл")
    }

    private suspend fun extract(s: ModelSpec) {
        set(s.id, DlState(DlStatus.EXTRACTING, 1f))
        val arc = File(dir, s.id + ".tar.bz2")
        val tmp = File(dir, ".tmp_" + s.id).apply { deleteRecursively(); mkdirs() }
        val base = tmp.canonicalPath + File.separator
        TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(FileInputStream(arc), 1 shl 16))).use { tar ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val e = tar.nextEntry ?: break
                val rel = e.name.substringAfter('/', "")          // отбрасываем верхнюю папку архива
                if (rel.isEmpty()) continue
                val out = File(tmp, rel)
                if (!out.canonicalPath.startsWith(base)) continue // защита от выхода за пределы папки
                if (e.isDirectory) out.mkdirs()
                else if (e.isFile) { out.parentFile?.mkdirs(); FileOutputStream(out).use { tar.copyTo(it) } }
            }
        }
        val target = File(dir, s.target)
        target.deleteRecursively()
        if (!tmp.renameTo(target)) throw IOException("Не удалось сохранить модель")
        arc.delete()
        if (!installed(s)) throw IOException("В архиве нет tokens.txt или .onnx")
    }
}

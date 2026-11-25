package com.example.lessonrecorder.ui.detail

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.model.StageStatus
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.worker.ProcessingWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.BufferedOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject

@HiltViewModel
class LessonDetailViewModel @Inject constructor(
    handle: SavedStateHandle, @ApplicationContext private val ctx: Context, private val dao: LessonDao, private val wm: WorkManager
) : ViewModel() {
    data class Texts(val transcript: List<String> = emptyList(), val analysis: String = "", val summary: String = "")

    private val id: String = checkNotNull(handle["id"])
    private val root = FileUtils.root(ctx)
    val lesson: StateFlow<Lesson?> = dao.observe(id).map { it?.toLesson(root) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val texts = MutableStateFlow(Texts())
    val audio = MutableStateFlow<List<File>>(emptyList())
    val playing = MutableStateFlow<File?>(null)
    val pos = MutableStateFlow(0)
    val dur = MutableStateFlow(1)
    val exportMsg = MutableStateFlow<String?>(null)
    private var mp: MediaPlayer? = null

    init {
        viewModelScope.launch {
            lesson.filterNotNull().collect { l ->
                withContext(Dispatchers.IO) {
                    fun rd(n: String) = File(l.dir, n).takeIf { it.exists() }?.readText().orEmpty()
                    texts.value = Texts(rd("transcript.txt").lines().filter { it.isNotBlank() }, rd("analysis.txt"), rd("summary.txt"))
                    audio.value = listOfNotNull(l.raw.takeIf { it.exists() }, FileUtils.denoisedOf(l.dir))
                }
            }
        }
        viewModelScope.launch { while (isActive) { if (playing.value != null) pos.value = mp?.currentPosition ?: 0; delay(POLL_MS) } }
    }

    fun toggle(f: File) {
        if (playing.value == f) { mp?.pause(); playing.value = null; return }
        mp?.release()
        mp = MediaPlayer().apply {
            setDataSource(f.path); prepare(); start()
            setOnCompletionListener { playing.value = null }
        }
        dur.value = (mp?.duration ?: 1).coerceAtLeast(1)
        playing.value = f
    }

    fun seek(ms: Int) { mp?.seekTo(ms); pos.value = ms }

    fun suggestedName(): String {
        val l = lesson.value ?: return "lesson.zip"
        return FileUtils.sanitize(l.meta.subject) + "_" +
            SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.getDefault()).format(Date(l.meta.createdAt)) + ".zip"
    }

    /** Пересчитать только «Кратко»: остальные этапы остаются готовыми и пропускаются. */
    fun resummarize() {
        viewModelScope.launch {
            val l = lesson.value ?: return@launch
            val stages = l.meta.stages + ("summarize" to StageStatus.PENDING.wire)
            FileUtils.persist(dao, l.copy(meta = l.meta.copy(stages = stages, error = "", warning = "")))
            ProcessingWorker.enqueue(wm, l.id)
        }
    }

    fun clearExportMsg() { exportMsg.value = null }

    /** Архив: lesson.txt (кратко + разбор + полный текст) и все файлы урока; аудио — по выбору. */
    fun export(uri: Uri, includeAudio: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val l = lesson.value ?: return@launch
            exportMsg.value = runCatching {
                val folder = suggestedName().removeSuffix(".zip")
                val os = ctx.contentResolver.openOutputStream(uri) ?: error("Не удалось открыть файл для записи")
                ZipOutputStream(BufferedOutputStream(os)).use { zos ->
                    zos.setLevel(Deflater.BEST_SPEED)
                    zos.putNextEntry(ZipEntry("$folder/lesson.txt"))
                    zos.write(report(l).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    l.dir.listFiles()
                        ?.filter { it.isFile && !it.name.endsWith(".tmp") && (includeAudio || !isAudio(it)) }
                        ?.sortedBy { it.name }
                        ?.forEach { f ->
                            zos.putNextEntry(ZipEntry("$folder/${f.name}"))
                            f.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                }
                ctx.getString(R.string.export_done)
            }.getOrElse { ctx.getString(R.string.export_error, it.message ?: it.javaClass.simpleName) }
        }
    }

    private fun isAudio(f: File) = f.name == "raw.wav" || f.name.startsWith("denoised.")

    private fun report(l: Lesson): String {
        fun rd(n: String) = File(l.dir, n).takeIf { it.exists() }?.readText().orEmpty().trim()
        val date = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(l.meta.createdAt))
        return buildString {
            append(l.meta.subject).append('\n')
            append(date).append(" · ").append(l.meta.durationSec / 60).append(" мин\n\n")
            // summary.txt и analysis.txt уже содержат свои заголовки
            rd("summary.txt").takeIf { it.isNotEmpty() }?.let { append(it).append("\n\n") }
            rd("analysis.txt").takeIf { it.isNotEmpty() }?.let { append(it).append("\n\n") }
            rd("transcript.txt").takeIf { it.isNotEmpty() }
                ?.let { append("=== ").append(ctx.getString(R.string.tab_transcript)).append(" ===\n").append(it).append("\n") }
        }
    }

    override fun onCleared() { mp?.release(); super.onCleared() }

    private companion object { const val POLL_MS = 500L }
}

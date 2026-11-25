package com.example.lessonrecorder.domain.pipeline

import android.content.Context
import com.example.lessonrecorder.data.model.Meta
import com.example.lessonrecorder.util.FileUtils
import java.io.File

class LessonContext(val app: Context, val id: String, val dir: File, var meta: Meta, val models: File) {
    /** Прогресс текущего этапа 0..1; подставляется воркером. */
    var report: (Float) -> Unit = {}
    /** Пауза при нагреве/низком заряде; вызывается между кусками тяжёлой работы. */
    var cool: suspend () -> Unit = {}
    val raw = File(dir, "raw.wav")
    val segments = File(dir, "segments.tsv")      // start\tend (мс) — выход VAD
    val sttRaw = File(dir, "stt_raw.tsv")         // start\tend\ttext — выход STT
    val transcript = File(dir, "transcript.txt")
    val analysis = File(dir, "analysis.txt")
    val summary = File(dir, "summary.txt")

    fun addWarning(msg: String) { meta = meta.copy(warning = listOf(meta.warning, msg).filter { it.isNotBlank() }.joinToString("; ")) }

    fun denoised(): File? = FileUtils.denoisedOf(dir)

    /** Вход для VAD/STT. TODO(этап B): декодировать flac/opus (сейчас читаем только wav). */
    fun audio(): File? = (denoised()?.takeIf { it.extension == "wav" } ?: raw).takeIf { it.exists() }
}

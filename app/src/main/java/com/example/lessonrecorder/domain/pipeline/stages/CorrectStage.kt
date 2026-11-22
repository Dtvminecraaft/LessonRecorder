package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface TextCorrector { fun correct(text: String, cfg: SettingsSnapshot): String }

// TODO("этап B: заменить на реальный sherpa-onnx/onnxruntime") — ruT5-ASR-large (encoder/decoder) + SentencePiece (tasks-text или onnxruntime+sentencepiece)
class StubCorrector @Inject constructor() : TextCorrector {
    override fun correct(text: String, cfg: SettingsSnapshot): String {
        var t = text.trim()
        if (cfg[K.RESTORE_CAPS] && t.isNotEmpty()) t = t.replaceFirstChar { it.uppercase() }
        if (cfg[K.RESTORE_PUNCT] && t.isNotEmpty() && t.last() !in ".!?…") t += "."
        return t
    }
}

fun fmtTs(ms: Long) = "%02d:%02d".format(ms / 60000, ms / 1000 % 60)

class CorrectStage @Inject constructor(private val corrector: TextCorrector) : PipelineStage {
    override val name = "correct"

    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        if (!ctx.sttRaw.exists()) return@withContext StageResult.Failed("нет stt_raw.tsv")
        class Seg(val s: Long, var e: Long, var t: String)
        val merged = mutableListOf<Seg>()
        for (l in ctx.sttRaw.readLines().filter { it.isNotBlank() }) {
            val (s, e, t) = l.split('\t', limit = 3)
            val prev = merged.lastOrNull()
            // короткие сегменты склеиваем с предыдущим
            if (prev != null && e.toLong() - s.toLong() < cfg[K.MERGE_SHORT_MS]) { prev.e = e.toLong(); prev.t += " $t" }
            else merged += Seg(s.toLong(), e.toLong(), t)
        }
        val fix = cfg[K.POST_ENABLED]
        ctx.transcript.writeText(merged.joinToString("\n") {
            "[${fmtTs(it.s)}] ${if (fix) corrector.correct(it.t, cfg) else it.t}"
        })
        StageResult.Done
    }
}

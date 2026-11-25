package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

// TODO("этап B: заменить на реальный анализ (LLM)") — stub: частотные длинные слова и паузы между сегментами
class AnalyzeStage @Inject constructor() : PipelineStage {
    override val name = "analyze"

    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        if (!cfg[K.ANALYSIS_ENABLED]) return@withContext StageResult.Skipped("off")
        if (!ctx.transcript.exists()) return@withContext StageResult.Failed("нет transcript.txt")
        val sb = StringBuilder()
        if (cfg[K.DETECT_TERMS]) {
            // группируем формы одного слова по основе (функция/функции/функцию), показываем самую частую форму
            val words = Regex("[\\p{L}-]{$TERM_MIN_LEN,}").findAll(ctx.transcript.readText().lowercase())
                .map { it.value }.filter { it !in RU_STOP && it.take(STEM) !in RU_STOP_STEMS }.toList()
            val terms = words.groupBy { it.take(STEM) }
                .map { (_, g) -> g.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key to g.size }
                .filter { it.second >= TERM_MIN_COUNT }.sortedByDescending { it.second }.take(TERMS_TOP)
            sb.append(ctx.app.getString(R.string.an_terms)).append(":\n")
            sb.append(if (terms.isEmpty()) "—\n" else terms.joinToString("") { "- ${it.first} ×${it.second}\n" }).append('\n')
        }
        if (cfg[K.DETECT_GAPS] && ctx.segments.exists()) {
            val seg = ctx.segments.readLines().filter { it.isNotBlank() }.map { l -> l.split('\t').map { it.toLong() } }
            var prevEnd = 0L
            val gaps = mutableListOf<String>()
            for ((s, e) in seg) { if (s - prevEnd > GAP_MS) gaps += "- ${fmtTs(prevEnd)}–${fmtTs(s)}"; prevEnd = e }
            sb.append(ctx.app.getString(R.string.an_gaps)).append(":\n").append(if (gaps.isEmpty()) "—" else gaps.joinToString("\n"))
        }
        ctx.analysis.writeText(sb.toString())
        StageResult.Done
    }

    private companion object { const val TERM_MIN_LEN = 6; const val STEM = 5; const val TERM_MIN_COUNT = 3; const val TERMS_TOP = 10; const val GAP_MS = 60_000L }
}

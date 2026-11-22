package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.math.sqrt

interface Summarizer { fun summarize(text: String, cfg: SettingsSnapshot, tldrTitle: String, pointsTitle: String): String }

/** Экстрактивное сокращение: берёт самые «весомые» предложения (по частоте слов) и оставляет их в исходном порядке. */
class ExtractiveSummarizer @Inject constructor() : Summarizer {
    override fun summarize(text: String, cfg: SettingsSnapshot, tldrTitle: String, pointsTitle: String): String {
        val sentences = text.split(Regex("(?<=[.!?…])\\s+|\\n+")).map { it.trim() }.filter { it.length >= MIN_LEN }
        if (sentences.isEmpty()) return ""
        val stems = sentences.map { s -> WORD.findAll(s.lowercase()).map { it.value }.filter { it !in STOP }.map { it.take(STEM) }.toList() }
        val freq = HashMap<String, Int>()
        stems.forEach { l -> l.forEach { freq.merge(it, 1, Int::plus) } }
        val top = (freq.values.maxOrNull() ?: 1).toDouble()
        val score = stems.map { l -> if (l.isEmpty()) 0.0 else l.sumOf { freq.getValue(it) / top } / sqrt(l.size.toDouble()) }
        fun pick(n: Int) = score.indices.sortedByDescending { score[it] }.take(n).sorted()

        val mode = cfg[K.SUMMARY_MODE]
        val parts = mutableListOf<String>()
        if (mode != "keypoints") {
            val n = (sentences.size * SHARE).roundToInt().coerceIn(MIN_SHORT, MAX_SHORT).coerceAtMost(sentences.size)
            parts += "$tldrTitle:\n" + pick(n).joinToString(" ") { sentences[it] }
        }
        if (mode != "tldr") parts += "$pointsTitle:\n" +
            pick(cfg[K.SUMMARY_POINTS].coerceAtMost(sentences.size)).joinToString("\n") { "• ${sentences[it]}" }
        return parts.joinToString("\n\n")
    }

    private companion object {
        const val MIN_LEN = 15; const val STEM = 5; const val SHARE = 0.25; const val MIN_SHORT = 3; const val MAX_SHORT = 12
        val WORD = Regex("\\p{L}{4,}")
        val STOP = setOf("этот", "этого", "этом", "этой", "эти", "который", "которые", "которая", "которое", "которых", "когда", "потому",
            "чтобы", "также", "очень", "можно", "нужно", "есть", "было", "будет", "если", "тоже", "только", "здесь", "тогда", "вообще",
            "просто", "значит", "короче", "типа", "если", "того", "тому", "кроме", "через", "после", "перед", "между", "всего", "тоже")
    }
}

class SummarizeStage @Inject constructor(private val s: Summarizer) : PipelineStage {
    override val name = "summarize"

    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        if (cfg[K.SUMMARY_ENGINE] == "none") return@withContext StageResult.Skipped("off")
        if (!ctx.transcript.exists()) return@withContext StageResult.Failed("нет transcript.txt")
        val text = ctx.transcript.readLines().joinToString("\n") { it.replace(Regex("^\\[\\d+:\\d{2}]\\s*"), "") }
        ctx.summary.writeText(s.summarize(text, cfg, ctx.app.getString(R.string.sum_tldr), ctx.app.getString(R.string.sum_points)))
        StageResult.Done
    }
}

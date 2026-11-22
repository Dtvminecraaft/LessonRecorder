package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface Summarizer { fun summarize(text: String, cfg: SettingsSnapshot, tldrTitle: String, pointsTitle: String): String }

// TODO("этап B: заменить на реальный MediaPipe tasks-text / Gemma Nano по cfg[SUMMARY_ENGINE]")
class StubSummarizer @Inject constructor() : Summarizer {
    override fun summarize(text: String, cfg: SettingsSnapshot, tldrTitle: String, pointsTitle: String): String {
        val sentences = text.split(Regex("(?<=[.!?…])\\s+")).map { it.trim() }.filter { it.length > MIN_LEN }
        val mode = cfg[K.SUMMARY_MODE]
        val parts = mutableListOf<String>()
        if (mode != "keypoints") parts += "$tldrTitle:\n" + sentences.take(TLDR_SENTENCES).joinToString(" ")
        if (mode != "tldr") parts += "$pointsTitle:\n" +
            sentences.sortedByDescending { it.length }.take(cfg[K.SUMMARY_POINTS]).joinToString("\n") { "• $it" }
        return parts.joinToString("\n\n")
    }
    private companion object { const val MIN_LEN = 20; const val TLDR_SENTENCES = 2 }
}

class SummarizeStage @Inject constructor(private val s: Summarizer) : PipelineStage {
    override val name = "summarize"

    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        if (cfg[K.SUMMARY_ENGINE] == "none") return@withContext StageResult.Skipped("off")
        if (!ctx.transcript.exists()) return@withContext StageResult.Failed("нет transcript.txt")
        val text = ctx.transcript.readLines().joinToString(" ") { it.replace(Regex("^\\[\\d+:\\d{2}]\\s*"), "") }
        ctx.summary.writeText(s.summarize(text, cfg, ctx.app.getString(R.string.sum_tldr), ctx.app.getString(R.string.sum_points)))
        StageResult.Done
    }
}

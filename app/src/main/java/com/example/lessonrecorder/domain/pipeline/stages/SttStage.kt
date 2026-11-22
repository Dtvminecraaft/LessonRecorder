package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import com.example.lessonrecorder.util.WavUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class AsrResult(val text: String, val confidence: Float)

interface AsrEngine {
    fun transcribe(samples: FloatArray, sampleRate: Int, cfg: SettingsSnapshot, streaming: Boolean): AsrResult
    fun close() {}
}

class SttStage @Inject constructor(private val factory: AsrFactory) : PipelineStage {
    override val name = "stt"

    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        val file = ctx.audio() ?: return@withContext StageResult.Failed("нет аудио")
        if (!ctx.segments.exists()) return@withContext StageResult.Failed("нет segments.tsv")
        val sr = WavUtils.readInfo(file)?.sampleRate ?: return@withContext StageResult.Failed("битый WAV")
        val engine = factory.create(ctx, cfg)
        try {
            val out = StringBuilder(); var words = 0
            val lines = ctx.segments.readLines().filter { it.isNotBlank() }
            for ((i, line) in lines.withIndex()) {
                ensureActive(); ctx.report(i.toFloat() / lines.size)
                val (s, e) = line.split('\t').map { it.toLong() }
                val samples = WavUtils.readSamples(file, s, e)
                var r = engine.transcribe(samples, sr, cfg, false)
                if (cfg[K.STT_STREAMING] && r.confidence < cfg[K.STT_LOW_CONF]) {
                    val r2 = engine.transcribe(samples, sr, cfg, true)
                    if (r2.confidence > r.confidence) r = r2
                }
                val t = r.text.replace('\n', ' ').replace('\t', ' ').trim()
                if (t.isEmpty()) continue
                words += t.split(Regex("\\s+")).size
                out.append(s).append('\t').append(e).append('\t').append(t).append('\n')
            }
            ctx.sttRaw.writeText(out.toString())
            ctx.meta = ctx.meta.copy(stats = ctx.meta.stats.copy(words = words))
            StageResult.Done
        } finally { engine.close() }
    }
}

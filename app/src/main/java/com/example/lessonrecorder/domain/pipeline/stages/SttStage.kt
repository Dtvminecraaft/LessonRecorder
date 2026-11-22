package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.model.Stats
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
}

// TODO("этап B: заменить на реальный sherpa-onnx/onnxruntime") — OfflineRecognizer (GigaAM RNNT), OfflineStream; TODO("уточнить сигнатуру")
class StubAsr @Inject constructor() : AsrEngine {
    override fun transcribe(samples: FloatArray, sampleRate: Int, cfg: SettingsSnapshot, streaming: Boolean) =
        AsrResult("речь %.1f с".format(samples.size.toFloat() / sampleRate), 1f)
}

class SttStage @Inject constructor(private val asr: AsrEngine) : PipelineStage {
    override val name = "stt"

    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        val file = ctx.audio() ?: return@withContext StageResult.Failed("нет аудио")
        if (!ctx.segments.exists()) return@withContext StageResult.Failed("нет segments.tsv")
        val sr = WavUtils.readInfo(file)?.sampleRate ?: return@withContext StageResult.Failed("битый WAV")
        val out = StringBuilder(); var words = 0
        val lines = ctx.segments.readLines().filter { it.isNotBlank() }
        for ((i, line) in lines.withIndex()) {
            ensureActive(); ctx.report(i.toFloat() / lines.size)
            val (s, e) = line.split('\t').map { it.toLong() }
            val samples = WavUtils.readSamples(file, s, e)
            var r = asr.transcribe(samples, sr, cfg, false)
            if (cfg[K.STT_STREAMING] && r.confidence < cfg[K.STT_LOW_CONF]) {
                val r2 = asr.transcribe(samples, sr, cfg, true)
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
    }
}

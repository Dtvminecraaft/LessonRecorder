package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import com.example.lessonrecorder.util.WavUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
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
            // Контрольная точка: каждый распознанный кусок сразу пишется в stt_raw.part.
            // Если систему убьёт процесс, обработка продолжится с того же места (VadStage стирает .part при пересчёте).
            val part = File(ctx.dir, "stt_raw.part")
            val done = HashMap<Long, String>()
            if (part.exists()) part.readLines().forEach { l ->
                val p = l.split('\t', limit = 3)
                if (p.size == 3) p[0].toLongOrNull()?.let { done[it] = l }
            }
            // страховка: модель не переваривает слишком длинные куски — режем всё, что длиннее MAX_CHUNK_MS
            val segs = ctx.segments.readLines().filter { it.isNotBlank() }.flatMap { line ->
                val (a, b) = line.split('\t').map { it.toLong() }
                generateSequence(a) { it + MAX_CHUNK_MS }.takeWhile { it < b }.map { it to minOf(it + MAX_CHUNK_MS, b) }.toList()
            }
            for ((i, seg) in segs.withIndex()) {
                ensureActive(); ctx.report(i.toFloat() / segs.size)
                val (s, e) = seg
                if (done.containsKey(s)) continue
                val samples = WavUtils.readSamples(file, s, e)
                var r = engine.transcribe(samples, sr, cfg, false)
                if (cfg[K.STT_STREAMING] && r.confidence < cfg[K.STT_LOW_CONF]) {
                    val r2 = engine.transcribe(samples, sr, cfg, true)
                    if (r2.confidence > r.confidence) r = r2
                }
                val t = r.text.replace('\n', ' ').replace('\t', ' ').trim()
                val line = "$s\t$e\t$t"
                part.appendText(line + "\n")
                done[s] = line
            }
            val lines = segs.mapNotNull { done[it.first] }.filter { it.split('\t', limit = 3)[2].isNotBlank() }
            ctx.sttRaw.writeText(lines.joinToString("") { it + "\n" })
            val words = lines.sumOf { it.split('\t', limit = 3)[2].trim().split(Regex("\\s+")).size }
            ctx.meta = ctx.meta.copy(stats = ctx.meta.stats.copy(words = words))
            part.delete()
            StageResult.Done
        } finally { engine.close() }
    }

    private companion object { const val MAX_CHUNK_MS = 25_000L }
}

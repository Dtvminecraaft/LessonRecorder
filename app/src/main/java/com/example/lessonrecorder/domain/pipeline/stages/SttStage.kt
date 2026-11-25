package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import android.os.Process
import android.os.SystemClock
import com.example.lessonrecorder.util.Perf
import com.example.lessonrecorder.util.WavUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.sqrt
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
        Perf.applyThread(cfg)                 // потоки распознавания наследуют низкий приоритет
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
            // Фильтр тихих сегментов: далёкий шум класса и чужие голоса тише основного говорящего.
            // Порог = доля (sttMinLevelPct) от громкости, ниже которой лежит 75% сегментов.
            val gate = cfg[K.STT_MIN_LEVEL]
            val minRms = if (gate > 0) {
                val levels = segs.map { (s, e) -> ensureActive(); rms(WavUtils.readSamples(file, s, e)) }.sorted()
                levels.getOrElse((levels.size * 3 / 4).coerceAtMost(levels.size - 1)) { 0f } * gate / 100f
            } else 0f
            for ((i, seg) in segs.withIndex()) {
                ensureActive(); ctx.cool(); ctx.report(i.toFloat() / segs.size)
                val (s, e) = seg
                if (done.containsKey(s)) continue
                val t0 = SystemClock.elapsedRealtime()
                Perf.applyThread(cfg)
                val samples = WavUtils.readSamples(file, s, e)
                if (minRms > 0f && rms(samples) < minRms) {
                    val skipped = "$s\t$e\t"; part.appendText(skipped + "\n"); done[s] = skipped; continue
                }
                var r = engine.transcribe(samples, sr, cfg, false)
                if (cfg[K.STT_STREAMING] && r.confidence < cfg[K.STT_LOW_CONF]) {
                    val r2 = engine.transcribe(samples, sr, cfg, true)
                    if (r2.confidence > r.confidence) r = r2
                }
                val t = r.text.replace('\n', ' ').replace('\t', ' ').trim()
                val line = "$s\t$e\t$t"
                part.appendText(line + "\n")
                done[s] = line
                Perf.throttle(cfg, SystemClock.elapsedRealtime() - t0)   // тихий режим: отдыхаем между кусками
            }
            val lines = segs.mapNotNull { done[it.first] }.filter { it.split('\t', limit = 3)[2].isNotBlank() }
            ctx.sttRaw.writeText(lines.joinToString("") { it + "\n" })
            val words = lines.sumOf { it.split('\t', limit = 3)[2].trim().split(Regex("\\s+")).size }
            ctx.meta = ctx.meta.copy(stats = ctx.meta.stats.copy(words = words))
            part.delete()
            StageResult.Done
        } finally { engine.close(); Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
    }

    private fun rms(x: FloatArray): Float {
        if (x.isEmpty()) return 0f
        var a = 0.0
        for (v in x) a += v * v
        return sqrt(a / x.size).toFloat()
    }

    private companion object { const val MAX_CHUNK_MS = 25_000L }
}

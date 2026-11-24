package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import com.example.lessonrecorder.util.WavUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

interface SpeechProbModel { fun prob(frame: FloatArray): Float; fun close() {} }

// Запасной вариант без модели: вероятность по RMS. Основной — SileroVad.
class EnergyVad @Inject constructor() : SpeechProbModel {
    override fun prob(frame: FloatArray): Float {
        var s = 0.0
        for (x in frame) s += x * x
        return (sqrt(s / frame.size) / RMS_FULL).toFloat().coerceIn(0f, 1f)
    }
    private companion object { const val RMS_FULL = 0.02 }
}

class VadStage @Inject constructor(private val factory: SpeechModelFactory) : PipelineStage {
    override val name = "vad"

    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        val file = ctx.audio() ?: return@withContext StageResult.Failed("нет аудио")
        val info = WavUtils.readInfo(file) ?: return@withContext StageResult.Failed("битый WAV")
        ctx.dir.resolve("stt_raw.part").delete()   // новые сегменты — старая контрольная точка STT недействительна
        val frameSamples = info.sampleRate * FRAME_MS / 1000
        val thr = cfg[K.VAD_THRESHOLD]
        fun frames(ms: Int) = ceil(ms.toDouble() / FRAME_MS).toInt()
        val minSil = frames(cfg[K.MIN_SILENCE_MS]); val minSpeech = frames(cfg[K.MIN_SPEECH_MS])
        val pre = min(cfg[K.PRE_ROLL_MS], PRE_ROLL_BUFFER_MS) / FRAME_MS
        val post = frames(cfg[K.POST_ROLL_MS]); val maxF = frames(cfg[K.MAX_SEGMENT_MS])
        val totalFrames = maxOf(1L, info.dataSize / (info.bits / 8 * info.channels) / frameSamples)

        val ring = ArrayDeque<Int>()            // кольцевой буфер pre-roll: индексы последних кадров
        val segs = mutableListOf<IntArray>()
        var idx = 0; var inSp = false; var cand = 0; var run = 0; var sil = 0; var start = 0

        val model = factory.create(ctx, cfg)
        try { WavUtils.forEachFrame(file, frameSamples) { fr ->
            val sp = model.prob(fr) >= thr
            if (idx % 64 == 0) ctx.report(idx.toFloat() / totalFrames)
            if (!inSp) {
                ring.addLast(idx); if (ring.size > pre + 1) ring.removeFirst()
                if (sp) {
                    if (run == 0) cand = ring.first()          // начало сегмента = начало pre-roll
                    run++
                    if (run >= minSpeech) { inSp = true; start = cand; sil = 0 }
                } else run = 0
            } else {
                if (sp) sil = 0 else sil++
                if (sil >= minSil) {
                    segs += intArrayOf(start, idx - sil + min(post, sil))
                    inSp = false; run = 0; ring.clear()
                } else if (idx - start + 1 >= maxF) {
                    segs += intArrayOf(start, idx); start = idx + 1; sil = 0
                }
            }
            idx++
        } } finally { model.close() }
        if (inSp) segs += intArrayOf(start, idx - 1)

        val merged = mutableListOf<IntArray>()          // pre-/post-roll соседних сегментов могут пересекаться
        for (s in segs.sortedBy { it[0] }) {
            val l = merged.lastOrNull()
            when {
                l == null || s[0] > l[1] + 1 -> merged += s
                maxOf(l[1], s[1]) - l[0] + 1 <= maxF -> l[1] = maxOf(l[1], s[1])   // склеиваем, пока не превышен maxSegmentMs
                else -> { if (s[0] <= l[1]) s[0] = l[1] + 1; if (s[0] <= s[1]) merged += s }
            }
        }
        ctx.segments.writeText(merged.joinToString("\n") { "${it[0] * FRAME_MS}\t${(it[1] + 1) * FRAME_MS}" })
        ctx.meta = ctx.meta.copy(stats = ctx.meta.stats.copy(segments = merged.size))
        StageResult.Done
    }

    private companion object {
        const val FRAME_MS = 32
        const val PRE_ROLL_BUFFER_MS = 2000   // ёмкость кольцевого буфера (макс. preRollMs)
    }
}

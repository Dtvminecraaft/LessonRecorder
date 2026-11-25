package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.models.ModelCatalog
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.LessonContext
import com.example.lessonrecorder.util.Perf
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File
import javax.inject.Inject

/** GigaAM (NeMo transducer) через sherpa-onnx. Один экземпляр на прогон этапа. */
class SherpaAsr(dir: File, threads: Int) : AsrEngine {
    private val recognizer: OfflineRecognizer

    init {
        val onnx = dir.listFiles()?.filter { it.extension == "onnx" }.orEmpty()
        // имена файлов в архиве могут отличаться (encoder.int8.onnx и т.п.) — ищем по ключевому слову, int8 предпочтительнее
        fun pick(key: String): String =
            (onnx.filter { it.name.contains(key) }.let { c -> c.firstOrNull { it.name.contains("int8") } ?: c.firstOrNull() })?.path
                ?: throw IllegalStateException("В папке модели нет файла *$key*.onnx")
        val cfg = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(encoder = pick("encoder"), decoder = pick("decoder"), joiner = pick("joiner")),
                tokens = File(dir, "tokens.txt").path,
                numThreads = threads,
                provider = "cpu",                 // NNAPI с transducer-моделями нестабилен
                modelType = "nemo_transducer"
            ),
            decodingMethod = "greedy_search"      // beamSize пока не используется
        )
        recognizer = OfflineRecognizer(config = cfg)
    }

    override fun transcribe(samples: FloatArray, sampleRate: Int, cfg: SettingsSnapshot, streaming: Boolean): AsrResult {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, sampleRate)
            recognizer.decode(stream)
            return AsrResult(recognizer.getResult(stream).text.trim(), 1f)
        } finally { stream.release() }
    }

    override fun close() { recognizer.release() }
}

interface AsrFactory { fun create(ctx: LessonContext, cfg: SettingsSnapshot): AsrEngine }

class SherpaAsrFactory @Inject constructor() : AsrFactory {
    override fun create(ctx: LessonContext, cfg: SettingsSnapshot): AsrEngine {
        val dir = File(ctx.models, ModelCatalog.GIGAAM_RU.target)
        check(dir.isDirectory && File(dir, "tokens.txt").exists()) { ctx.app.getString(R.string.err_no_asr_model) }
        return SherpaAsr(dir, Perf.threads(cfg))
    }
}

package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

interface Denoiser { fun process(input: File, output: File, cfg: SettingsSnapshot) }

// TODO("этап B: заменить на реальный sherpa-onnx/onnxruntime") — DPDFNet (OfflineDenoiser), сигнатура: TODO("уточнить сигнатуру")
class StubDenoiser @Inject constructor() : Denoiser {
    override fun process(input: File, output: File, cfg: SettingsSnapshot) { input.copyTo(output, overwrite = true) }
}

class DenoiseStage @Inject constructor(private val d: Denoiser) : PipelineStage {
    override val name = "denoise"
    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        if (!cfg[K.DENOISE_ENABLED]) return@withContext StageResult.Skipped("off")
        if (!ctx.raw.exists()) return@withContext StageResult.Failed("raw.wav отсутствует")
        // stub пишет wav; этап B: "denoised." + cfg[K.DENOISE_FORMAT]
        d.process(ctx.raw, File(ctx.dir, "denoised.wav"), cfg)
        StageResult.Done
    }
}

package com.example.lessonrecorder.di

import com.example.lessonrecorder.domain.pipeline.PipelineStage
import com.example.lessonrecorder.domain.pipeline.stages.*
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.Semaphore
import javax.inject.Inject
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PipelineModule {
    // TODO (этап B): остаются заглушки Denoiser и TextCorrector (ruT5)
    @Binds abstract fun denoiser(i: StubDenoiser): Denoiser
    @Binds abstract fun vad(i: SileroVadFactory): SpeechModelFactory
    @Binds abstract fun asr(i: SherpaAsrFactory): AsrFactory
    @Binds abstract fun corrector(i: StubCorrector): TextCorrector
    @Binds abstract fun summarizer(i: ExtractiveSummarizer): Summarizer
}

@Singleton
class PipelineStages @Inject constructor(
    d: DenoiseStage, v: VadStage, s: SttStage, c: CorrectStage, a: AnalyzeStage, sm: SummarizeStage
) { val all: List<PipelineStage> = listOf(d, v, s, c, a, sm) }

/** Ограничение параллелизма (processingConcurrency): воркер берёт 3-N разрешений из 2. */
@Singleton
class ProcessingGate @Inject constructor() { val sem = Semaphore(2) }

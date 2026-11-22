package com.example.lessonrecorder.domain.pipeline

import com.example.lessonrecorder.data.prefs.SettingsSnapshot

interface PipelineStage {
    val name: String
    suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult
}

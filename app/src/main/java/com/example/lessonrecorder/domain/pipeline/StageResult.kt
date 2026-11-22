package com.example.lessonrecorder.domain.pipeline

sealed interface StageResult {
    data object Done : StageResult
    data class Skipped(val why: String) : StageResult
    data class Failed(val msg: String) : StageResult
}

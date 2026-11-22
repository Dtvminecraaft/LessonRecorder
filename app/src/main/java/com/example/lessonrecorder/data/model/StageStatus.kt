package com.example.lessonrecorder.data.model

enum class StageStatus(val wire: String) {
    PENDING("pending"), RUNNING("running"), DONE("done"), FAILED("failed"), SKIPPED("skipped");

    companion object {
        val NAMES = listOf("denoise", "vad", "stt", "correct", "analyze", "summarize")
        fun initial(): Map<String, String> = NAMES.associateWith { PENDING.wire }
        fun of(s: String?): StageStatus = values().firstOrNull { it.wire == s } ?: PENDING
    }
}

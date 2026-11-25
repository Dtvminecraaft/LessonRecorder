package com.example.lessonrecorder.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** meta.json. Все timestamp — epoch millis (Long). */
@Serializable
data class Meta(
    val subject: String,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("duration_sec") val durationSec: Int = 0,
    val keep: Boolean = false,
    @SerialName("processing_started_at") val processingStartedAt: Long = 0L,
    val stages: Map<String, String> = StageStatus.initial(),
    val stats: Stats = Stats(),
    val error: String = "",
    val warning: String = ""
)

@Serializable
data class Stats(
    @SerialName("raw_size_mb") val rawSizeMb: Float = 0f,
    @SerialName("denoised_size_mb") val denoisedSizeMb: Float = 0f,
    val segments: Int = 0,
    val words: Int = 0
)

package com.example.lessonrecorder.domain.pipeline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Живой прогресс обработки по урокам: текущий этап, доля этапа и общая доля. */
object ProcessingState {
    data class P(val stage: String, val stageFraction: Float, val overall: Float)

    // Вес этапа в общем проценте (сумма 100); распознавание речи — самый долгий.
    private val WEIGHTS = linkedMapOf("denoise" to 10, "vad" to 10, "stt" to 55, "correct" to 10, "analyze" to 5, "summarize" to 10)
    private val _map = MutableStateFlow<Map<String, P>>(emptyMap())
    val map: StateFlow<Map<String, P>> = _map

    fun update(id: String, stage: String, fraction: Float, stages: Map<String, String>) {
        val f = fraction.coerceIn(0f, 1f)
        var acc = 0f
        for ((n, w) in WEIGHTS) if (stages[n] == "done" || stages[n] == "skipped") acc += w
        acc += (WEIGHTS[stage] ?: 0) * f
        val overall = (acc / WEIGHTS.values.sum()).coerceIn(0f, 1f)
        _map.update { it + (id to P(stage, f, overall)) }
    }

    fun clear(id: String) { _map.update { it - id } }
}

package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.LessonContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject

/** Саммари локальной LLM. Длинный текст сжимается по частям (map-reduce), чтобы уложиться в окно модели. */
class LlmSummarizer @Inject constructor(private val client: LlmClient) {

    suspend fun summarize(ctx: LessonContext, text: String, cfg: SettingsSnapshot, tldrTitle: String, pointsTitle: String): String =
        client.withServer(ctx, cfg) { chat ->
            var chunks = chunk(text)
            val mode = cfg[K.SUMMARY_MODE]
            val finals = (if (mode != "keypoints") 1 else 0) + (if (mode != "tldr") 1 else 0)
            val total = (chunks.size + 1 + finals).toFloat()
            var step = 0
            fun progress() { ctx.report((step / total).coerceAtMost(0.99f)) }

            // map: сжимаем каждый кусок; повторяем, пока всё не уместится в один
            var guard = 0
            while (chunks.size > 1 && guard++ < MAX_LEVELS) {
                val partial = chunks.map { c ->
                    currentCoroutineContext().ensureActive(); ctx.cool(); progress()
                    chat.ask(MAP_PROMPT + c, 250).also { step++ }
                }
                chunks = chunk(partial.joinToString("\n\n"))
            }
            val source = chunks.firstOrNull().orEmpty()
            val parts = mutableListOf<String>()
            if (mode != "keypoints") {
                currentCoroutineContext().ensureActive(); ctx.cool(); progress()
                parts += "$tldrTitle:\n" + chat.ask(TLDR_PROMPT + source, 350).also { step++ }
            }
            if (mode != "tldr") {
                currentCoroutineContext().ensureActive(); ctx.cool(); progress()
                parts += "$pointsTitle:\n" + chat.ask(pointsPrompt(cfg[K.SUMMARY_POINTS]) + source, 300).also { step++ }
            }
            parts.joinToString("\n\n")
        }

    /** Нарезка по строкам: куски до CHUNK_CHARS символов. */
    private fun chunk(text: String): List<String> {
        val out = mutableListOf<String>(); val sb = StringBuilder()
        for (line in text.lines()) {
            if (sb.isNotEmpty() && sb.length + line.length > CHUNK_CHARS) { out += sb.toString(); sb.clear() }
            if (line.length > CHUNK_CHARS) line.chunked(CHUNK_CHARS).forEach { out += it } else sb.append(line).append('\n')
        }
        if (sb.isNotBlank()) out += sb.toString()
        return out.ifEmpty { listOf("") }
    }

    private companion object {
        const val CHUNK_CHARS = 9000
        const val MAX_LEVELS = 4
        const val MAP_PROMPT = "Ниже фрагмент расшифровки школьного урока (возможны ошибки распознавания и посторонние реплики учеников). " +
            "Изложи в 3–5 предложениях только то, чему учили на уроке: темы, определения, задания. Ничего не выдумывай. Отвечай по-русски.\n\nФрагмент:\n"
        const val TLDR_PROMPT = "По заметкам об уроке составь связный краткий пересказ в 5–8 предложениях. " +
            "Только суть урока, без вводных слов, по-русски.\n\nЗаметки:\n"
        fun pointsPrompt(n: Int) = "По заметкам об уроке выдели не более $n ключевых пунктов: темы, определения, задания, домашнее задание, если оно есть. " +
            "Каждый пункт — одна короткая строка, начинай её со знака «•». Только по-русски.\n\nЗаметки:\n"
    }
}

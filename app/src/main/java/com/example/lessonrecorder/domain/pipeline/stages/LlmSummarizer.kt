package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.LessonContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject

/**
 * Саммари локальной LLM. Длинный текст сжимается по частям (map-reduce), чтобы уложиться в окно модели.
 * Каждая часть получает пометку типа (организационное / опрос д/з / новый материал / практика), а в итоге
 * главным считается новый материал — опрос домашнего задания не должен подменять тему урока.
 */
class LlmSummarizer @Inject constructor(private val client: LlmClient) {

    suspend fun summarize(
        ctx: LessonContext, text: String, cfg: SettingsSnapshot,
        tldrTitle: String, pointsTitle: String, topicTitle: String
    ): String = client.withServer(ctx, cfg) { chat ->
        var chunks = chunk(text)
        val mode = cfg[K.SUMMARY_MODE]
        val finals = 1 + (if (mode != "keypoints") 1 else 0) + (if (mode != "tldr") 1 else 0)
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

        currentCoroutineContext().ensureActive(); ctx.cool(); progress()
        val topic = tidy(chat.ask(TOPIC_PROMPT + source, 40)).lines().firstOrNull().orEmpty().trim()
        step++
        if (topic.isNotEmpty()) parts += "$topicTitle: $topic"

        if (mode != "keypoints") {
            currentCoroutineContext().ensureActive(); ctx.cool(); progress()
            parts += "$tldrTitle:\n" + tidy(chat.ask(TLDR_PROMPT + source, 350)).also { step++ }
        }
        if (mode != "tldr") {
            currentCoroutineContext().ensureActive(); ctx.cool(); progress()
            parts += "$pointsTitle:\n" + tidy(chat.ask(pointsPrompt(cfg[K.SUMMARY_POINTS]) + source, 300)).also { step++ }
        }
        parts.joinToString("\n\n")
    }

    /** Убираем вступительную строку вида «Вот краткий пересказ урока:». */
    private fun tidy(s: String) = s.lines()
        .dropWhile { it.isBlank() || (it.trimStart().startsWith("Вот") && it.trimEnd().endsWith(":")) }
        .joinToString("\n").trim()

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
        const val RULES = "В школьном уроке бывают части разных типов: «организационное» (перекличка, порядок), " +
            "«опрос домашнего задания» (учитель проверяет, спрашивает, перечисляет термины или вопросы), " +
            "«новый материал» (учитель объясняет новую тему), «практическая работа». "
        const val MAP_PROMPT = "Ниже фрагмент расшифровки школьного урока (возможны ошибки распознавания и посторонние реплики учеников). " + RULES +
            "Сначала одной строкой укажи тип фрагмента, затем в 3–5 предложениях изложи содержание. " +
            "Ничего не выдумывай. Отвечай по-русски.\n\nФрагмент:\n"
        const val TOPIC_PROMPT = RULES + "Назови тему НОВОГО материала этого урока одной короткой строкой (до 8 слов). " +
            "Опрос домашнего задания и организационные моменты темой не считай. Без вступлений.\n\nЗаметки:\n"
        const val TLDR_PROMPT = RULES + "По заметкам об уроке (части могут быть с пометкой типа) составь связный краткий пересказ в 5–8 предложениях. " +
            "Главное в нём — новый материал: его тема и суть. Опрос домашнего задания и организационные моменты упомяни не более " +
            "чем одной фразой, без перечисления терминов и имён. Без вступлений вроде «Вот краткий пересказ». По-русски.\n\nЗаметки:\n"
        fun pointsPrompt(n: Int) = RULES + "По заметкам об уроке выдели не более $n самых важных пунктов о НОВОМ материале: факты, определения, задания. " +
            "Опрос домашнего задания в пункты не включай. Каждый пункт — одна короткая строка, начинай её со знака «•». " +
            "Без подзаголовков и вступлений. Не добавляй того, чего нет в заметках; домашнее задание упоминай, только если о нём прямо говорили. " +
            "Только по-русски.\n\nЗаметки:\n"
    }
}

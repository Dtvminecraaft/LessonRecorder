package com.example.lessonrecorder.domain.pipeline.stages

import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface TextCorrector { fun correct(text: String, cfg: SettingsSnapshot): String }

/** Простая правка без модели: заглавная буква и точка в конце. */
class StubCorrector @Inject constructor() : TextCorrector {
    override fun correct(text: String, cfg: SettingsSnapshot): String {
        var t = text.trim()
        if (cfg[K.RESTORE_CAPS] && t.isNotEmpty()) t = t.replaceFirstChar { it.uppercase() }
        if (cfg[K.RESTORE_PUNCT] && t.isNotEmpty() && t.last() !in ".!?…") t += "."
        return t
    }
}

fun fmtTs(ms: Long) = "%02d:%02d".format(ms / 60000, ms / 1000 % 60)

/**
 * Постобработка текста. postEngine=llm: локальная LLM исправляет ошибки распознавания и убирает неразборчивые/посторонние
 * строки; исходный текст остаётся в transcript_raw.txt. Если LLM недоступна — простая правка и предупреждение.
 */
class CorrectStage @Inject constructor(private val corrector: TextCorrector, private val llm: LlmClient) : PipelineStage {
    override val name = "correct"

    override suspend fun run(ctx: LessonContext, cfg: SettingsSnapshot): StageResult = withContext(Dispatchers.IO) {
        if (!ctx.sttRaw.exists()) return@withContext StageResult.Failed("нет stt_raw.tsv")
        class Seg(val s: Long, var e: Long, var t: String)
        val merged = mutableListOf<Seg>()
        for (l in ctx.sttRaw.readLines().filter { it.isNotBlank() }) {
            val (s, e, t) = l.split('\t', limit = 3)
            val prev = merged.lastOrNull()
            // короткие сегменты склеиваем с предыдущим
            if (prev != null && e.toLong() - s.toLong() < cfg[K.MERGE_SHORT_MS]) { prev.e = e.toLong(); prev.t += " $t" }
            else merged += Seg(s.toLong(), e.toLong(), t)
        }
        val fix = cfg[K.POST_ENABLED]
        val raw = merged.map { "[${fmtTs(it.s)}] ${it.t}" }
        val basic = merged.map { "[${fmtTs(it.s)}] ${if (fix) corrector.correct(it.t, cfg) else it.t}" }
        ctx.dir.resolve("transcript_raw.txt").writeText(raw.joinToString("\n"))

        val engine = cfg[K.POST_ENGINE]
        val out = if (fix && engine != "basic" && raw.isNotEmpty()) {
            try { if (engine == "llm") llmClean(ctx, cfg, raw, basic) else llmFilter(ctx, cfg, raw, basic) }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) {
                ctx.addWarning(ctx.app.getString(R.string.post_llm_fallback, e.message ?: e.javaClass.simpleName))
                basic
            }
        } else basic
        ctx.transcript.writeText(out.joinToString("\n"))
        StageResult.Done
    }

    /** Быстрый режим: модель только называет номера бессмысленных строк (ответ — несколько токенов), строки не переписываются. */
    private suspend fun llmFilter(ctx: LessonContext, cfg: SettingsSnapshot, raw: List<String>, basic: List<String>): List<String> =
        llm.withServer(ctx, cfg) { chat ->
            val batches = mutableListOf<IntRange>()
            var start = 0; var size = 0
            for (i in raw.indices) {
                if (size > 0 && size + raw[i].length > FILTER_CHARS) { batches += start until i; start = i; size = 0 }
                size += raw[i].length
            }
            if (start < raw.size) batches += start until raw.size

            val out = mutableListOf<String>()
            for ((bi, r) in batches.withIndex()) {
                currentCoroutineContext().ensureActive(); ctx.cool(); ctx.report(bi.toFloat() / batches.size)
                val n = r.last - r.first + 1
                val numbered = r.joinToString("\n") { "${it - r.first + 1}| ${raw[it]}" }
                val answer = chat.ask(FILTER_PROMPT + numbered, 60)
                var del = if (Regex("\\d").containsMatchIn(answer))
                    Regex("\\d+").findAll(answer).map { it.value.toInt() }.filter { it in 1..n }.toSet() else emptySet()
                if (del.size > n * 7 / 10) del = emptySet()          // слишком много «мусора» — модели не доверяем
                for (i in r) if ((i - r.first + 1) !in del) out += basic[i]
            }
            out
        }

    private suspend fun llmClean(ctx: LessonContext, cfg: SettingsSnapshot, raw: List<String>, basic: List<String>): List<String> =
        llm.withServer(ctx, cfg) { chat ->
            // пакеты строк до BATCH_CHARS символов
            val batches = mutableListOf<IntRange>()
            var start = 0; var size = 0
            for (i in raw.indices) {
                if (size > 0 && size + raw[i].length > BATCH_CHARS) { batches += start until i; start = i; size = 0 }
                size += raw[i].length
            }
            if (start < raw.size) batches += start until raw.size

            val out = mutableListOf<String>()
            for ((bi, r) in batches.withIndex()) {
                currentCoroutineContext().ensureActive(); ctx.cool(); ctx.report(bi.toFloat() / batches.size)
                val answer = chat.ask(PROMPT + raw.subList(r.first, r.last + 1).joinToString("\n"), MAX_OUT)
                val lines = answer.lines().map { it.trim() }.filter { LINE.matches(it) }
                // модель вернула не строки формата «[мм:сс] текст» — оставляем простую правку этого пакета
                out += if (lines.isEmpty()) basic.subList(r.first, r.last + 1) else lines
            }
            out
        }

    private companion object {
        const val BATCH_CHARS = 3500
        const val FILTER_CHARS = 6000
        const val FILTER_PROMPT = "Ниже строки автоматической расшифровки школьного урока в формате «номер| [мм:сс] текст». " +
            "Назови номера строк, которые нужно УДАЛИТЬ: бессмысленные, неразборчивые, явно не относящиеся к уроку (болтовня учеников, шум). " +
            "Строки по теме урока не трогай, даже если в них есть ошибки. Ответ — только номера через запятую; если удалять нечего — «нет».\n\n"
        const val MAX_OUT = 2048
        val LINE = Regex("^\\[\\d+:\\d{2}]\\s*\\S.*")
        const val PROMPT = "Ты редактор автоматической расшифровки школьного урока. Каждая строка имеет формат «[мм:сс] текст». Задача:\n" +
            "1) исправь явные ошибки распознавания слов, знаки препинания и заглавные буквы;\n" +
            "2) удали строки и обрывки, которые бессмысленны, неразборчивы или не относятся к уроку (болтовня учеников, шум);\n" +
            "3) ничего не добавляй, не выдумывай и не пересказывай; если не уверен — оставь строку как есть.\n" +
            "Верни только оставшиеся строки в том же формате «[мм:сс] текст», без комментариев.\n\n"
    }
}

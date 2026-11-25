package com.example.lessonrecorder.domain.pipeline.stages

import android.os.SystemClock
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.LessonContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import com.example.lessonrecorder.util.Perf
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.concurrent.thread

/**
 * Локальная LLM: GGUF-модель запускается встроенным llama-server (libllama_server.so из nativeLibraryDir),
 * слушает только 127.0.0.1. Шаблон чата берётся из самой модели. Сервер живёт ровно столько, сколько нужен этапу.
 */
class LlmClient @Inject constructor() {

    class Chat(private val port: Int) {
        fun ask(prompt: String, maxTokens: Int): String {
            val body = JSONObject()
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                .put("max_tokens", maxTokens).put("temperature", 0.2).put("stream", false)
                .put("chat_template_kwargs", JSONObject().put("enable_thinking", false))   // без «рассуждений»: ответ сразу
            val c = URL("http://127.0.0.1:$port/v1/chat/completions").openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 10_000; c.readTimeout = 30 * 60_000
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = c.responseCode
                val txt = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
                if (code !in 200..299) throw IOException("LLM HTTP $code: ${txt.take(200)}")
                val msg = JSONObject(txt).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                return msg.optString("content").trim()
            } finally { c.disconnect() }
        }
    }

    /** Файл модели в filesDir/models: *.gguf, предпочтительно с «gemma» в имени. */
    fun modelFile(models: File): File? =
        models.listFiles()?.filter { it.isFile && it.extension == "gguf" }
            ?.maxWithOrNull(compareBy({ it.name.contains("gemma", ignoreCase = true) }, { it.length() }))

    suspend fun <T> withServer(ctx: LessonContext, cfg: SettingsSnapshot, block: suspend (Chat) -> T): T {
        val bin = File(ctx.app.applicationInfo.nativeLibraryDir, "libllama_server.so")
        if (!bin.exists()) throw IllegalStateException(ctx.app.getString(R.string.err_no_llm_engine))
        val model = modelFile(ctx.models) ?: throw IllegalStateException(ctx.app.getString(R.string.err_no_llm_model))
        runCatching { Runtime.getRuntime().exec(arrayOf("sh", "-c", "pkill -f libllama_server")).waitFor() }   // осиротевшие процессы
        val port = ServerSocket(0).use { it.localPort }
        val args = listOf(bin.path, "-m", model.path, "-c", CTX.toString(), "-t", Perf.threads(cfg).toString(),
            "--host", "127.0.0.1", "--port", port.toString(), "-np", "1")
        // sh печатает свой pid и заменяется сервером (exec); в тихом режиме — с самым низким приоритетом (nice 19)
        val nice = if (Perf.lowPriority(cfg) && File("/system/bin/nice").exists()) "nice -n 19 " else ""
        val proc = ProcessBuilder(listOf("sh", "-c", "echo \$\$; exec ${nice}\"\$@\"", "sh") + args).redirectErrorStream(true).start()
        val tail = ArrayDeque<String>()
        val pid = AtomicLong(0)
        thread(isDaemon = true) {
            runCatching {
                var first = true
                proc.inputStream.bufferedReader().forEachLine { line ->
                    val p = if (first) line.trim().toLongOrNull() else null
                    first = false
                    if (p != null) pid.set(p) else synchronized(tail) { tail.addLast(line); if (tail.size > 20) tail.removeFirst() }
                }
            }
        }
        fun signal(sig: String) {
            val p = pid.get()
            if (p > 0) runCatching { Runtime.getRuntime().exec(arrayOf("sh", "-c", "kill -$sig $p")).waitFor() }
        }
        // Тихий режим: сервер по очереди «замораживается» (SIGSTOP) и «размораживается» (SIGCONT), нагрузка = duty%
        val cycler = thread(isDaemon = true) {
            try {
                while (proc.isAlive) {
                    val d = Perf.duty(cfg)                       // профиль читается каждый цикл: переключатель действует сразу
                    Thread.sleep(SLICE_MS)
                    if (d >= 100) continue
                    signal("STOP")
                    Thread.sleep(SLICE_MS * (100 - d) / d); signal("CONT")
                }
            } catch (_: InterruptedException) {}
        }
        try {
                while (proc.isAlive) {
                    Thread.sleep(SLICE_MS); signal("STOP")
                    Thread.sleep(SLICE_MS * (100 - duty) / duty); signal("CONT")
                }
            } catch (_: InterruptedException) {}
        } else null
        try {
            val deadline = SystemClock.elapsedRealtime() + START_TIMEOUT_MS
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!proc.isAlive) throw IllegalStateException("llama-server завершился: " + synchronized(tail) { tail.joinToString(" | ") }.takeLast(300))
                if (health(port)) break
                if (SystemClock.elapsedRealtime() > deadline) throw IllegalStateException("llama-server не запустился за 10 минут")
                delay(1000)
            }
            return block(Chat(port))
        } finally {
            cycler.interrupt(); runCatching { cycler.join(2000) }
            signal("CONT")                       // остановленный процесс не примет SIGTERM
            proc.destroy()
            runCatching { if (!proc.waitFor(5, TimeUnit.SECONDS)) proc.destroyForcibly() }
        }
    }

    private fun health(port: Int): Boolean = runCatching {
        val c = URL("http://127.0.0.1:$port/health").openConnection() as HttpURLConnection
        c.connectTimeout = 1000; c.readTimeout = 2000
        try { c.responseCode == 200 } finally { c.disconnect() }
    }.getOrDefault(false)

    private companion object { const val CTX = 8192; const val SLICE_MS = 2000L; const val START_TIMEOUT_MS = 10 * 60_000L }
}

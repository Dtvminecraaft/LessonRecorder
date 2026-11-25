package com.example.lessonrecorder.domain.pipeline.stages

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.LessonContext
import com.example.lessonrecorder.util.Perf
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import javax.inject.Inject

/** Silero VAD v5 (onnx) напрямую через onnxruntime. Состояние хранится в экземпляре: один экземпляр на прогон. */
class SileroVad(model: File, threads: Int) : SpeechProbModel {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(
        model.path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads) })
    private var state = FloatArray(STATE_SIZE)
    private var context = FloatArray(CONTEXT)

    init { require("state" in session.inputNames) { "Нужна Silero VAD v5 (вход state)" } }

    @Suppress("UNCHECKED_CAST")
    override fun prob(frame: FloatArray): Float {
        val chunk = to512(frame)
        val input = context + chunk
        context = chunk.copyOfRange(CHUNK - CONTEXT, CHUNK)
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, input.size.toLong())).use { x ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(state), longArrayOf(2, 1, 128)).use { st ->
                OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(SR.toLong())), longArrayOf()).use { sr ->
                    session.run(mapOf("input" to x, "state" to st, "sr" to sr)).use { res ->
                        val p = (res.get(0).value as Array<FloatArray>)[0][0]
                        val s = res.get(1).value as Array<Array<FloatArray>>
                        state = FloatArray(STATE_SIZE).also { out ->
                            for (i in 0 until 2) System.arraycopy(s[i][0], 0, out, i * 128, 128)
                        }
                        return p
                    }
                }
            }
        }
    }

    /** Кадр 32 мс любой частоты -> 512 отсчётов (16 кГц), линейная интерполяция. */
    private fun to512(f: FloatArray): FloatArray {
        if (f.size == CHUNK) return f
        val out = FloatArray(CHUNK)
        if (f.isEmpty()) return out
        val r = (f.size - 1).toFloat() / (CHUNK - 1)
        for (i in 0 until CHUNK) {
            val p = i * r; val a = p.toInt(); val b = minOf(a + 1, f.size - 1); val t = p - a
            out[i] = f[a] * (1 - t) + f[b] * t
        }
        return out
    }

    override fun close() { session.close() }

    private companion object { const val SR = 16000; const val CHUNK = 512; const val CONTEXT = 64; const val STATE_SIZE = 256 }
}

interface SpeechModelFactory { fun create(ctx: LessonContext, cfg: SettingsSnapshot): SpeechProbModel }

/** Есть models/silero_vad.onnx -> Silero, иначе (или при ошибке загрузки) — энергетический VAD. */
class SileroVadFactory @Inject constructor() : SpeechModelFactory {
    override fun create(ctx: LessonContext, cfg: SettingsSnapshot): SpeechProbModel {
        val f = File(ctx.models, MODEL)
        return if (f.exists()) runCatching { SileroVad(f, Perf.threads(cfg)) }.getOrElse { EnergyVad() } else EnergyVad()
    }
    private companion object { const val MODEL = "silero_vad.onnx" }
}

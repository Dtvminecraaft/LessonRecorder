package com.example.lessonrecorder.util

import android.os.Process
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import kotlinx.coroutines.delay

/**
 * Профиль нагрузки: background — минимум ресурсов (можно пользоваться телефоном), balanced, fast.
 * Значения подхватываются «вживую» (LessonRecorderApp следит за настройками), поэтому переключатель
 * действует и на уже идущую обработку: сразу — паузы и приоритет, число потоков — со следующего этапа.
 */
object Perf {
    @Volatile private var profile: String? = null
    @Volatile private var bgDuty: Int? = null
    @Volatile private var numThreads: Int? = null

    fun update(cfg: SettingsSnapshot) { profile = cfg[K.PERF_PROFILE]; bgDuty = cfg[K.BG_DUTY]; numThreads = cfg[K.NUM_THREADS] }

    private fun mode(cfg: SettingsSnapshot) = profile ?: cfg[K.PERF_PROFILE]

    fun lowPriority(cfg: SettingsSnapshot) = mode(cfg) == "background"

    fun threads(cfg: SettingsSnapshot): Int {
        val n = numThreads ?: cfg[K.NUM_THREADS]
        return when (mode(cfg)) { "background" -> minOf(n, 2); "fast" -> maxOf(n, 6); else -> n }
    }

    /** Доля времени, в которое разрешено грузить процессор (%). */
    fun duty(cfg: SettingsSnapshot): Int = if (lowPriority(cfg)) (bgDuty ?: cfg[K.BG_DUTY]) else 100

    /** Приоритет текущего потока по профилю (дочерние потоки наследуют). */
    fun applyThread(cfg: SettingsSnapshot) {
        Process.setThreadPriority(if (lowPriority(cfg)) Process.THREAD_PRIORITY_BACKGROUND else Process.THREAD_PRIORITY_DEFAULT)
    }

    /** Отдых после работы длиной workMs: загрузка процессора = duty%. */
    suspend fun throttle(cfg: SettingsSnapshot, workMs: Long) {
        val d = duty(cfg)
        if (d < 100 && workMs > 0) delay(workMs * (100 - d) / d)
    }
}

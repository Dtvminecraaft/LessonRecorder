package com.example.lessonrecorder.data.prefs

import androidx.datastore.preferences.core.*
import com.example.lessonrecorder.data.prefs.SettingsSection.*

/** Типизированное описание настройки: ключ, раздел, дефолт, ограничения для диалога. */
sealed class Def<T>(val key: String, val section: SettingsSection, val default: T) {
    class B(key: String, s: SettingsSection, d: Boolean) : Def<Boolean>(key, s, d)
    class I(key: String, s: SettingsSection, d: Int, val range: IntRange = 0..Int.MAX_VALUE, val options: List<Int>? = null) : Def<Int>(key, s, d)
    class F(key: String, s: SettingsSection, d: Float, val min: Float, val max: Float) : Def<Float>(key, s, d)
    class S(key: String, s: SettingsSection, d: String, val options: List<String>? = null) : Def<String>(key, s, d)
}

object SettingsKeys {
    // Запись
    val SAMPLE_RATE = Def.I("sampleRate", RECORDING, 16000, options = listOf(16000, 22050, 44100, 48000))
    val CHANNELS = Def.I("channels", RECORDING, 1, options = listOf(1, 2))
    val BIT_DEPTH = Def.I("bitDepth", RECORDING, 16, options = listOf(16, 24, 32))
    val AUTO_STOP = Def.B("autoStopOnSilence", RECORDING, false)
    val SILENCE_MS = Def.I("silenceThresholdMs", RECORDING, 300000, 5000..3600000)
    val SPLIT_MB = Def.I("splitBySizeMb", RECORDING, 200, 0..4000)
    val BATTERY_WARN = Def.I("batteryWarningPct", RECORDING, 15, 1..50)
    val MIN_FREE_MB = Def.I("minFreeSpaceMb", RECORDING, 300, 50..10000)
    val SCREEN_OFF = Def.B("keepScreenOffWhileRecording", RECORDING, true)
    val FILENAME_PATTERN = Def.S("filenamePattern", RECORDING, "yyyy-MM-dd/HH-mm_{subject}")
    val AUTO_SUBJECT = Def.B("autoSubjectSuggest", RECORDING, true)
    // VAD
    val VAD_THRESHOLD = Def.F("vadThreshold", VAD, 0.5f, 0.1f, 0.9f)
    val MIN_SILENCE_MS = Def.I("minSilenceDurationMs", VAD, 900, 300..3000)
    val MIN_SPEECH_MS = Def.I("minSpeechDurationMs", VAD, 250, 100..1000)
    val PRE_ROLL_MS = Def.I("preRollMs", VAD, 700, 0..2000)
    val POST_ROLL_MS = Def.I("postRollMs", VAD, 200, 0..1000)
    val MAX_SEGMENT_MS = Def.I("maxSegmentMs", VAD, 15000, 5000..30000)
    // Шумоподавление
    val DENOISE_ENABLED = Def.B("denoiseEnabled", DENOISE, true)
    val DENOISE_MODEL = Def.S("denoiseModel", DENOISE, "dpdfnet_baseline", listOf("dpdfnet_baseline", "dpdfnet_large"))
    val DENOISE_FORMAT = Def.S("denoiseOutputFormat", DENOISE, "flac", listOf("flac", "opus", "wav"))
    val OPUS_KBPS = Def.I("opusBitrateKbps", DENOISE, 24, 8..128)
    // STT
    val STT_MODEL = Def.S("sttModel", STT, "gigaam_rnnt_v3", listOf("gigaam_rnnt_v3", "gigaam_ctc_v2", "whisper_small_fallback"))
    val STT_LANG = Def.S("sttLanguage", STT, "ru")
    val STT_PROMPT = Def.S("sttInitialPrompt", STT, "")
    val STT_STREAMING = Def.B("useStreamingForLowConfidence", STT, true)
    val STT_LOW_CONF = Def.F("lowConfidenceThreshold", STT, 0.6f, 0f, 1f)
    val BEAM_SIZE = Def.I("beamSize", STT, 4, 1..8)
    val STT_MIN_LEVEL = Def.I("sttMinLevelPct", STT, 40, 0..100)
    // Постобработка
    val POST_ENABLED = Def.B("postEnabled", POSTPROCESS, true)
    val POST_MODEL = Def.S("postModel", POSTPROCESS, "bond005/ruT5-ASR-large")
    val POST_ENGINE = Def.S("postEngine", POSTPROCESS, "llm_filter", listOf("llm_filter", "llm", "basic"))
    val RESTORE_PUNCT = Def.B("restorePunctuation", POSTPROCESS, true)
    val RESTORE_CAPS = Def.B("restoreCapitalization", POSTPROCESS, true)
    val MERGE_SHORT_MS = Def.I("mergeShortSegmentsMs", POSTPROCESS, 1500, 0..10000)
    // Анализ
    val ANALYSIS_ENABLED = Def.B("analysisEnabled", ANALYSIS, true)
    val DETECT_TERMS = Def.B("analysisDetectTerms", ANALYSIS, true)
    val DETECT_GAPS = Def.B("analysisDetectGaps", ANALYSIS, true)
    val SUMMARY_MODE = Def.S("summaryMode", ANALYSIS, "both", listOf("tldr", "keypoints", "both"))
    val SUMMARY_POINTS = Def.I("summaryMaxPoints", ANALYSIS, 5, 1..15)
    val SUMMARY_ENGINE = Def.S("summaryEngine", ANALYSIS, "llm_local", listOf("llm_local", "extractive", "none"))
    // Хранение
    val RAW_HOURS = Def.I("rawRetentionHours", STORAGE, 48, 1..720)
    val DENOISED_HOURS = Def.I("denoisedRetentionHours", STORAGE, 48, 1..720)
    val TEXT_DAYS = Def.I("textRetentionDays", STORAGE, 30, 1..365)
    val AUTO_CLEANUP = Def.B("autoCleanupEnabled", STORAGE, true)
    val CLEANUP_SCHEDULE = Def.S("cleanupSchedule", STORAGE, "03:00,15:00")
    val KEEP_BLOCKS = Def.B("keepFlagBlocksCleanup", STORAGE, true)
    val LOW_SPACE_MB = Def.I("lowSpaceThresholdMb", STORAGE, 1500, 100..50000)
    // Производительность
    val CONCURRENCY = Def.I("processingConcurrency", PERFORMANCE, 1, options = listOf(1, 2))
    val THERMAL_PAUSE = Def.B("thermalThrottlePause", PERFORMANCE, true)
    val THERMAL_LEVEL = Def.I("thermalPauseLevel", PERFORMANCE, 2, 1..3)
    val PAUSE_BATT = Def.I("pauseOnBatteryLowPct", PERFORMANCE, 10, 0..50)
    val USE_NNAPI = Def.B("useNNAPI", PERFORMANCE, true)
    val NUM_THREADS = Def.I("numThreads", PERFORMANCE, 4, 1..8)
    val PERF_PROFILE = Def.S("perfProfile", PERFORMANCE, "background", listOf("background", "balanced", "fast"))
    val BG_DUTY = Def.I("bgDutyPct", PERFORMANCE, 50, 10..100)
    // Xiaomi
    val GUIDE_AUTOSTART = Def.B("guideAutoStart", XIAOMI, true)
    val GUIDE_BATTERY = Def.B("guideBatteryUnrestricted", XIAOMI, true)
    val GUIDE_LOCK = Def.B("guideLockInRecents", XIAOMI, true)

    val ALL: List<Def<*>> = listOf(
        SAMPLE_RATE, CHANNELS, BIT_DEPTH, AUTO_STOP, SILENCE_MS, SPLIT_MB, BATTERY_WARN, MIN_FREE_MB, SCREEN_OFF, FILENAME_PATTERN, AUTO_SUBJECT,
        VAD_THRESHOLD, MIN_SILENCE_MS, MIN_SPEECH_MS, PRE_ROLL_MS, POST_ROLL_MS, MAX_SEGMENT_MS,
        DENOISE_ENABLED, DENOISE_MODEL, DENOISE_FORMAT, OPUS_KBPS,
        STT_MODEL, STT_LANG, STT_PROMPT, STT_STREAMING, STT_LOW_CONF, BEAM_SIZE, STT_MIN_LEVEL,
        POST_ENABLED, POST_MODEL, POST_ENGINE, RESTORE_PUNCT, RESTORE_CAPS, MERGE_SHORT_MS,
        ANALYSIS_ENABLED, DETECT_TERMS, DETECT_GAPS, SUMMARY_MODE, SUMMARY_POINTS, SUMMARY_ENGINE,
        RAW_HOURS, DENOISED_HOURS, TEXT_DAYS, AUTO_CLEANUP, CLEANUP_SCHEDULE, KEEP_BLOCKS, LOW_SPACE_MB,
        CONCURRENCY, THERMAL_PAUSE, THERMAL_LEVEL, PAUSE_BATT, USE_NNAPI, NUM_THREADS, PERF_PROFILE, BG_DUTY,
        GUIDE_AUTOSTART, GUIDE_BATTERY, GUIDE_LOCK
    )
}

@Suppress("UNCHECKED_CAST")
fun <T> Preferences.read(d: Def<T>): T = when (d) {
    is Def.B -> this[booleanPreferencesKey(d.key)] ?: d.default
    is Def.I -> this[intPreferencesKey(d.key)] ?: d.default
    is Def.F -> this[floatPreferencesKey(d.key)] ?: d.default
    is Def.S -> this[stringPreferencesKey(d.key)] ?: d.default
} as T

fun MutablePreferences.write(d: Def<*>, v: Any) {
    when (d) {
        is Def.B -> this[booleanPreferencesKey(d.key)] = v as Boolean
        is Def.I -> this[intPreferencesKey(d.key)] = v as Int
        is Def.F -> this[floatPreferencesKey(d.key)] = v as Float
        is Def.S -> this[stringPreferencesKey(d.key)] = v as String
    }
}

fun MutablePreferences.clearDef(d: Def<*>) {
    when (d) {
        is Def.B -> remove(booleanPreferencesKey(d.key))
        is Def.I -> remove(intPreferencesKey(d.key))
        is Def.F -> remove(floatPreferencesKey(d.key))
        is Def.S -> remove(stringPreferencesKey(d.key))
    }
}

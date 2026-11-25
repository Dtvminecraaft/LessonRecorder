package com.example.lessonrecorder.data.models

import androidx.annotation.StringRes
import com.example.lessonrecorder.R

enum class DlStatus { IDLE, DOWNLOADING, EXTRACTING, DONE, ERROR }
data class DlState(val status: DlStatus = DlStatus.IDLE, val progress: Float = 0f, val message: String = "")

/** language: код языка или "*" для моделей, нужных всем языкам. target: файл или папка внутри filesDir/models/. */
data class ModelSpec(
    val id: String, val language: String, @StringRes val titleRes: Int,
    val url: String, val target: String, val archive: Boolean
)

object ModelCatalog {
    private const val REL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"

    val SILERO = ModelSpec("silero_vad", "*", R.string.model_silero,
        "https://github.com/snakers4/silero-vad/raw/master/src/silero_vad/data/silero_vad.onnx", "silero_vad.onnx", false)
    val GIGAAM_RU = ModelSpec("gigaam_v3_rnnt_punct_ru", "ru", R.string.model_gigaam_ru,
        REL + "sherpa-onnx-nemo-transducer-punct-giga-am-v3-russian-2025-12-16.tar.bz2", "gigaam_ru", true)

    val GEMMA4 = ModelSpec("gemma4_e2b_q3", "*", R.string.model_gemma4,
        "https://huggingface.co/unsloth/gemma-4-E2B-it-GGUF/resolve/main/gemma-4-E2B-it-Q3_K_M.gguf?download=true",
        "gemma-4-E2B-it-Q3_K_M.gguf", false)

    val ALL = listOf(SILERO, GIGAAM_RU, GEMMA4)
    fun forLanguage(lang: String) = ALL.filter { it.language == lang || it.language == "*" }
}

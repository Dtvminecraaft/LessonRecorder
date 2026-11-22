package com.example.lessonrecorder.data.prefs

import androidx.annotation.StringRes
import com.example.lessonrecorder.R

enum class SettingsSection(@StringRes val titleRes: Int) {
    RECORDING(R.string.sec_recording), VAD(R.string.sec_vad), DENOISE(R.string.sec_denoise),
    STT(R.string.sec_stt), POSTPROCESS(R.string.sec_postprocess), ANALYSIS(R.string.sec_analysis),
    STORAGE(R.string.sec_storage), PERFORMANCE(R.string.sec_performance), XIAOMI(R.string.sec_xiaomi)
}

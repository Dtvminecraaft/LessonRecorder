package com.example.lessonrecorder.data.model

import java.io.File

/** id = путь относительно lessons/, напр. "2026-11-21/09-30_Математика". */
data class Lesson(val id: String, val dir: File, val meta: Meta) {
    val raw get() = File(dir, "raw.wav")
    fun stage(name: String) = StageStatus.of(meta.stages[name])
}

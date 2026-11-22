package com.example.lessonrecorder.util

import android.content.Context
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.db.LessonEntity
import com.example.lessonrecorder.service.RecordingState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Восстановление *_recording.wav после аварийного завершения. */
@Singleton
class RecoveryManager @Inject constructor(@ApplicationContext private val ctx: Context, private val dao: LessonDao) {
    /** Файлы < 1 КБ: UI предлагает удалить. */
    val tiny = MutableStateFlow<List<File>>(emptyList())

    suspend fun recover() = withContext(Dispatchers.IO) {
        if (RecordingState.state.value.active) return@withContext
        val root = FileUtils.root(ctx)
        val small = mutableListOf<File>()
        root.walkTopDown().maxDepth(4).filter { it.isFile && it.name.endsWith(WavUtils.REC_SUFFIX) }.toList().forEach { f ->
            if (f.length() < WavUtils.MIN_VALID_BYTES) { small += f; return@forEach }
            WavUtils.fixSizes(f)                                             // ChunkSize@4, Subchunk2Size@40
            val wav = File(f.parentFile, f.name.removeSuffix(WavUtils.REC_SUFFIX) + ".wav")  // HH-mm_<Subject>.wav
            if (!f.renameTo(wav)) return@forEach
            val dur = WavUtils.durationSec(wav)
            val base = wav.nameWithoutExtension
            val l = FileUtils.adopt(root, wav, base.substringAfter('_', base), wav.lastModified() - dur * 1000L, dur)
            dao.upsert(LessonEntity.of(l.id, l.meta))
        }
        tiny.value = small
    }

    fun deleteTiny() { tiny.value.forEach { it.delete() }; tiny.value = emptyList() }
}

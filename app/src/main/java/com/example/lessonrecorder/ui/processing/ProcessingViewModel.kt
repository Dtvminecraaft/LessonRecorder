package com.example.lessonrecorder.ui.processing

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.domain.pipeline.ProcessingState
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.worker.ProcessingWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ProcessingViewModel @Inject constructor(
    @ApplicationContext ctx: Context, dao: LessonDao, private val wm: WorkManager
) : ViewModel() {
    data class Item(val lesson: Lesson, val work: WorkInfo.State?)

    private val root = FileUtils.root(ctx)
    val progress = ProcessingState.map
    val items = combine(dao.observeAll(), wm.getWorkInfosByTagFlow(ProcessingWorker.TAG)) { ls, ws ->
        val active = ws.filter { !it.state.isFinished }.mapNotNull { w ->
            w.tags.firstOrNull { it.startsWith("lesson:") }?.removePrefix("lesson:")?.let { it to w.state }
        }.toMap()
        ls.map { it.toLesson(root) }
            .filter { it.id in active || it.meta.stages.containsValue("running") }
            .map { Item(it, active[it.id]) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun cancel(id: String) { wm.cancelUniqueWork("process_$id") }
}

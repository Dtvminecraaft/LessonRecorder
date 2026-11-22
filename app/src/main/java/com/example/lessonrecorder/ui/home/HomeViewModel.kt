package com.example.lessonrecorder.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.model.StageStatus
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.ProcessingState
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.util.RecoveryManager
import com.example.lessonrecorder.worker.ProcessingWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val dao: LessonDao,
    private val repo: SettingsRepository,
    private val recovery: RecoveryManager,
    private val wm: WorkManager
) : ViewModel() {
    private val root = FileUtils.root(ctx)
    val lessons = dao.observeAll().map { l -> l.map { it.toLesson(root) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val cfg = repo.snapshot.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null as SettingsSnapshot?)
    val tiny = recovery.tiny
    val progress = ProcessingState.map

    /** Если всё уже готово — запускаем заново: сбрасываем этапы. */
    fun process(l: Lesson) {
        viewModelScope.launch {
            if (StageStatus.NAMES.all { l.stage(it) == StageStatus.DONE || l.stage(it) == StageStatus.SKIPPED })
                FileUtils.persist(dao, l.copy(meta = l.meta.copy(stages = StageStatus.initial(), error = "")))
            ProcessingWorker.enqueue(wm, l.id)
        }
    }

    fun processAll() = lessons.value
        .filter { l -> StageStatus.NAMES.any { l.stage(it) != StageStatus.DONE && l.stage(it) != StageStatus.SKIPPED } }
        .filter { it.raw.exists() || FileUtils.denoisedOf(it.dir) != null }
        .forEach { process(it) }

    fun toggleKeep(l: Lesson) = viewModelScope.launch { FileUtils.persist(dao, l.copy(meta = l.meta.copy(keep = !l.meta.keep))) }

    fun delete(l: Lesson) = viewModelScope.launch(Dispatchers.IO) {
        wm.cancelUniqueWork("process_${l.id}"); l.dir.deleteRecursively(); dao.delete(l.id)
    }

    fun deleteTiny() = recovery.deleteTiny()

    fun dismissGuide() = viewModelScope.launch {
        repo.set(K.GUIDE_AUTOSTART, false); repo.set(K.GUIDE_BATTERY, false); repo.set(K.GUIDE_LOCK, false)
    }
}

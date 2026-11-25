package com.example.lessonrecorder.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.model.StageStatus
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import com.example.lessonrecorder.domain.pipeline.ProcessingState
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.util.RecoveryManager
import com.example.lessonrecorder.worker.ImportWorker
import com.example.lessonrecorder.worker.ProcessingWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ImportUi {
    data object Idle : ImportUi
    data class Running(val progress: Float) : ImportUi
    data class Error(val msg: String) : ImportUi
}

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

    /** Состояние фоновой загрузки аудио (ImportWorker). */
    val importUi: StateFlow<ImportUi> = wm.getWorkInfosByTagFlow(ImportWorker.TAG).map { infos ->
        val run = infos.firstOrNull { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
        val ui: ImportUi = if (run != null) ImportUi.Running(run.progress.getFloat(ImportWorker.KEY_PROGRESS, 0f))
        else infos.firstOrNull { it.state == WorkInfo.State.FAILED }
            ?.let { ImportUi.Error(it.outputData.getString("error") ?: "Ошибка") } ?: ImportUi.Idle
        ui
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ImportUi.Idle)

    init { wm.pruneWork() }   // убираем завершённые задачи, чтобы старые ошибки не всплывали

    /** Если всё уже готово — запускаем заново: сбрасываем этапы. */
    fun process(l: Lesson) {
        viewModelScope.launch {
            if (StageStatus.NAMES.all { l.stage(it) == StageStatus.DONE || l.stage(it) == StageStatus.SKIPPED })
                FileUtils.persist(dao, l.copy(meta = l.meta.copy(stages = StageStatus.initial(), error = "", warning = "")))
            ProcessingWorker.enqueue(wm, l.id)
        }
    }

    fun processAll() = lessons.value
        .filter { l -> StageStatus.NAMES.any { l.stage(it) != StageStatus.DONE && l.stage(it) != StageStatus.SKIPPED } }
        .filter { it.raw.exists() || FileUtils.denoisedOf(it.dir) != null }
        .forEach { process(it) }

    /** Загрузка идёт в фоне (в т.ч. при выключенном экране); после неё урок сам встаёт в очередь обработки. */
    fun importAudio(uri: Uri, subject: String) {
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        wm.enqueue(OneTimeWorkRequestBuilder<ImportWorker>()
            .setInputData(workDataOf(ImportWorker.KEY_URI to uri.toString(), ImportWorker.KEY_SUBJECT to subject))
            .addTag(ImportWorker.TAG).build())
    }

    fun cancelImport() { wm.cancelAllWorkByTag(ImportWorker.TAG) }
    fun dismissImportError() { wm.pruneWork() }

    fun toggleKeep(l: Lesson) = viewModelScope.launch { FileUtils.persist(dao, l.copy(meta = l.meta.copy(keep = !l.meta.keep))) }

    fun delete(l: Lesson) = viewModelScope.launch(Dispatchers.IO) {
        wm.cancelUniqueWork("process_${l.id}"); l.dir.deleteRecursively(); dao.delete(l.id)
    }

    fun deleteTiny() = recovery.deleteTiny()

    fun dismissGuide() = viewModelScope.launch {
        repo.set(K.GUIDE_AUTOSTART, false); repo.set(K.GUIDE_BATTERY, false); repo.set(K.GUIDE_LOCK, false)
    }
}

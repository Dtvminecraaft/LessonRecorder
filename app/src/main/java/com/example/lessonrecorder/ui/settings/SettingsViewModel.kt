package com.example.lessonrecorder.ui.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.models.ModelDownloader
import com.example.lessonrecorder.data.models.ModelSpec
import com.example.lessonrecorder.data.prefs.Def
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.data.prefs.SettingsSection
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.worker.ProcessingWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val repo: SettingsRepository,
    private val dao: LessonDao,
    private val wm: WorkManager,
    private val downloader: ModelDownloader
) : ViewModel() {
    val prefs = repo.raw.stateIn(viewModelScope, SharingStarted.Eagerly, emptyPreferences())

    private fun listModels() = FileUtils.models(ctx).listFiles()?.map { it.name }?.sorted().orEmpty()
    val models = MutableStateFlow(listModels())
    val copying = MutableStateFlow(false)
    val dl = downloader.state
    init { viewModelScope.launch { dl.collect { models.value = listModels() } } }
    fun download(m: ModelSpec) = downloader.start(m)
    fun cancelDownload(m: ModelSpec) = downloader.cancel(m.id)
    fun deleteModel(m: ModelSpec) = viewModelScope.launch(Dispatchers.IO) { downloader.delete(m) }

    /** Копирует выбранные файлы моделей в filesDir/models/. */
    fun importModels(uris: List<Uri>) = viewModelScope.launch(Dispatchers.IO) {
        copying.value = true
        val dir = FileUtils.models(ctx)
        try { uris.forEach { u ->
            val name = ctx.contentResolver.query(u, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i) else null
            } ?: return@forEach
            ctx.contentResolver.openInputStream(u)?.use { inp ->
                File(dir, File(name).name).outputStream().use { out -> inp.copyTo(out) }
            }
        } } finally { copying.value = false }
        models.value = listModels()
    }

    fun <T : Any> set(d: Def<T>, v: T) = viewModelScope.launch { repo.set(d, v) }
    fun reset(d: Def<*>) = viewModelScope.launch { repo.reset(d) }
    fun resetSection(s: SettingsSection) = viewModelScope.launch { repo.resetSection(s) }
    fun resetAll() = viewModelScope.launch { repo.resetAll() }

    fun deleteAll() = viewModelScope.launch(Dispatchers.IO) {
        wm.cancelAllWorkByTag(ProcessingWorker.TAG)
        FileUtils.deleteAll(ctx); dao.clear()
    }
}

package com.example.lessonrecorder.ui.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.prefs.Def
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.data.prefs.SettingsSection
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.worker.ProcessingWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val repo: SettingsRepository,
    private val dao: LessonDao,
    private val wm: WorkManager
) : ViewModel() {
    val prefs = repo.raw.stateIn(viewModelScope, SharingStarted.Eagerly, emptyPreferences())

    fun <T : Any> set(d: Def<T>, v: T) = viewModelScope.launch { repo.set(d, v) }
    fun reset(d: Def<*>) = viewModelScope.launch { repo.reset(d) }
    fun resetSection(s: SettingsSection) = viewModelScope.launch { repo.resetSection(s) }
    fun resetAll() = viewModelScope.launch { repo.resetAll() }

    fun deleteAll() = viewModelScope.launch(Dispatchers.IO) {
        wm.cancelAllWorkByTag(ProcessingWorker.TAG)
        FileUtils.deleteAll(ctx); dao.clear()
    }
}

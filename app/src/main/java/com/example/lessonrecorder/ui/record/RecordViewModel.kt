package com.example.lessonrecorder.ui.record

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.service.RecordingService
import com.example.lessonrecorder.service.RecordingState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RecordViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context, dao: LessonDao, repo: SettingsRepository
) : ViewModel() {
    val state: StateFlow<RecordingState.S> = RecordingState.state
    val suggestions = MutableStateFlow<List<String>>(emptyList())

    init { viewModelScope.launch { if (repo.current()[K.AUTO_SUBJECT]) suggestions.value = dao.recentSubjects() } }

    fun start(subject: String) {
        // Android 14+: проверяем FOREGROUND_SERVICE_MICROPHONE до старта сервиса
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.FOREGROUND_SERVICE_MICROPHONE) != PackageManager.PERMISSION_GRANTED) {
            RecordingState.state.update { it.copy(warning = ctx.getString(R.string.warn_no_permission)) }
            return
        }
        ContextCompat.startForegroundService(ctx, Intent(ctx, RecordingService::class.java)
            .setAction(RecordingService.ACTION_START).putExtra(RecordingService.EXTRA_SUBJECT, subject.trim()))
    }

    fun stop() { ctx.startService(Intent(ctx, RecordingService::class.java).setAction(RecordingService.ACTION_STOP)) }
}

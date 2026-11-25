package com.example.lessonrecorder.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PerfViewModel @Inject constructor(private val repo: SettingsRepository) : ViewModel() {
    val profile = repo.snapshot.map { it[K.PERF_PROFILE] }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "background")
    fun set(p: String) { viewModelScope.launch { repo.set(K.PERF_PROFILE, p) } }
}

/** Переключатель скорости обработки: тихо (медленно) / средне / быстро. */
@Composable
fun PerfModeSelector(vm: PerfViewModel = hiltViewModel()) {
    val cur by vm.profile.collectAsStateWithLifecycle()
    val pad = PaddingValues(horizontal = 4.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.perf_title), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("background" to R.string.perf_slow, "balanced" to R.string.perf_mid, "fast" to R.string.perf_fast).forEach { (key, label) ->
                if (cur == key) Button(onClick = { vm.set(key) }, modifier = Modifier.weight(1f), contentPadding = pad) { Text(stringResource(label), maxLines = 1) }
                else OutlinedButton(onClick = { vm.set(key) }, modifier = Modifier.weight(1f), contentPadding = pad) { Text(stringResource(label), maxLines = 1) }
            }
        }
        Text(stringResource(when (cur) {
            "fast" -> R.string.perf_hint_fast
            "balanced" -> R.string.perf_hint_mid
            else -> R.string.perf_hint_slow
        }), style = MaterialTheme.typography.bodySmall)
    }
}

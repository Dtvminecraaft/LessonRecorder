package com.example.lessonrecorder.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.model.StageStatus
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.ui.settings.openAutostartSettings
import com.example.lessonrecorder.ui.settings.openBatterySettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val STAGE_RES = mapOf(
    "denoise" to R.string.st_denoise, "vad" to R.string.st_vad, "stt" to R.string.st_stt,
    "correct" to R.string.st_correct, "analyze" to R.string.st_analyze, "summarize" to R.string.st_summarize
)

fun stageIcon(s: StageStatus) = when (s) {
    StageStatus.DONE -> "✓"; StageStatus.RUNNING -> "⏳"; StageStatus.FAILED -> "✗"
    StageStatus.SKIPPED -> "–"; StageStatus.PENDING -> "·"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onRecord: () -> Unit, onOpen: (String) -> Unit, onSettings: () -> Unit, onProcessing: () -> Unit,
    vm: HomeViewModel = hiltViewModel()
) {
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val tiny by vm.tiny.collectAsStateWithLifecycle()
    val cfg by vm.cfg.collectAsStateWithLifecycle()
    var del by remember { mutableStateOf<Lesson?>(null) }
    val ctx = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.app_name)) }, actions = {
                TextButton(onClick = vm::processAll) { Text("▶▶") }
                TextButton(onClick = onProcessing) { Text("⏳") }
                TextButton(onClick = onSettings) { Text("⚙") }
            })
        },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = onRecord) { Text("🎙 " + stringResource(R.string.record)) } }
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val c = cfg
            if (c != null && (c[K.GUIDE_AUTOSTART] || c[K.GUIDE_BATTERY] || c[K.GUIDE_LOCK])) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(stringResource(R.string.guide_title), style = MaterialTheme.typography.titleSmall)
                        if (c[K.GUIDE_AUTOSTART]) Text(stringResource(R.string.guide_autostart))
                        if (c[K.GUIDE_BATTERY]) Text(stringResource(R.string.guide_battery))
                        if (c[K.GUIDE_LOCK]) Text(stringResource(R.string.guide_lock))
                        Row {
                            TextButton(onClick = { openAutostartSettings(ctx) }) { Text(stringResource(R.string.open_autostart)) }
                            TextButton(onClick = { openBatterySettings(ctx) }) { Text(stringResource(R.string.open_battery)) }
                            TextButton(onClick = vm::dismissGuide) { Text(stringResource(R.string.hide)) }
                        }
                    }
                }
            }
            if (lessons.isEmpty()) item { Text(stringResource(R.string.empty_lessons)) }
            items(lessons, key = { it.id }) { l ->
                LessonCard(l, { onOpen(l.id) }, { vm.process(l) }, { vm.toggleKeep(l) }, { del = l })
            }
        }
    }

    del?.let { l ->
        AlertDialog(
            onDismissRequest = { del = null },
            title = { Text(stringResource(R.string.confirm_delete_title)) },
            text = { Text(l.meta.subject) },
            confirmButton = { TextButton(onClick = { vm.delete(l); del = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { del = null }) { Text(stringResource(R.string.cancel)) } })
    }
    if (tiny.isNotEmpty()) AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.tiny_title)) },
        text = { Text(stringResource(R.string.tiny_text, tiny.size)) },
        confirmButton = { TextButton(onClick = vm::deleteTiny) { Text(stringResource(R.string.delete)) } })
}

@Composable
private fun LessonCard(l: Lesson, onOpen: () -> Unit, onProcess: () -> Unit, onKeep: () -> Unit, onDelete: () -> Unit) {
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()) }
    val ctx = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(l.meta.subject, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.lesson_info, fmt.format(Date(l.meta.createdAt)), l.meta.durationSec / 60,
                l.meta.stats.rawSizeMb + l.meta.stats.denoisedSizeMb), style = MaterialTheme.typography.bodySmall)
            Text(StageStatus.NAMES.joinToString("  ") { "${ctx.getString(STAGE_RES.getValue(it))} ${stageIcon(l.stage(it))}" },
                style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = onProcess) { Text("▶") }
                TextButton(onClick = onOpen) { Text("📄") }
                TextButton(onClick = onKeep) { Text(if (l.meta.keep) "⭐" else "☆") }
                TextButton(onClick = onDelete) { Text("🗑") }
            }
        }
    }
}

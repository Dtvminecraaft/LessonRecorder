package com.example.lessonrecorder.ui.home

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.model.StageStatus
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.domain.pipeline.ProcessingState
import com.example.lessonrecorder.ui.common.PerfModeSelector
import com.example.lessonrecorder.ui.settings.openAutostartSettings
import com.example.lessonrecorder.util.AudioDecoder
import com.example.lessonrecorder.ui.settings.openBatterySettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val STAGE_RES = mapOf(
    "denoise" to R.string.st_denoise, "vad" to R.string.st_vad, "stt" to R.string.st_stt,
    "correct" to R.string.st_correct, "analyze" to R.string.st_analyze, "summarize" to R.string.st_summarize
)

val STAGE_FULL = mapOf(
    "denoise" to R.string.stf_denoise, "vad" to R.string.stf_vad, "stt" to R.string.stf_stt,
    "correct" to R.string.stf_correct, "analyze" to R.string.stf_analyze, "summarize" to R.string.stf_summarize
)

fun stageIcon(s: StageStatus) = when (s) {
    StageStatus.DONE -> "✓"; StageStatus.RUNNING -> "⏳"; StageStatus.FAILED -> "✗"
    StageStatus.SKIPPED -> "–"; StageStatus.PENDING -> "·"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onRecord: () -> Unit, onOpen: (String) -> Unit, onSettings: () -> Unit, onProcessing: () -> Unit, onAbout: () -> Unit,
    vm: HomeViewModel = hiltViewModel()
) {
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val tiny by vm.tiny.collectAsStateWithLifecycle()
    val cfg by vm.cfg.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val importUi by vm.importUi.collectAsStateWithLifecycle()
    var del by remember { mutableStateOf<Lesson?>(null) }
    val ctx = LocalContext.current
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var pendingName by remember { mutableStateOf("") }
    var ignoringBattery by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        ignoringBattery = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
        onPauseOrDispose {}
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pendingUri = uri; pendingName = AudioDecoder.displayName(ctx, uri) }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
        bottomBar = {
            Column {
                Button(
                    onClick = onRecord,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(72.dp)
                ) { Text("🎙 " + stringResource(R.string.rec_start), style = MaterialTheme.typography.titleLarge) }
                NavigationBar {
                    NavigationBarItem(selected = true, onClick = {}, icon = { Text("📋") }, label = { Text(stringResource(R.string.nav_lessons)) })
                    NavigationBarItem(selected = false, onClick = onProcessing, icon = { Text("⏳") }, label = { Text(stringResource(R.string.nav_processing)) })
                    NavigationBarItem(selected = false, onClick = onSettings, icon = { Text("⚙") }, label = { Text(stringResource(R.string.nav_settings)) })
                    NavigationBarItem(selected = false, onClick = onAbout, icon = { Text("ℹ") }, label = { Text(stringResource(R.string.nav_about)) })
                }
            }
        }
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
            item { PerfModeSelector() }
            if (!ignoringBattery) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.bg_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.bg_text), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure { openBatterySettings(ctx) }
                        }) { Text(stringResource(R.string.bg_allow)) }
                    }
                }
            }
            val iu = importUi
            if (iu is ImportUi.Running) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.import_decoding))
                        LinearProgressIndicator(progress = { iu.progress }, modifier = Modifier.fillMaxWidth())
                        Text("${(iu.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = vm::cancelImport) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("📥 " + stringResource(R.string.import_audio))
                }
            }
            if (lessons.any { l -> StageStatus.NAMES.any { l.stage(it) != StageStatus.DONE && l.stage(it) != StageStatus.SKIPPED } }) item {
                OutlinedButton(onClick = vm::processAll, modifier = Modifier.fillMaxWidth()) { Text("▶ " + stringResource(R.string.process_all)) }
            }
            if (lessons.isEmpty()) item { Text(stringResource(R.string.empty_lessons)) }
            items(lessons, key = { it.id }) { l ->
                LessonCard(l, progress[l.id], { onOpen(l.id) }, { vm.process(l) }, { vm.toggleKeep(l) }, { del = l })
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
    pendingUri?.let { u ->
        AlertDialog(
            onDismissRequest = { pendingUri = null },
            title = { Text(stringResource(R.string.import_title)) },
            text = { OutlinedTextField(pendingName, { pendingName = it }, singleLine = true, label = { Text(stringResource(R.string.import_subject)) }) },
            confirmButton = {
                TextButton(onClick = {
                    vm.importAudio(u, pendingName.ifBlank { ctx.getString(R.string.default_subject) }); pendingUri = null
                }) { Text(stringResource(R.string.import_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pendingUri = null }) { Text(stringResource(R.string.cancel)) } })
    }
    when (val s = importUi) {
        is ImportUi.Error -> AlertDialog(
            onDismissRequest = vm::dismissImportError,
            title = { Text(stringResource(R.string.import_error_title)) },
            text = { Text(s.msg) },
            confirmButton = { TextButton(onClick = vm::dismissImportError) { Text(stringResource(R.string.ok)) } })
        else -> {}
    }
    if (tiny.isNotEmpty()) AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.tiny_title)) },
        text = { Text(stringResource(R.string.tiny_text, tiny.size)) },
        confirmButton = { TextButton(onClick = vm::deleteTiny) { Text(stringResource(R.string.delete)) } })
}

@Composable
private fun StatusBlock(l: Lesson, p: ProcessingState.P?) {
    val running = StageStatus.NAMES.firstOrNull { l.stage(it) == StageStatus.RUNNING }
    val failed = StageStatus.NAMES.firstOrNull { l.stage(it) == StageStatus.FAILED }
    when {
        p != null || running != null -> {
            val stage = p?.stage ?: running ?: "denoise"
            val stagePct = ((p?.stageFraction ?: 0f) * 100).toInt()
            val overall = p?.overall ?: 0f
            Text(stringResource(R.string.status_running_stage, stringResource(STAGE_FULL.getValue(stage)), stagePct),
                style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { overall }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.proc_overall, (overall * 100).toInt()), style = MaterialTheme.typography.bodySmall)
        }
        failed != null -> Column {
            Text(stringResource(R.string.status_failed, stringResource(STAGE_FULL.getValue(failed))), color = MaterialTheme.colorScheme.error)
            if (l.meta.error.isNotBlank()) Text(l.meta.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        StageStatus.NAMES.all { l.stage(it) == StageStatus.DONE || l.stage(it) == StageStatus.SKIPPED } ->
            Text(stringResource(R.string.status_done))
        else -> Text(stringResource(R.string.status_waiting))
    }
    if (l.meta.warning.isNotBlank()) Text("⚠ " + l.meta.warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
}

@Composable
private fun LessonCard(l: Lesson, p: ProcessingState.P?, onOpen: () -> Unit, onProcess: () -> Unit, onKeep: () -> Unit, onDelete: () -> Unit) {
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()) }
    val ctx = LocalContext.current
    val allDone = StageStatus.NAMES.all { l.stage(it) == StageStatus.DONE || l.stage(it) == StageStatus.SKIPPED }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(l.meta.subject, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.lesson_info, fmt.format(Date(l.meta.createdAt)), l.meta.durationSec / 60,
                l.meta.stats.rawSizeMb + l.meta.stats.denoisedSizeMb), style = MaterialTheme.typography.bodySmall)
            StatusBlock(l, p)
            Text(stringResource(R.string.stages_label) + ": " +
                StageStatus.NAMES.joinToString("  ") { "${ctx.getString(STAGE_RES.getValue(it))} ${stageIcon(l.stage(it))}" },
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth()) {
                TextButton(onClick = onProcess, modifier = Modifier.weight(1f)) { Text("▶ " + stringResource(if (allDone) R.string.btn_reprocess else R.string.btn_process)) }
                TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) { Text("📄 " + stringResource(R.string.btn_open)) }
            }
            Row(Modifier.fillMaxWidth()) {
                TextButton(onClick = onKeep, modifier = Modifier.weight(1f)) {
                    Text((if (l.meta.keep) "⭐ " else "☆ ") + stringResource(R.string.btn_keep))
                }
                TextButton(onClick = onDelete, modifier = Modifier.weight(1f)) { Text("🗑 " + stringResource(R.string.delete)) }
            }
        }
    }
}

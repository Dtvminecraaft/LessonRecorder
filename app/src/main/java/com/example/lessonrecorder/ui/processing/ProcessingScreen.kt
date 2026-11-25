package com.example.lessonrecorder.ui.processing

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.model.StageStatus
import com.example.lessonrecorder.ui.common.PerfModeSelector
import com.example.lessonrecorder.ui.home.STAGE_FULL
import com.example.lessonrecorder.ui.home.stageIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProcessingScreen(onBack: () -> Unit, vm: ProcessingViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val prog by vm.progress.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.processing)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("←") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { PerfModeSelector() }
            if (items.isEmpty()) item { Text(stringResource(R.string.nothing_processing)) }
            items(items, key = { it.lesson.id }) { (l, w) ->
                val p = prog[l.id]
                val done = StageStatus.NAMES.count { l.stage(it) == StageStatus.DONE || l.stage(it) == StageStatus.SKIPPED }
                val overall = p?.overall ?: (done / StageStatus.NAMES.size.toFloat())
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(l.meta.subject, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(if (w == WorkInfo.State.ENQUEUED && p == null) R.string.queued else R.string.running))
                        if (p != null) Text(stringResource(R.string.status_running_stage,
                            stringResource(STAGE_FULL.getValue(p.stage)), (p.stageFraction * 100).toInt()))
                        LinearProgressIndicator(progress = { overall }, modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.proc_overall, (overall * 100).toInt()), style = MaterialTheme.typography.bodySmall)
                        StageStatus.NAMES.forEach { n ->
                            val extra = p?.takeIf { it.stage == n }?.let { " — ${(it.stageFraction * 100).toInt()}%" } ?: ""
                            Text("${stageIcon(l.stage(n))} ${ctx.getString(STAGE_FULL.getValue(n))}$extra", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { vm.cancel(l.id) }) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }
    }
}

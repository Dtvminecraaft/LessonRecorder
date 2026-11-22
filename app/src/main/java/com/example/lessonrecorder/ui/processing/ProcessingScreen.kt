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
import com.example.lessonrecorder.ui.home.STAGE_RES
import com.example.lessonrecorder.ui.home.stageIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProcessingScreen(onBack: () -> Unit, vm: ProcessingViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.processing) ) },
            navigationIcon = { TextButton(onClick = onBack) { Text("←") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (items.isEmpty()) item { Text(stringResource(R.string.nothing_processing)) }
            items(items, key = { it.lesson.id }) { (l, w) ->
                val done = StageStatus.NAMES.count { l.stage(it) == StageStatus.DONE || l.stage(it) == StageStatus.SKIPPED }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(l.meta.subject, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(if (w == WorkInfo.State.ENQUEUED) R.string.queued else R.string.running))
                        LinearProgressIndicator(progress = { done / StageStatus.NAMES.size.toFloat() }, modifier = Modifier.fillMaxWidth())
                        StageStatus.NAMES.forEach {
                            Text("${stageIcon(l.stage(it))} ${ctx.getString(STAGE_RES.getValue(it))}", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { vm.cancel(l.id) }) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }
    }
}

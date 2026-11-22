package com.example.lessonrecorder.ui.record

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.lessonrecorder.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(onBack: () -> Unit, vm: RecordViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val sugg by vm.suggestions.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var subject by rememberSaveable { mutableStateOf("") }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it[Manifest.permission.RECORD_AUDIO] == true) vm.start(subject)
    }
    fun tryStart() {
        val perms = buildList { add(Manifest.permission.RECORD_AUDIO); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }
        if (perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }) vm.start(subject)
        else launcher.launch(perms.toTypedArray())
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.record)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("←") } })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth(), enabled = !st.active, singleLine = true,
                label = { Text(stringResource(R.string.subject_hint)) })
            if (!st.active && sugg.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sugg) { s -> OutlinedButton(onClick = { subject = s }) { Text(s) } }
            }
            Text("%d:%02d:%02d".format(st.elapsedSec / 3600, st.elapsedSec / 60 % 60, st.elapsedSec % 60),
                style = MaterialTheme.typography.displayMedium)
            LinearProgressIndicator(progress = { st.level.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            if (st.fileName.isNotEmpty()) Text(st.fileName, style = MaterialTheme.typography.bodySmall)
            st.warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            st.saved?.let { if (!st.active) Text(stringResource(R.string.saved, it)) }
            if (st.active) Button(onClick = vm::stop, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.rec_stop)) }
            else Button(onClick = ::tryStart, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.rec_start)) }
        }
    }
}

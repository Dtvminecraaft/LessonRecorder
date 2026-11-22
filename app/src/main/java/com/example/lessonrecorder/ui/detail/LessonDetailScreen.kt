package com.example.lessonrecorder.ui.detail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.lessonrecorder.R
import com.example.lessonrecorder.util.FileUtils

private val TABS = listOf(R.string.tab_transcript, R.string.tab_analysis, R.string.tab_summary, R.string.tab_audio)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonDetailScreen(onBack: () -> Unit, vm: LessonDetailViewModel = hiltViewModel()) {
    val lesson by vm.lesson.collectAsStateWithLifecycle()
    val texts by vm.texts.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(topBar = {
        TopAppBar(title = { Text(lesson?.meta?.subject.orEmpty()) },
            navigationIcon = { TextButton(onClick = onBack) { Text("←") } })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t)) }) }
            }
            when (tab) {
                0 -> if (texts.transcript.isEmpty()) Empty() else SelectionContainer {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(texts.transcript) { Text(it) }
                    }
                }
                1 -> TextBlock(texts.analysis)
                2 -> TextBlock(texts.summary)
                else -> AudioTab(vm)
            }
        }
    }
}

@Composable private fun Empty() = Text(stringResource(R.string.no_data), Modifier.padding(16.dp))

@Composable
private fun TextBlock(t: String) {
    if (t.isBlank()) Empty()
    else SelectionContainer { Text(t, Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) }
}

@Composable
private fun AudioTab(vm: LessonDetailViewModel) {
    val files by vm.audio.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    val pos by vm.pos.collectAsStateWithLifecycle()
    val dur by vm.dur.collectAsStateWithLifecycle()
    if (files.isEmpty()) { Text(stringResource(R.string.audio_removed), Modifier.padding(16.dp)); return }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        files.forEach { f ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${f.name} · %.1f МБ".format(FileUtils.sizeMb(f)))
                Button(onClick = { vm.toggle(f) }) { Text(if (playing == f) "⏸" else "▶") }
            }
        }
        if (playing != null) Slider(value = pos.toFloat(), onValueChange = { vm.seek(it.toInt()) }, valueRange = 0f..dur.toFloat())
    }
}

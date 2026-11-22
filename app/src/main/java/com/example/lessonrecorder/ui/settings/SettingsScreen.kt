package com.example.lessonrecorder.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.models.DlState
import com.example.lessonrecorder.data.models.DlStatus
import com.example.lessonrecorder.data.models.ModelCatalog
import com.example.lessonrecorder.data.prefs.*

private fun launch(ctx: Context, i: Intent) {
    runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

fun openAutostartSettings(ctx: Context) = launch(ctx, Intent().setComponent(
    ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")))

fun openBatterySettings(ctx: Context) = launch(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

private fun label(ctx: Context, key: String): String =
    ctx.resources.getIdentifier("s_$key", "string", ctx.packageName).let { if (it == 0) key else ctx.getString(it) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val p by vm.prefs.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var edit by remember { mutableStateOf<Def<*>?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }   // "reset" | "delete"
    val models by vm.models.collectAsStateWithLifecycle()
    val dl by vm.dl.collectAsStateWithLifecycle()
    val lang = p.read(SettingsKeys.STT_LANG)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.importModels(it) }

    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.settings)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("←") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            SettingsSection.values().forEach { sec ->
                item(key = "h_${sec.name}") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(sec.titleRes), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary)
                        TextButton(onClick = { vm.resetSection(sec) }) { Text(stringResource(R.string.reset_section)) }
                    }
                }
                items(SettingsKeys.ALL.filter { it.section == sec }, key = { it.key }) { d ->
                    ListItem(
                        headlineContent = { Text(label(ctx, d.key)) },
                        supportingContent = { Text(display(ctx, p, d)) },
                        modifier = Modifier.clickable { edit = d })
                }
                if (sec == SettingsSection.XIAOMI) item(key = "xiaomi") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(stringResource(R.string.guide_lock))
                        Row {
                            TextButton(onClick = { openAutostartSettings(ctx) }) { Text(stringResource(R.string.open_autostart)) }
                            TextButton(onClick = { openBatterySettings(ctx) }) { Text(stringResource(R.string.open_battery)) }
                        }
                    }
                }
            }
            item(key = "data") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.data_section), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.models_title), style = MaterialTheme.typography.titleSmall)
                    val specs = ModelCatalog.forLanguage(lang)
                    if (specs.none { it.language != "*" }) Text(stringResource(R.string.models_no_lang, lang), style = MaterialTheme.typography.bodySmall)
                    specs.forEach { m ->
                        val st = dl[m.id] ?: DlState()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(m.titleRes))
                                Text(when (st.status) {
                                    DlStatus.DONE -> stringResource(R.string.dl_done)
                                    DlStatus.DOWNLOADING -> stringResource(R.string.dl_progress, (st.progress * 100).toInt())
                                    DlStatus.EXTRACTING -> stringResource(R.string.dl_extract)
                                    DlStatus.ERROR -> stringResource(R.string.dl_error, st.message)
                                    DlStatus.IDLE -> stringResource(R.string.dl_idle)
                                }, style = MaterialTheme.typography.bodySmall)
                                if (st.status == DlStatus.DOWNLOADING) LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
                            }
                            when (st.status) {
                                DlStatus.DOWNLOADING, DlStatus.EXTRACTING -> TextButton(onClick = { vm.cancelDownload(m) }) { Text(stringResource(R.string.cancel)) }
                                DlStatus.DONE -> TextButton(onClick = { vm.deleteModel(m) }) { Text(stringResource(R.string.delete)) }
                                else -> TextButton(onClick = { vm.download(m) }) { Text(stringResource(R.string.dl_download)) }
                            }
                        }
                    }
                    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_models)) }
                    Text(if (models.isEmpty()) stringResource(R.string.models_none) else stringResource(R.string.models_list, models.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { confirm = "reset" }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.reset_all)) }
                    OutlinedButton(onClick = { confirm = "delete" }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.delete_all)) }
                }
            }
            item(key = "about") {
                val url = stringResource(R.string.about_url)
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.about_author))
                    Text(url, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text(stringResource(R.string.about_open)) }
                }
            }
        }
    }

    edit?.let { EditDialog(it, p, vm) { edit = null } }

    when (confirm) {
        "reset" -> AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.reset_all)) },
            confirmButton = { TextButton(onClick = { vm.resetAll(); confirm = null }) { Text(stringResource(R.string.reset)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } })
        "delete" -> {
            var word by remember { mutableStateOf("") }
            val need = stringResource(R.string.delete_word)
            AlertDialog(
                onDismissRequest = { confirm = null },
                title = { Text(stringResource(R.string.delete_all)) },
                text = {
                    Column {
                        Text(stringResource(R.string.delete_all_hint))
                        OutlinedTextField(word, { word = it }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(enabled = word == need, onClick = { vm.deleteAll(); confirm = null }) { Text(stringResource(R.string.delete)) }
                },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } })
        }
    }
}

private fun display(ctx: Context, p: Preferences, d: Def<*>): String = when (d) {
    is Def.B -> ctx.getString(if (p.read(d)) R.string.on else R.string.off)
    else -> p.read(d).toString()
}

@Composable
private fun EditDialog(d: Def<*>, p: Preferences, vm: SettingsViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember(d) { mutableStateOf(p.read(d).toString()) }
    var bool by remember(d) { mutableStateOf((p.read(d) as? Boolean) ?: false) }

    fun parsed(): Any? = when (d) {
        is Def.B -> bool
        is Def.I -> text.toIntOrNull()?.takeIf { d.options != null || it in d.range }
        is Def.F -> text.toFloatOrNull()?.takeIf { it in d.min..d.max }
        is Def.S -> text
    }
    val options: List<String>? = when (d) { is Def.I -> d.options?.map { it.toString() }; is Def.S -> d.options; else -> null }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label(ctx, d.key)) },
        text = {
            Column {
                when {
                    d is Def.B -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(if (bool) R.string.on else R.string.off), Modifier.weight(1f))
                        Switch(bool, { bool = it })
                    }
                    options != null -> options.forEach { o ->
                        Row(Modifier.fillMaxWidth().clickable { text = o }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(text == o, { text = o }); Text(o)
                        }
                    }
                    else -> {
                        OutlinedTextField(text, { text = it }, singleLine = true, isError = parsed() == null)
                        when (d) {
                            is Def.I -> Text(stringResource(R.string.range_hint, d.range.first.toString(), d.range.last.toString()))
                            is Def.F -> Text(stringResource(R.string.range_hint, d.min.toString(), d.max.toString()))
                            else -> {}
                        }
                    }
                }
                TextButton(onClick = { vm.reset(d); onDismiss() }) { Text(stringResource(R.string.reset)) }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed() != null, onClick = {
                when (d) {
                    is Def.B -> vm.set(d, bool)
                    is Def.I -> vm.set(d, parsed() as Int)
                    is Def.F -> vm.set(d, parsed() as Float)
                    is Def.S -> vm.set(d, text)
                }
                onDismiss()
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

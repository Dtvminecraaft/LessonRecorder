package com.example.lessonrecorder.ui.about

import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.lessonrecorder.R

data class Author(val name: String, @StringRes val roleRes: Int, val url: String)

/** Список авторов: чтобы добавить второго, достаточно дописать запись сюда. */
val AUTHORS = listOf(
    Author("DimonTV33", R.string.about_role_author, "https://github.com/Dtvminecraaft")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.about_title)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("←") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(stringResource(R.string.about_desc)) }
            item { Text(stringResource(R.string.about_authors), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            items(AUTHORS) { a ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(a.name, style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(a.roleRes))
                        Text(a.url, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }) { Text(stringResource(R.string.about_open)) }
                    }
                }
            }
        }
    }
}

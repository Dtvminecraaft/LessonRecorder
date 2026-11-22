package com.example.lessonrecorder.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.ds by preferencesDataStore("settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val ctx: Context) {
    val raw: Flow<Preferences> = ctx.ds.data
    val snapshot: Flow<SettingsSnapshot> = raw.map { SettingsSnapshot(it) }
    suspend fun current(): SettingsSnapshot = snapshot.first()
    suspend fun <T : Any> set(d: Def<T>, v: T) { ctx.ds.edit { it.write(d, v) } }
    suspend fun reset(d: Def<*>) { ctx.ds.edit { it.clearDef(d) } }
    suspend fun resetSection(s: SettingsSection) {
        ctx.ds.edit { p -> SettingsKeys.ALL.filter { it.section == s }.forEach { p.clearDef(it) } }
    }
    suspend fun resetAll() { ctx.ds.edit { it.clear() } }
}

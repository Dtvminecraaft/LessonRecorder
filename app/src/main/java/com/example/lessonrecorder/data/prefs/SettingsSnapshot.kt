package com.example.lessonrecorder.data.prefs

import androidx.datastore.preferences.core.Preferences

/** Неизменяемый срез настроек: cfg[SettingsKeys.PRE_ROLL_MS]. */
class SettingsSnapshot(val prefs: Preferences) {
    operator fun <T> get(d: Def<T>): T = prefs.read(d)
}

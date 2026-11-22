package com.example.lessonrecorder.di

import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent

/** Системные сервисы для ThermalMonitor и RecordingService (SettingsRepository — @Inject). */
@Module
@InstallIn(SingletonComponent::class)
object SettingsModule {
    @Provides fun power(@ApplicationContext c: Context): PowerManager = c.getSystemService(PowerManager::class.java)
    @Provides fun battery(@ApplicationContext c: Context): BatteryManager = c.getSystemService(BatteryManager::class.java)
}

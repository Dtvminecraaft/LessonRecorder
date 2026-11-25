package com.example.lessonrecorder.util

import android.os.BatteryManager
import android.os.PowerManager
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsSnapshot
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ThermalMonitor @Inject constructor(private val pm: PowerManager, private val bm: BatteryManager) {
    fun isHot(level: Int = PowerManager.THERMAL_STATUS_MODERATE) = pm.currentThermalStatus >= level

    /** Пауза 60 с, пока устройство горячее (thermalThrottlePause) или батарея ниже порога без зарядки. */
    suspend fun awaitOk(cfg: SettingsSnapshot) {
        while ((cfg[K.THERMAL_PAUSE] && isHot(cfg[K.THERMAL_LEVEL])) ||
            (!bm.isCharging && bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) <= cfg[K.PAUSE_BATT])) delay(PAUSE_MS)
    }

    private companion object { const val PAUSE_MS = 60_000L }
}

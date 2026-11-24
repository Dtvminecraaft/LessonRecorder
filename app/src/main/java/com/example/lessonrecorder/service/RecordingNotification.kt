package com.example.lessonrecorder.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.lessonrecorder.MainActivity
import com.example.lessonrecorder.R

object RecordingNotification {
    const val CH_REC = "rec"
    const val CH_PROC = "proc"
    const val ID_REC = 1
    const val ID_PROC = 2
    const val ID_IMPORT = 3

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REC, ctx.getString(R.string.ch_rec), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_PROC, ctx.getString(R.string.ch_proc), NotificationManager.IMPORTANCE_LOW))
    }

    private fun open(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    fun recording(ctx: Context, text: String): Notification {
        val stop = PendingIntent.getService(ctx, 0,
            Intent(ctx, RecordingService::class.java).setAction(RecordingService.ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(ctx, CH_REC)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(ctx.getString(R.string.app_name)).setContentText(text)
            .setOngoing(true).setContentIntent(open(ctx))
            .addAction(0, ctx.getString(R.string.stop_action), stop).build()
    }

    fun processing(ctx: Context, text: String, progress: Int = -1): Notification =
        NotificationCompat.Builder(ctx, CH_PROC)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(ctx.getString(R.string.app_name)).setContentText(text)
            .setOngoing(true).setContentIntent(open(ctx))
            .apply { if (progress >= 0) setProgress(100, progress, false) }.build()
}

package com.example.lessonrecorder.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.lessonrecorder.R
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.db.LessonEntity
import com.example.lessonrecorder.data.prefs.SettingsKeys as K
import com.example.lessonrecorder.data.prefs.SettingsRepository
import com.example.lessonrecorder.util.FileUtils
import com.example.lessonrecorder.util.WavUtils
import com.example.lessonrecorder.worker.CleanupWorker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.RandomAccessFile
import javax.inject.Inject

/** Состояние записи для UI (процесс-синглтон). */
object RecordingState {
    data class S(
        val active: Boolean = false, val elapsedSec: Int = 0, val level: Float = 0f,
        val fileName: String = "", val warning: String? = null, val saved: String? = null
    )
    val state = MutableStateFlow(S())
}

@AndroidEntryPoint
class RecordingService : Service() {
    @Inject lateinit var repo: SettingsRepository
    @Inject lateinit var dao: LessonDao
    @Inject lateinit var pm: PowerManager
    @Inject lateinit var bm: BatteryManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var stopReq = false
    private var job: Job? = null
    private var wake: PowerManager.WakeLock? = null

    private class Seg(val file: File, val raf: RandomAccessFile, val subject: String, val startedAt: Long) { var bytes = 0L }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            ACTION_START -> if (job == null) begin(i.getStringExtra(EXTRA_SUBJECT).orEmpty())
            ACTION_STOP -> { stopReq = true; if (job == null) stopSelf() }
            else -> if (job == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun warn(res: Int, vararg a: Any) = RecordingState.state.update { it.copy(warning = getString(res, *a)) }

    private fun begin(subject: String) {
        stopReq = false
        val ok = granted(Manifest.permission.RECORD_AUDIO) && granted(Manifest.permission.FOREGROUND_SERVICE_MICROPHONE)
        try {
            ServiceCompat.startForeground(this, RecordingNotification.ID_REC,
                RecordingNotification.recording(this, getString(R.string.rec_starting)),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) { warn(R.string.warn_no_permission); stopSelf(); return }
        if (!ok) { warn(R.string.warn_no_permission); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return }
        RecordingState.state.value = RecordingState.S(active = true)
        job = scope.launch {
            try { record(subject.ifBlank { getString(R.string.default_subject) }) }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { warn(R.string.warn_mic_fail) }
            finally {
                wake?.takeIf { it.isHeld }?.release()
                RecordingState.state.update { it.copy(active = false, level = 0f) }
                job = null
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
            }
        }
    }

    private fun open(subject: String, sr: Int, ch: Int, bits: Int, pattern: String): Seg {
        val now = System.currentTimeMillis()
        val base = FileUtils.newBase(this, subject, now, pattern)
        val f = File(base.parentFile, base.name + WavUtils.REC_SUFFIX)
        val raf = RandomAccessFile(f, "rw")
        raf.write(WavUtils.header(sr, ch, bits, 0))
        return Seg(f, raf, subject, now)
    }

    private suspend fun finish(c: Seg, sr: Int, ch: Int, bits: Int) {
        WavUtils.writeHeader(c.raf, sr, ch, bits, c.bytes); c.raf.close()
        val wav = File(c.file.parentFile, c.file.name.removeSuffix(WavUtils.REC_SUFFIX) + ".wav")
        c.file.renameTo(wav)
        if (c.bytes < WavUtils.MIN_VALID_BYTES) { wav.delete(); return }
        val l = FileUtils.adopt(FileUtils.root(this), wav, c.subject, c.startedAt, (c.bytes / (sr * ch * bits / 8)).toInt())
        dao.upsert(LessonEntity.of(l.id, l.meta))
        RecordingState.state.update { it.copy(saved = l.id) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun record(subject: String) {
        val cfg = repo.current()
        val sr = cfg[K.SAMPLE_RATE]; val ch = cfg[K.CHANNELS]
        val bits = cfg[K.BIT_DEPTH].let { if (it > 16 && Build.VERSION.SDK_INT < 31) 16 else it }
        val enc = when (bits) {
            16 -> AudioFormat.ENCODING_PCM_16BIT
            24 -> AudioFormat.ENCODING_PCM_24BIT_PACKED
            else -> AudioFormat.ENCODING_PCM_32BIT
        }
        val mask = if (ch == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        val bps = sr * ch * bits / 8
        val root = FileUtils.root(this)
        if (FileUtils.freeMb(root) < cfg[K.MIN_FREE_MB]) { warn(R.string.warn_space); return }
        val rec = AudioRecord(MediaRecorder.AudioSource.MIC, sr, mask, enc,
            maxOf(AudioRecord.getMinBufferSize(sr, mask, enc), bps) * 2)
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); warn(R.string.warn_mic_fail); return }

        if (cfg[K.SCREEN_OFF]) wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lessonrecorder:rec").apply { acquire(WAKE_MAX_MS) }
        val pattern = cfg[K.FILENAME_PATTERN]
        var cur = open(subject, sr, ch, bits, pattern)
        val splitBytes = cfg[K.SPLIT_MB].toLong() * 1048576
        val buf = ByteArray(bps / 10)
        var total = 0L
        var lastVoice = SystemClock.elapsedRealtime()
        var lastCheck = 0L
        val nm = getSystemService(NotificationManager::class.java)
        rec.startRecording()
        try {
            while (!stopReq) {
                val n = rec.read(buf, 0, buf.size)
                if (n < 0) break
                if (n == 0) continue
                cur.raf.write(buf, 0, n); cur.bytes += n; total += n
                val lvl = WavUtils.peak(buf, n, bits, ch)
                val now = SystemClock.elapsedRealtime()
                if (lvl > VOICE_LEVEL) lastVoice = now
                RecordingState.state.update { it.copy(active = true, elapsedSec = (total / bps).toInt(), level = lvl, fileName = cur.file.name) }
                if (splitBytes > 0 && cur.bytes >= splitBytes) { finish(cur, sr, ch, bits); cur = open(subject, sr, ch, bits, pattern) }
                if (cfg[K.AUTO_STOP] && now - lastVoice > cfg[K.SILENCE_MS]) { warn(R.string.warn_silence_stop); break }
                if (now - lastCheck > CHECK_MS) {
                    lastCheck = now
                    if (!bm.isCharging && bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) <= cfg[K.BATTERY_WARN])
                        warn(R.string.warn_battery, cfg[K.BATTERY_WARN])
                    if (FileUtils.freeMb(root) < cfg[K.MIN_FREE_MB]) { warn(R.string.warn_space); break }
                    val s = (total / bps).toInt()
                    nm.notify(RecordingNotification.ID_REC, RecordingNotification.recording(this,
                        getString(R.string.rec_notif, "%d:%02d".format(s / 60, s % 60))))
                }
            }
        } finally {
            runCatching { rec.stop() }; rec.release()
            withContext(NonCancellable) {
                finish(cur, sr, ch, bits)
                // внеочередной проход очистки при нехватке места
                if (FileUtils.freeMb(root) < cfg[K.LOW_SPACE_MB])
                    WorkManager.getInstance(this@RecordingService).enqueue(OneTimeWorkRequestBuilder<CleanupWorker>().build())
            }
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        const val ACTION_START = "com.example.lessonrecorder.START"
        const val ACTION_STOP = "com.example.lessonrecorder.STOP"
        const val EXTRA_SUBJECT = "subject"
        private const val VOICE_LEVEL = 0.02f      // порог «есть звук» для autoStopOnSilence
        private const val CHECK_MS = 10_000L
        private const val WAKE_MAX_MS = 3L * 60 * 60 * 1000
    }
}

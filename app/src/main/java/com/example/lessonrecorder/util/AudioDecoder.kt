package com.example.lessonrecorder.util

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/** Декодирование любого аудио (mp3/m4a/ogg/flac/wav...) средствами Android в WAV 16 кГц, моно, 16 бит. */
object AudioDecoder {
    private const val OUT_RATE = 16000
    private const val TIMEOUT_US = 10_000L

    /** Имя файла без расширения (для названия урока). */
    fun displayName(ctx: Context, uri: Uri): String {
        val n = runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i) else null
            }
        }.getOrNull() ?: return ""
        return n.substringBeforeLast('.')
    }

    /** Возвращает длительность в секундах. alive() == false прерывает декодирование. */
    fun decodeToWav(ctx: Context, uri: Uri, out: File, onProgress: (Float) -> Unit, alive: () -> Boolean): Int {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            var track = -1; var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; fmt = f; break }
            }
            if (track < 0 || fmt == null) throw IllegalStateException("В файле нет аудиодорожки")
            ex.selectTrack(track)
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            val c = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(fmt, null, null, 0); c.start()

            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            var step = rate / OUT_RATE.toDouble()
            var acc = 0.0; var accW = 0.0
            var bytes = 0L
            val pcm = ByteBuffer.allocate(1 shl 16).order(ByteOrder.LITTLE_ENDIAN)
            val info = MediaCodec.BufferInfo()
            var inDone = false; var outDone = false

            RandomAccessFile(out, "rw").use { raf ->
                raf.setLength(0)
                raf.write(WavUtils.header(OUT_RATE, 1, 16, 0))
                fun flush() { raf.write(pcm.array(), 0, pcm.position()); bytes += pcm.position(); pcm.clear() }
                fun emit(v: Double) {
                    if (pcm.remaining() < 2) flush()
                    pcm.putShort((v.coerceIn(-1.0, 1.0) * 32767).toInt().toShort())
                }
                // ресемплинг усреднением по окну (box-фильтр): работает и для понижения, и для повышения частоты
                fun feed(x: Double) {
                    if (rate == OUT_RATE) { emit(x); return }
                    var rem = 1.0
                    while (rem > 1e-9) {
                        val take = min(rem, step - accW)
                        acc += x * take; accW += take; rem -= take
                        if (accW >= step - 1e-9) { emit(acc / accW); acc = 0.0; accW = 0.0 }
                    }
                }

                while (!outDone) {
                    if (!alive()) throw CancellationException("отменено")
                    if (!inDone) {
                        val i = c.dequeueInputBuffer(TIMEOUT_US)
                        if (i >= 0) {
                            val b = c.getInputBuffer(i)!!
                            val n = ex.readSampleData(b, 0)
                            if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                            else {
                                c.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                                if (durUs > 0) onProgress((ex.sampleTime.toFloat() / durUs).coerceIn(0f, 1f))
                                ex.advance()
                            }
                        }
                    }
                    val o = c.dequeueOutputBuffer(info, TIMEOUT_US)
                    when {
                        o >= 0 -> {
                            val b = c.getOutputBuffer(o)
                            if (b != null && info.size > 0) {
                                b.position(info.offset); b.limit(info.offset + info.size); b.order(ByteOrder.LITTLE_ENDIAN)
                                if (isFloat) {
                                    val fb = b.asFloatBuffer()
                                    repeat(fb.remaining() / ch) { var s = 0.0; repeat(ch) { s += fb.get() }; feed(s / ch) }
                                } else {
                                    val sb = b.asShortBuffer()
                                    repeat(sb.remaining() / ch) { var s = 0.0; repeat(ch) { s += sb.get() }; feed(s / ch / 32768.0) }
                                }
                            }
                            c.releaseOutputBuffer(o, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                        }
                        o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val f = c.outputFormat
                            rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                                f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                            step = rate / OUT_RATE.toDouble()
                        }
                    }
                }
                flush()
                WavUtils.writeHeader(raf, OUT_RATE, 1, 16, bytes)
            }
            return (bytes / (OUT_RATE * 2)).toInt()
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; ex.release()
        }
    }
}

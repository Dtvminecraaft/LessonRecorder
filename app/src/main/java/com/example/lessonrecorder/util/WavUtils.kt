package com.example.lessonrecorder.util

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min

object WavUtils {
    const val HEADER = 44
    const val REC_SUFFIX = "_recording.wav"
    const val MIN_VALID_BYTES = 1024L

    data class Info(val sampleRate: Int, val channels: Int, val bits: Int, val dataSize: Long)

    private fun le(n: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()

    fun header(sr: Int, ch: Int, bits: Int, dataLen: Long): ByteArray =
        ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt((36 + dataLen).toInt())
            put("WAVE".toByteArray()); put("fmt ".toByteArray()); putInt(16)
            putShort(1.toShort()); putShort(ch.toShort()); putInt(sr)
            putInt(sr * ch * bits / 8); putShort((ch * bits / 8).toShort()); putShort(bits.toShort())
            put("data".toByteArray()); putInt(dataLen.toInt())
        }.array()

    fun writeHeader(f: RandomAccessFile, sr: Int, ch: Int, bits: Int, dataLen: Long) {
        f.seek(0); f.write(header(sr, ch, bits, dataLen)); f.seek(f.length())
    }

    fun readInfo(file: File): Info? = runCatching {
        val h = ByteArray(HEADER)
        FileInputStream(file).use { if (it.read(h) < HEADER) return null }
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        if (String(h, 0, 4) != "RIFF" || String(h, 8, 4) != "WAVE") return null
        Info(b.getInt(24), b.getShort(22).toInt(), b.getShort(34).toInt(), file.length() - HEADER)
    }.getOrNull()

    /** Пересчёт ChunkSize (offset 4) и Subchunk2Size (offset 40) по фактическому размеру файла. */
    fun fixSizes(file: File): Boolean = runCatching {
        RandomAccessFile(file, "rw").use { f ->
            val len = f.length()
            if (len < HEADER) return false
            f.seek(4); f.write(le((len - 8).toInt()))
            f.seek(40); f.write(le((len - HEADER).toInt()))
        }
        true
    }.getOrDefault(false)

    fun durationSec(file: File): Int {
        val i = readInfo(file) ?: return 0
        return (i.dataSize / (i.sampleRate * i.channels * i.bits / 8)).toInt()
    }

    /** PCM little-endian (16/24/32 бит) -> float [-1..1], только первый канал. */
    fun decode(buf: ByteArray, len: Int, bits: Int, ch: Int): FloatArray {
        val frame = bits / 8 * ch
        val out = FloatArray(len / frame)
        for (i in out.indices) {
            val o = i * frame
            out[i] = when (bits) {
                16 -> ((buf[o].toInt() and 0xFF) or (buf[o + 1].toInt() shl 8)) / 32768f
                24 -> ((buf[o].toInt() and 0xFF) or ((buf[o + 1].toInt() and 0xFF) shl 8) or (buf[o + 2].toInt() shl 16)) / 8388608f
                else -> ((buf[o].toInt() and 0xFF) or ((buf[o + 1].toInt() and 0xFF) shl 8) or
                        ((buf[o + 2].toInt() and 0xFF) shl 16) or (buf[o + 3].toInt() shl 24)) / 2147483648f
            }
        }
        return out
    }

    fun peak(buf: ByteArray, len: Int, bits: Int, ch: Int): Float {
        var m = 0f
        for (x in decode(buf, len, bits, ch)) m = maxOf(m, abs(x))
        return m
    }

    private fun InputStream.fill(b: ByteArray): Int {
        var t = 0
        while (t < b.size) { val r = read(b, t, b.size - t); if (r < 0) break; t += r }
        return t
    }

    fun forEachFrame(file: File, frameSamples: Int, block: (FloatArray) -> Unit) {
        val info = readInfo(file) ?: return
        val bs = info.bits / 8 * info.channels
        val buf = ByteArray(frameSamples * bs)
        BufferedInputStream(FileInputStream(file), 1 shl 16).use { s ->
            s.fill(ByteArray(HEADER))
            while (true) {
                val n = s.fill(buf) / bs * bs
                if (n == 0) break
                block(decode(buf, n, info.bits, info.channels))
                if (n < buf.size) break
            }
        }
    }

    fun readSamples(file: File, startMs: Long, endMs: Long): FloatArray {
        val i = readInfo(file) ?: return FloatArray(0)
        val bs = i.bits / 8 * i.channels
        val s = startMs * i.sampleRate / 1000
        val e = min(endMs * i.sampleRate / 1000, i.dataSize / bs)
        val buf = ByteArray((e - s).coerceAtLeast(0).toInt() * bs)
        RandomAccessFile(file, "r").use { it.seek(HEADER + s * bs); it.readFully(buf) }
        return decode(buf, buf.size, i.bits, i.channels)
    }
}

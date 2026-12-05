package com.contoh.vidioeditor

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Mengubah audio (mp3, m4a, dan lain-lain) menjadi file WAV sementara. WAV bisa dipotong tepat
 * di waktu mana saja, jadi dipakai untuk audio yang tidak diputar dari awal.
 */
object PcmWav {
    class Info(val rate: Int, val channels: Int, val durMs: Long)

    private const val MAX_BYTES = 300L * 1024 * 1024

    private fun header(rate: Int, channels: Int, dataLen: Long): ByteArray {
        val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray())
        b.putInt((36 + dataLen).toInt())
        b.put("WAVEfmt ".toByteArray())
        b.putInt(16)
        b.putShort(1)
        b.putShort(channels.toShort())
        b.putInt(rate)
        b.putInt(rate * channels * 2)
        b.putShort((channels * 2).toShort())
        b.putShort(16)
        b.put("data".toByteArray())
        b.putInt(dataLen.toInt())
        return b.array()
    }

    /** File WAV berisi diam sepanjang [ms]. */
    fun silence(out: File, rate: Int, channels: Int, ms: Long) {
        val len = rate * ms / 1000L * channels * 2
        out.outputStream().use { o ->
            o.write(header(rate, channels, len))
            val block = ByteArray(65536)
            var left = len
            while (left > 0L) {
                val n = minOf(left, block.size.toLong()).toInt()
                o.write(block, 0, n)
                left -= n
            }
        }
    }

    /** Menulis [src] sebagai WAV 16-bit (paling banyak 2 saluran) ke [out]. */
    fun decode(ctx: Context, src: Uri, out: File, cancelled: () -> Boolean): Info {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (src.scheme == "file") ex.setDataSource(src.path!!) else ex.setDataSource(ctx, src, null)
            var format: MediaFormat? = null
            for (k in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(k)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    ex.selectTrack(k)
                    format = f
                    break
                }
            }
            val input = format ?: throw IllegalStateException("tidak ada suara")
            val c = MediaCodec.createDecoderByType(input.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(input, null, null, 0)
            c.start()
            var rate = input.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var inCh = input.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            var written = 0L
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var done = false
            var lastOutput = System.currentTimeMillis()
            RandomAccessFile(out, "rw").use { raf ->
                raf.setLength(0L)
                raf.write(ByteArray(44))
                while (!done && written < MAX_BYTES) {
                    if (cancelled()) throw IllegalStateException("dibatalkan")
                    if (System.currentTimeMillis() - lastOutput > 15_000L) {
                        throw IllegalStateException("pembaca audio macet")
                    }
                    if (!inputDone) {
                        val i = c.dequeueInputBuffer(5000L)
                        if (i >= 0) {
                            val buf = c.getInputBuffer(i)!!
                            val n = ex.readSampleData(buf, 0)
                            if (n < 0) {
                                c.queueInputBuffer(i, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                c.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                                ex.advance()
                            }
                        }
                    }
                    val o = c.dequeueOutputBuffer(info, 5000L)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = c.outputFormat
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        inCh = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    } else if (o >= 0) {
                        lastOutput = System.currentTimeMillis()
                        if (info.size > 0) {
                            val buf = c.getOutputBuffer(o)!!
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val bytes = convert(buf.slice().order(ByteOrder.nativeOrder()), inCh, isFloat)
                            raf.write(bytes)
                            written += bytes.size
                        }
                        c.releaseOutputBuffer(o, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true
                    }
                }
                val ch = minOf(inCh, 2)
                if (written <= 0L) throw IllegalStateException("audio kosong")
                raf.seek(0L)
                raf.write(header(rate, ch, written))
                return Info(rate, ch, written * 1000L / (rate.toLong() * ch * 2))
            }
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            ex.release()
        }
    }

    /** Contoh suara dari pembaca -> 16-bit little endian, hanya dua saluran pertama. */
    private fun convert(src: ByteBuffer, channels: Int, isFloat: Boolean): ByteArray {
        val width = if (isFloat) 4 else 2
        val ch = maxOf(channels, 1)
        val keep = minOf(ch, 2)
        val frames = src.remaining() / (width * ch)
        val out = ByteBuffer.allocate(frames * keep * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frames) {
            for (k in 0 until keep) {
                val at = (f * ch + k) * width
                val v: Short = if (isFloat) {
                    (src.getFloat(at).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                } else {
                    src.getShort(at)
                }
                out.putShort(v)
            }
        }
        return out.array()
    }
}

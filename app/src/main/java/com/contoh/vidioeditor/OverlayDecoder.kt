package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri

/**
 * Membaca bingkai video tempelan secara berurutan untuk ekspor, supaya gerakannya
 * mengikuti video asli. Kalau HP tidak sanggup membukanya dengan cara ini,
 * dipakai cara lama (5 gambar per detik).
 *
 * [widthPx] adalah lebar gambar yang diminta (sesudah diputar sesuai video aslinya).
 */
class OverlayDecoder(
    private val ctx: Context,
    private val uri: Uri,
    private val widthPx: Int
) {
    private var extractor: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private var retriever: MediaMetadataRetriever? = null
    private var durationUs = 0L
    private var turn = 0
    private var opened = false
    private var closed = false
    private var simple = false
    private var inputDone = false
    private var outputDone = false
    private var shownUs = -1L
    private var askedUs = -1L
    private var current: Bitmap? = null

    private fun open() {
        opened = true
        val r = MediaMetadataRetriever()
        retriever = r
        r.setDataSource(ctx, uri)
        durationUs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
        turn = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        try {
            val ex = MediaExtractor()
            extractor = ex
            ex.setDataSource(ctx, uri, null)
            var format: MediaFormat? = null
            for (k in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(k)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("video/")) {
                    ex.selectTrack(k)
                    format = f
                    break
                }
            }
            val f = format ?: throw IllegalStateException("tidak ada video")
            f.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            val c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(f, null, null, 0)
            c.start()
        } catch (e: Exception) {
            useSimple()
        }
    }

    private fun useSimple() {
        simple = true
        shownUs = -1L
        releaseCodec()
    }

    /** Bingkai pada waktu [ms] sejak video tempelan mulai tampil. Videonya diulang kalau habis. */
    @Synchronized
    fun frameAt(ms: Long): Bitmap? {
        if (closed) return current
        try {
            if (!opened) open()
            var target = ms.coerceAtLeast(0L) * 1000L
            if (durationUs > 0L) target %= durationUs
            if (!simple) {
                try {
                    decodeTo(target)
                } catch (e: Exception) {
                    useSimple()
                }
            }
            if (simple) simpleFrame(target)
        } catch (_: Exception) {
        }
        return current
    }

    private fun decodeTo(target: Long) {
        val c = codec ?: throw IllegalStateException("decoder tertutup")
        val ex = extractor ?: throw IllegalStateException("berkas tertutup")
        // mundur (video diulang) atau melompat jauh: cari ulang dari bingkai kunci
        if (askedUs >= 0L && (target < askedUs - 100_000L || target > askedUs + 3_000_000L)) {
            ex.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            c.flush()
            inputDone = false
            outputDone = false
            shownUs = -1L
        } else if (askedUs < 0L && target > 3_000_000L) {
            ex.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        }
        askedUs = target
        val info = MediaCodec.BufferInfo()
        val deadline = System.currentTimeMillis() + 4000L
        while (shownUs < target && !outputDone) {
            if (System.currentTimeMillis() > deadline) throw IllegalStateException("decoder macet")
            if (!inputDone) {
                val index = c.dequeueInputBuffer(5000L)
                if (index >= 0) {
                    val buffer = c.getInputBuffer(index)!!
                    val n = ex.readSampleData(buffer, 0)
                    if (n < 0) {
                        c.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(index, 0, n, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }
            val out = c.dequeueOutputBuffer(info, 5000L)
            if (out >= 0) {
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                if (info.size > 0 && (info.presentationTimeUs >= target - 20_000L || outputDone)) {
                    val image = c.getOutputImage(out) ?: throw IllegalStateException("bingkai tidak terbaca")
                    try {
                        current = toBitmap(image)
                    } finally {
                        image.close()
                    }
                    shownUs = info.presentationTimeUs
                }
                c.releaseOutputBuffer(out, false)
            }
        }
    }

    /** Ubah bingkai YUV menjadi gambar kecil seukuran yang dipakai di kanvas. */
    private fun toBitmap(image: Image): Bitmap {
        if (image.format != ImageFormat.YUV_420_888) throw IllegalStateException("format tidak didukung")
        val crop = image.cropRect
        val srcW = crop.width()
        val srcH = crop.height()
        val sideways = turn == 90 || turn == 270
        val w: Int
        val h: Int
        if (sideways) {
            h = widthPx.coerceAtLeast(2)
            w = (h.toLong() * srcW / maxOf(srcH, 1)).toInt().coerceAtLeast(2)
        } else {
            w = widthPx.coerceAtLeast(2)
            h = (w.toLong() * srcH / maxOf(srcW, 1)).toInt().coerceAtLeast(2)
        }
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        val hd = srcH >= 720
        val rv = if (hd) 459 else 409
        val gu = if (hd) 55 else 100
        val gv = if (hd) 136 else 208
        val bu = if (hd) 541 else 516
        val pixels = IntArray(w * h)
        var i = 0
        for (y in 0 until h) {
            val sy = crop.top + (y.toLong() * srcH / h).toInt()
            val yRow = sy * yPlane.rowStride
            val uRow = (sy / 2) * uPlane.rowStride
            val vRow = (sy / 2) * vPlane.rowStride
            for (x in 0 until w) {
                val sx = crop.left + (x.toLong() * srcW / w).toInt()
                val l = 298 * ((yBuf.get(yRow + sx * yPlane.pixelStride).toInt() and 255) - 16)
                val d = (uBuf.get(uRow + (sx / 2) * uPlane.pixelStride).toInt() and 255) - 128
                val e = (vBuf.get(vRow + (sx / 2) * vPlane.pixelStride).toInt() and 255) - 128
                val r = ((l + rv * e + 128) shr 8).coerceIn(0, 255)
                val g = ((l - gu * d - gv * e + 128) shr 8).coerceIn(0, 255)
                val b = ((l + bu * d + 128) shr 8).coerceIn(0, 255)
                pixels[i++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val flat = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        if (turn == 0) return flat
        val m = Matrix()
        m.postRotate(turn.toFloat())
        return Bitmap.createBitmap(flat, 0, 0, w, h, m, true)
    }

    private fun simpleFrame(target: Long) {
        val step = target / 200_000L * 200_000L
        if (step == shownUs) return
        val r = retriever ?: return
        val raw = r.getFrameAtTime(step, MediaMetadataRetriever.OPTION_CLOSEST) ?: return
        val w = widthPx.coerceAtLeast(2)
        val h = (w.toLong() * raw.height / maxOf(raw.width, 1)).toInt().coerceAtLeast(2)
        current = Bitmap.createScaledBitmap(raw, w, h, true)
        shownUs = step
    }

    private fun releaseCodec() {
        try {
            codec?.stop()
        } catch (_: Exception) {
        }
        try {
            codec?.release()
        } catch (_: Exception) {
        }
        codec = null
        try {
            extractor?.release()
        } catch (_: Exception) {
        }
        extractor = null
    }

    @Synchronized
    fun close() {
        closed = true
        releaseCodec()
        try {
            retriever?.release()
        } catch (_: Exception) {
        }
        retriever = null
        current = null
    }
}

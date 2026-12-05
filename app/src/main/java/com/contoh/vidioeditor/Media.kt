package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.SeekBar
import kotlin.math.max
import kotlin.math.min

/** Satu media tambahan: video (dipotong awal-akhir) atau foto (lama tampil). */
class Clip(var uri: Uri, val image: Boolean) {
    var startMs = 0L
    var endMs = 0L     // video: titik akhir. Foto: lama tampil.
    var srcMs = 0L     // lama video asli
    var speed = 1f     // kecepatan putar (hanya video)
    var w = 0
    var h = 0
    val lenMs: Long get() = if (image) endMs else endMs - startMs
}

class SeekL(
    val onChange: (Int, Boolean) -> Unit,
    val onStop: () -> Unit = {},
    val onStart: () -> Unit = {}
) : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) = onChange(p, fromUser)
    override fun onStartTrackingTouch(sb: SeekBar?) = onStart()
    override fun onStopTrackingTouch(sb: SeekBar?) = onStop()
}

/** Pembaca info dan gambar dari video/foto. Semua fungsi memblokir, jalankan di thread latar. */
object Media {
    fun scaleDown(b: Bitmap, maxSide: Int): Bitmap {
        val m = max(b.width, b.height)
        if (m <= maxSide) return b
        val k = maxSide / m.toFloat()
        return Bitmap.createScaledBitmap(
            b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true
        )
    }

    fun decodeImage(ctx: Context, u: Uri, maxSide: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
        var sample = 1
        while (max(o.outWidth, o.outHeight) / sample > maxSide * 2) sample *= 2
        val raw = ctx.contentResolver.openInputStream(u)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        val orient = try {
            ctx.contentResolver.openInputStream(u)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val deg = when (orient) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val fixed = if (raw != null && deg != 0f) {
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(deg) }, true)
        } else raw
        fixed?.let { scaleDown(it, maxSide) }
    } catch (_: Exception) {
        null
    }

    fun frameOf(ctx: Context, uri: Uri, image: Boolean, posMs: Long, maxSide: Int = 720): Bitmap? = try {
        if (image) {
            decodeImage(ctx, uri, maxSide)
        } else {
            val r = MediaMetadataRetriever()
            r.setDataSource(ctx, uri)
            val b = r.getFrameAtTime(posMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: r.getFrameAtTime(posMs * 1000)
            r.release()
            b?.let { scaleDown(it, maxSide) }
        }
    } catch (_: Exception) {
        null
    }

    /** Membaca jenis, durasi, dan ukuran. Null kalau berkas tidak bisa dibuka. */
    fun probe(ctx: Context, u: Uri): Clip? {
        val type = ctx.contentResolver.getType(u) ?: ""
        val img = type.startsWith("image/")
        val c = Clip(u, img)
        try {
            if (img) {
                c.endMs = 5000L
                val b = decodeImage(ctx, u, 320) ?: return null
                c.w = b.width
                c.h = b.height
            } else {
                val r = MediaMetadataRetriever()
                r.setDataSource(ctx, u)
                val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val fr = r.getFrameAtTime(min(500_000L, dur * 500L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                r.release()
                if (dur <= 0L) return null
                c.srcMs = dur
                c.endMs = dur
                c.w = fr?.width ?: 0
                c.h = fr?.height ?: 0
            }
        } catch (_: Exception) {
            return null
        }
        return c
    }
}

package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri

/** Hasil olahan template: gambar dengan kotak video yang sudah dilubangi (transparan) + posisi kotaknya. */
class TemplateData(
    val bmp: Bitmap,
    val l: Float,
    val t: Float,
    val r: Float,
    val b: Float
)

object TemplateTools {

    private fun dark(c: Int): Boolean =
        maxOf((c shr 16) and 255, maxOf((c shr 8) and 255, c and 255)) <= 28

    /**
     * Mencari kotak hitam di tengah gambar (area untuk video), lalu melubanginya.
     * Mengembalikan null kalau kotak hitam tidak ditemukan.
     */
    fun prepare(ctx: Context, u: Uri): TemplateData? {
        try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1
            while (maxOf(o.outWidth, o.outHeight) / s > 1800) s *= 2
            val raw = ctx.contentResolver.openInputStream(u)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
            } ?: return null
            val bmp = raw.copy(Bitmap.Config.ARGB_8888, true) ?: return null
            if (raw !== bmp) raw.recycle()

            val w = bmp.width
            val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)

            val cx = w / 2
            val cy = h / 2
            if (!dark(px[cy * w + cx])) return null

            val seen = BooleanArray(w * h)
            val q = IntArray(w * h)
            var head = 0
            var tail = 0
            q[tail++] = cy * w + cx
            seen[cy * w + cx] = true
            var minX = cx
            var maxX = cx
            var minY = cy
            var maxY = cy
            while (head < tail) {
                val p = q[head++]
                val x = p % w
                val y = p / w
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                if (x > 0 && !seen[p - 1] && dark(px[p - 1])) {
                    seen[p - 1] = true
                    q[tail++] = p - 1
                }
                if (x < w - 1 && !seen[p + 1] && dark(px[p + 1])) {
                    seen[p + 1] = true
                    q[tail++] = p + 1
                }
                if (y > 0 && !seen[p - w] && dark(px[p - w])) {
                    seen[p - w] = true
                    q[tail++] = p - w
                }
                if (y < h - 1 && !seen[p + w] && dark(px[p + w])) {
                    seen[p + w] = true
                    q[tail++] = p + w
                }
            }

            val area = (maxX - minX + 1).toFloat() * (maxY - minY + 1) / (w.toFloat() * h)
            // terlalu besar = bingkai tidak tertutup (hitam bocor ke luar); terlalu kecil = bukan kotak video
            if (area > 0.85f || area < 0.02f) return null

            for (i in 0 until tail) px[q[i]] = 0
            bmp.recycle()
            // dibuat ulang dari piksel supaya pasti punya kanal alpha (PNG hasilnya tembus pandang di kotak video)
            val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            out.setHasAlpha(true)
            return TemplateData(
                out,
                minX.toFloat() / w,
                minY.toFloat() / h,
                (maxX + 1).toFloat() / w,
                (maxY + 1).toFloat() / h
            )
        } catch (e: Throwable) {
            return null
        }
    }
}

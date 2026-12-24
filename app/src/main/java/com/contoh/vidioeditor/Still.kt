package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Klip foto dan warna polos di garis waktu utama. Tidak ada berkas video: durasinya "maya" (sangat panjang)
 * supaya ujung klip bisa ditarik sepanjang apa pun, dan ekspor memakai item gambar Media3.
 * Warna disimpan sebagai alamat khusus "citcolor:AARRGGBB", foto memakai alamat gambarnya sendiri.
 */
internal object Still {
    const val VIRTUAL_MS = 3_600_000L
    const val SHOW_MS = 5_000L
    private const val SCHEME = "citcolor"
    private val imageCache = HashMap<String, Boolean>()

    fun colorUri(c: Int): Uri = Uri.parse("$SCHEME:" + String.format("%08X", c))

    fun isColor(u: Uri) = u.scheme == SCHEME

    fun colorOf(u: Uri): Int = try {
        (u.schemeSpecificPart.toLong(16) and 0xFFFFFFFFL).toInt()
    } catch (e: Exception) {
        0xFF000000.toInt()
    }

    fun isStill(ctx: Context, u: Uri): Boolean {
        if (isColor(u)) return true
        val key = u.toString()
        imageCache[key]?.let { return it }
        val r = try {
            val t = ctx.contentResolver.getType(u)
            if (t != null) t.startsWith("image/")
            else {
                val p = (u.path ?: "").lowercase()
                p.endsWith(".png") || p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".webp")
            }
        } catch (e: Exception) {
            false
        }
        imageCache[key] = r
        return r
    }

    /** Alamat gambar yang dipakai mesin ekspor. Warna dibuat jadi berkas PNG 16:9 sekali saja. */
    fun renderUri(ctx: Context, u: Uri): Uri {
        if (!isColor(u)) return u
        val dir = File(ctx.filesDir, "warna").apply { mkdirs() }
        val f = File(dir, "w_" + u.schemeSpecificPart + ".png")
        if (!f.exists()) {
            val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(colorOf(u))
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        return Uri.fromFile(f)
    }

    fun bitmap(ctx: Context, u: Uri, maxW: Int): Bitmap? = try {
        if (isColor(u)) {
            val b = Bitmap.createBitmap(maxW, maxOf(1, maxW * 9 / 16), Bitmap.Config.ARGB_8888)
            Canvas(b).drawColor(colorOf(u))
            b
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1
            while (o.outWidth / (s * 2) >= maxW) s *= 2
            val o2 = BitmapFactory.Options().apply { inSampleSize = s }
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o2) }
        }
    } catch (e: Exception) {
        null
    }

    fun aspect(ctx: Context, u: Uri): Float {
        if (isColor(u)) return 16f / 9f
        return try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            if (o.outWidth > 0 && o.outHeight > 0) o.outWidth.toFloat() / o.outHeight else 0f
        } catch (e: Exception) {
            0f
        }
    }
}

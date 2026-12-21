package com.contoh.vidioeditor

import android.graphics.Bitmap
import kotlin.math.roundToInt

/** Filter warna (LUT) buatan sendiri + pratinjau CPU yang meniru hasil ekspor. */
object ColorLook {
    val names = listOf(
        "Normal", "Hangat", "Dingin", "Sinema", "Vintage", "Cerah", "Pudar", "Hitam putih", "Drama"
    )

    private fun luma(r: Float, g: Float, b: Float) = 0.299f * r + 0.587f * g + 0.114f * b
    private fun clamp(x: Float) = if (x < 0f) 0f else if (x > 1f) 1f else x
    private fun curve(x: Float, k: Float) = x * (1f - k) + k * (x * x * (3f - 2f * x))

    /** Mengubah warna c (r, g, b, 0..1) sesuai filter. */
    fun map(look: Int, c: FloatArray) {
        var r = c[0]
        var g = c[1]
        var b = c[2]
        when (look) {
            1 -> { r = r * 1.08f + 0.02f; g *= 1.02f; b *= 0.90f }
            2 -> { r *= 0.92f; b = b * 1.10f + 0.02f }
            3 -> {
                val l = luma(r, g, b)
                val sh = 1f - l
                r = r + 0.12f * l - 0.06f * sh
                g = g + 0.02f * l + 0.03f * sh
                b = b - 0.10f * l + 0.10f * sh
                r = curve(clamp(r), 0.25f); g = curve(clamp(g), 0.25f); b = curve(clamp(b), 0.25f)
            }
            4 -> {
                val l = luma(r, g, b)
                r = l + (r - l) * 0.7f; g = l + (g - l) * 0.7f; b = l + (b - l) * 0.7f
                r = r * 0.90f + 0.11f; g = g * 0.90f + 0.08f; b = b * 0.86f + 0.05f
            }
            5 -> {
                val l = luma(r, g, b)
                r = l + (r - l) * 1.25f; g = l + (g - l) * 1.25f; b = l + (b - l) * 1.25f
                r = curve(clamp(r), 0.2f) * 1.04f; g = curve(clamp(g), 0.2f) * 1.04f; b = curve(clamp(b), 0.2f) * 1.04f
            }
            6 -> {
                val l = luma(r, g, b)
                r = l + (r - l) * 0.75f; g = l + (g - l) * 0.75f; b = l + (b - l) * 0.75f
                r = r * 0.86f + 0.09f; g = g * 0.86f + 0.09f; b = b * 0.86f + 0.10f
            }
            7 -> { val l = luma(r, g, b); r = l; g = l; b = l }
            8 -> {
                val l = luma(r, g, b)
                r = l + (r - l) * 1.15f; g = l + (g - l) * 1.15f; b = l + (b - l) * 1.15f
                r = curve(clamp(r), 0.5f) * 0.95f; g = curve(clamp(g), 0.5f) * 0.95f; b = curve(clamp(b), 0.5f) * 0.95f
            }
        }
        c[0] = clamp(r); c[1] = clamp(g); c[2] = clamp(b)
    }

    /** Kubus warna 17x17x17 untuk SingleColorLut: cube[r][g][b] = ARGB. */
    fun cube(look: Int): Array<Array<IntArray>> {
        val n = 17
        val c = FloatArray(3)
        return Array(n) { ri ->
            Array(n) { gi ->
                IntArray(n) { bi ->
                    c[0] = ri / (n - 1f); c[1] = gi / (n - 1f); c[2] = bi / (n - 1f)
                    map(look, c)
                    (0xFF shl 24) or ((c[0] * 255f).roundToInt() shl 16) or
                        ((c[1] * 255f).roundToInt() shl 8) or (c[2] * 255f).roundToInt()
                }
            }
        }
    }

    /** Pratinjau: filter, kecerahan, kontras, saturasi (urutan sama dengan ekspor). */
    fun applyPreview(src: Bitmap, look: Int, bright: Int, contrast: Int, sat: Int): Bitmap {
        if (look == 0 && bright == 0 && contrast == 0 && sat == 0) return src
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val bf = bright / 100f
        val cf = 1f + contrast / 100f
        val sf = 1f + sat / 100f
        val c = FloatArray(3)
        for (i in px.indices) {
            val p = px[i]
            c[0] = ((p shr 16) and 255) / 255f
            c[1] = ((p shr 8) and 255) / 255f
            c[2] = (p and 255) / 255f
            if (look > 0) map(look, c)
            for (k in 0..2) c[k] = clamp((c[k] - 0.5f) * cf + 0.5f + bf)
            if (sat != 0) {
                val l = luma(c[0], c[1], c[2])
                for (k in 0..2) c[k] = clamp(l + (c[k] - l) * sf)
            }
            px[i] = (p and (0xFF shl 24)) or ((c[0] * 255f).toInt() shl 16) or
                ((c[1] * 255f).toInt() shl 8) or (c[2] * 255f).toInt()
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}

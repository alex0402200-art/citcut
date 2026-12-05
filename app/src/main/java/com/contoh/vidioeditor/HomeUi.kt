package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View

/** Lingkaran gelap dengan bingkai gradasi biru muda ke ungu (tombol utama Beranda). */
class RingDrawable(ctx: Context) : Drawable() {
    private val d = ctx.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#05070D") }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f * d
        alpha = 40
    }

    override fun draw(c: Canvas) {
        val b = bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val r = minOf(b.width(), b.height()) / 2f - 4f * d
        val g = LinearGradient(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            intArrayOf(Color.parseColor("#17E0F5"), Color.parseColor("#2C6BFF"), Color.parseColor("#8A2FF7")),
            null, Shader.TileMode.CLAMP
        )
        ring.shader = g
        glow.shader = g
        c.drawCircle(cx, cy, r, fill)
        c.drawCircle(cx, cy, r, glow)
        c.drawCircle(cx, cy, r, ring)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Cahaya biru kehijauan di kiri atas dan ungu di kanan bawah, di belakang gambar pita film. */
class HomeGlow(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.shader = RadialGradient(
            -0.05f * w, 0.14f * h, 0.95f * w,
            intArrayOf(Color.parseColor("#4000C8E0"), Color.TRANSPARENT), null, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(
            1.05f * w, 0.97f * h, 0.95f * w,
            intArrayOf(Color.parseColor("#507A2FF7"), Color.TRANSPARENT), null, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w, h, p)
    }
}

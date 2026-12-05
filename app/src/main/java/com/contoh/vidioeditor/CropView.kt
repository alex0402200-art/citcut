package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/** Crop bebas: geser sudut atau seluruh kotak. Hasil crop berupa pecahan 0..1 dari gambar. */
class CropView(ctx: Context) : View(ctx) {
    var bmp: Bitmap? = null
        set(v) { field = v; invalidate() }

    /** Rasio terkunci (lebar/tinggi dalam piksel gambar). 0 = bebas. */
    var lockRatio = 0f

    val crop = RectF(0f, 0f, 1f, 1f)

    private val dst = RectF()
    private val dens = resources.displayMetrics.density
    private val dim = Paint().apply { color = Color.parseColor("#AA000000") }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = 2f * dens
    }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#88FFFFFF")
        strokeWidth = 1f * dens
    }
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00C2FF") }

    private var mode = 0           // 0 tidak ada, 1 geser, 2 sudut
    private var cornerX = 0        // 0 kiri, 1 kanan
    private var cornerY = 0        // 0 atas, 1 bawah
    private var lastX = 0f
    private var lastY = 0f

    private fun imgAspect(): Float {
        val b = bmp ?: return 1f
        return b.width.toFloat() / b.height
    }

    fun setRatio(r: Float) {
        lockRatio = r
        if (r <= 0f) return
        val a = imgAspect()
        val wN: Float
        val hN: Float
        if (r >= a) {
            wN = 1f; hN = a / r
        } else {
            hN = 1f; wN = r / a
        }
        crop.set((1f - wN) / 2f, (1f - hN) / 2f, (1f + wN) / 2f, (1f + hN) / 2f)
        invalidate()
    }

    fun reset() {
        lockRatio = 0f
        crop.set(0f, 0f, 1f, 1f)
        invalidate()
    }

    private fun layoutDst() {
        val b = bmp ?: return
        val k = min(width / b.width.toFloat(), height / b.height.toFloat())
        val w = b.width * k
        val h = b.height * k
        dst.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
    }

    private fun px(nx: Float) = dst.left + nx * dst.width()
    private fun py(ny: Float) = dst.top + ny * dst.height()

    override fun onDraw(c: Canvas) {
        val b = bmp ?: return
        layoutDst()
        c.drawBitmap(b, null, dst, null)
        val l = px(crop.left)
        val t = py(crop.top)
        val r = px(crop.right)
        val bt = py(crop.bottom)
        c.drawRect(dst.left, dst.top, dst.right, t, dim)
        c.drawRect(dst.left, bt, dst.right, dst.bottom, dim)
        c.drawRect(dst.left, t, l, bt, dim)
        c.drawRect(r, t, dst.right, bt, dim)
        c.drawRect(l, t, r, bt, border)
        for (k in 1..2) {
            c.drawLine(l + (r - l) * k / 3f, t, l + (r - l) * k / 3f, bt, grid)
            c.drawLine(l, t + (bt - t) * k / 3f, r, t + (bt - t) * k / 3f, grid)
        }
        val hr = 7f * dens
        for (x in floatArrayOf(l, r)) for (y in floatArrayOf(t, bt)) c.drawCircle(x, y, hr, handle)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (bmp == null) return false
        layoutDst()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = 30f * dens
                val l = px(crop.left)
                val t = py(crop.top)
                val r = px(crop.right)
                val bt = py(crop.bottom)
                mode = 0
                for (ix in 0..1) for (iy in 0..1) {
                    val x = if (ix == 0) l else r
                    val y = if (iy == 0) t else bt
                    if (abs(e.x - x) < hit && abs(e.y - y) < hit) {
                        mode = 2; cornerX = ix; cornerY = iy
                    }
                }
                if (mode == 0 && e.x in l..r && e.y in t..bt) mode = 1
                lastX = e.x
                lastY = e.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return mode != 0
            }
            MotionEvent.ACTION_MOVE -> {
                val nx = ((e.x - dst.left) / dst.width()).coerceIn(0f, 1f)
                val ny = ((e.y - dst.top) / dst.height()).coerceIn(0f, 1f)
                if (mode == 1) {
                    val dx = (e.x - lastX) / dst.width()
                    val dy = (e.y - lastY) / dst.height()
                    val w = crop.width()
                    val h = crop.height()
                    val nl = (crop.left + dx).coerceIn(0f, 1f - w)
                    val nt = (crop.top + dy).coerceIn(0f, 1f - h)
                    crop.set(nl, nt, nl + w, nt + h)
                    lastX = e.x
                    lastY = e.y
                } else if (mode == 2) {
                    dragCorner(nx, ny)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mode = 0
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    private fun dragCorner(nx: Float, ny: Float) {
        val ox = if (cornerX == 0) crop.right else crop.left   // sudut berlawanan (tetap)
        val oy = if (cornerY == 0) crop.bottom else crop.top
        val minS = 0.08f
        var tx = nx
        var ty = ny
        if (lockRatio > 0f) {
            val a = imgAspect()
            var dx = abs(tx - ox).coerceAtLeast(minS)
            var dy = dx * a / lockRatio
            val sx = if (tx >= ox) 1f else -1f
            val sy = if (ty >= oy) 1f else -1f
            val maxDx = if (sx > 0) 1f - ox else ox
            val maxDy = if (sy > 0) 1f - oy else oy
            if (dx > maxDx) { dx = maxDx; dy = dx * a / lockRatio }
            if (dy > maxDy) { dy = maxDy; dx = dy * lockRatio / a }
            tx = ox + sx * dx
            ty = oy + sy * dy
        } else {
            if (abs(tx - ox) < minS) tx = ox + (if (tx >= ox) minS else -minS)
            if (abs(ty - oy) < minS) ty = oy + (if (ty >= oy) minS else -minS)
            tx = tx.coerceIn(0f, 1f)
            ty = ty.coerceIn(0f, 1f)
        }
        crop.set(min(ox, tx), min(oy, ty), maxOf(ox, tx), maxOf(oy, ty))
    }
}

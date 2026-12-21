package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** Ikon sederhana yang digambar lewat kode, jadi tidak perlu file gambar tambahan. */
class Ikon(ctx: Context, t: Int) : View(ctx) {
    companion object {
        const val FILM = 0
        const val PLAY = 1
        const val PAUSE = 2
        const val IMAGE = 3
        const val TEXT = 4
        const val MUSIC = 5
        const val TUNE = 6
        const val SKIP_PREV = 7
        const val SKIP_NEXT = 8
        const val CUT = 9
        const val TRASH = 10
        const val BACK = 11
        const val UNDO = 12
        const val FOLDER = 13
        const val CHEVRON = 14
        const val GEAR = 15
        const val ZOOM = 16
        const val LAYERS = 17
        const val MIC = 18
        const val REDO = 19
        const val CROP = 20
        const val FILTER = 21
        const val VOLUME = 22
        const val CLOSE = 23
        const val CHECK = 24
        const val RESET = 25
        const val AUTOCUT = 26
        const val PLUS = 27
        const val CLAPPER = 28
        const val TIKTOK = 29
        const val DUPLICATE = 30
        const val TIME_IN = 31
        const val TIME_OUT = 32
        const val TIME_ALL = 33
        const val OPACITY = 34
        const val ROTATE = 35
        const val FLIP = 36
        const val FRONT = 37
        const val BEHIND = 38
        const val EDIT = 39
        const val RATIO = 40
        const val CHEVRON_LEFT = 41
        const val LOOP = 42
        const val PARTS = 43
        const val ANIM = 44
        const val A_IN = 45
        const val A_OUT = 46
        const val TIMER = 47
        const val TRANS = 48
        const val E_NONE = 49
        const val E_FADE = 50
        const val E_UP = 51
        const val E_DOWN = 52
        const val E_LEFT = 53
        const val E_RIGHT = 54
        const val E_BOUNCE = 55
        const val E_PULSE = 56
        const val E_FLOAT = 57
        const val E_SHAKE = 58
        const val E_BLINK = 59
        const val E_BLACK = 60
        const val E_WHITE = 61
        const val C_BASIC = 62
        const val C_SLIDE = 63
        const val C_EFFECT = 64
        const val TEMPLATE = 65
        const val SWAP = 66
        const val REDO_REC = 67
        const val NOISE = 68
        const val VOICE = 69
        const val FX = 70
        const val KEYBOARD = 71
        const val COLOR = 72
        const val FONT = 73
        const val STYLE = 74
        const val POSITION = 75
        const val PARAGRAPH = 76
        const val TEXT_SIZE = 77
        const val SPEED = 78
    }

    var type: Int = t
        set(v) {
            field = v
            invalidate()
        }

    var tint: Int = Color.WHITE
        set(v) {
            field = v
            invalidate()
        }

    /** Ukuran gambar ikon dalam dp. 0 = ikut ukuran tombol. Toolbar editor memakai 24dp seperti Concat. */
    var glyphDp = 0f
        set(v) {
            field = v
            invalidate()
        }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val s = if (glyphDp > 0f) minOf(glyphDp * resources.displayMetrics.density, minOf(width, height).toFloat())
        else minOf(width, height) * 0.56f
        val l = (width - s) / 2f
        val t = (height - s) / 2f
        fun x(f: Float) = l + f * s
        fun y(f: Float) = t + f * s
        fun ln(x1: Float, y1: Float, x2: Float, y2: Float) = c.drawLine(x(x1), y(y1), x(x2), y(y2), p)

        p.color = tint
        p.strokeWidth = s * 0.09f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND

        val mirror = type == REDO
        if (mirror) {
            c.save()
            c.scale(-1f, 1f, width / 2f, height / 2f)
        }

        when (if (mirror) UNDO else type) {
            PLAY -> {
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.25f), y(0.1f))
                path.lineTo(x(0.9f), y(0.5f))
                path.lineTo(x(0.25f), y(0.9f))
                path.close()
                c.drawPath(path, p)
            }
            PAUSE -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(x(0.18f), y(0.1f), x(0.4f), y(0.9f)), s * 0.05f, s * 0.05f, p)
                c.drawRoundRect(RectF(x(0.6f), y(0.1f), x(0.82f), y(0.9f)), s * 0.05f, s * 0.05f, p)
            }
            FILM -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.04f), y(0.14f), x(0.96f), y(0.86f)), s * 0.12f, s * 0.12f, p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.42f), y(0.32f))
                path.lineTo(x(0.7f), y(0.5f))
                path.lineTo(x(0.42f), y(0.68f))
                path.close()
                c.drawPath(path, p)
            }
            IMAGE -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.06f), y(0.1f), x(0.94f), y(0.9f)), s * 0.12f, s * 0.12f, p)
                path.reset()
                path.moveTo(x(0.06f), y(0.76f))
                path.lineTo(x(0.36f), y(0.5f))
                path.lineTo(x(0.54f), y(0.66f))
                path.lineTo(x(0.7f), y(0.5f))
                path.lineTo(x(0.94f), y(0.72f))
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                c.drawCircle(x(0.32f), y(0.33f), s * 0.07f, p)
            }
            TEXT -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.16f), y(0.16f), x(0.84f), y(0.16f), p)
                c.drawLine(x(0.5f), y(0.16f), x(0.5f), y(0.86f), p)
                c.drawLine(x(0.34f), y(0.86f), x(0.66f), y(0.86f), p)
            }
            MUSIC -> {
                p.style = Paint.Style.FILL
                c.drawCircle(x(0.3f), y(0.78f), s * 0.15f, p)
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.44f), y(0.78f), x(0.44f), y(0.14f), p)
                c.drawLine(x(0.44f), y(0.14f), x(0.86f), y(0.28f), p)
                c.drawLine(x(0.86f), y(0.28f), x(0.86f), y(0.5f), p)
            }
            SKIP_PREV -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.18f), y(0.15f), x(0.18f), y(0.85f), p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.86f), y(0.15f))
                path.lineTo(x(0.34f), y(0.5f))
                path.lineTo(x(0.86f), y(0.85f))
                path.close()
                c.drawPath(path, p)
            }
            SKIP_NEXT -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.82f), y(0.15f), x(0.82f), y(0.85f), p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.14f), y(0.15f))
                path.lineTo(x(0.66f), y(0.5f))
                path.lineTo(x(0.14f), y(0.85f))
                path.close()
                c.drawPath(path, p)
            }
            CUT -> { // gunting
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.26f), y(0.78f), s * 0.12f, p)
                c.drawCircle(x(0.74f), y(0.78f), s * 0.12f, p)
                c.drawLine(x(0.34f), y(0.68f), x(0.72f), y(0.1f), p)
                c.drawLine(x(0.66f), y(0.68f), x(0.28f), y(0.1f), p)
            }
            TRASH -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.12f), y(0.24f), x(0.88f), y(0.24f), p)
                path.reset()
                path.moveTo(x(0.38f), y(0.24f))
                path.lineTo(x(0.38f), y(0.1f))
                path.lineTo(x(0.62f), y(0.1f))
                path.lineTo(x(0.62f), y(0.24f))
                c.drawPath(path, p)
                path.reset()
                path.moveTo(x(0.22f), y(0.24f))
                path.lineTo(x(0.29f), y(0.9f))
                path.lineTo(x(0.71f), y(0.9f))
                path.lineTo(x(0.78f), y(0.24f))
                c.drawPath(path, p)
                c.drawLine(x(0.42f), y(0.42f), x(0.42f), y(0.74f), p)
                c.drawLine(x(0.58f), y(0.42f), x(0.58f), y(0.74f), p)
            }
            BACK -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.68f), y(0.1f))
                path.lineTo(x(0.28f), y(0.5f))
                path.lineTo(x(0.68f), y(0.9f))
                c.drawPath(path, p)
            }
            UNDO -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.15f), y(0.42f))
                path.cubicTo(x(0.4f), y(0.2f), x(0.86f), y(0.25f), x(0.88f), y(0.62f))
                path.cubicTo(x(0.9f), y(0.88f), x(0.56f), y(0.95f), x(0.36f), y(0.86f))
                c.drawPath(path, p)
                c.drawLine(x(0.15f), y(0.42f), x(0.15f), y(0.14f), p)
                c.drawLine(x(0.15f), y(0.42f), x(0.43f), y(0.42f), p)
            }
            FOLDER -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.06f), y(0.3f))
                path.lineTo(x(0.06f), y(0.18f))
                path.lineTo(x(0.38f), y(0.18f))
                path.lineTo(x(0.48f), y(0.3f))
                c.drawPath(path, p)
                c.drawRoundRect(RectF(x(0.06f), y(0.3f), x(0.94f), y(0.86f)), s * 0.1f, s * 0.1f, p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.42f), y(0.42f))
                path.lineTo(x(0.42f), y(0.74f))
                path.lineTo(x(0.68f), y(0.58f))
                path.close()
                c.drawPath(path, p)
            }
            CHEVRON -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.34f), y(0.1f))
                path.lineTo(x(0.74f), y(0.5f))
                path.lineTo(x(0.34f), y(0.9f))
                c.drawPath(path, p)
            }
            GEAR -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.5f), s * 0.2f, p)
                p.strokeWidth = s * 0.14f
                p.strokeCap = Paint.Cap.BUTT
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    val cs = cos(a).toFloat()
                    val sn = sin(a).toFloat()
                    c.drawLine(
                        x(0.5f) + cs * s * 0.32f, y(0.5f) + sn * s * 0.32f,
                        x(0.5f) + cs * s * 0.46f, y(0.5f) + sn * s * 0.46f, p
                    )
                }
                p.strokeCap = Paint.Cap.ROUND
            }
            ZOOM -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.42f), y(0.42f), s * 0.3f, p)
                c.drawLine(x(0.64f), y(0.64f), x(0.92f), y(0.92f), p)
                c.drawLine(x(0.42f), y(0.28f), x(0.42f), y(0.56f), p)
                c.drawLine(x(0.28f), y(0.42f), x(0.56f), y(0.42f), p)
            }
            CROP -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.28f), y(0.04f))
                path.lineTo(x(0.28f), y(0.72f))
                path.lineTo(x(0.96f), y(0.72f))
                c.drawPath(path, p)
                path.reset()
                path.moveTo(x(0.04f), y(0.28f))
                path.lineTo(x(0.72f), y(0.28f))
                path.lineTo(x(0.72f), y(0.96f))
                c.drawPath(path, p)
            }
            FILTER -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.34f), s * 0.26f, p)
                c.drawCircle(x(0.33f), y(0.64f), s * 0.26f, p)
                c.drawCircle(x(0.67f), y(0.64f), s * 0.26f, p)
            }
            VOLUME -> {
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.06f), y(0.38f))
                path.lineTo(x(0.26f), y(0.38f))
                path.lineTo(x(0.48f), y(0.16f))
                path.lineTo(x(0.48f), y(0.84f))
                path.lineTo(x(0.26f), y(0.62f))
                path.lineTo(x(0.06f), y(0.62f))
                path.close()
                c.drawPath(path, p)
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(x(0.34f), y(0.3f), x(0.76f), y(0.7f)), -50f, 100f, false, p)
                c.drawArc(RectF(x(0.3f), y(0.12f), x(0.98f), y(0.88f)), -50f, 100f, false, p)
            }
            CLOSE -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.14f), y(0.14f), x(0.86f), y(0.86f), p)
                c.drawLine(x(0.86f), y(0.14f), x(0.14f), y(0.86f), p)
            }
            CHECK -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.1f), y(0.54f))
                path.lineTo(x(0.4f), y(0.82f))
                path.lineTo(x(0.92f), y(0.2f))
                c.drawPath(path, p)
            }
            RESET -> {
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(x(0.1f), y(0.16f), x(0.9f), y(0.96f)), -60f, 300f, false, p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.58f), y(0.0f))
                path.lineTo(x(0.58f), y(0.3f))
                path.lineTo(x(0.86f), y(0.15f))
                path.close()
                c.drawPath(path, p)
            }
            AUTOCUT -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.02f), y(0.2f), x(0.66f), y(0.8f)), s * 0.1f, s * 0.1f, p)
                c.drawLine(x(0.24f), y(0.2f), x(0.24f), y(0.8f), p)
                c.drawLine(x(0.44f), y(0.2f), x(0.44f), y(0.8f), p)
                c.drawLine(x(0.6f), y(0.3f), x(0.98f), y(0.78f), p)
                c.drawLine(x(0.98f), y(0.3f), x(0.6f), y(0.78f), p)
            }
            PLUS -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.12f
                c.drawLine(x(0.5f), y(0.08f), x(0.5f), y(0.92f), p)
                c.drawLine(x(0.08f), y(0.5f), x(0.92f), y(0.5f), p)
            }
            CLAPPER -> {
                val dark = Color.parseColor("#05070D")
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(x(0.08f), y(0.42f), x(0.92f), y(0.94f)), s * 0.08f, s * 0.08f, p)
                path.reset()
                path.moveTo(x(0.08f), y(0.36f))
                path.lineTo(x(0.14f), y(0.12f))
                path.lineTo(x(0.94f), y(0.26f))
                path.lineTo(x(0.88f), y(0.36f))
                path.close()
                c.drawPath(path, p)
                p.color = dark
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.07f
                c.drawLine(x(0.30f), y(0.14f), x(0.24f), y(0.34f), p)
                c.drawLine(x(0.50f), y(0.18f), x(0.44f), y(0.36f), p)
                c.drawLine(x(0.70f), y(0.22f), x(0.64f), y(0.36f), p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.42f), y(0.54f))
                path.lineTo(x(0.64f), y(0.68f))
                path.lineTo(x(0.42f), y(0.82f))
                path.close()
                c.drawPath(path, p)
                p.color = tint
            }
            TIKTOK -> {
                fun note(dx: Float, col: Int) {
                    p.color = col
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = s * 0.11f
                    c.drawLine(x(0.56f) + dx, y(0.12f), x(0.56f) + dx, y(0.68f), p)
                    c.drawCircle(x(0.40f) + dx, y(0.70f), s * 0.16f, p)
                    path.reset()
                    path.moveTo(x(0.56f) + dx, y(0.12f))
                    path.cubicTo(x(0.60f) + dx, y(0.30f), x(0.72f) + dx, y(0.36f), x(0.88f) + dx, y(0.36f))
                    c.drawPath(path, p)
                }
                note(-s * 0.04f, Color.parseColor("#25F4EE"))
                note(s * 0.04f, Color.parseColor("#FE2C55"))
                note(0f, Color.WHITE)
                p.color = tint
            }
            LAYERS -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.5f), y(0.1f))
                path.lineTo(x(0.92f), y(0.32f))
                path.lineTo(x(0.5f), y(0.54f))
                path.lineTo(x(0.08f), y(0.32f))
                path.close()
                c.drawPath(path, p)
                path.reset()
                path.moveTo(x(0.08f), y(0.5f))
                path.lineTo(x(0.5f), y(0.72f))
                path.lineTo(x(0.92f), y(0.5f))
                c.drawPath(path, p)
                path.reset()
                path.moveTo(x(0.08f), y(0.68f))
                path.lineTo(x(0.5f), y(0.9f))
                path.lineTo(x(0.92f), y(0.68f))
                c.drawPath(path, p)
            }
            MIC -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.36f), y(0.06f), x(0.64f), y(0.54f)), s * 0.14f, s * 0.14f, p)
                c.drawArc(RectF(x(0.2f), y(0.3f), x(0.8f), y(0.78f)), 0f, 180f, false, p)
                c.drawLine(x(0.5f), y(0.78f), x(0.5f), y(0.94f), p)
                c.drawLine(x(0.34f), y(0.94f), x(0.66f), y(0.94f), p)
            }
            DUPLICATE -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.08f), y(0.08f), x(0.68f), y(0.68f)), s * 0.08f, s * 0.08f, p)
                c.drawRoundRect(RectF(x(0.32f), y(0.32f), x(0.92f), y(0.92f)), s * 0.08f, s * 0.08f, p)
            }
            TIME_IN -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.18f), y(0.12f), x(0.18f), y(0.88f), p)
                c.drawLine(x(0.32f), y(0.5f), x(0.9f), y(0.5f), p)
                c.drawLine(x(0.68f), y(0.28f), x(0.9f), y(0.5f), p)
                c.drawLine(x(0.68f), y(0.72f), x(0.9f), y(0.5f), p)
            }
            TIME_OUT -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.82f), y(0.12f), x(0.82f), y(0.88f), p)
                c.drawLine(x(0.1f), y(0.5f), x(0.68f), y(0.5f), p)
                c.drawLine(x(0.46f), y(0.28f), x(0.68f), y(0.5f), p)
                c.drawLine(x(0.46f), y(0.72f), x(0.68f), y(0.5f), p)
            }
            TIME_ALL -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.1f), y(0.12f), x(0.1f), y(0.88f), p)
                c.drawLine(x(0.9f), y(0.12f), x(0.9f), y(0.88f), p)
                c.drawLine(x(0.24f), y(0.5f), x(0.76f), y(0.5f), p)
                c.drawLine(x(0.24f), y(0.5f), x(0.4f), y(0.34f), p)
                c.drawLine(x(0.24f), y(0.5f), x(0.4f), y(0.66f), p)
                c.drawLine(x(0.76f), y(0.5f), x(0.6f), y(0.34f), p)
                c.drawLine(x(0.76f), y(0.5f), x(0.6f), y(0.66f), p)
            }
            OPACITY -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.5f), s * 0.4f, p)
                p.style = Paint.Style.FILL
                c.drawArc(RectF(x(0.1f), y(0.1f), x(0.9f), y(0.9f)), -90f, 180f, true, p)
            }
            ROTATE -> {
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(x(0.14f), y(0.14f), x(0.86f), y(0.86f)), -30f, 300f, false, p)
                c.drawLine(x(0.81f), y(0.32f), x(0.84f), y(0.08f), p)
                c.drawLine(x(0.81f), y(0.32f), x(0.58f), y(0.3f), p)
            }
            FLIP -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.5f), y(0.06f), x(0.5f), y(0.94f), p)
                path.reset()
                path.moveTo(x(0.34f), y(0.22f))
                path.lineTo(x(0.34f), y(0.78f))
                path.lineTo(x(0.06f), y(0.78f))
                path.close()
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(x(0.66f), y(0.22f))
                path.lineTo(x(0.66f), y(0.78f))
                path.lineTo(x(0.94f), y(0.78f))
                path.close()
                c.drawPath(path, p)
            }
            FRONT -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.08f), y(0.08f), x(0.62f), y(0.62f)), s * 0.08f, s * 0.08f, p)
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(x(0.36f), y(0.36f), x(0.92f), y(0.92f)), s * 0.08f, s * 0.08f, p)
            }
            BEHIND -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(x(0.08f), y(0.08f), x(0.62f), y(0.62f)), s * 0.08f, s * 0.08f, p)
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.36f), y(0.36f), x(0.92f), y(0.92f)), s * 0.08f, s * 0.08f, p)
            }
            EDIT -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.12f), y(0.88f))
                path.lineTo(x(0.18f), y(0.64f))
                path.lineTo(x(0.7f), y(0.12f))
                path.lineTo(x(0.88f), y(0.3f))
                path.lineTo(x(0.36f), y(0.82f))
                path.close()
                c.drawPath(path, p)
                c.drawLine(x(0.58f), y(0.24f), x(0.76f), y(0.42f), p)
            }
            RATIO -> {
                p.style = Paint.Style.STROKE
                for (corner in 0 until 4) {
                    val sx = if (corner % 2 == 0) 0.08f else 0.92f
                    val sy = if (corner < 2) 0.12f else 0.88f
                    val ex = if (corner % 2 == 0) 0.32f else 0.68f
                    val ey = if (corner < 2) 0.36f else 0.64f
                    c.drawLine(x(sx), y(sy), x(ex), y(sy), p)
                    c.drawLine(x(sx), y(sy), x(sx), y(ey), p)
                }
            }
            CHEVRON_LEFT -> {
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.64f), y(0.14f), x(0.3f), y(0.5f), p)
                c.drawLine(x(0.3f), y(0.5f), x(0.64f), y(0.86f), p)
            }
            LOOP -> {
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(x(0.1f), y(0.2f), x(0.9f), y(0.8f)), 200f, 140f, false, p)
                c.drawArc(RectF(x(0.1f), y(0.2f), x(0.9f), y(0.8f)), 20f, 140f, false, p)
                c.drawLine(x(0.86f), y(0.36f), x(0.88f), y(0.14f), p)
                c.drawLine(x(0.86f), y(0.36f), x(0.64f), y(0.34f), p)
                c.drawLine(x(0.14f), y(0.64f), x(0.12f), y(0.86f), p)
                c.drawLine(x(0.14f), y(0.64f), x(0.36f), y(0.66f), p)
            }
            PARTS -> {
                p.style = Paint.Style.STROKE
                for (k in 0 until 3) {
                    val left = 0.04f + k * 0.34f
                    c.drawRoundRect(RectF(x(left), y(0.24f), x(left + 0.24f), y(0.76f)), s * 0.05f, s * 0.05f, p)
                }
            }
            ANIM -> {
                p.style = Paint.Style.FILL
                c.drawCircle(x(0.18f), y(0.5f), s * 0.1f, p)
                p.style = Paint.Style.STROKE
                ln(0.34f, 0.5f, 0.56f, 0.5f)
                ln(0.62f, 0.28f, 0.88f, 0.5f)
                ln(0.88f, 0.5f, 0.62f, 0.72f)
            }
            A_IN -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.62f), y(0.16f)); path.lineTo(x(0.82f), y(0.16f))
                path.lineTo(x(0.82f), y(0.84f)); path.lineTo(x(0.62f), y(0.84f))
                c.drawPath(path, p)
                ln(0.1f, 0.5f, 0.62f, 0.5f)
                ln(0.62f, 0.5f, 0.44f, 0.32f)
                ln(0.62f, 0.5f, 0.44f, 0.68f)
            }
            A_OUT -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.38f), y(0.16f)); path.lineTo(x(0.18f), y(0.16f))
                path.lineTo(x(0.18f), y(0.84f)); path.lineTo(x(0.38f), y(0.84f))
                c.drawPath(path, p)
                ln(0.4f, 0.5f, 0.92f, 0.5f)
                ln(0.92f, 0.5f, 0.74f, 0.32f)
                ln(0.92f, 0.5f, 0.74f, 0.68f)
            }
            TIMER -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.56f), s * 0.36f, p)
                ln(0.5f, 0.56f, 0.5f, 0.34f)
                ln(0.5f, 0.56f, 0.66f, 0.66f)
                ln(0.38f, 0.08f, 0.62f, 0.08f)
            }
            TRANS -> {
                p.style = Paint.Style.STROKE
                ln(0.1f, 0.32f, 0.88f, 0.32f)
                ln(0.88f, 0.32f, 0.7f, 0.14f)
                ln(0.88f, 0.32f, 0.7f, 0.5f)
                ln(0.9f, 0.7f, 0.12f, 0.7f)
                ln(0.12f, 0.7f, 0.3f, 0.52f)
                ln(0.12f, 0.7f, 0.3f, 0.88f)
            }
            E_NONE -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.5f), s * 0.4f, p)
                ln(0.2f, 0.8f, 0.8f, 0.2f)
            }
            E_FADE -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.38f), y(0.5f), s * 0.28f, p)
                c.drawCircle(x(0.62f), y(0.5f), s * 0.28f, p)
            }
            E_UP -> {
                p.style = Paint.Style.STROKE
                ln(0.5f, 0.88f, 0.5f, 0.14f)
                ln(0.5f, 0.14f, 0.26f, 0.38f)
                ln(0.5f, 0.14f, 0.74f, 0.38f)
            }
            E_DOWN -> {
                p.style = Paint.Style.STROKE
                ln(0.5f, 0.12f, 0.5f, 0.86f)
                ln(0.5f, 0.86f, 0.26f, 0.62f)
                ln(0.5f, 0.86f, 0.74f, 0.62f)
            }
            E_LEFT -> {
                p.style = Paint.Style.STROKE
                ln(0.88f, 0.5f, 0.14f, 0.5f)
                ln(0.14f, 0.5f, 0.38f, 0.26f)
                ln(0.14f, 0.5f, 0.38f, 0.74f)
            }
            E_RIGHT -> {
                p.style = Paint.Style.STROKE
                ln(0.12f, 0.5f, 0.86f, 0.5f)
                ln(0.86f, 0.5f, 0.62f, 0.26f)
                ln(0.86f, 0.5f, 0.62f, 0.74f)
            }
            E_BOUNCE -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.28f), s * 0.16f, p)
                ln(0.5f, 0.48f, 0.5f, 0.72f)
                ln(0.14f, 0.9f, 0.86f, 0.9f)
            }
            E_PULSE -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.04f), y(0.5f)); path.lineTo(x(0.28f), y(0.5f))
                path.lineTo(x(0.4f), y(0.18f)); path.lineTo(x(0.56f), y(0.82f))
                path.lineTo(x(0.68f), y(0.5f)); path.lineTo(x(0.96f), y(0.5f))
                c.drawPath(path, p)
            }
            E_FLOAT -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.4f), s * 0.24f, p)
                ln(0.28f, 0.86f, 0.72f, 0.86f)
            }
            E_SHAKE -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.05f), y(0.5f)); path.lineTo(x(0.2f), y(0.28f))
                path.lineTo(x(0.35f), y(0.72f)); path.lineTo(x(0.5f), y(0.28f))
                path.lineTo(x(0.65f), y(0.72f)); path.lineTo(x(0.8f), y(0.28f))
                path.lineTo(x(0.95f), y(0.5f))
                c.drawPath(path, p)
            }
            E_BLINK -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.5f), s * 0.14f, p)
                ln(0.5f, 0.08f, 0.5f, 0.24f); ln(0.5f, 0.76f, 0.5f, 0.92f)
                ln(0.08f, 0.5f, 0.24f, 0.5f); ln(0.76f, 0.5f, 0.92f, 0.5f)
                ln(0.2f, 0.2f, 0.31f, 0.31f); ln(0.69f, 0.69f, 0.8f, 0.8f)
                ln(0.8f, 0.2f, 0.69f, 0.31f); ln(0.31f, 0.69f, 0.2f, 0.8f)
            }
            E_BLACK -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(x(0.14f), y(0.14f), x(0.86f), y(0.86f)), s * 0.1f, s * 0.1f, p)
            }
            E_WHITE -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.14f), y(0.14f), x(0.86f), y(0.86f)), s * 0.1f, s * 0.1f, p)
            }
            C_BASIC -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.5f), s * 0.4f, p)
                p.style = Paint.Style.FILL
                c.drawArc(RectF(x(0.1f), y(0.1f), x(0.9f), y(0.9f)), -90f, 180f, true, p)
            }
            C_SLIDE -> {
                p.style = Paint.Style.STROKE
                ln(0.08f, 0.5f, 0.68f, 0.5f)
                ln(0.68f, 0.5f, 0.5f, 0.32f)
                ln(0.68f, 0.5f, 0.5f, 0.68f)
                ln(0.9f, 0.16f, 0.9f, 0.84f)
            }
            C_EFFECT -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.5f), y(0.06f)); path.lineTo(x(0.6f), y(0.4f))
                path.lineTo(x(0.94f), y(0.5f)); path.lineTo(x(0.6f), y(0.6f))
                path.lineTo(x(0.5f), y(0.94f)); path.lineTo(x(0.4f), y(0.6f))
                path.lineTo(x(0.06f), y(0.5f)); path.lineTo(x(0.4f), y(0.4f))
                path.close()
                c.drawPath(path, p)
            }
            TEMPLATE -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.1f), y(0.1f), x(0.9f), y(0.9f)), s * 0.1f, s * 0.1f, p)
                ln(0.1f, 0.38f, 0.9f, 0.38f)
                ln(0.42f, 0.38f, 0.42f, 0.9f)
            }
            SWAP -> {
                p.style = Paint.Style.STROKE
                ln(0.12f, 0.32f, 0.88f, 0.32f)
                ln(0.88f, 0.32f, 0.72f, 0.16f)
                ln(0.88f, 0.32f, 0.72f, 0.48f)
                ln(0.88f, 0.68f, 0.12f, 0.68f)
                ln(0.12f, 0.68f, 0.28f, 0.52f)
                ln(0.12f, 0.68f, 0.28f, 0.84f)
            }
            REDO_REC -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.36f), y(0.06f), x(0.64f), y(0.5f)), s * 0.14f, s * 0.14f, p)
                c.drawArc(RectF(x(0.14f), y(0.26f), x(0.86f), y(0.9f)), 20f, 140f, false, p)
                ln(0.2f, 0.72f, 0.2f, 0.92f)
                ln(0.2f, 0.72f, 0.4f, 0.72f)
            }
            NOISE -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.04f), y(0.5f))
                path.lineTo(x(0.22f), y(0.5f))
                path.lineTo(x(0.32f), y(0.22f))
                path.lineTo(x(0.46f), y(0.8f))
                path.lineTo(x(0.58f), y(0.3f))
                path.lineTo(x(0.68f), y(0.5f))
                path.lineTo(x(0.96f), y(0.5f))
                c.drawPath(path, p)
                ln(0.12f, 0.9f, 0.88f, 0.1f)
            }
            VOICE -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.3f), s * 0.18f, p)
                c.drawArc(RectF(x(0.16f), y(0.56f), x(0.84f), y(1.2f)), 200f, 140f, false, p)
            }
            FX -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.04f), y(0.5f))
                path.cubicTo(x(0.14f), y(0.1f), x(0.26f), y(0.1f), x(0.36f), y(0.5f))
                path.cubicTo(x(0.46f), y(0.9f), x(0.58f), y(0.9f), x(0.68f), y(0.5f))
                path.cubicTo(x(0.76f), y(0.2f), x(0.86f), y(0.2f), x(0.96f), y(0.5f))
                c.drawPath(path, p)
                ln(0.04f, 0.9f, 0.96f, 0.9f)
                ln(0.04f, 0.1f, 0.96f, 0.1f)
            }
            KEYBOARD -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.04f), y(0.2f), x(0.96f), y(0.8f)), s * 0.1f, s * 0.1f, p)
                for (i in 0..3) c.drawPoint(x(0.22f + i * 0.186f), y(0.4f), p)
                ln(0.26f, 0.64f, 0.74f, 0.64f)
            }
            COLOR -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x(0.5f), y(0.5f), s * 0.44f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(x(0.5f), y(0.5f), s * 0.24f, p)
            }
            FONT -> {
                p.style = Paint.Style.FILL
                p.textSize = s * 0.9f
                p.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
                c.drawText("A", x(0.0f), y(0.84f), p)
                p.textSize = s * 0.6f
                p.typeface = android.graphics.Typeface.DEFAULT_BOLD
                c.drawText("a", x(0.56f), y(0.84f), p)
                p.typeface = null
            }
            STYLE -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(x(0.45f), y(0.08f))
                path.lineTo(x(0.55f), y(0.38f))
                path.lineTo(x(0.86f), y(0.48f))
                path.lineTo(x(0.55f), y(0.58f))
                path.lineTo(x(0.45f), y(0.88f))
                path.lineTo(x(0.35f), y(0.58f))
                path.lineTo(x(0.04f), y(0.48f))
                path.lineTo(x(0.35f), y(0.38f))
                path.close()
                c.drawPath(path, p)
                ln(0.86f, 0.74f, 0.86f, 0.96f)
                ln(0.75f, 0.85f, 0.97f, 0.85f)
            }
            POSITION -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(x(0.08f), y(0.08f), x(0.92f), y(0.92f)), s * 0.12f, s * 0.12f, p)
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(x(0.22f), y(0.22f), x(0.46f), y(0.36f)), s * 0.04f, s * 0.04f, p)
                c.drawRoundRect(RectF(x(0.54f), y(0.64f), x(0.78f), y(0.78f)), s * 0.04f, s * 0.04f, p)
            }
            PARAGRAPH -> {
                p.style = Paint.Style.STROKE
                ln(0.1f, 0.2f, 0.9f, 0.2f)
                ln(0.1f, 0.4f, 0.6f, 0.4f)
                ln(0.1f, 0.6f, 0.9f, 0.6f)
                ln(0.1f, 0.8f, 0.6f, 0.8f)
            }
            SPEED -> {
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(x(0.1f), y(0.2f), x(0.9f), y(1.0f)), 180f, 180f, false, p)
                ln(0.5f, 0.6f, 0.72f, 0.36f)
                ln(0.12f, 0.6f, 0.2f, 0.6f)
                ln(0.8f, 0.6f, 0.88f, 0.6f)
                ln(0.5f, 0.24f, 0.5f, 0.32f)
            }
            TEXT_SIZE -> {
                p.style = Paint.Style.FILL
                p.typeface = android.graphics.Typeface.DEFAULT_BOLD
                p.textSize = s * 0.5f
                c.drawText("A", x(0.0f), y(0.8f), p)
                p.textSize = s * 0.95f
                c.drawText("A", x(0.42f), y(0.9f), p)
                p.typeface = null
            }
            else -> { // TUNE (pengaturan)
                p.style = Paint.Style.STROKE
                c.drawLine(x(0.06f), y(0.22f), x(0.94f), y(0.22f), p)
                c.drawLine(x(0.06f), y(0.5f), x(0.94f), y(0.5f), p)
                c.drawLine(x(0.06f), y(0.78f), x(0.94f), y(0.78f), p)
                p.style = Paint.Style.FILL
                c.drawCircle(x(0.66f), y(0.22f), s * 0.1f, p)
                c.drawCircle(x(0.34f), y(0.5f), s * 0.1f, p)
                c.drawCircle(x(0.7f), y(0.78f), s * 0.1f, p)
            }
        }

        if (mirror) c.restore()
    }
}


/** Gambar kotak kecil sesuai rasio (untuk pilihan ukuran di menu Crop). */
class RatioIcon(ctx: Context, private val rw: Int, private val rh: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dens = ctx.resources.displayMetrics.density

    override fun onDraw(c: Canvas) {
        val side = minOf(width, height) * 0.9f
        val r = rw.toFloat() / rh
        val w = if (r >= 1f) side else side * r
        val h = if (r >= 1f) side / r else side
        val l = (width - w) / 2f
        val t = (height - h) / 2f
        p.style = Paint.Style.STROKE
        p.color = Color.WHITE
        p.strokeWidth = 2f * dens
        c.drawRoundRect(RectF(l, t, l + w, t + h), 4f * dens, 4f * dens, p)
    }
}

/** Bingkai crop di atas pratinjau: garis tipis + sudut tebal + pegangan di tengah sisi (hiasan). */
class CropFrameView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dens = ctx.resources.displayMetrics.density

    override fun onDraw(c: Canvas) {
        val m = 3f * dens
        val l = m
        val t = m
        val r = width - m
        val b = height - m
        p.color = Color.WHITE
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 1.5f * dens
        c.drawRect(l, t, r, b, p)
        p.strokeWidth = 5f * dens
        val k = 22f * dens
        c.drawLine(l, t, l + k, t, p); c.drawLine(l, t, l, t + k, p)
        c.drawLine(r, t, r - k, t, p); c.drawLine(r, t, r, t + k, p)
        c.drawLine(l, b, l + k, b, p); c.drawLine(l, b, l, b - k, p)
        c.drawLine(r, b, r - k, b, p); c.drawLine(r, b, r, b - k, p)
        val h = 16f * dens
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        c.drawLine(cx - h, t, cx + h, t, p)
        c.drawLine(cx - h, b, cx + h, b, p)
        c.drawLine(l, cy - h, l, cy + h, p)
        c.drawLine(r, cy - h, r, cy + h, p)
    }
}

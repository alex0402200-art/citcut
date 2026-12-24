package com.contoh.vidioeditor

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale
import kotlin.math.max

/** Pembantu tampilan umum (semua dibuat lewat kode, gaya sama dengan editor). */
object CU {
    const val BG = "#0A0E14"
    const val CARD = "#111821"
    const val LINE = "#2A3441"
    const val FIELD = "#0F151D"
    const val FIELD_LINE = "#3A4656"
    const val TEXT = "#EAF0F6"
    const val MUTED = "#8A97A8"
    const val ACCENT = "#00C2FF"

    fun dp(c: Context, n: Int) = (n * c.resources.displayMetrics.density).toInt()

    fun box(c: Context, fill: String, r: Int, stroke: String? = null) = GradientDrawable().apply {
        setColor(Color.parseColor(fill))
        cornerRadius = dp(c, r).toFloat()
        if (stroke != null) setStroke(max(1, (1.5f * c.resources.displayMetrics.density).toInt()), Color.parseColor(stroke))
    }

    fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

    fun text(c: Context, t: String, size: Float, color: String = TEXT, bold: Boolean = false) = TextView(c).apply {
        text = t
        textSize = size
        setTextColor(Color.parseColor(color))
        if (bold) setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
    }

    fun label(c: Context, t: String) = text(c, t, 13f, MUTED, true)

    fun field(c: Context, hint: String, value: String = "") = EditText(c).apply {
        setText(value)
        this.hint = hint
        background = box(c, FIELD, 10, FIELD_LINE)
        setTextColor(Color.parseColor(TEXT))
        setHintTextColor(Color.parseColor("#6B7785"))
        setPadding(dp(c, 12), 0, dp(c, 12), 0)
        textSize = 14f
        isSingleLine = true
    }

    fun primary(c: Context, t: String, onClick: () -> Unit) = TextView(c).apply {
        text = t
        textSize = 16f
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        setTextColor(Color.parseColor("#04121A"))
        gravity = Gravity.CENTER
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor("#00C2FF"), Color.parseColor("#1E6BFF"))
        ).apply { cornerRadius = dp(c, 27).toFloat() }
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun outline(c: Context, t: String, color: String = ACCENT, onClick: () -> Unit) = TextView(c).apply {
        text = t
        textSize = 14f
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        setTextColor(Color.parseColor(color))
        gravity = Gravity.CENTER
        background = box(c, "#00000000", 10, color)
        setPadding(dp(c, 14), 0, dp(c, 14), 0)
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun chip(c: Context, t: String, on: Boolean, onClick: () -> Unit) = TextView(c).apply {
        text = t
        textSize = 13f
        setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        setTextColor(Color.parseColor(if (on) "#04121A" else TEXT))
        background = if (on) box(c, ACCENT, 10) else box(c, CARD, 10, LINE)
        setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8))
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun fmt(sec: Double): String {
        val t = sec.toInt().coerceAtLeast(0)
        val h = t / 3600
        val m = (t % 3600) / 60
        val s = t % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    /** Terima "90", "1:30", atau "1:02:03". */
    fun parseTime(s: String): Double? = try {
        val p = s.trim().split(":")
        when (p.size) {
            1 -> p[0].toDouble()
            2 -> p[0].toInt() * 60 + p[1].toDouble()
            3 -> p[0].toInt() * 3600 + p[1].toInt() * 60 + p[2].toDouble()
            else -> null
        }
    } catch (e: Exception) {
        null
    }

    /** Dialog tunggu sederhana: putaran + teks yang bisa diganti. */
    fun busy(act: Activity, msg: String): Pair<AlertDialog, TextView> {
        val tv = text(act, msg, 14f).apply {
            setPadding(dp(act, 20), dp(act, 12), dp(act, 20), dp(act, 8))
            gravity = Gravity.CENTER
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(act, 16), dp(act, 20), dp(act, 16), dp(act, 12))
            addView(ProgressBar(act))
            addView(tv)
        }
        val d = AlertDialog.Builder(act, R.style.CitcutDialog).setView(box).setCancelable(false).create()
        d.show()
        return Pair(d, tv)
    }

    /** Beri jarak dari bilah status dan navigasi (tampilan layar penuh di Android baru). */
    fun insets(v: View) {
        ViewCompat.setOnApplyWindowInsetsListener(v) { view, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(b.left, b.top, b.right, b.bottom)
            ins
        }
    }

    fun error(act: Activity, title: String, msg: String) {
        if (act.isFinishing) return
        AlertDialog.Builder(act, R.style.CitcutDialog).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show()
    }
}

/** Susunan yang membungkus ke baris berikutnya (untuk chip kata kunci dan ekspresi). */
class FlowLayout(ctx: Context) : ViewGroup(ctx) {
    var gap = 0

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = MeasureSpec.getSize(wSpec)
        var x = 0
        var y = 0
        var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == GONE) continue
            c.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
            if (x + c.measuredWidth > maxW && x > 0) {
                x = 0
                y += rowH + gap
                rowH = 0
            }
            x += c.measuredWidth + gap
            rowH = max(rowH, c.measuredHeight)
        }
        setMeasuredDimension(maxW, y + rowH)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l
        var x = 0
        var y = 0
        var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == GONE) continue
            if (x + c.measuredWidth > maxW && x > 0) {
                x = 0
                y += rowH + gap
                rowH = 0
            }
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
            x += c.measuredWidth + gap
            rowH = max(rowH, c.measuredHeight)
        }
    }
}

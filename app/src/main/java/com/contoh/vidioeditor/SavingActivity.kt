package com.contoh.vidioeditor

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Halaman proses: cincin progres, persen, status, tombol Batal. Berubah jadi Selesai/Gagal di akhir. */
class SavingActivity : AppCompatActivity() {

    private lateinit var ring: RingView
    private lateinit var bar: GradBar
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var pct: TextView
    private lateinit var btnCancel: TextView
    private lateinit var btnResult: TextView
    private lateinit var btnBack: TextView
    private lateinit var btnResume: TextView

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

    private fun pill(fill: String?, stroke: String, r: Int = 28) = GradientDrawable().apply {
        if (fill != null) setColor(Color.parseColor(fill)) else setColor(Color.TRANSPARENT)
        cornerRadius = dp(r).toFloat()
        setStroke(dp(2), Color.parseColor(stroke))
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#05070F"), Color.parseColor("#0A1030"), Color.parseColor("#05070F"))
            )
        }

        root.addView(View(this), lp(1, 0, 0.6f))
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.saving_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, lp(dp(190), dp(190)))

        ring = RingView(this)
        root.addView(ring, lp(dp(120), dp(120)).apply { setMargins(0, dp(28), 0, dp(20)) })

        title = TextView(this).apply {
            text = "Menyimpan Video..."
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        root.addView(title, lp(MATCH, WRAP))

        sub = TextView(this).apply {
            text = "Mohon tunggu sebentar"
            textSize = 15f
            setTextColor(Color.parseColor("#7F96D0"))
            gravity = Gravity.CENTER
        }
        root.addView(sub, lp(MATCH, WRAP).apply { setMargins(dp(8), dp(6), dp(8), 0) })

        bar = GradBar(this)
        pct = TextView(this).apply {
            text = "0%"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.END
        }
        val barRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(bar, lp(0, dp(14), 1f))
            addView(pct, lp(dp(52), WRAP))
        }
        root.addView(barRow, lp(MATCH, WRAP).apply { setMargins(dp(8), dp(28), dp(8), 0) })

        root.addView(DotsView(this), lp(dp(90), dp(24)).apply { setMargins(0, dp(30), 0, 0) })

        btnCancel = TextView(this).apply {
            text = "Batal"
            textSize = 15f
            setTextColor(Color.parseColor("#FF6B70"))
            gravity = Gravity.CENTER
            background = pill(null, "#FF5A5F")
            setOnClickListener {
                startService(
                    Intent(this@SavingActivity, ProcessService::class.java)
                        .setAction(ProcessService.ACTION_STOP)
                )
            }
        }
        btnResult = TextView(this).apply {
            text = "Lihat Hasil"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#1E6BFF"), Color.parseColor("#B62CFF"))
            ).apply { cornerRadius = dp(28).toFloat() }
            visibility = View.GONE
            setOnClickListener { openResults() }
        }
        btnResume = TextView(this).apply {
            text = "Lanjutkan"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#00C2FF"), Color.parseColor("#1E6BFF"))
            ).apply { cornerRadius = dp(28).toFloat() }
            visibility = View.GONE
            setOnClickListener { resumeExport() }
        }
        btnBack = TextView(this).apply {
            text = "Kembali"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = pill(null, "#3FD0FF")
            visibility = View.GONE
            setOnClickListener { finish() }
        }
        root.addView(View(this), lp(1, 0, 0.5f))
        root.addView(btnResume, lp(MATCH, dp(54)).apply { setMargins(dp(8), 0, dp(8), dp(12)) })
        root.addView(btnResult, lp(MATCH, dp(54)).apply { setMargins(dp(8), 0, dp(8), dp(12)) })
        root.addView(btnBack, lp(MATCH, dp(50)).apply { setMargins(dp(8), 0, dp(8), dp(12)) })
        root.addView(btnCancel, lp(MATCH, dp(50)).apply { setMargins(dp(8), 0, dp(8), dp(12)) })

        setContentView(root)
        WindowCompat.getInsetsController(window, root).let {
            it.isAppearanceLightStatusBars = false
            it.isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left + dp(28), b.top + dp(8), b.right + dp(28), b.bottom + dp(8))
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        ProcessService.onStatus = { t, p, m, fin -> render(t, p, m, fin) }
        if (ProcessService.lastText.isNotEmpty()) {
            render(
                ProcessService.lastText, ProcessService.lastP,
                ProcessService.lastM, !ProcessService.running
            )
        } else {
            render("Menyiapkan...", 0, 0, false)
        }
    }

    override fun onPause() {
        ProcessService.onStatus = null
        super.onPause()
    }

    private fun render(t: String, p: Int, m: Int, fin: Boolean) {
        val frac = if (m > 0) (p.toFloat() / m).coerceIn(0f, 1f) else 0f
        if (!fin) {
            title.text = if (t.startsWith("Mengunduh")) "Mengunduh Video..." else "Menyimpan Video..."
            sub.text = t
            ring.setProgress(if (m > 0) frac else -1f)
            bar.progress = frac
            pct.text = if (m > 0) "${(frac * 100).toInt()}%" else "..."
            btnCancel.visibility = View.VISIBLE
            btnResult.visibility = View.GONE
            btnResume.visibility = View.GONE
            btnBack.visibility = View.GONE
        } else {
            val ok = ProcessService.lastOk
            title.text = when {
                ok -> "Selesai!"
                t.startsWith("Dibatalkan") -> "Dibatalkan"
                else -> "Proses Berhenti"
            }
            sub.text = t
            ring.setProgress(if (ok) 1f else frac)
            bar.progress = if (ok) 1f else frac
            pct.text = if (ok) "100%" else "${(frac * 100).toInt()}%"
            btnCancel.visibility = View.GONE
            btnBack.visibility = View.VISIBLE
            // tombol Lihat Hasil dipakai kalau ada potongan yang sudah tersimpan
            btnResult.visibility = if (ok || t.contains("tersimpan")) View.VISIBLE else View.GONE
            btnResume.visibility = if (!ok && ProcessService.lastStart != null) View.VISIBLE else View.GONE
        }
    }

    /** Lanjutkan proses yang terhenti: episode yang sudah tersimpan dilewati, tidak diulang. */
    private fun resumeExport() {
        val last = ProcessService.lastStart
        if (last == null) {
            Toast.makeText(this, "Buka editor lalu tekan Ekspor, pilih Lanjutkan.", Toast.LENGTH_LONG).show()
            return
        }
        val pid = last.getStringExtra("projectId")
        val sig = last.getStringExtra("sig") ?: ""
        val sp = getSharedPreferences("citcut_resume", MODE_PRIVATE)
        val done = if (pid != null && sp.getString("sig_$pid", "") == sig) {
            (sp.getStringSet("done_$pid", emptySet()) ?: emptySet()).mapNotNull { it.toIntOrNull() }
        } else emptyList()
        val i2 = Intent(last)
        i2.putExtra("skip", done.toIntArray())
        startForegroundService(i2)
        render("Melanjutkan...", 0, 1, false)
    }

    private fun openResults() {
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*")
            )
        } catch (_: Exception) {
            Toast.makeText(this, "Hasil ada di folder ${Prefs.folderLabel(this)}", Toast.LENGTH_LONG).show()
        }
    }
}

/** Cincin progres bergradasi; progres < 0 berarti berputar (belum tahu persennya). */
class RingView(ctx: Context) : View(ctx) {
    private var frac = -1f
    private var spin = 0f
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#12204A")
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private val iconFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()
    private var anim: ValueAnimator? = null

    fun setProgress(f: Float) {
        frac = f
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val sw = w * 0.085f
        track.strokeWidth = sw
        arc.strokeWidth = sw
        icon.strokeWidth = w * 0.03f
        rect.set(sw, sw, w - sw, h - sw)
        arc.shader = SweepGradient(
            w / 2f, h / 2f,
            intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#3F7BFF"),
                Color.parseColor("#E43BFF"), Color.parseColor("#00E5FF")),
            floatArrayOf(0f, 0.4f, 0.8f, 1f)
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1400
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { spin = it.animatedValue as Float; if (frac < 0f) invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        c.drawOval(rect, track)
        c.save()
        if (frac < 0f) {
            c.rotate(spin - 90f, width / 2f, height / 2f)
            c.drawArc(rect, 0f, 110f, false, arc)
        } else {
            c.rotate(-90f, width / 2f, height / 2f)
            c.drawArc(rect, 0f, 360f * frac.coerceAtLeast(0.01f), false, arc)
        }
        c.restore()

        // ikon file video di tengah
        val cx = width / 2f
        val cy = height / 2f
        val iw = width * 0.17f
        val ih = width * 0.21f
        val box = RectF(cx - iw, cy - ih, cx + iw, cy + ih)
        c.drawRoundRect(box, width * 0.04f, width * 0.04f, icon)
        val p = Path().apply {
            moveTo(cx - iw * 0.3f, cy - ih * 0.3f)
            lineTo(cx + iw * 0.5f, cy)
            lineTo(cx - iw * 0.3f, cy + ih * 0.3f)
            close()
        }
        c.drawPath(p, iconFill)
    }
}

/** Bar progres bulat dengan gradasi cyan ke magenta. */
class GradBar(ctx: Context) : View(ctx) {
    var progress = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F1A3C") }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        r.set(0f, 0f, width.toFloat(), h)
        c.drawRoundRect(r, h / 2, h / 2, track)
        val w = (width * progress).coerceAtLeast(if (progress > 0f) h else 0f)
        if (w > 0f) {
            fill.shader = LinearGradient(
                0f, 0f, width.toFloat(), 0f,
                Color.parseColor("#00E5FF"), Color.parseColor("#FF2BF0"), Shader.TileMode.CLAMP
            )
            r.set(0f, 0f, w, h)
            c.drawRoundRect(r, h / 2, h / 2, fill)
        }
    }
}

/** Tiga titik berdenyut sebagai penanda "sedang jalan". */
class DotsView(ctx: Context) : View(ctx) {
    private var t = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A3F8F")
        strokeWidth = 3f
    }
    private val cols = intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#3F7BFF"), Color.parseColor("#E43BFF"))
    private var anim: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim = ValueAnimator.ofFloat(0f, 3f).apply {
            duration = 1200
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val cy = height / 2f
        val gap = width / 3f
        c.drawLine(gap / 2, cy, width - gap / 2, cy, line)
        for (i in 0..2) {
            val d = Math.abs(((t - i + 3f) % 3f).let { if (it > 1.5f) 3f - it else it })
            val scale = 1f + 0.5f * (1f - d.coerceAtMost(1f))
            p.color = cols[i]
            c.drawCircle(gap / 2 + gap * i, cy, height * 0.2f * scale, p)
        }
    }
}

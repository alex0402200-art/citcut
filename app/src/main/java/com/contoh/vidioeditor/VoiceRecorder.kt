package com.contoh.vidioeditor

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File

/**
 * Panel rekam suara (m4a) di bagian bawah. Izin mikrofon harus sudah diberikan.
 *
 * [onBegin] dipanggil tepat saat perekaman mulai (isinya: video ikut diputar atau tidak),
 * [onEnd] saat berhenti dengan cara apa pun, [onSaved] kalau hasilnya disimpan.
 */
class VoiceRecorder(
    private val act: Activity,
    private val startLabel: String,
    private val onBegin: (Boolean) -> Unit,
    private val onEnd: () -> Unit,
    private val onSaved: (File) -> Unit
) {
    private var rec: MediaRecorder? = null
    private var file: File? = null
    private var startAt = 0L
    private var counting = 0
    private var followVideo = true
    private var dialog: Dialog? = null
    private var timer: TextView? = null
    private var hint: TextView? = null
    private val h = Handler(Looper.getMainLooper())

    val recording: Boolean get() = rec != null

    private val tick = object : Runnable {
        override fun run() {
            val s = (SystemClock.elapsedRealtime() - startAt) / 1000
            timer?.text = "%02d:%02d".format(s / 60, s % 60)
            h.postDelayed(this, 200)
        }
    }

    private val countdown = object : Runnable {
        override fun run() {
            if (counting > 0) {
                timer?.text = counting.toString()
                counting--
                h.postDelayed(this, 700)
            } else {
                begin()
            }
        }
    }

    private var ring: android.widget.FrameLayout? = null
    private var dot: android.view.View? = null
    private var closeBtn: android.view.View? = null
    private var modeBox: LinearLayout? = null

    private fun dp(n: Int) = (n * act.resources.displayMetrics.density).toInt()

    /** Tombol bulat merah. Saat merekam isinya mengecil jadi kotak merah. */
    private fun paintButton(on: Boolean) {
        val d = dot ?: return
        val size = if (on) dp(24) else dp(44)
        d.layoutParams = android.widget.FrameLayout.LayoutParams(size, size, Gravity.CENTER)
        d.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.parseColor("#FF3B30"))
            cornerRadius = if (on) dp(6).toFloat() else size / 2f
        }
        modeBox?.alpha = if (on || counting > 0 || h.hasCallbacks(countdown)) 0.4f else 1f
        closeBtn?.visibility = if (on) android.view.View.INVISIBLE else android.view.View.VISIBLE
    }

    private fun chip(label: String, glyph: Int, on: Boolean): LinearLayout {
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), 0, dp(9), 0)
        }
        val ic = Ikon(act, glyph).apply { glyphDp = 13f }
        val tv = TextView(act).apply { text = label; textSize = 11f }
        box.addView(ic, LinearLayout.LayoutParams(dp(13), dp(13)))
        box.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
        box.tag = arrayOf(ic, tv)
        paintChip(box, on)
        return box
    }

    private fun paintChip(box: LinearLayout, on: Boolean) {
        val col = Color.parseColor(if (on) "#00C2FF" else "#A1A1A6")
        @Suppress("UNCHECKED_CAST")
        val parts = box.tag as Array<Any>
        (parts[0] as Ikon).tint = col
        (parts[1] as TextView).setTextColor(col)
        box.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), Color.parseColor(if (on) "#00C2FF" else "#2A3644"))
            setColor(Color.parseColor(if (on) "#1500C2FF" else "#00000000"))
        }
    }

    /** Panel kecil satu baris di bagian bawah, supaya pratinjau dan garis waktu tetap terlihat. */
    fun show() {
        val d = Dialog(act)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(14), dp(10), dp(8), dp(10))
        }
        // waktu dan keterangan
        val left = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val t = TextView(act).apply {
            text = "00:00"
            textSize = 26f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#F5F5F7"))
        }
        timer = t
        val info = TextView(act).apply {
            text = "Mulai di $startLabel"
            textSize = 10f
            setTextColor(Color.parseColor("#A1A1A6"))
        }
        hint = info
        left.addView(t)
        left.addView(info)
        root.addView(left, LinearLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(android.view.View(act), LinearLayout.LayoutParams(0, 1, 1f))

        // tombol rekam
        val ringView = android.widget.FrameLayout(act).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(3), Color.WHITE)
            }
            isClickable = true
            contentDescription = "Rekam"
            setOnClickListener { press() }
        }
        val inner = android.view.View(act)
        dot = inner
        ringView.addView(inner)
        ring = ringView
        root.addView(ringView, LinearLayout.LayoutParams(dp(60), dp(60)))
        root.addView(android.view.View(act), LinearLayout.LayoutParams(0, 1, 1f))

        // video jalan atau diam
        val modes = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val cFollow = chip("Video jalan", Ikon.PLAY, followVideo)
        val cStill = chip("Video diam", Ikon.PAUSE, !followVideo)
        cFollow.setOnClickListener {
            if (rec == null && counting == 0) { followVideo = true; paintChip(cFollow, true); paintChip(cStill, false) }
        }
        cStill.setOnClickListener {
            if (rec == null && counting == 0) { followVideo = false; paintChip(cFollow, false); paintChip(cStill, true) }
        }
        modes.addView(cFollow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)))
        modes.addView(cStill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply { topMargin = dp(4) })
        modeBox = modes
        root.addView(modes)

        // tutup
        val x = Ikon(act, Ikon.CLOSE).apply {
            glyphDp = 18f
            contentDescription = "Tutup"
            setOnClickListener { d.dismiss() }
        }
        closeBtn = x
        root.addView(x, LinearLayout.LayoutParams(dp(36), dp(36)).apply { gravity = Gravity.TOP })

        d.setContentView(root)
        d.setCanceledOnTouchOutside(false)
        d.window?.let { w ->
            w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            w.setGravity(Gravity.BOTTOM)
        }
        d.setOnDismissListener {
            h.removeCallbacks(countdown)
            counting = 0
            stop()
            dialog = null
        }
        dialog = d
        d.show()
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        paintButton(false)
    }

    private fun press() {
        when {
            rec != null -> finish()
            h.hasCallbacks(countdown) -> {
                h.removeCallbacks(countdown)
                counting = 0
                timer?.text = "00:00"
                hint?.text = "Mulai di $startLabel"
                paintButton(false)
            }
            else -> {
                counting = 3
                hint?.text = "Bersiap…"
                h.post(countdown)
                paintButton(false)
            }
        }
    }

    private fun begin() {
        val dir = File(act.filesDir, "voices").apply { mkdirs() }
        val f = File(dir, "rec_${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(act) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(128_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            f.delete()
            timer?.text = "00:00"
            hint?.text = "Mulai di $startLabel"
            paintButton(false)
            Toast.makeText(act, "Tidak bisa merekam: ${e.message}", Toast.LENGTH_LONG).show()
            return
        }
        rec = r
        file = f
        startAt = SystemClock.elapsedRealtime()
        hint?.text = "Sedang merekam"
        paintButton(true)
        onBegin(followVideo)
        h.post(tick)
    }

    /** Berhenti, simpan, dan tutup panel. */
    fun finish() {
        stop()
        dialog?.dismiss()
    }

    private fun stop() {
        val r = rec ?: return
        rec = null
        h.removeCallbacks(tick)
        val length = SystemClock.elapsedRealtime() - startAt
        var ok = true
        try {
            r.stop()
        } catch (_: Exception) {
            ok = false
        }
        r.release()
        onEnd()
        val f = file ?: return
        if (ok && length > 500L) {
            onSaved(f)
        } else {
            f.delete()
            Toast.makeText(act, "Rekaman terlalu singkat", Toast.LENGTH_SHORT).show()
        }
    }
}

package com.contoh.vidioeditor

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

// Fitur filter warna.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

internal fun MainActivity.showFilter() {
    val u = videoUri ?: return
    pauseIfPlaying()
    val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    val gc = clipAt(trim.positionMs)
    val base = grabFrame(clips.getOrNull(gc)?.uri ?: u, trim.positionMs - clipStart(gc), 300)
    var tLook = flLook
    var tBr = flBright
    var tCo = flContrast
    var tSa = flSat

    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(8), dp(16), dp(4))
    }
    val img = ImageView(this).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setBackgroundColor(Color.BLACK)
    }
    box.addView(img, lp(MATCH, dp(200)))
    fun refresh() {
        if (base != null) img.setImageBitmap(ColorLook.applyPreview(base, tLook, tBr, tCo, tSa))
    }

    val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val chipViews = ArrayList<TextView>()
    fun paintChips() {
        for ((i, c) in chipViews.withIndex()) {
            c.background = shape(if (i == tLook) "#00C2FF" else "#2A333D", 16)
            c.setTextColor(if (i == tLook) Color.BLACK else Color.WHITE)
        }
    }
    for ((i, n) in ColorLook.names.withIndex()) {
        val c = TextView(this).apply {
            text = n
            textSize = 13f
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener {
                tLook = i
                paintChips()
                refresh()
            }
        }
        chipViews.add(c)
        chips.addView(c, lp(WRAP, WRAP).apply { setMargins(0, 0, dp(8), 0) })
    }
    val hs = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(chips)
    }
    box.addView(hs, lp(MATCH, WRAP).apply { setMargins(0, dp(10), 0, dp(4)) })
    paintChips()

    val seekViews = ArrayList<SeekBar>()
    fun slider(name: String, init: Int, set: (Int) -> Unit) {
        val lab = TextView(this).apply { textSize = 13f }
        fun txt(v: Int) {
            lab.text = "$name: ${if (v > 0) "+" else ""}$v"
        }
        txt(init)
        val sb = SeekBar(this).apply {
            max = 200
            progress = init + 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    txt(p - 100)
                    set(p - 100)
                    if (fromUser) refresh()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        seekViews.add(sb)
        box.addView(lab, lp(MATCH, WRAP).apply { setMargins(0, dp(6), 0, 0) })
        box.addView(sb, lp(MATCH, WRAP))
    }
    slider("Kecerahan", tBr) { tBr = it }
    slider("Kontras", tCo) { tCo = it }
    slider("Saturasi", tSa) { tSa = it }
    box.addView(
        TextView(this).apply {
            text = "Berlaku untuk seluruh video dan terlihat di hasil ekspor."
            textSize = 12f
            setTextColor(Color.GRAY)
        },
        lp(MATCH, WRAP).apply { setMargins(0, dp(8), 0, 0) }
    )
    refresh()

    val sv = ScrollView(this).apply { addView(box) }
    val d = AlertDialog.Builder(this, R.style.CitcutDialog)
        .setTitle("Filter")
        .setView(sv)
        .setPositiveButton("Terapkan") { _, _ ->
            flLook = tLook
            flBright = tBr
            flContrast = tCo
            flSat = tSa
            refreshTints()
            saveProject()
        }
        .setNegativeButton("Batal", null)
        .setNeutralButton("Reset", null)
        .create()
    d.setOnShowListener {
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            tLook = 0
            tBr = 0
            tCo = 0
            tSa = 0
            for (sb in seekViews) sb.progress = 100
            paintChips()
            refresh()
        }
    }
    d.show()
}

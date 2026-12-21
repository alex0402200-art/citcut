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

// Fitur rasio, kualitas, dan crop.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

/** Ukuran yang dipilih saat menekan Buat Proyek. Template bawaan, kalau ada, tetap dipakai. */
internal fun MainActivity.applyStartRatio() {
    val w = intent.getIntExtra("ratioW", 0)
    val h = intent.getIntExtra("ratioH", 0)
    val auto = intent.getBooleanExtra("ratioAuto", false)
    if (!auto && (w <= 0 || h <= 0)) return
    if (tplBmp != null) {
        Toast.makeText(this, "Template aktif, ukuran video mengikuti template", Toast.LENGTH_LONG).show()
        return
    }
    ratioAuto = auto
    if (!auto) setRatio(w, h)
}

// ---------- Rasio dan kualitas ----------

/** Mengatur kotak pratinjau mengikuti rasio yang dipilih. */
internal fun MainActivity.fitBox() {
    val w = previewFrame.width
    val h = previewFrame.height
    if (w <= 0 || h <= 0) return
    var bh = h
    var bw = (h.toLong() * ratioW / ratioH).toInt()
    if (bw > w) {
        bw = w
        bh = (w.toLong() * ratioH / ratioW).toInt()
    }
    val p = previewBox.layoutParams as FrameLayout.LayoutParams
    if (p.width != bw || p.height != bh) {
        p.width = bw
        p.height = bh
        previewBox.layoutParams = p
    }
}

internal fun MainActivity.setRatio(w: Int, h: Int) {
    ratioW = w
    ratioH = h
    ratioChip.text = ratioLabel()
    fitBox()
    previewBox.post { applyZoom() }
    layer.refresh()
}

internal fun MainActivity.showRatioMenu(anchor: View) {
    if (ratioLocked()) return
    val m = PopupMenu(this, anchor)
    val names = listOf(
        "TikTok  9:16",
        "Instagram Reels / Story  9:16",
        "Instagram Feed  4:5",
        "Instagram Persegi  1:1",
        "YouTube  16:9",
        "YouTube Shorts  9:16",
        "3:4",
        "4:3",
        "Custom…"
    )
    names.forEachIndexed { i, n -> m.menu.add(0, i, i, n) }
    m.menu.add(1, 20, 20, (if (fillMode) "● " else "○ ") + "Potong otomatis (isi penuh)")
    m.menu.add(1, 21, 21, (if (!fillMode) "● " else "○ ") + "Utuh dengan bar hitam")
    m.setOnMenuItemClickListener {
        when (it.itemId) {
            0, 1, 5 -> { fillMode = true; setRatio(9, 16) }
            2 -> { fillMode = true; setRatio(4, 5) }
            3 -> { fillMode = true; setRatio(1, 1) }
            4 -> { fillMode = true; setRatio(16, 9) }
            6 -> { fillMode = true; setRatio(3, 4) }
            7 -> { fillMode = true; setRatio(4, 3) }
            8 -> askCustomRatio()
            20 -> { fillMode = true; setRatio(ratioW, ratioH) }
            21 -> { fillMode = false; setRatio(ratioW, ratioH) }
        }
        true
    }
    m.show()
}

internal fun MainActivity.askCustomRatio() {
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(20), dp(12), dp(20), dp(4))
    }
    val ew = EditText(this).apply {
        boxedField()
        inputType = InputType.TYPE_CLASS_NUMBER
        setText(ratioW.toString())
        gravity = Gravity.CENTER
    }
    val eh = EditText(this).apply {
        boxedField()
        inputType = InputType.TYPE_CLASS_NUMBER
        setText(ratioH.toString())
        gravity = Gravity.CENTER
    }
    row.addView(ew, lp(dp(80), wrap))
    row.addView(TextView(this).apply {
        text = "  :  "
        textSize = 20f
    })
    row.addView(eh, lp(dp(80), wrap))
    AlertDialog.Builder(this, R.style.CitcutDialog)
        .setTitle("Rasio custom (lebar : tinggi)")
        .setView(row)
        .setPositiveButton("Terapkan") { _, _ ->
            val w = ew.text.toString().toIntOrNull() ?: 0
            val h = eh.text.toString().toIntOrNull() ?: 0
            if (w < 1 || h < 1 || w > 100 || h > 100 || w.toFloat() / h > 4f || h.toFloat() / w > 4f) {
                Toast.makeText(
                    this, "Rasio tidak valid (angka 1 sampai 100, perbandingan maksimal 4:1)",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                setRatio(w, h)
                paintCropChips()
            }
        }
        .setNegativeButton("Batal", null)
        .show()
}

internal fun MainActivity.showQualityMenu(anchor: View) {
    val m = PopupMenu(this, anchor)
    m.menu.add(0, 0, 0, "540p (tercepat)")
    m.menu.add(0, 1, 1, "720p (cepat)")
    m.menu.add(0, 2, 2, "1080p (lebih tajam)")
    m.setOnMenuItemClickListener {
        quality = it.itemId
        qualityChip.text = qLabel()
        true
    }
    m.show()
}

// ---------- Menu Crop (ukuran video) ----------

internal fun MainActivity.paintCropChips() {
    for ((b, on) in listOf(Pair(fillChip, fillMode), Pair(barChip, !fillMode))) {
        b.background = GradientDrawable().apply {
            setColor(Color.parseColor("#1C232B"))
            cornerRadius = dp(10).toFloat()
            if (on) setStroke(dp(2), cyan)
        }
    }
    for ((chip, r) in cropChips) {
        val on = r[0] == ratioW && r[1] == ratioH
        chip.background = GradientDrawable().apply {
            setColor(Color.parseColor("#1C232B"))
            cornerRadius = dp(10).toFloat()
            if (on) setStroke(dp(2), cyan)
        }
    }
}

internal fun MainActivity.openCrop() {
    if (videoUri == null) return
    pauseIfPlaying()
    cropOldW = ratioW
    cropOldH = ratioH
    cropOldFill = fillMode
    cropOldS = layer.vScale
    cropOldX = layer.vTx
    cropOldY = layer.vTy
    cropOpen = true
    zoomMode = true
    layer.videoMode = true
    cropFrame.visibility = View.VISIBLE
    paintCropChips()
    updateBottom()
    refreshZoomTint()
    Toast.makeText(
        this, "Pilih ukuran di bawah. Cubit untuk memperbesar, geser untuk memindah posisi video.",
        Toast.LENGTH_LONG
    ).show()
}

internal fun MainActivity.pickCropRatio(w: Int, h: Int) {
    if (ratioLocked()) return
    fillMode = true
    setRatio(w, h)
    paintCropChips()
}

/** Isi penuh (pinggir terpotong) atau video utuh dengan bar hitam. */
internal fun MainActivity.pickFit(fill: Boolean) {
    if (ratioLocked()) return
    fillMode = fill
    setRatio(ratioW, ratioH)
    paintCropChips()
}

internal fun MainActivity.endCrop() {
    cropOpen = false
    zoomMode = false
    layer.videoMode = false
    cropFrame.visibility = View.GONE
    updateBottom()
    refreshZoomTint()
}

internal fun MainActivity.closeCrop() {
    endCrop()
    saveProject()
}

internal fun MainActivity.cancelCrop() {
    fillMode = cropOldFill
    setRatio(cropOldW, cropOldH)
    layer.vScale = cropOldS
    layer.vTx = cropOldX
    layer.vTy = cropOldY
    layer.post { applyZoom() }
    endCrop()
}

internal fun MainActivity.resetCrop() {
    fillMode = true
    if (tplBmp == null) setRatio(9, 16)
    layer.vScale = 1f
    layer.vTx = 0f
    layer.vTy = 0f
    layer.post { applyZoom() }
    paintCropChips()
}

// ---------- Template (bingkai video) ----------

internal fun MainActivity.ratioLocked(): Boolean {
    if (tplBmp != null) {
        Toast.makeText(
            this, "Ukuran dikunci oleh template. Hapus template di menu Autocut untuk mengubah ukuran.",
            Toast.LENGTH_LONG
        ).show()
        return true
    }
    return false
}

internal fun MainActivity.nearestRatio(w: Int, h: Int): Pair<Int, Int> {
    val a = w.toFloat() / h
    var bw = 9
    var bh = 16
    var best = Float.MAX_VALUE
    for (hh in 1..32) {
        for (ww in 1..32) {
            val e = kotlin.math.abs(ww.toFloat() / hh - a) + (ww + hh) * 0.0005f
            if (e < best) {
                best = e
                bw = ww
                bh = hh
            }
        }
    }
    return Pair(bw, bh)
}

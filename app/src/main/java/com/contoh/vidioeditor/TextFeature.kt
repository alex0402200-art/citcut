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

// Fitur teks, font, warna, ukuran, posisi.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

internal fun MainActivity.openTextBar() {
    textOpen = true
    updateBottom()
    (textKeyTool?.parent as? View ?: textKeyTool)?.visibility = if (layer.sel?.kind == 2) View.VISIBLE else View.GONE
}

/** Kotak ketik di atas keyboard. Teks berubah langsung di pratinjau; centang menutup keyboard. */
internal fun MainActivity.openKeyboard(o: OverlayItem) {
    pauseIfPlaying()
    dismissPopup()
    kbDialog?.dismiss()
    val d = android.app.Dialog(this)
    d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
    val row = LinearLayout(this)
    row.orientation = LinearLayout.HORIZONTAL
    row.gravity = Gravity.CENTER_VERTICAL
    row.setPadding(dp(12), dp(8), dp(8), dp(8))
    row.background = GradientDrawable().apply {
        setColor(Color.parseColor("#000000"))
        setStroke(dp(1), Color.parseColor("#26303A"))
    }
    val et = EditText(this)
    et.setText(o.text)
    et.hint = "Tulis teks di sini"
    et.textSize = 16f
    et.setTextColor(Color.WHITE)
    et.setHintTextColor(Color.parseColor("#6B7785"))
    et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    et.setSelectAllOnFocus(o.text == "Teks bebas")
    et.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            o.text = s?.toString() ?: ""
            layer.refresh()
        }
    })
    val ok = Ikon(this, Ikon.CHECK)
    ok.glyphDp = 19f
    ok.tint = cyan
    ok.contentDescription = "Selesai mengetik"
    ok.setOnClickListener { d.dismiss() }
    row.addView(et, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    row.addView(ok, lp(dp(52), dp(52)))
    d.setContentView(row)
    val w = d.window
    if (w != null) {
        w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w.setGravity(Gravity.BOTTOM)
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        w.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
    }
    d.setCanceledOnTouchOutside(false)
    d.setOnDismissListener {
        kbDialog = null
        if (o.kind == 2 && o.text.isBlank()) {
            removeLayer(o)
        } else {
            layer.refresh()
            updateInfo()
            autoSaveNow()
            if (layer.sel === o) openTextBar()
        }
    }
    kbDialog = d
    d.show()
    et.requestFocus()
}

internal fun MainActivity.onTextKey(key: String, anchor: View) {
    val o = layer.sel ?: return
    fun changed() {
        layer.refresh()
        autoSaveNow()
    }
    when (key) {
        "kb" -> if (o.kind == 2) openKeyboard(o)
        "ok" -> {
            dismissPopup()
            selectLayer(null)
        }
        "anim" -> {
            dismissPopup()
            openAnim()
        }
        "color" -> showPopup(anchor, "tcolor", textColorView(o, ::changed), 156)
        "font" -> showPopup(anchor, "tfont", fontView(o, ::changed), 320)
        "style" -> showPopup(
            anchor, "tstyle",
            pickerView(
                listOf(
                    PickRow(Ikon.STYLE, "Garis tepi"), PickRow(Ikon.STYLE, "Polos"),
                    PickRow(Ikon.STYLE, "Kotak"), PickRow(Ikon.STYLE, "Bayangan")
                ),
                o.style
            ) {
                o.style = it
                changed()
            },
            184
        )
        "para" -> showPopup(
            anchor, "tpara",
            pickerView(
                listOf(
                    PickRow(Ikon.PARAGRAPH, "Rata kiri"), PickRow(Ikon.PARAGRAPH, "Tengah"),
                    PickRow(Ikon.PARAGRAPH, "Rata kanan")
                ),
                o.align
            ) {
                o.align = it
                changed()
            },
            140
        )
        "pos" -> showPopup(anchor, "tpos", textPositionView(o, ::changed), 164)
        "size" -> showPopup(anchor, "tsize", textSizeView(o, ::changed), 84)
    }
}

internal fun MainActivity.textColorView(o: OverlayItem, changed: () -> Unit): View {
    val hexes = listOf(
        "#FFFFFF", "#000000", "#FFD400", "#FF3B30", "#FF9500",
        "#34C759", "#00C2FF", "#0A66FF", "#AF52DE", "#FF2D92",
        "#8E8E93", "#FFE8A3", "#7CFFB2", "#9ED8FF", "#FF9AA2"
    )
    val col = LinearLayout(this)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(dp(8), dp(8), dp(8), dp(8))
    val dots = ArrayList<Pair<View, Int>>()
    fun paint() {
        for ((v, c) in dots) {
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(c)
                if (c == o.color) setStroke(dp(3), cyan) else setStroke(dp(1), Color.GRAY)
            }
        }
    }
    for (r in 0 until 3) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for (k in 0 until 5) {
            val c = Color.parseColor(hexes[r * 5 + k])
            val v = View(this)
            v.contentDescription = "Warna " + hexes[r * 5 + k]
            v.setOnClickListener {
                o.color = c
                paint()
                changed()
            }
            dots.add(Pair(v, c))
            row.addView(v, lp(dp(36), dp(36)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
        col.addView(row)
    }
    paint()
    return col
}

/** Daftar font: bawaan, lalu "Font saya" dari folder pilihan pengguna (dibaca ulang tiap dibuka). */
internal fun MainActivity.fontView(o: OverlayItem, changed: () -> Unit): View {
    val mine = FontStore.sync(this)
    val box = LinearLayout(this)
    box.orientation = LinearLayout.VERTICAL
    box.setPadding(dp(6), dp(6), dp(6), dp(6))
    box.minimumWidth = dp(220)
    val rows = ArrayList<Pair<TextView, String>>()
    fun paint() {
        for ((tv, id) in rows) {
            val on = if (o.fontFile.isEmpty()) id == "b" + o.font else id == "f" + o.fontFile
            tv.setTextColor(if (on) cyan else Color.WHITE)
        }
    }
    fun item(label: String, face: Typeface, id: String, onPick: () -> Unit) {
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 17f
        tv.setTypeface(face, Typeface.NORMAL)
        tv.gravity = Gravity.CENTER_VERTICAL
        tv.setPadding(dp(12), 0, dp(16), 0)
        tv.setOnClickListener {
            onPick()
            paint()
            changed()
        }
        rows.add(Pair(tv, id))
        box.addView(tv, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
    }
    fun header(t: String) {
        val tv = TextView(this)
        tv.text = t
        tv.textSize = 12f
        tv.setTextColor(Color.parseColor("#8E8E93"))
        tv.setPadding(dp(12), dp(10), dp(12), dp(2))
        box.addView(tv, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    for ((i, n) in TextRender.fontNames.withIndex()) {
        item(n, TextRender.face(i), "b$i") {
            o.font = i
            o.fontFile = ""
        }
    }
    header("Font saya")
    if (mine.isEmpty()) {
        val tv = TextView(this)
        tv.text = if (FontStore.treeUri(this) == null) {
            "Belum ada folder. Pilih folder font di memori perangkat."
        } else {
            "Belum ada file .ttf atau .otf di folder itu."
        }
        tv.textSize = 12f
        tv.setTextColor(Color.parseColor("#6B7785"))
        tv.setPadding(dp(12), dp(4), dp(12), dp(4))
        box.addView(tv, lp(dp(220), ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    for (f in mine) {
        item(FontStore.label(f), TextRender.face(0, f.absolutePath), "f" + f.absolutePath) {
            o.fontFile = f.absolutePath
        }
    }
    val pick = TextView(this)
    pick.text = if (FontStore.treeUri(this) == null) "Pilih folder font…" else "Ganti folder font…"
    pick.textSize = 14f
    pick.setTextColor(cyan)
    pick.gravity = Gravity.CENTER_VERTICAL
    pick.setPadding(dp(12), 0, dp(16), 0)
    pick.setOnClickListener {
        dismissPopup()
        pickFontDir.launch(Uri.parse("content://com.android.externalstorage.documents/document/primary%3Afont"))
    }
    box.addView(pick, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
    paint()
    val sv = ScrollView(this)
    sv.addView(box)
    return sv
}

/** Kotak 3x3: ketuk salah satu untuk menaruh teks di sana. */
internal fun MainActivity.textPositionView(o: OverlayItem, changed: () -> Unit): View {
    val xs = floatArrayOf(0.25f, 0.5f, 0.75f)
    val ys = floatArrayOf(0.12f, 0.5f, 0.88f)
    val col = LinearLayout(this)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(dp(8), dp(8), dp(8), dp(8))
    for (r in 0 until 3) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for (k in 0 until 3) {
            val v = View(this)
            v.contentDescription = "Posisi " + (r * 3 + k + 1)
            v.background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C232B"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor("#3A4552"))
            }
            v.setOnClickListener {
                o.cx = xs[k]
                o.cy = ys[r]
                changed()
            }
            row.addView(v, lp(dp(48), dp(44)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
        col.addView(row)
    }
    return col
}

internal fun MainActivity.textSizeView(o: OverlayItem, changed: () -> Unit): View {
    val box = LinearLayout(this)
    box.orientation = LinearLayout.VERTICAL
    box.setPadding(dp(14), dp(10), dp(14), dp(10))
    box.minimumWidth = dp(250)
    val tv = TextView(this)
    tv.setTextColor(Color.WHITE)
    tv.textSize = 13f
    fun label() {
        tv.text = "Ukuran teks  " + (o.size * 1000).toInt()
    }
    label()
    val sb = SeekBar(this)
    sb.max = 100
    sb.progress = ((o.size - 0.02f) / 0.23f * 100).toInt().coerceIn(0, 100)
    sb.progressTintList = android.content.res.ColorStateList.valueOf(cyan)
    sb.thumbTintList = android.content.res.ColorStateList.valueOf(cyan)
    sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
            if (fromUser) {
                o.size = 0.02f + 0.23f * progress / 100f
                label()
                layer.refresh()
            }
        }

        override fun onStartTrackingTouch(bar: SeekBar) {}
        override fun onStopTrackingTouch(bar: SeekBar) {
            changed()
        }
    })
    box.addView(tv, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    box.addView(sb, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    return box
}

/** Hapus file yang tidak dipakai lagi oleh audio mana pun. */
internal fun MainActivity.dropFiles(paths: List<String>) {
    for (p in paths.toSet()) {
        if (p.isNotEmpty() && audios.none { it.path == p || it.origPath == p }) File(p).delete()
    }
}

/** Teks bebas: kotak teks muncul di pratinjau bersama keyboard; centang membuka toolbar teks. */
internal fun MainActivity.addFreeText() {
    val o = OverlayItem(2)
    o.text = "Teks bebas"
    o.cx = 0.5f
    o.cy = 0.4f
    o.size = 0.06f
    newLayerTiming(o, NEW_LAYER_MS)
    layer.items.add(o)
    refreshTints()
    selectLayer(o)
    openKeyboard(o)
    autoSaveNow()
}

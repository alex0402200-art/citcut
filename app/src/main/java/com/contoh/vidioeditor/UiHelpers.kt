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

// Alat bantu tampilan (ukuran, tombol, sheet, popup).
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

private fun shortLabel(tip: String) = when (tip) {
    "Ubah teks" -> "Ketik"
    "Warna teks" -> "Warna"
    "Jenis teks" -> "Font"
    "Gaya teks" -> "Gaya"
    "Posisi teks" -> "Posisi"
    "Jenis paragraf" -> "Paragraf"
    "Ukuran teks" -> "Ukuran"
    "Animasi masuk" -> "Masuk"
    "Animasi keluar" -> "Keluar"
    "Animasi keseluruhan" -> "Semua"
    "Lama animasi", "Lama transisi" -> "Durasi"
    "Terapkan ke semua sambungan" -> "Semua"
    "Rekam ulang" -> "Ulang"
    "Ganti dengan file audio" -> "Ganti"
    "Penghilang noise" -> "Noise"
    "Ubah suara" -> "Suara"
    "Efek suara" -> "Efek"
    else -> tip
}

/** Tombol toolbar berikon dengan tulisan fungsi di bawahnya. Yang dikembalikan adalah ikonnya. */
internal fun MainActivity.barButton(row: LinearLayout, type: Int, tip: String, wDp: Int = 0, onClick: (View) -> Unit): Ikon {
    val ic = Ikon(this, type)
    ic.glyphDp = 19f
    ic.tooltipText = tip
    ic.contentDescription = tip
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        contentDescription = tip
        setOnClickListener { onClick(ic) }
        addView(ic, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))
        addView(
            TextView(this@barButton).apply {
                text = shortLabel(tip)
                textSize = 10f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setTextColor(Color.parseColor("#B8B8BD"))
                gravity = Gravity.CENTER
                maxLines = 1
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }
    if (wDp > 0) row.addView(box, lp(dp(wDp + 8), WRAP_H)) else row.addView(box, lp(0, WRAP_H, 1f))
    return ic
}

private const val WRAP_H = ViewGroup.LayoutParams.WRAP_CONTENT

internal fun MainActivity.dismissPopup() {
    popup?.dismiss()
    popup = null
    popupKey = ""
}

/** Popup kecil di atas toolbar, supaya pratinjau tidak tertutup. Ketuk ikon yang sama lagi untuk menutup. */
internal fun MainActivity.showPopup(anchor: View, key: String, content: View, heightDp: Int) {
    val same = popupKey == key
    dismissPopup()
    if (same) return
    val pw = PopupWindow(content, ViewGroup.LayoutParams.WRAP_CONTENT, dp(heightDp))
    pw.setBackgroundDrawable(GradientDrawable().apply {
        setColor(Color.parseColor("#000000"))
        cornerRadius = dp(12).toFloat()
        setStroke(dp(1), Color.parseColor("#26303A"))
    })
    pw.isOutsideTouchable = true
    pw.isFocusable = true
    pw.elevation = dp(8).toFloat()
    val ic = anchor as? Ikon
    ic?.tint = cyan
    pw.setOnDismissListener {
        ic?.tint = Color.WHITE
        if (popup === pw) {
            popup = null
            popupKey = ""
        }
    }
    val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    content.measure(spec, spec)
    val w = maxOf(content.measuredWidth, dp(150))
    pw.width = w
    val loc = IntArray(2)
    anchor.getLocationOnScreen(loc)
    val sw = resources.displayMetrics.widthPixels
    val x = (loc[0] + anchor.width / 2 - w / 2).coerceIn(dp(8), maxOf(dp(8), sw - w - dp(8)))
    val y = loc[1] - dp(heightDp) - dp(8)
    popup = pw
    popupKey = key
    pw.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
}

internal fun MainActivity.pickerView(rows: List<PickRow>, current: Int, onPick: (Int) -> Unit): View {
    val list = LinearLayout(this)
    list.orientation = LinearLayout.VERTICAL
    list.setPadding(dp(6), dp(6), dp(6), dp(6))
    val icons = ArrayList<Ikon>()
    val texts = ArrayList<TextView>()
    fun paint(sel: Int) {
        for (k in icons.indices) {
            val on = k == sel
            icons[k].tint = if (on) cyan else Color.WHITE
            texts[k].setTextColor(if (on) cyan else Color.WHITE)
        }
    }
    for ((i, r) in rows.withIndex()) {
        val ic = Ikon(this, r.icon)
        val tv = TextView(this)
        tv.text = r.label
        tv.textSize = 13f
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(4), 0, dp(16), 0)
        row.isClickable = true
        row.setOnClickListener {
            paint(i)
            onPick(i)
        }
        row.addView(ic, lp(dp(36), dp(40)))
        row.addView(tv, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        list.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
        icons.add(ic)
        texts.add(tv)
    }
    paint(current)
    val sv = ScrollView(this)
    sv.addView(list)
    return sv
}

internal fun MainActivity.durView(title: String, ms: Long, minMs: Long, maxMs: Long, onChange: (Long) -> Unit, onDone: () -> Unit): View {
    val box = LinearLayout(this)
    box.orientation = LinearLayout.VERTICAL
    box.setPadding(dp(14), dp(10), dp(14), dp(10))
    box.minimumWidth = dp(250)
    val tv = TextView(this)
    tv.setTextColor(Color.WHITE)
    tv.textSize = 13f
    fun label(v: Long) {
        tv.text = title + "  " + (v / 100L) / 10 + "," + (v / 100L) % 10 + " detik"
    }
    label(ms)
    val sb = SeekBar(this)
    sb.max = ((maxMs - minMs) / 100L).toInt()
    sb.progress = ((ms - minMs) / 100L).toInt().coerceIn(0, sb.max)
    sb.progressTintList = android.content.res.ColorStateList.valueOf(cyan)
    sb.thumbTintList = android.content.res.ColorStateList.valueOf(cyan)
    sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
            val v = minMs + progress * 100L
            label(v)
            if (fromUser) onChange(v)
        }

        override fun onStartTrackingTouch(bar: SeekBar) {}
        override fun onStopTrackingTouch(bar: SeekBar) {
            onDone()
        }
    })
    box.addView(tv, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    box.addView(sb, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    return box
}

// ---------- Pembantu tampilan ----------

internal fun MainActivity.dp(n: Int) = (n * resources.displayMetrics.density).toInt()

internal fun MainActivity.lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

internal fun MainActivity.shape(hex: String, r: Int) = GradientDrawable().apply {
    setColor(Color.parseColor(hex))
    cornerRadius = dp(r).toFloat()
}

internal fun MainActivity.icon(type: Int, tip: String, onClick: () -> Unit) = Ikon(this, type).apply {
    glyphDp = 19f
    tooltipText = tip
    contentDescription = tip
    setOnClickListener { onClick() }
}

/** Tombol toolbar: ikon + tulisan di bawahnya. */
internal fun MainActivity.tool(type: Int, label: String, onClick: () -> Unit): Pair<LinearLayout, Ikon> {
    val ic = Ikon(this, type)
    ic.glyphDp = 19f
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        contentDescription = label
        setOnClickListener { onClick() }
        addView(ic, LinearLayout.LayoutParams(dp(58), dp(32)))
        addView(
            TextView(self).apply {
                text = label
                textSize = 10f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setTextColor(Color.parseColor("#B8B8BD"))
                gravity = Gravity.CENTER
                maxLines = 1
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }
    return Pair(box, ic)
}

internal fun MainActivity.qLabel() = when (quality) {
    0 -> "540P ▾"
    2 -> "1080P ▾"
    else -> "720P ▾"
}

internal fun MainActivity.ratioLabel() = "$ratioW:$ratioH${if (fillMode) " ✂" else ""} ▾"

internal fun MainActivity.refreshTints() {
    refreshAutocutBtn()
    refreshOverlayBtn()
    icFilter.tint = if (flLook != 0 || flBright != 0 || flContrast != 0 || flSat != 0) cyan else Color.WHITE
    icVolume.tint = if (muteOrig || origVol != 100) cyan else Color.WHITE
    trim.muted = muteOrig
    trim.audioLabel = when {
        muteOrig -> "Suara asli dibisukan"
        origVol != 100 -> "Suara asli $origVol%"
        else -> "Suara asli"
    }
    refreshTracks()
}

// ---------- Menu Lapisan ----------

internal fun MainActivity.bottomSheet(view: View): AlertDialog {
    val d = AlertDialog.Builder(this, R.style.CitcutDialog).setView(view).create()
    d.window?.setBackgroundDrawable(shape("#000000", 18))
    d.window?.setGravity(Gravity.BOTTOM)
    return d
}

internal fun MainActivity.layerTitle(o: OverlayItem): String = when (o.kind) {
    0 -> "Gambar: ${o.name}"
    1 -> "Part / Episode: ${layer.epLabel}"
    2 -> "Teks: ${o.text.replace('\n', ' ').take(24)}"
    else -> "Video: ${o.name}"
}

internal fun MainActivity.layerIcon(o: OverlayItem): Int = when (o.kind) {
    0 -> Ikon.IMAGE
    3 -> Ikon.FILM
    else -> Ikon.TEXT
}

internal fun MainActivity.layerRow(iconType: Int, title: String, onClick: () -> Unit, onDelete: () -> Unit): View {
    val row = LinearLayout(this)
    row.orientation = LinearLayout.HORIZONTAL
    row.gravity = Gravity.CENTER_VERTICAL
    row.background = shape("#1A222B", 10)
    row.setPadding(dp(8), dp(2), dp(4), dp(2))
    val ic = Ikon(this, iconType)
    ic.tint = cyan
    row.addView(ic, lp(dp(38), dp(40)))
    val tv = TextView(this)
    tv.text = title
    tv.setTextColor(Color.WHITE)
    tv.textSize = 14f
    tv.maxLines = 1
    tv.ellipsize = TextUtils.TruncateAt.END
    row.addView(tv, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    val del = Ikon(this, Ikon.TRASH)
    del.tint = Color.parseColor("#FF6B6B")
    del.tooltipText = "Hapus lapisan"
    del.setOnClickListener { onDelete() }
    row.addView(del, lp(dp(42), dp(42)))
    row.setOnClickListener { onClick() }
    return row
}

// ---------- Toolbar dan aksi lapisan ----------

internal fun MainActivity.toolRow() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(4), dp(8), dp(4), dp(8))
}

/** Baris alat yang bisa digeser ke samping. Tampil dan sembunyinya mengikuti [row]. */
internal fun MainActivity.scrollRow(row: LinearLayout) = HorizontalScrollView(this).apply {
    setBackgroundColor(Color.parseColor("#212123"))
    isHorizontalScrollBarEnabled = false
    isFillViewport = true
    visibility = row.visibility
    addView(row)
}

internal fun MainActivity.showRow(row: LinearLayout, show: Boolean) {
    val v = if (show) View.VISIBLE else View.GONE
    row.visibility = v
    (row.parent as? HorizontalScrollView)?.visibility = v
}

/** Tombol kembali sempit dengan garis pemisah, di ujung kiri toolbar. */
internal fun MainActivity.addBack(row: LinearLayout, onClick: () -> Unit) {
    val ic = Ikon(this, Ikon.CHEVRON_LEFT)
    ic.glyphDp = 17f
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        contentDescription = "Kembali"
        setOnClickListener { onClick() }
        addView(ic, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))
        addView(
            TextView(this@addBack).apply {
                text = "Kembali"
                textSize = 10f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setTextColor(Color.parseColor("#B8B8BD"))
                gravity = Gravity.CENTER
                maxLines = 1
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }
    row.addView(box, lp(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT))
}

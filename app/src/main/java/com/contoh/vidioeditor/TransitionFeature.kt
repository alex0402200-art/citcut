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

// Fitur transisi antar klip.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

/** Transisi disimpan di tiap potongan (angka ke-4), jadi daftar lama per klip tidak dipakai lagi. */
internal fun MainActivity.syncTrans() {
    trans.clear()
    trim.joins = BooleanArray(maxOf(0, segs.size - 1)) { AudioPlan.trCode(segs[it + 1]) != 0L }
}

/** Id transisi di sambungan [j] (antara potongan j dan j+1). */
internal fun MainActivity.joinId(j: Int): String =
    if (j + 1 in segs.indices) TransFx.defs[AudioPlan.trCode(segs[j + 1]).toInt().coerceIn(0, TransFx.defs.size - 1)].id else "none"

internal fun MainActivity.setJoin(j: Int, id: String) {
    if (j + 1 !in segs.indices) return
    val code = TransFx.defs.indexOfFirst { it.id == id }.coerceAtLeast(0).toLong()
    val o = segs[j + 1]
    segs[j + 1] = longArrayOf(o[0], o[1], AudioPlan.speedPct(o), code)
}

internal fun MainActivity.trIcon(id: String): Int = when (id) {
    "none" -> Ikon.E_NONE
    "fade" -> Ikon.E_FADE
    "fwhite" -> Ikon.E_WHITE
    "sl" -> Ikon.E_LEFT
    "sr" -> Ikon.E_RIGHT
    "su" -> Ikon.E_UP
    "sd" -> Ikon.E_DOWN
    "zi", "zo" -> Ikon.ZOOM
    "fl" -> Ikon.FLIP
    else -> Ikon.ROTATE
}

internal fun MainActivity.openTrans(j: Int) {
    if (j !in 0 until segs.size - 1) return
    pauseIfPlaying()
    selSeg = -1
    selAudio = null
    trim.selIdx = -1
    trim.selTrack = -1
    layer.sel = null
    layer.refresh()
    animOpen = false
    trJoin = j
    trOpen = true
    updateBottom()
    updateInfo()
    Toast.makeText(this, "Sambungan bagian " + (j + 1) + " dan " + (j + 2), Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.closeTrans() {
    trOpen = false
    dismissPopup()
    updateBottom()
}

internal fun MainActivity.onTransKey(key: String, anchor: View) {
    if (trJoin !in 0 until segs.size - 1) {
        closeTrans()
        return
    }
    when (key) {
        "ok" -> closeTrans()
        "dur" -> {
            val v = durView("Lama transisi", trMs, 200L, 2000L, { trMs = it }, {
                saveProject()
                replayTrans()
            })
            showPopup(anchor, "dur", v, 84)
        }
        "all" -> {
            val id = joinId(trJoin)
            for (k in 0 until segs.size - 1) setJoin(k, id)
            syncSegs()
            saveProject()
            Toast.makeText(this, "Diterapkan ke semua sambungan", Toast.LENGTH_SHORT).show()
        }
        else -> {
            val defs = TransFx.inCat(key)
            val cur = defs.indexOfFirst { it.id == joinId(trJoin) }
            val v = pickerView(defs.map { PickRow(trIcon(it.id), it.name) }, cur) { i ->
                setJoin(trJoin, defs[i].id)
                syncSegs()
                saveProject()
                replayTrans()
            }
            showPopup(anchor, key, v, minOf(defs.size * 40 + 12, 200))
        }
    }
}

/** Putar contoh transisi di sambungan yang dipilih, lalu berhenti sendiri. */
internal fun MainActivity.replayTrans() {
    val j = trJoin
    if (j !in 0 until segs.size - 1) return
    val outAt = AudioPlan.outOf(segs, segs[j + 1][0])
    val half = minOf(trMs / 2L, 800L)
    val t0 = AudioPlan.srcOf(segs, (outAt - half - 600L).coerceAtLeast(0L))
    val tok = ++previewTok
    pauseIfPlaying()
    seekTo(t0)
    showPos(t0)
    // beri waktu resep baru terpasang sebelum diputar
    ui.postDelayed({
        if (tok == previewTok) {
            togglePlay()
            ui.postDelayed({ if (tok == previewTok && uiPlaying) pauseIfPlaying() }, half * 2L + 1400L)
        }
    }, 1000L)
}

/** Transisi sudah ada di resep GPU (sama dengan ekspor). */
internal fun MainActivity.applyTrPreview(p: Long) {}

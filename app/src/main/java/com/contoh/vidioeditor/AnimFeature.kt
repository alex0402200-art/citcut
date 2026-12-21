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

// Fitur animasi layer.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

internal fun MainActivity.animIcon(name: String): Int = when (name) {
    "Tanpa" -> Ikon.E_NONE
    "Pudar" -> Ikon.E_FADE
    "Naik" -> Ikon.E_UP
    "Turun" -> Ikon.E_DOWN
    "Geser" -> Ikon.E_RIGHT
    "Zoom" -> Ikon.ZOOM
    "Putar" -> Ikon.ROTATE
    "Pantul" -> Ikon.E_BOUNCE
    "Denyut" -> Ikon.E_PULSE
    "Melayang" -> Ikon.E_FLOAT
    "Getar" -> Ikon.E_SHAKE
    else -> Ikon.E_BLINK
}

internal fun MainActivity.openAnim() {
    if (layer.sel == null) return
    trOpen = false
    animOpen = true
    updateBottom()
}

internal fun MainActivity.closeAnim() {
    animOpen = false
    dismissPopup()
    updateBottom()
}

internal fun MainActivity.onAnimKey(key: String, anchor: View) {
    val o = layer.sel ?: return
    when (key) {
        "ok" -> closeAnim()
        "dur" -> {
            val v = durView("Lama animasi", o.animMs, 200L, 2000L, { o.animMs = it }, {
                layer.refresh()
                autoSaveNow()
                replayAnim(o, 2)
            })
            showPopup(anchor, "dur", v, 84)
        }
        else -> {
            val k = if (key == "in") 0 else if (key == "out") 1 else 2
            val names = LayerAnim.names(k)
            val cur = if (k == 0) o.animIn else if (k == 1) o.animOut else o.animAll
            val v = pickerView(names.map { PickRow(animIcon(it), it) }, cur) { i ->
                if (k == 0) o.animIn = i else if (k == 1) o.animOut = i else o.animAll = i
                layer.refresh()
                autoSaveNow()
                replayAnim(o, k)
            }
            showPopup(anchor, key, v, minOf(names.size * 40 + 12, 200))
        }
    }
}

/** Putar contoh gerakan: mulai sedikit sebelum animasi, berhenti sendiri sesudahnya. */
internal fun MainActivity.replayAnim(o: OverlayItem, k: Int) {
    if (videoUri == null || durMs <= 0L) return
    val end = layerEnd(o)
    val t0 = when (k) {
        0 -> o.startMs - 300L
        1 -> end - o.animMs - 300L
        else -> o.startMs
    }.coerceIn(0L, maxOf(0L, durMs - 1L))
    val tok = ++previewTok
    pauseIfPlaying()
    seekTo(t0)
    showPos(t0)
    togglePlay()
    val span = (if (k == 2) o.animMs * 2L else o.animMs) + 900L
    ui.postDelayed({ if (tok == previewTok && uiPlaying) pauseIfPlaying() }, span)
}

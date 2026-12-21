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

// Fitur zoom dan isi layar.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

// ---------- Zoom video ----------

internal fun MainActivity.toggleZoom() {
    zoomMode = !zoomMode
    layer.videoMode = zoomMode
    refreshZoomTint()
    if (zoomMode) {
        Toast.makeText(
            this,
            "Crop: cubit untuk memperbesar, geser untuk memindah posisi, ketuk dua kali untuk mengembalikan",
            Toast.LENGTH_LONG
        ).show()
    }
}

internal fun MainActivity.refreshZoomTint() {
    val zoomed = layer.vScale != 1f || layer.vTx != 0f || layer.vTy != 0f
    icZoom.tint = if (zoomMode || zoomed) cyan else Color.WHITE
}

/** Pengali supaya video menutupi seluruh kanvas (bagian yang berlebih terpotong otomatis). */
internal fun MainActivity.fillFactor(): Float {
    if (!fillMode || videoAspect <= 0f) return 1f
    var a = ratioW.toFloat() / ratioH
    if (tplBmp != null) a *= (tplR - tplL) / (tplB - tplT)
    val v = videoAspect
    return maxOf(v / a, a / v)
}

/** Zoom dan geser video di pratinjau. Hasil ekspor memakai nilai yang sama. */
internal fun MainActivity.applyZoom() {
    // zoom dan geser ikut resep GPU (sama dengan ekspor); di sini cukup minta resep dibuat ulang
    if (pvReady) pv.schedule(500L)
    refreshZoomTint()
}

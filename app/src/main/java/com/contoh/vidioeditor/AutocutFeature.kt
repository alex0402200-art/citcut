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

// Fitur potong otomatis.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

/** Lapisan penutup: editor tidak bisa diubah selama video sedang disimpan. */
internal fun MainActivity.buildLock(): FrameLayout {
    val c = this
    val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    return FrameLayout(c).apply {
        setBackgroundColor(Color.parseColor("#CC000000"))
        isClickable = true
        isFocusable = true
        visibility = View.GONE
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = CU.box(c, "#000000", 16, "#26303A")
            setPadding(dp(20), dp(20), dp(20), dp(16))
        }
        box.addView(CU.text(c, "Sedang menyimpan video", 18f, bold = true))
        box.addView(
            CU.text(c, "Editor dikunci sampai selesai supaya hasil tidak berubah. Kamu bisa melihat prosesnya atau membatalkan.", 13f, CU.MUTED).apply { gravity = Gravity.CENTER },
            CU.lp(MATCH, WRAP).apply { setMargins(0, dp(8), 0, 0) }
        )
        box.addView(
            CU.primary(c, "Lihat proses") { startActivity(Intent(c, SavingActivity::class.java)) },
            CU.lp(MATCH, dp(48)).apply { setMargins(0, dp(16), 0, dp(8)) }
        )
        box.addView(CU.outline(c, "Batal simpan", "#FF5A5F") { cancelExport() }, CU.lp(MATCH, dp(44)))
        addView(box, FrameLayout.LayoutParams(dp(300), WRAP, Gravity.CENTER))
    }
}

internal fun MainActivity.setAutocut(on: Boolean) {
    autocutOn = on
    val p = layer.items.firstOrNull { it.kind == 1 }
    if (on) {
        if (p == null) {
            val np = partStash ?: OverlayItem(1).apply {
                cx = 0.5f
                cy = 0.93f
                size = 0.07f
            }
            layer.items.add(np)
            partStash = null
        }
    } else if (p != null) {
        partStash = p
        layer.items.remove(p)
        if (layer.sel === p) layer.sel = null
    }
    layer.refresh()
    refreshLabel()
    applyAutocutUi()
    refreshAutocutBtn()
    updateBottom()
    updateInfo()
    saveProject()
}

/** Samakan tampilan saklar dan kolom pengaturan dengan status Autocut. */
internal fun MainActivity.applyAutocutUi() {
    if (!swAutocutReady) return
    swAutocut.setOnCheckedChangeListener(null)
    swAutocut.isChecked = autocutOn
    swAutocut.setOnCheckedChangeListener(acListener)
    if (etDurReady && etPrefixReady && etStartReady) {
        for (e in listOf(etDur, etPrefix, etStart)) {
            e.isEnabled = autocutOn
            e.alpha = if (autocutOn) 1f else 0.4f
        }
    }
}

internal fun MainActivity.refreshAutocutBtn() {
    if (!autocutToolReady) return
    autocutTool.second.tint = if (autocutOn) cyan else Color.WHITE
    autocutTool.first.background = if (autocutOn) CU.box(this, "#12303F", 12) else null
    autocutTool.first.contentDescription = if (autocutOn) "Autocut aktif" else "Autocut mati"
}

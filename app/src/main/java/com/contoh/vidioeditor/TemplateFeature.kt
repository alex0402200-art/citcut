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

// Fitur template (bingkai).
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

internal fun MainActivity.layoutTemplate() {
    val bw = previewBox.width
    val bh = previewBox.height
    val lp = vFrame.layoutParams as FrameLayout.LayoutParams
    val t = tplBmp
    val nw: Int
    val nh: Int
    val nl: Int
    val nt: Int
    if (t != null && bw > 0 && bh > 0) {
        nw = ((tplR - tplL) * bw).toInt()
        nh = ((tplB - tplT) * bh).toInt()
        nl = (tplL * bw).toInt()
        nt = (tplT * bh).toInt()
        layer.vFracW = tplR - tplL
        layer.vFracH = tplB - tplT
        if (tplView.tag !== t) {
            tplView.setImageBitmap(t)
            tplView.tag = t
        }
        tplView.visibility = View.VISIBLE
    } else {
        nw = ViewGroup.LayoutParams.MATCH_PARENT
        nh = ViewGroup.LayoutParams.MATCH_PARENT
        nl = 0
        nt = 0
        layer.vFracW = 1f
        layer.vFracH = 1f
        tplView.visibility = View.GONE
        tplView.tag = null
    }
    if (lp.width != nw || lp.height != nh || lp.leftMargin != nl || lp.topMargin != nt) {
        lp.width = nw
        lp.height = nh
        lp.leftMargin = nl
        lp.topMargin = nt
        lp.gravity = Gravity.TOP or Gravity.START
        vFrame.layoutParams = lp
        vFrame.post { applyZoom() }
    }
}

internal fun MainActivity.setTemplate(
    path: String?, name: String, bmp: Bitmap?,
    l: Float, t: Float, r: Float, b: Float, remember: Boolean, persist: Boolean
) {
    tplPath = path
    tplName = name
    tplBmp = bmp
    tplL = l
    tplT = t
    tplR = r
    tplB = b
    if (bmp != null) {
        val (rw, rh) = nearestRatio(bmp.width, bmp.height)
        fillMode = true
        setRatio(rw, rh)
    }
    layoutTemplate()
    refreshTplBox()
    if (remember) saveDefaultTemplate()
    if (persist) saveProject()
}

internal fun MainActivity.clearTemplate() {
    setTemplate(null, "", null, 0f, 0f, 1f, 1f, true, true)
    setRatio(9, 16)
}

internal fun MainActivity.installTemplate(u: Uri) {
    Toast.makeText(this, "Memproses template...", Toast.LENGTH_SHORT).show()
    Thread {
        val res = TemplateTools.prepare(this, u)
        var file: File? = null
        if (res != null) {
            try {
                val dir = File(filesDir, "templates")
                dir.mkdirs()
                val f = File(dir, "tpl_${System.currentTimeMillis()}.png")
                FileOutputStream(f).use { res.bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                file = f
            } catch (e: Exception) {
            }
        }
        val nm = nameOf(u)
        val outFile = file
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            if (res == null || outFile == null) {
                Toast.makeText(
                    this,
                    "Kotak hitam untuk video tidak ditemukan. Area tengah template harus hitam polos dan tertutup bingkai.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                setTemplate(outFile.absolutePath, nm, res.bmp, res.l, res.t, res.r, res.b, true, true)
                Toast.makeText(this, "Template dipasang. Video akan masuk ke kotak hitamnya.", Toast.LENGTH_LONG).show()
            }
        }
    }.start()
}

internal fun MainActivity.saveDefaultTemplate() {
    val e = getSharedPreferences("citcut_tpl", android.content.Context.MODE_PRIVATE).edit()
    val p = tplPath
    if (p == null) {
        e.clear()
    } else {
        e.putString("path", p).putString("name", tplName)
            .putFloat("l", tplL).putFloat("t", tplT).putFloat("r", tplR).putFloat("b", tplB)
    }
    e.apply()
}

internal fun MainActivity.loadDefaultTemplate() {
    val sp = getSharedPreferences("citcut_tpl", android.content.Context.MODE_PRIVATE)
    val path = sp.getString("path", null) ?: return
    if (!File(path).exists()) return
    val bmp = BitmapFactory.decodeFile(path) ?: return
    setTemplate(
        path, sp.getString("name", "") ?: "", bmp,
        sp.getFloat("l", 0f), sp.getFloat("t", 0f), sp.getFloat("r", 1f), sp.getFloat("b", 1f),
        false, false
    )
}

internal fun MainActivity.refreshTplBox() {
    if (!tplBoxReady) return
    tplBox.removeAllViews()
    val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    tplBox.addView(TextView(this).apply { text = "Template (bingkai video)" })
    tplBox.addView(
        TextView(this).apply {
            text = if (tplBmp != null) "Aktif: $tplName" else "Belum memakai template"
            textSize = 12f
            setTextColor(Color.GRAY)
        },
        lp(ViewGroup.LayoutParams.MATCH_PARENT, WRAP).apply { setMargins(0, dp(2), 0, dp(4)) }
    )
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    row.addView(
        Button(this).apply {
            text = if (tplBmp != null) "Ganti template" else "Gunakan template"
            isAllCaps = false
            textSize = 12f
            setOnClickListener {
                settingsDialog?.dismiss()
                pickTemplate.launch(arrayOf("image/*"))
            }
        },
        lp(0, WRAP, 1f)
    )
    if (tplBmp != null) {
        row.addView(
            Button(this).apply {
                text = "Hapus template"
                isAllCaps = false
                textSize = 12f
                setOnClickListener { clearTemplate() }
            },
            lp(0, WRAP, 1f)
        )
    }
    tplBox.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, WRAP))
}

/** Simpan proyek ini sebagai template: tiap klip utama jadi slot kosong untuk video lain. */
internal fun MainActivity.saveAsTemplate() {
    if (clips.isEmpty() || durMs <= 0L) {
        Toast.makeText(this, "Tambahkan video dulu", Toast.LENGTH_SHORT).show()
        return
    }
    val input = android.widget.EditText(this).apply {
        setText(videoName)
        setSingleLine()
        setTextColor(Color.WHITE)
        hint = "Nama template"
    }
    val pad = LinearLayout(this).apply {
        setPadding(dp(20), dp(8), dp(20), 0)
        addView(input, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    AlertDialog.Builder(this, R.style.CitcutDialog)
        .setTitle("Simpan sebagai template")
        .setMessage("Lapisan, musik, bingkai, warna dan transisi ikut tersimpan. Video utama jadi slot kosong.")
        .setView(pad)
        .setPositiveButton("Simpan") { _, _ ->
            val name = input.text.toString()
            val pj = projectJson()
            val poster = projectId?.let { ProjectStore.thumbFile(this, it) }
            val app = applicationContext
            Thread {
                val err = TemplateStore.save(app, name, pj, poster)
                runOnUiThread {
                    Toast.makeText(
                        this, err ?: "Template \"${name.trim()}\" tersimpan", Toast.LENGTH_LONG
                    ).show()
                }
            }.start()
        }
        .setNegativeButton("Batal", null)
        .show()
}

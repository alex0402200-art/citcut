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

// Pengaturan dan proses ekspor video.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

internal fun MainActivity.openExportSheet() {
    if (videoUri == null) {
        Toast.makeText(this, "Pilih video dulu", Toast.LENGTH_SHORT).show()
        return
    }
    val total = totalKept()
    if (total < 10_000L) {
        Toast.makeText(this, "Bagian yang dipakai minimal 10 detik", Toast.LENGTH_SHORT).show()
        return
    }
    if (exportPanel != null) return
    pauseIfPlaying()
    val len = partLength()
    val count = if (len == Long.MAX_VALUE) 1L else (total + len - 1) / len
    val panel = LayerSheets.export(
        this, outName.ifBlank { defaultName() }, quality,
        "Durasi dipakai ${fmt(total)} • jadi $count video",
        folder = { Prefs.folderLabel(this) },
        pickFolder = { pickExportFolder.launch(null) },
        defaultFolder = {
            Prefs.setTree(this, null)
            exportPanel?.refreshFolder()
        },
        pickQuality = {
            quality = it
            qualityChip.text = qLabel()
        },
        rename = { outName = if (it == defaultName()) "" else it },
        save = {
            autoSaveNow()
            begin()
        }
    )
    panel.dialog.setOnDismissListener { exportPanel = null }
    exportPanel = panel
}

// ---------- Pengaturan ----------

internal fun MainActivity.buildSettings(): ScrollView {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), dp(8))
    }
    fun label(t: String) = box.addView(TextView(this).apply { text = t })

    val acRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 0, 0, dp(14))
    }
    val acTxt = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(self).apply {
            text = "Aktifkan Autocut"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        })
        addView(TextView(self).apply {
            text = "Teks episode muncul di video dan nomornya bertambah tiap potongan."
            textSize = 12f
            setTextColor(Color.GRAY)
        })
    }
    swAutocut = SwitchCompat(this).apply {
        isChecked = autocutOn
        setOnCheckedChangeListener(acListener)
    }
    acRow.addView(acTxt, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    acRow.addView(swAutocut)
    box.addView(acRow)

    tplBox = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, 0, dp(14))
    }
    box.addView(tplBox)
    refreshTplBox()

    label("Durasi per potongan (detik)")
    etDur = EditText(this).apply {
        boxedField()
        setText("150")
        inputType = InputType.TYPE_CLASS_NUMBER
    }
    box.addView(etDur)

    label("Teks awalan")
    etPrefix = EditText(this).apply {
        boxedField()
        setText("Episode")
    }
    box.addView(etPrefix)

    label("Mulai dari nomor")
    etStart = EditText(this).apply {
        boxedField()
        setText("1")
        inputType = InputType.TYPE_CLASS_NUMBER
    }
    box.addView(etStart)

    val sv = ScrollView(this).apply { addView(box) }
    applyAutocutUi()
    return sv
}

internal fun MainActivity.openSettings() {
    (settings.parent as? ViewGroup)?.removeView(settings)
    refreshTplBox()
    applyAutocutUi()
    settingsDialog = AlertDialog.Builder(this, R.style.CitcutDialog)
        .setTitle("Autocut")
        .setView(settings)
        .setPositiveButton("Selesai", null)
        .setOnDismissListener {
            refreshLabel()
            updateInfo()
        }
        .show()
}

internal fun MainActivity.refreshLabel() {
    val pre = if (etPrefixReady) etPrefix.text.toString().ifBlank { "Episode" } else "Episode"
    val no = if (etStartReady) etStart.text.toString().toIntOrNull() ?: 1 else 1
    layer.epLabel = "$pre $no"
    layer.refresh()
}

// ---------- Berkas dan bantuan ----------

internal fun MainActivity.keep(u: Uri) {
    try {
        contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (e: Exception) {
    }
}

internal fun MainActivity.show(t: String, p: Int, m: Int, fin: Boolean) {
    val was = exporting
    exporting = !fin
    // pratinjau dilepas selama ekspor supaya tidak berebut dekoder dan GPU; dibuat lagi setelah selesai
    if (pvReady) {
        if (!fin) pv.suspend() else if (was) pv.rebuildNow()
    }
    if (lockOverlayReady) lockOverlay.visibility = if (fin) View.GONE else View.VISIBLE
    status.text = t
    status.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE
    bar.visibility = if (fin) View.GONE else View.VISIBLE
    bar.max = maxOf(m, 1)
    bar.progress = p
    btnGo.text = if (fin) "Ekspor" else "Batal"
    btnGo.background = shape(if (fin) "#00C2FF" else "#FF5A5F", 8)
}

internal fun MainActivity.cancelExport() {
    startService(
        Intent(this, ProcessService::class.java).setAction(ProcessService.ACTION_STOP)
    )
}

internal fun MainActivity.buildLoading() {
    val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24), dp(20), dp(24), dp(8))
    }
    loadTitle = TextView(this).apply {
        text = "Menyimpan video..."
        textSize = 17f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
    }
    box.addView(loadTitle, lp(MATCH, WRAP))
    loadPct = TextView(this).apply {
        text = "0%"
        textSize = 34f
        setTypeface(null, Typeface.BOLD)
        setTextColor(cyan)
        gravity = Gravity.CENTER
    }
    box.addView(loadPct, lp(MATCH, WRAP).apply { setMargins(0, dp(10), 0, dp(6)) })
    loadBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
    }
    box.addView(loadBar, lp(MATCH, dp(8)))
    loadMsg = TextView(this).apply {
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(Color.GRAY)
    }
    box.addView(loadMsg, lp(MATCH, WRAP).apply { setMargins(0, dp(12), 0, dp(4)) })
    box.addView(TextView(this).apply {
        text = "Layar boleh dimatikan, proses tetap jalan di latar belakang."
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(Color.GRAY)
    }, lp(MATCH, WRAP))

    loadDlg = AlertDialog.Builder(this, R.style.CitcutDialog)
        .setView(box)
        .setCancelable(false)
        .setPositiveButton("Sembunyikan", null)
        .setNegativeButton("Batal", null)
        .create()
    loadDlg?.setOnShowListener {
        loadDlg?.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            loadHidden = true
            loadDlg?.dismiss()
        }
        loadDlg?.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
            if (exporting) cancelExport() else loadDlg?.dismiss()
        }
    }
}

internal fun MainActivity.updateLoading(t: String, p: Int, m: Int, fin: Boolean) {
    if (isFinishing) return
    if (!fin) {
        if (loadHidden) return
        if (loadDlg == null) buildLoading()
        val d = loadDlg ?: return
        if (!d.isShowing) d.show()
        val pct = (p * 100L / m).toInt().coerceIn(0, 100)
        loadTitle?.text = "Menyimpan video..."
        loadPct?.text = "$pct%"
        loadBar?.progress = pct
        loadMsg?.text = t
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.text = "Sembunyikan"
        d.getButton(AlertDialog.BUTTON_NEGATIVE)?.text = "Batal"
    } else {
        loadHidden = false
        val d = loadDlg ?: return
        if (!d.isShowing) return
        loadTitle?.text = if (t.startsWith("Selesai")) "Selesai ✓" else "Proses berhenti"
        loadPct?.text = if (t.startsWith("Selesai")) "100%" else ""
        loadBar?.progress = if (t.startsWith("Selesai")) 100 else loadBar?.progress ?: 0
        loadMsg?.text = t
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.text = "Tutup"
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { d.dismiss() }
        d.getButton(AlertDialog.BUTTON_NEGATIVE)?.visibility = View.GONE
    }
}

/** Sebelum ekspor pertama: minta izin 'tanpa pembatasan baterai' supaya proses tidak mati saat pindah ke Home. */
internal fun MainActivity.begin() {
    val pm = getSystemService(android.content.Context.POWER_SERVICE) as PowerManager
    val sp = getSharedPreferences("citcut_misc", android.content.Context.MODE_PRIVATE)
    if (videoUri != null && !pm.isIgnoringBatteryOptimizations(packageName) &&
        !sp.getBoolean("askedBattery", false)
    ) {
        sp.edit().putBoolean("askedBattery", true).apply()
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Biar penyimpanan tidak terhenti")
            .setMessage(
                "Supaya proses tetap jalan saat kamu pindah ke Home atau layar mati, izinkan citcut " +
                    "berjalan tanpa pembatasan baterai. Setelah mengizinkan, tekan Ekspor lagi."
            )
            .setPositiveButton("Izinkan") { _, _ ->
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                            .setData(Uri.parse("package:$packageName"))
                    )
                } catch (e: Exception) {
                    Toast.makeText(this, "Buka Pengaturan > Baterai > citcut > Tanpa pembatasan", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Nanti") { _, _ -> beginExport() }
            .show()
        return
    }
    beginExport()
}

internal fun MainActivity.beginExport() {
    if (videoUri == null) {
        Toast.makeText(this, "Pilih video dulu", Toast.LENGTH_SHORT).show()
        return
    }
    if (totalKept() < 10_000L) {
        Toast.makeText(this, "Bagian yang dipakai minimal 10 detik", Toast.LENGTH_SHORT).show()
        return
    }
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        startJob()
    }
}

internal fun MainActivity.startJob() {
    val v = videoUri ?: return
    pauseIfPlaying()
    saveProject()
    val i = buildJobIntent(v)
    val sig = i.getStringExtra("sig") ?: ""
    startJobWith(i, sig)
}

/** Satu-satunya tempat resep dibuat: dipakai ekspor (ProcessService) dan pratinjau (GpuPreview). */
internal fun MainActivity.buildJobIntent(v: Uri): Intent {
    // daftar lapisan visual dan audio untuk mesin ekspor
    val uris = mutableListOf<Uri>()
    val layersJson = JSONArray()
    val audiosJson = JSONArray()
    for (o in layer.items) {
        val j = JSONObject()
        j.put("k", o.kind)
        j.put("x", o.cx.toDouble())
        j.put("y", o.cy.toDouble())
        j.put("s", o.size.toDouble())
        j.put("c", o.color)
        j.put("f", o.font)
        j.put("t", o.text)
        var ui2 = -1
        if (o.kind == 0 || o.kind == 3) {
            val ou = o.uri ?: continue
            ui2 = uris.size
            uris.add(ou)
            // suara video tempelan ikut dicampur seperti audio biasa
            if (o.kind == 3 && o.vol > 0 && hasSound(ou)) {
                val s = JSONObject()
                s.put("k", 0)
                s.put("v", o.vol / 100.0)
                s.put("d", o.mediaMs)
                s.put("of", 0L)
                s.put("ld", o.offsetMs)
                s.put("lp", true)
                s.put("pp", false)
                s.put("os", AudioPlan.outOf(segs, o.startMs))
                s.put("oe", if (o.endMs > 0L) AudioPlan.outOf(segs, o.endMs) else -1L)
                s.put("u", ui2)
                audiosJson.put(s)
            }
        }
        j.put("u", ui2)
        putLayerExtras(j, o)
        layersJson.put(j)
    }
    for (a in audios) {
        val j = JSONObject()
        j.put("k", a.kind)
        j.put("v", a.vol / 100.0)
        j.put("d", a.durMs)
        val timing = timingOf(a)
        j.put("of", a.offsetMs)
        j.put("lp", a.loop)
        j.put("pp", a.perPart)
        j.put("os", timing.startOut)
        j.put("oe", timing.endOut)
        j.put("ld", a.leadMs)
        if (a.path.isNotEmpty()) {
            j.put("p", a.path)
            j.put("u", -1)
        } else {
            val au = a.uri ?: continue
            j.put("u", uris.size)
            uris.add(au)
        }
        audiosJson.put(j)
    }

    // izin baca untuk semua klip ikut dikirim ke mesin ekspor
    for (c in clips) uris.add(c.uri)
    val segStarts = LongArray(segs.size) { segs[it][0] }
    val segEnds = LongArray(segs.size) { segs[it][1] }
    val segSpeeds = LongArray(segs.size) { AudioPlan.speedPct(segs[it]) }
    val segTrans = LongArray(segs.size) { AudioPlan.trCode(segs[it]) }
    val i = Intent(this, ProcessService::class.java).apply {
        data = v
        if (uris.isNotEmpty()) {
            val cd = ClipData.newRawUri("media", uris[0])
            for (k in 1 until uris.size) cd.addItem(ClipData.Item(uris[k]))
            clipData = cd
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        putExtra("layers", layersJson.toString())
        putExtra("audios", audiosJson.toString())
        putExtra("mute", muteOrig)
        putExtra("vol", origVol)
        putExtra("tpl", tplPath ?: "")
        putExtra("tplL", tplL)
        putExtra("tplT", tplT)
        putExtra("tplR", tplR)
        putExtra("tplB", tplB)
        putExtra("vasp", videoAspect)
        putExtra("look", flLook)
        putExtra("bright", flBright)
        putExtra("contrast", flContrast)
        putExtra("sat", flSat)
        putExtra("dur", if (autocutOn) (etDur.text.toString().toLongOrNull() ?: 150L) else 36000L)
        putExtra("prefix", if (autocutOn) etPrefix.text.toString().ifBlank { "Episode" } else "Video")
        putExtra("start", if (autocutOn) (etStart.text.toString().toIntOrNull() ?: 1) else 1)
        putExtra("q", quality)
        putExtra("outName", outName.ifBlank { defaultName() })
        putExtra("numbered", autocutOn)
        putExtra("rw", ratioW)
        putExtra("rh", ratioH)
        putExtra("fill", fillMode)
        putExtra("projectId", projectId)
        putExtra("zs", layer.vScale)
        putExtra("zx", layer.vTx)
        putExtra("zy", layer.vTy)
        putExtra("vuris", Array(clips.size) { clips[it].uri.toString() })
        putExtra("vdur", LongArray(clips.size) { clips[it].dur })
        putExtra("trans", trans.toTypedArray())
        putExtra("trms", trMs)
        putExtra("segS", segStarts)
        putExtra("segE", segEnds)
        putExtra("segP", segSpeeds)
        putExtra("segT", segTrans)
    }

    // tanda tangan pengaturan: kalau berubah, hasil yang sudah tersimpan tidak boleh dipakai lagi
    val sb = StringBuilder()
    sb.append(layersJson).append(audiosJson).append(muteOrig).append(origVol)
        .append(tplPath ?: "").append(flLook).append(flBright).append(flContrast).append(flSat)
        .append(autocutOn).append(etDur.text).append(etPrefix.text).append(etStart.text)
        .append(quality).append(ratioW).append(ratioH).append(fillMode)
        .append(layer.vScale).append(layer.vTx).append(layer.vTy)
        .append(segStarts.joinToString(",")).append(segEnds.joinToString(",")).append(segSpeeds.joinToString(",")).append(segTrans.joinToString(","))
        .append(outName).append(clips.joinToString(",") { it.uri.toString() + it.dur })
        .append(trans.joinToString(",")).append(trMs)
    val sig = sb.toString().hashCode().toString()
    i.putExtra("sig", sig)

    return i
}

internal fun MainActivity.startJobWith(i: Intent, sig: String) {
    val pid = projectId
    val done = if (pid != null) {
        val sp = getSharedPreferences("citcut_resume", android.content.Context.MODE_PRIVATE)
        if (sp.getString("sig_$pid", "") == sig) {
            (sp.getStringSet("done_$pid", emptySet()) ?: emptySet()).mapNotNull { it.toIntOrNull() }
        } else emptyList()
    } else emptyList()

    if (done.isNotEmpty()) {
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Lanjutkan penyimpanan?")
            .setMessage(
                "Penyimpanan sebelumnya terhenti. Sudah tersimpan ${done.size} episode. " +
                    "Lanjutkan dari sisanya tanpa mengulang?"
            )
            .setPositiveButton("Lanjutkan") { _, _ ->
                i.putExtra("skip", done.toIntArray())
                launchJob(i)
            }
            .setNegativeButton("Mulai ulang") { _, _ -> launchJob(i) }
            .setNeutralButton("Batal", null)
            .show()
    } else {
        launchJob(i)
    }
}

internal fun MainActivity.launchJob(i: Intent) {
    show("Menyiapkan...", 0, 0, false)
    startForegroundService(i)
    // halaman loading penyimpanan (cincin progres, persen, Batal, Lihat Hasil)
    startActivity(Intent(this, SavingActivity::class.java))
}

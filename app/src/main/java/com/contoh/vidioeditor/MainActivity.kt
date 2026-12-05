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

class MainActivity : AppCompatActivity() {
    private val cyan = Color.parseColor("#00C2FF")
    /** Lama tampil awal teks dan gambar baru. */
    private val NEW_LAYER_MS = 5000L

    private var videoUri: Uri? = null
    private var durMs = 0L
    private var player: MediaPlayer? = null
    private val ui = Handler(Looper.getMainLooper())

    // lapisan audio dan pengaturan suara
    private val audios = mutableListOf<AudioItem>()
    private var muteOrig = false
    private var segsReady = false
    private var lastSavedKey = ""
    private var pendingHist: JSONArray? = null
    private var pendingRedo: JSONArray? = null
    private lateinit var lockOverlay: FrameLayout
    private var autocutOn = false
    private var partStash: OverlayItem? = null
    private lateinit var undoBtn: View
    private lateinit var redoBtn: View
    private lateinit var swAutocut: SwitchCompat
    private lateinit var autocutTool: Pair<LinearLayout, Ikon>
    private lateinit var ovBtn: FrameLayout
    private lateinit var ovBadge: TextView
    private var tplBmp: Bitmap? = null
    private var tplPath: String? = null
    private var tplName = ""
    private var tplL = 0f
    private var tplT = 0f
    private var tplR = 1f
    private var tplB = 1f
    private lateinit var vFrame: FrameLayout
    private lateinit var tplView: ImageView
    private lateinit var tplBox: LinearLayout
    private var settingsDialog: AlertDialog? = null
    private var origVol = 100
    private var flLook = 0
    private var flBright = 0
    private var flContrast = 0
    private var flSat = 0

    private var quality = 1
    private var ratioW = 9
    private var ratioH = 16
    private var exporting = false
    private var zoomMode = false
    private var fillMode = true

    /** Satu video di daftar klip. Semua waktu di editor memakai sumbu gabungan semua klip. */
    private class Clip(val uri: Uri, var dur: Long)

    private val clips = ArrayList<Clip>()
    private var curClip = 0
    private var clipSwitching = false
    private var switchTarget = 0L

    private fun clipStart(i: Int): Long {
        var s = 0L
        for (k in 0 until minOf(i, clips.size)) s += clips[k].dur
        return s
    }

    private fun clipStarts() = LongArray(clips.size) { clipStart(it) }

    private fun clipAt(ms: Long): Int {
        var s = 0L
        for ((i, c) in clips.withIndex()) {
            if (ms < s + c.dur || i == clips.lastIndex) return i
            s += c.dur
        }
        return 0
    }

    private fun totalDur() = clips.sumOf { it.dur }

    /** Posisi pemutar di sumbu gabungan. */
    private fun vpos(): Long = clipStart(curClip) + vv.currentPosition

    /** Pindah ke klip lain. Pemutar menyiapkan video barunya, lalu lanjut dari [local]. */
    private fun switchClip(ci: Int, local: Long, play: Boolean) {
        curClip = ci
        clipSwitching = true
        switchTarget = clipStart(ci) + local
        player = null
        vv.setVideoURI(clips[ci].uri)
        vv.seekTo(local.coerceAtLeast(0L).toInt())
        if (play) vv.start()
    }
    /** Ukuran video belum ditentukan: mengikuti video yang dipilih. */
    private var ratioAuto = false
    private lateinit var fillChip: TextView
    private lateinit var barChip: TextView
    private var videoAspect = 0f

    // proyek yang sedang dibuka
    private var projectId: String? = null
    private var videoName = ""
    private var pendingSegs: JSONArray? = null
    private var pendingPos = 0L

    // bagian video yang dipakai (hasil gunting, hapus, dan tarik ujung)
    private val segs = mutableListOf<LongArray>()
    private var selSeg = -1
    private val history = ArrayList<List<LongArray>>()
    private val redoStack = ArrayList<List<LongArray>>()

    private var pendingReplace: OverlayItem? = null

    private lateinit var vv: VideoView
    private lateinit var layer: OverlayLayer
    private lateinit var previewFrame: FrameLayout
    private lateinit var previewBox: FrameLayout
    private lateinit var emptyText: TextView
    private lateinit var trim: TrimBar
    private lateinit var timeText: TextView
    private lateinit var infoText: TextView
    private lateinit var icPlay: Ikon
    private lateinit var icZoom: Ikon
    private lateinit var icFilter: Ikon
    private lateinit var icVolume: Ikon
    private lateinit var bottomMain: LinearLayout
    private lateinit var bottomClip: LinearLayout
    private lateinit var bottomCrop: LinearLayout
    private lateinit var bottomLayer: LinearLayout
    private lateinit var bottomAnim: LinearLayout
    private lateinit var bottomText: LinearLayout
    private lateinit var bottomTrans: LinearLayout
    private lateinit var trVeil: View
    private lateinit var nameText: TextView
    private lateinit var bottomAudio: LinearLayout
    private lateinit var bottomRec: LinearLayout
    private lateinit var perPartTool: Pair<LinearLayout, Ikon>
    private lateinit var loopTool: Pair<LinearLayout, Ikon>
    private var selAudio: AudioItem? = null
    private val audioPreview by lazy { AudioPreview(applicationContext) }
    private var pendingReplaceAudio: AudioItem? = null
    private var pendingRerecord: AudioItem? = null
    private var recorder: VoiceRecorder? = null
    private var recFollows = false
    /** Nama file hasil pilihan sendiri. Kosong = ikut nama bawaan. */
    private var outName = ""
    private var exportPanel: LayerSheets.ExportPanel? = null
    private val mediaTools = ArrayList<View>()
    private val timedTools = ArrayList<View>()
    private lateinit var videoVolTool: View
    /** Isi tiap jalur di garis waktu: lapisan paling depan di atas, lalu musik dan rekaman. */
    private var trackRefs: List<Any> = emptyList()
    private lateinit var cropFrame: CropFrameView
    private var cropOpen = false
    private val cropChips = ArrayList<Pair<LinearLayout, IntArray>>()
    private var cropOldW = 9
    private var cropOldH = 16
    private var cropOldFill = true
    private var cropOldS = 1f
    private var cropOldX = 0f
    private var cropOldY = 0f
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private lateinit var btnGo: Button
    private lateinit var qualityChip: TextView
    private lateinit var ratioChip: TextView
    private lateinit var settings: ScrollView

    private lateinit var etDur: EditText
    private lateinit var etPrefix: EditText
    private lateinit var etStart: EditText

    // ---------- Pemilih file ----------

    private val pickVideo = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) {
            keep(it)
            loadVideo(it, true)
        }
    }

    private val pickAppend = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) {
            keep(it)
            appendVideo(it)
        }
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            keep(u)
            val bmp = loadBitmap(u)
            val tgt = pendingReplace
            pendingReplace = null
            if (bmp == null) {
                Toast.makeText(this, "Gambar tidak bisa dibuka", Toast.LENGTH_SHORT).show()
            } else if (tgt != null && tgt.kind == 0) {
                tgt.src = bmp
                tgt.uri = u
                tgt.name = nameOf(u)
                layer.refresh()
                updateInfo()
                autoSaveNow()
            } else {
                val o = OverlayItem(0)
                o.src = bmp
                o.uri = u
                o.name = nameOf(u)
                o.size = 0.2f
                newLayerTiming(o, NEW_LAYER_MS)
                layer.items.add(o)
                applyPreset(o, 1)
                refreshTints()
                selectLayer(o)
                autoSaveNow()
            }
        }
    }

    private val pickOverlayVideo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            keep(u)
            val fr = videoFirstFrame(u)
            val tgt = pendingReplace
            pendingReplace = null
            if (fr == null) {
                Toast.makeText(this, "Video tidak bisa dibuka", Toast.LENGTH_SHORT).show()
            } else if (tgt != null && tgt.kind == 3) {
                tgt.src = fr
                tgt.uri = u
                tgt.name = nameOf(u)
                tgt.offsetMs = 0L
                tgt.mediaMs = durationOf(u)
                layer.refresh()
                updateInfo()
                autoSaveNow()
            } else {
                val o = OverlayItem(3)
                o.src = fr
                o.uri = u
                o.name = nameOf(u)
                o.size = 0.35f
                o.mediaMs = durationOf(u)
                newLayerTiming(o, o.mediaMs)
                layer.items.add(o)
                applyPreset(o, 3)
                refreshTints()
                selectLayer(o)
                autoSaveNow()
            }
        }
    }

    private val pickTemplate = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            keep(u)
            installTemplate(u)
        }
    }

    private val pickMusic = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        val old = pendingReplaceAudio
        pendingReplaceAudio = null
        if (u != null) {
            keep(u)
            if (old != null && old in audios) {
                val oldFiles = listOf(old.path, old.origPath)
                old.uri = u
                old.path = ""
                old.origPath = ""
                old.nr = false
                old.voice = 0
                old.fx = 0
                dropFiles(oldFiles)
                old.name = nameOf(u)
                old.durMs = durationOf(u)
                old.offsetMs = 0L
                old.leadMs = 0L
                refreshTints()
                selectAudio(old)
            } else {
                val a = AudioItem(0, u, "", nameOf(u), 40, durationOf(u))
                a.perPart = false
                a.loop = false
                a.startMs = newLayerStart()
                audios.add(a)
                refreshTints()
                selectAudio(a)
                Toast.makeText(
                    this, "Geser jalur musiknya untuk memindah. Aktifkan Tiap bagian kalau mau ada di semua video.",
                    Toast.LENGTH_LONG
                ).show()
            }
            autoSaveNow()
        }
    }

    private val pickExportFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: Exception) {
            }
            Prefs.setTree(this, u)
            exportPanel?.refreshFolder()
        }
    }

    private val pickFontDir = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) {
            try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            FontStore.saveTree(this, u)
            Toast.makeText(this, "Folder font dipilih. Buka lagi menu Jenis teks.", Toast.LENGTH_LONG).show()
        }
    }

    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        startJob()
    }

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) openRecorder(pendingRerecord)
        else Toast.makeText(this, "Izin mikrofon dibutuhkan untuk merekam suara", Toast.LENGTH_LONG).show()
    }

    // ---------- Animasi lapisan dan transisi klip ----------

    private var animOpen = false
    private var textOpen = false
    private var kbDialog: android.app.Dialog? = null
    private var trOpen = false
    private var trJoin = 0
    private var trMs = 1000L
    private val trans = ArrayList<String>()
    private var trActive = false
    private var popup: PopupWindow? = null
    private var popupKey = ""
    private var previewTok = 0

    private class PickRow(val icon: Int, val label: String)

    private fun barButton(row: LinearLayout, type: Int, tip: String, wDp: Int = 0, onClick: (View) -> Unit): Ikon {
        val ic = Ikon(this, type)
        ic.glyphDp = 24f
        ic.tooltipText = tip
        ic.contentDescription = tip
        ic.setOnClickListener { onClick(ic) }
        if (wDp > 0) row.addView(ic, lp(dp(wDp), dp(52))) else row.addView(ic, lp(0, dp(52), 1f))
        return ic
    }

    private fun dismissPopup() {
        popup?.dismiss()
        popup = null
        popupKey = ""
    }

    /** Popup kecil di atas toolbar, supaya pratinjau tidak tertutup. Ketuk ikon yang sama lagi untuk menutup. */
    private fun showPopup(anchor: View, key: String, content: View, heightDp: Int) {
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

    private fun pickerView(rows: List<PickRow>, current: Int, onPick: (Int) -> Unit): View {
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

    private fun durView(title: String, ms: Long, minMs: Long, maxMs: Long, onChange: (Long) -> Unit, onDone: () -> Unit): View {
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

    private fun animIcon(name: String): Int = when (name) {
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

    private fun openAnim() {
        if (layer.sel == null) return
        trOpen = false
        animOpen = true
        updateBottom()
    }

    private fun closeAnim() {
        animOpen = false
        dismissPopup()
        updateBottom()
    }

    private fun onAnimKey(key: String, anchor: View) {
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
    private fun replayAnim(o: OverlayItem, k: Int) {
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

    private fun syncTrans() {
        while (trans.size < clips.size - 1) trans.add("none")
        while (trans.size > maxOf(0, clips.size - 1)) trans.removeAt(trans.size - 1)
        trim.joins = BooleanArray(trans.size) { trans[it] != "none" }
    }

    private fun trIcon(id: String): Int = when (id) {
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

    private fun openTrans(j: Int) {
        if (j !in trans.indices) return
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
        Toast.makeText(this, "Sambungan klip " + (j + 1) + " dan " + (j + 2), Toast.LENGTH_SHORT).show()
    }

    private fun closeTrans() {
        trOpen = false
        dismissPopup()
        updateBottom()
    }

    private fun onTransKey(key: String, anchor: View) {
        if (trJoin !in trans.indices) {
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
                val id = trans[trJoin]
                for (k in trans.indices) trans[k] = id
                syncTrans()
                saveProject()
                Toast.makeText(this, "Diterapkan ke semua sambungan", Toast.LENGTH_SHORT).show()
            }
            else -> {
                val defs = TransFx.inCat(key)
                val cur = defs.indexOfFirst { it.id == trans[trJoin] }
                val v = pickerView(defs.map { PickRow(trIcon(it.id), it.name) }, cur) { i ->
                    trans[trJoin] = defs[i].id
                    syncTrans()
                    saveProject()
                    replayTrans()
                }
                showPopup(anchor, key, v, minOf(defs.size * 40 + 12, 200))
            }
        }
    }

    /** Putar contoh transisi di sambungan yang dipilih, lalu berhenti sendiri. */
    private fun replayTrans() {
        val j = trJoin
        if (j !in trans.indices || j + 1 >= clips.size) return
        val half = minOf(trMs / 2L, clips[j].dur / 2L, clips[j + 1].dur / 2L)
        val t0 = (clipStart(j + 1) - half - 600L).coerceAtLeast(0L)
        val tok = ++previewTok
        pauseIfPlaying()
        seekTo(t0)
        showPos(t0)
        togglePlay()
        ui.postDelayed({ if (tok == previewTok && uiPlaying) pauseIfPlaying() }, half * 2L + 1400L)
    }

    /** Gerakkan bingkai video sesuai transisi di sekitar sambungan klip. */
    private fun applyTrPreview(p: Long) {
        var ps: TrPose? = null
        if (clips.size > 1 && trans.any { it != "none" }) {
            val ci = clipAt(p)
            val dur = clips[ci].dur
            val half = minOf(trMs / 2L, dur / 2L)
            val ex = if (ci < trans.size) trans[ci] else null
            val en = if (ci > 0 && ci - 1 < trans.size) trans[ci - 1] else null
            ps = TransFx.pose(ex, en, p - clipStart(ci), dur, half)
        }
        if (ps == null) {
            if (trActive) {
                trActive = false
                vFrame.translationX = 0f
                vFrame.translationY = 0f
                vFrame.scaleX = 1f
                vFrame.scaleY = 1f
                vFrame.rotation = 0f
                trVeil.visibility = View.GONE
            }
            return
        }
        trActive = true
        vFrame.translationX = ps.tx * vFrame.width
        vFrame.translationY = ps.ty * vFrame.height
        vFrame.scaleX = ps.sx
        vFrame.scaleY = ps.sy
        vFrame.rotation = ps.rot
        trVeil.setBackgroundColor(if (ps.white) Color.WHITE else Color.BLACK)
        trVeil.alpha = ps.dark.coerceIn(0f, 1f)
        trVeil.visibility = if (ps.dark > 0.01f) View.VISIBLE else View.GONE
    }

    // ---------- Menu teks ----------

    private var textKeyTool: View? = null

    private fun openTextBar() {
        textOpen = true
        updateBottom()
        textKeyTool?.visibility = if (layer.sel?.kind == 2) View.VISIBLE else View.GONE
    }

    /** Kotak ketik di atas keyboard. Teks berubah langsung di pratinjau; centang menutup keyboard. */
    private fun openKeyboard(o: OverlayItem) {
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
        ok.glyphDp = 24f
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

    private fun onTextKey(key: String, anchor: View) {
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

    private fun textColorView(o: OverlayItem, changed: () -> Unit): View {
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
    private fun fontView(o: OverlayItem, changed: () -> Unit): View {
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
    private fun textPositionView(o: OverlayItem, changed: () -> Unit): View {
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

    private fun textSizeView(o: OverlayItem, changed: () -> Unit): View {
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

    // ---------- Olah suara rekaman ----------

    private lateinit var recNoiseTool: Ikon
    private lateinit var recVoiceTool: Ikon
    private lateinit var recFxTool: Ikon
    private var fxBusy = false

    /** Hapus file yang tidak dipakai lagi oleh audio mana pun. */
    private fun dropFiles(paths: List<String>) {
        for (p in paths.toSet()) {
            if (p.isNotEmpty() && audios.none { it.path == p || it.origPath == p }) File(p).delete()
        }
    }

    private fun toggleNoise(a: AudioItem) {
        changeFx(a, nr = !a.nr)
    }

    private fun voiceMenu(a: AudioItem, anchor: View) {
        val rows = AudioFx.voiceNames.map { PickRow(Ikon.VOICE, it) }
        showPopup(anchor, "rvoice", pickerView(rows, a.voice) {
            dismissPopup()
            changeFx(a, voice = it)
        }, 184)
    }

    private fun fxMenu(a: AudioItem, anchor: View) {
        val rows = AudioFx.fxNames.map { PickRow(Ikon.FX, it) }
        showPopup(anchor, "rfx", pickerView(rows, a.fx) {
            dismissPopup()
            changeFx(a, fx = it)
        }, 300)
    }

    /**
     * Mengolah rekaman asli dengan pengaturan baru di latar belakang. Pengaturan baru baru dipakai
     * kalau olahannya berhasil, jadi kalau gagal rekaman tetap seperti semula.
     */
    private fun changeFx(a: AudioItem, nr: Boolean = a.nr, voice: Int = a.voice, fx: Int = a.fx) {
        if (a.kind != 1 || fxBusy) return
        if (nr == a.nr && voice == a.voice && fx == a.fx) return
        pauseIfPlaying()
        if (a.origPath.isEmpty()) a.origPath = a.path
        val src = File(a.origPath)
        if (!src.exists()) {
            Toast.makeText(this, "File rekaman asli tidak ada lagi", Toast.LENGTH_SHORT).show()
            return
        }
        if (nr || voice != 0 || fx != 0) {
            val origMs = durationOf(Uri.fromFile(src))
            if (origMs > AudioFx.MAX_SEC * 1000L) {
                Toast.makeText(this, "Efek suara untuk rekaman sampai 5 menit", Toast.LENGTH_LONG).show()
                return
            }
        } else {
            val old = a.path
            a.path = a.origPath
            a.durMs = durationOf(Uri.fromFile(src))
            a.nr = false
            a.voice = 0
            a.fx = 0
            dropFiles(listOf(old))
            fxApplied()
            return
        }
        fxBusy = true
        val dlg = AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Memproses suara")
            .setMessage("Mohon tunggu sebentar…")
            .setCancelable(false)
            .create()
        dlg.show()
        Thread {
            var result: File? = null
            var ms = 0L
            var err: String? = null
            val tmp = File(cacheDir, "fx_src_" + System.nanoTime() + ".wav")
            try {
                val mono = if (src.name.endsWith(".wav", true)) {
                    AudioFx.readWav(src)
                } else {
                    PcmWav.decode(this, Uri.fromFile(src), tmp) { false }
                    AudioFx.readWav(tmp)
                }
                val o = AudioFx.process(mono, nr, voice, fx)
                val out = File(src.parentFile, "fx_" + System.currentTimeMillis() + ".wav")
                AudioFx.writeWav(out, o)
                result = out
                ms = o.data.size * 1000L / o.rate
            } catch (e: Throwable) {
                err = e.message ?: "gagal"
            } finally {
                tmp.delete()
            }
            runOnUiThread {
                fxBusy = false
                dlg.dismiss()
                val r = result
                if (r == null) {
                    Toast.makeText(this, "Gagal memproses suara: $err", Toast.LENGTH_LONG).show()
                } else if (isFinishing || a !in audios) {
                    r.delete()
                } else {
                    val old = a.path
                    a.nr = nr
                    a.voice = voice
                    a.fx = fx
                    a.path = r.absolutePath
                    a.durMs = ms
                    dropFiles(listOf(old))
                    fxApplied()
                }
            }
        }.start()
    }

    private fun fxApplied() {
        refreshTints()
        updateBottom()
        updateInfo()
        autoSaveNow()
        if (uiPlaying) syncAudio()
    }

    // ---------- Pemutaran pratinjau ----------

    private val ticker = object : Runnable {
        override fun run() {
            if (clipSwitching) {
                ui.postDelayed(this, 50)
                return
            }
            val p = vpos()
            if (vv.isPlaying) {
                if (segIndexAt(p) < 0) {
                    // sedang di bagian yang dihapus: loncat ke bagian berikutnya
                    val ns = nextStartAfter(p)
                    if (ns >= 0) {
                        seekTo(ns)
                        showPos(ns)
                        ui.postDelayed(this, 50)
                    } else {
                        vv.pause()
                        setPlayIcon(false)
                        val endP = if (segs.isEmpty()) durMs else segs.last()[1]
                        seekTo(endP)
                        showPos(endP)
                    }
                    return
                }
                showPos(p)
                ui.postDelayed(this, 50)
            } else {
                showPos(p)
            }
        }
    }

    // ---------- Pembantu tampilan ----------

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

    private fun shape(hex: String, r: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(hex))
        cornerRadius = dp(r).toFloat()
    }

    private fun icon(type: Int, tip: String, onClick: () -> Unit) = Ikon(this, type).apply {
        glyphDp = 24f
        tooltipText = tip
        contentDescription = tip
        setOnClickListener { onClick() }
    }

    /** Tombol toolbar: ikon + tulisan di bawahnya. */
    private fun tool(type: Int, label: String, onClick: () -> Unit): Pair<LinearLayout, Ikon> {
        val ic = Ikon(this, type)
        ic.glyphDp = 24f
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = label
            setOnClickListener { onClick() }
            addView(ic, LinearLayout.LayoutParams(dp(46), dp(36)))
            addView(
                TextView(this@MainActivity).apply {
                    text = label
                    textSize = 11f
                    setTextColor(Color.parseColor("#A1A1A6"))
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

    private fun qLabel() = when (quality) {
        0 -> "540P ▾"
        2 -> "1080P ▾"
        else -> "720P ▾"
    }

    private fun ratioLabel() = "$ratioW:$ratioH${if (fillMode) " ✂" else ""} ▾"

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        settings = buildSettings()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0E0E10"))
        }
        val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        // ---- Baris atas: pilih video, urungkan, ulangi, rasio, kualitas, ekspor ----
        ratioChip = TextView(this).apply {
            text = ratioLabel()
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = shape("#222A33", 8)
            setOnClickListener { showRatioMenu(this) }
        }
        qualityChip = TextView(this).apply {
            text = qLabel()
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = shape("#2B2B2E", 6)
            setOnClickListener { showQualityMenu(this) }
        }
        btnGo = Button(this).apply {
            text = "Ekspor"
            isAllCaps = false
            setTextColor(Color.BLACK)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            background = shape("#00C2FF", 8)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                if (exporting) {
                    startService(
                        Intent(this@MainActivity, ProcessService::class.java)
                            .setAction(ProcessService.ACTION_STOP)
                    )
                } else {
                    openExportSheet()
                }
            }
        }
        nameText = TextView(this).apply {
            text = "citcut"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(8), 0)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(12), 0)
            addView(icon(Ikon.CLOSE, "Simpan dan tutup") { finish() }, lp(dp(44), dp(48)))
            addView(nameText, lp(0, WRAP, 1f))
            addView(icon(Ikon.TEMPLATE, "Simpan sebagai template") { saveAsTemplate() }, lp(dp(44), dp(48)))
            addView(qualityChip, lp(WRAP, WRAP).apply { setMargins(0, 0, dp(8), 0) })
            addView(btnGo, lp(WRAP, dp(34)))
        }
        root.addView(top, lp(MATCH, WRAP))

        // ---- Pratinjau ----
        val frame = FrameLayout(this)
        previewFrame = frame
        val box = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewBox = box
        vv = VideoView(this)
        vFrame = FrameLayout(this)
        vFrame.addView(vv, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        box.addView(vFrame, FrameLayout.LayoutParams(MATCH, MATCH))
        trVeil = View(this).apply { visibility = View.GONE }
        box.addView(trVeil, FrameLayout.LayoutParams(MATCH, MATCH))
        tplView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
        }
        box.addView(tplView, FrameLayout.LayoutParams(MATCH, MATCH))
        box.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> layoutTemplate() }
        emptyText = TextView(this).apply {
            text = "Tekan + di garis waktu\nuntuk memilih video"
            gravity = Gravity.CENTER
            setTextColor(Color.GRAY)
        }
        box.addView(emptyText, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))

        layer = OverlayLayer(this)
        layer.onSelect = { selectLayer(it) }
        layer.onEdit = null
        layer.onChanged = { autoSaveNow() }
        layer.onVideo = { applyZoom() }
        layer.localOf = { o, ms -> AudioPlan.outOf(segs, ms) - AudioPlan.outOf(segs, o.startMs) + o.offsetMs }
        box.addView(layer, FrameLayout.LayoutParams(MATCH, MATCH))
        cropFrame = CropFrameView(this).apply { visibility = View.GONE }
        box.addView(cropFrame, FrameLayout.LayoutParams(MATCH, MATCH))
        refreshLabel()

        frame.addView(box, FrameLayout.LayoutParams(dp(100), dp(177), Gravity.CENTER))
        frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitBox() }
        root.addView(frame, lp(MATCH, 0, 1f))

        // ---- Waktu, loncat awal, putar, loncat akhir, info ----
        timeText = TextView(this).apply {
            text = "00:00 / 00:00"
            textSize = 13f
            setTextColor(Color.parseColor("#C8D0D8"))
        }
        icPlay = icon(Ikon.PLAY, "Putar") { togglePlay() }.also { it.glyphDp = 20f }
        infoText = TextView(this).apply {
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#8E8E93"))
        }
        val history2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            addView(icon(Ikon.UNDO, "Urungkan") { undo() }.also { undoBtn = it }, lp(dp(40), dp(44)))
            addView(icon(Ikon.REDO, "Ulangi") { redo() }.also { redoBtn = it }, lp(dp(40), dp(44)))
        }
        val ctl = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(4), 0)
            addView(timeText, lp(0, WRAP, 1f))
            addView(icon(Ikon.SKIP_PREV, "Ke awal video") { jumpTo(0L) }, lp(dp(40), dp(44)))
            addView(icPlay, lp(dp(40), dp(44)))
            addView(icon(Ikon.SKIP_NEXT, "Ke akhir video") { jumpTo(durMs) }, lp(dp(40), dp(44)))
            addView(history2, lp(0, WRAP, 1f))
        }
        root.addView(ctl, lp(MATCH, WRAP))

        // ---- Timeline ----
        trim = TrimBar(this)
        // garis waktu dibuat tinggi supaya jalur lapisan muat dan pratinjau tidak terlalu besar
        trim.viewHeight = (resources.displayMetrics.heightPixels * 0.29f).toInt().coerceIn(dp(180), dp(280))
        trim.onAudioTap = { openAudioList() }
        trim.onMuteTap = {
            muteOrig = !muteOrig
            if (!muteOrig && origVol == 0) origVol = 100
            applyOrigVolume()
            refreshTints()
            saveProject()
        }
        trim.onSeek = { p ->
            pauseIfPlaying()
            seekTo(p)
            showPos(p)
        }
        trim.onTrackTap = { i -> tapTrack(i) }
        trim.onTrackMove = { i, ms -> moveTrack(i, ms) }
        trim.onTrackTrim = { i, which, ms -> trimTrack(i, which, ms) }
        trim.onTrackDragEnd = { autoSaveNow() }
        trim.onSelect = { i ->
            selSeg = i
            selAudio = null
            trim.selTrack = -1
            if (i >= 0) {
                layer.sel = null
                layer.refresh()
            }
            updateBottom()
            updateInfo()
        }
        trim.onJoinTap = { j -> openTrans(j) }
        trim.onTrimStart = {
            pauseIfPlaying()
            pushHistory()
        }
        trim.onTrim = { idx, s0, e0, which ->
            if (idx in segs.indices) segs[idx] = longArrayOf(s0, e0)
            seekTo(if (which == 1) s0 else e0)
            updateInfo()
        }
        trim.onTrimEnd = {
            seekTo(trim.positionMs)
            showPos(trim.positionMs)
        }
        val addVideo = Ikon(this, Ikon.PLUS).apply {
            tint = Color.parseColor("#0E0E10")
            background = shape("#F5F5F7", 8)
            contentDescription = "Tambah media"
            setOnClickListener { addMedia() }
        }
        val timeline = FrameLayout(this).apply {
            addView(trim, FrameLayout.LayoutParams(MATCH, WRAP))
            addView(addVideo, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.END or Gravity.TOP).apply {
                marginEnd = dp(10)
                topMargin = dp(18)
            })
        }
        root.addView(timeline, lp(MATCH, WRAP))
        root.addView(infoText, lp(MATCH, WRAP).apply { setMargins(0, dp(2), 0, dp(2)) })

        // ---- Progres ekspor ----
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.visibility = View.GONE
        root.addView(bar, lp(MATCH, dp(4)))
        status = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#8A949E"))
        }
        status.visibility = View.GONE
        root.addView(status, lp(MATCH, WRAP))

        // ---- Toolbar bawah biasa: Lapisan, Pengaturan ----
        bottomMain = toolRow()
        autocutTool = tool(Ikon.AUTOCUT, "Autocut") { openSettings() }
        ovBadge = TextView(this).apply {
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#04121A"))
            gravity = Gravity.CENTER
            background = CU.box(this@MainActivity, "#00C2FF", 8)
            setPadding(dp(4), 0, dp(4), 0)
            visibility = View.GONE
        }
        ovBtn = FrameLayout(this).apply {
            visibility = View.GONE
            addView(
                tool(Ikon.LAYERS, "Overlay") { openOverlay() }.first,
                FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER)
            )
            addView(ovBadge, FrameLayout.LayoutParams(WRAP, dp(16), Gravity.TOP or Gravity.END).apply {
                marginEnd = dp(8)
            })
        }
        fun main(v: View) = bottomMain.addView(v, lp(dp(68), WRAP))
        main(autocutTool.first)
        main(tool(Ikon.CUT, "Edit") { selectSegmentHere() }.first)
        main(tool(Ikon.TEXT, "Teks") { addFreeText() }.first)
        main(tool(Ikon.MUSIC, "Musik") {
            pendingReplaceAudio = null
            pickMusic.launch(arrayOf("audio/*"))
        }.first)
        main(tool(Ikon.MIC, "Rekam") { openRecorder(null) }.first)
        main(ovBtn)
        root.addView(scrollRow(bottomMain), lp(MATCH, WRAP))

        // ---- Toolbar lapisan terpilih (teks, gambar, video tempelan) ----
        bottomLayer = toolRow()
        bottomLayer.visibility = View.GONE
        fun add(icon: Int, label: String, onClick: (OverlayItem) -> Unit): View {
            val v = tool(icon, label) { layer.sel?.let(onClick) }.first
            bottomLayer.addView(v, lp(dp(68), WRAP))
            return v
        }
        addBack(bottomLayer) { selectLayer(null) }
        add(Ikon.EDIT, "Edit") { editItem(it) }
        add(Ikon.ANIM, "Animasi") { openAnim() }
        timedTools.add(add(Ikon.CUT, "Potong") { splitLayer(it) })
        videoVolTool = add(Ikon.VOLUME, "Volume") { o ->
            pauseIfPlaying()
            LayerSheets.volume(this, o.vol, {
                o.vol = it
                layer.setTime(trim.positionMs, uiPlaying)
            }, { autoSaveNow() })
        }
        timedTools.add(add(Ikon.TIME_IN, "Mulai") { startHere(it) })
        timedTools.add(add(Ikon.TIME_OUT, "Akhiri") { endHere(it) })
        timedTools.add(add(Ikon.TIME_ALL, "Penuh") { showAlways(it) })
        timedTools.add(add(Ikon.DUPLICATE, "Duplikat") { duplicateLayer(it) })
        add(Ikon.OPACITY, "Transparan") {
            LayerSheets.opacity(this, it, { layer.refresh() }, { autoSaveNow() })
        }
        add(Ikon.ROTATE, "Putar") {
            LayerSheets.rotation(this, it, { layer.refresh() }, { autoSaveNow() })
        }
        mediaTools.add(add(Ikon.FLIP, "Balik") {
            it.flip = !it.flip
            layer.refresh()
            autoSaveNow()
        })
        add(Ikon.FRONT, "Maju") { moveLayer(it, 1) }
        add(Ikon.BEHIND, "Mundur") { moveLayer(it, -1) }
        add(Ikon.TRASH, "Hapus") { removeLayer(it) }
        root.addView(scrollRow(bottomLayer), lp(MATCH, WRAP))

        // ---- Toolbar teks: Kembali, Ubah teks, Warna, Jenis, Gaya, Posisi, Paragraf, Ukuran, Animasi, Selesai ----
        bottomText = toolRow()
        bottomText.visibility = View.GONE
        addBack(bottomText) { selectLayer(null) }
        textKeyTool = barButton(bottomText, Ikon.KEYBOARD, "Ubah teks", 52) { onTextKey("kb", it) }
        barButton(bottomText, Ikon.COLOR, "Warna teks", 52) { onTextKey("color", it) }
        barButton(bottomText, Ikon.FONT, "Jenis teks", 52) { onTextKey("font", it) }
        barButton(bottomText, Ikon.STYLE, "Gaya teks", 52) { onTextKey("style", it) }
        barButton(bottomText, Ikon.POSITION, "Posisi teks", 52) { onTextKey("pos", it) }
        barButton(bottomText, Ikon.PARAGRAPH, "Jenis paragraf", 52) { onTextKey("para", it) }
        barButton(bottomText, Ikon.TEXT_SIZE, "Ukuran teks", 52) { onTextKey("size", it) }
        barButton(bottomText, Ikon.ANIM, "Animasi", 52) { onTextKey("anim", it) }
        barButton(bottomText, Ikon.CHECK, "Selesai", 52) { onTextKey("ok", it) }
        root.addView(scrollRow(bottomText), lp(MATCH, WRAP))

        // ---- Toolbar animasi lapisan: Kembali, Masuk, Keluar, Keseluruhan, Lama, Selesai ----
        bottomAnim = toolRow()
        bottomAnim.visibility = View.GONE
        addBack(bottomAnim) { closeAnim() }
        barButton(bottomAnim, Ikon.A_IN, "Animasi masuk") { onAnimKey("in", it) }
        barButton(bottomAnim, Ikon.A_OUT, "Animasi keluar") { onAnimKey("out", it) }
        barButton(bottomAnim, Ikon.ROTATE, "Animasi keseluruhan") { onAnimKey("all", it) }
        barButton(bottomAnim, Ikon.TIMER, "Lama animasi") { onAnimKey("dur", it) }
        barButton(bottomAnim, Ikon.CHECK, "Selesai") { onAnimKey("ok", it) }
        root.addView(scrollRow(bottomAnim), lp(MATCH, WRAP))

        // ---- Toolbar transisi: Kembali, kategori, Lama, Terapkan ke semua, Selesai ----
        bottomTrans = toolRow()
        bottomTrans.visibility = View.GONE
        addBack(bottomTrans) { closeTrans() }
        barButton(bottomTrans, Ikon.C_BASIC, "Dasar") { onTransKey("Dasar", it) }
        barButton(bottomTrans, Ikon.C_SLIDE, "Geser") { onTransKey("Geser", it) }
        barButton(bottomTrans, Ikon.ZOOM, "Zoom") { onTransKey("Zoom", it) }
        barButton(bottomTrans, Ikon.C_EFFECT, "Efek") { onTransKey("Efek", it) }
        barButton(bottomTrans, Ikon.TIMER, "Lama transisi") { onTransKey("dur", it) }
        barButton(bottomTrans, Ikon.DUPLICATE, "Terapkan ke semua sambungan") { onTransKey("all", it) }
        barButton(bottomTrans, Ikon.CHECK, "Selesai") { onTransKey("ok", it) }
        root.addView(scrollRow(bottomTrans), lp(MATCH, WRAP))

        // ---- Toolbar audio terpilih ----
        bottomAudio = toolRow()
        bottomAudio.visibility = View.GONE
        fun audioButton(icon: Int, label: String, onClick: (AudioItem) -> Unit): Pair<LinearLayout, Ikon> {
            val made = tool(icon, label) { selAudio?.let(onClick) }
            bottomAudio.addView(made.first, lp(dp(70), WRAP))
            return made
        }
        addBack(bottomAudio) { selectAudio(null) }
        audioButton(Ikon.VOLUME, "Volume") { editVolume(it) }
        audioButton(Ikon.CUT, "Potong") { splitAudio(it) }
        audioButton(Ikon.TIME_IN, "Mulai") { startAudioHere(it) }
        audioButton(Ikon.TIME_OUT, "Akhiri") { endAudioHere(it) }
        audioButton(Ikon.SKIP_NEXT, "Lewati awal") { editOffset(it) }
        perPartTool = audioButton(Ikon.PARTS, "Tiap bagian") { togglePerPart(it) }
        loopTool = audioButton(Ikon.LOOP, "Ulang") { toggleLoop(it) }
        audioButton(Ikon.EDIT, "Ganti") { replaceAudio(it) }
        audioButton(Ikon.TRASH, "Hapus") { removeAudio(it) }
        root.addView(scrollRow(bottomAudio), lp(MATCH, WRAP))

        // ---- Toolbar rekaman suara terpilih: ikon saja, ukuran sama ----
        bottomRec = toolRow()
        bottomRec.visibility = View.GONE
        addBack(bottomRec) { selectAudio(null) }
        barButton(bottomRec, Ikon.VOLUME, "Volume", 52) { selAudio?.let { editVolume(it) } }
        barButton(bottomRec, Ikon.TRASH, "Hapus", 52) { selAudio?.let { removeAudio(it) } }
        barButton(bottomRec, Ikon.CUT, "Potong", 52) { selAudio?.let { splitAudio(it) } }
        barButton(bottomRec, Ikon.REDO_REC, "Rekam ulang", 52) { selAudio?.let { pauseIfPlaying(); openRecorder(it) } }
        barButton(bottomRec, Ikon.SWAP, "Ganti dengan file audio", 52) { selAudio?.let { swapRecording(it) } }
        recNoiseTool = barButton(bottomRec, Ikon.NOISE, "Penghilang noise", 52) { selAudio?.let { toggleNoise(it) } }
        recVoiceTool = barButton(bottomRec, Ikon.VOICE, "Ubah suara", 52) { selAudio?.let { voiceMenu(it, recVoiceTool) } }
        recFxTool = barButton(bottomRec, Ikon.FX, "Efek suara", 52) { selAudio?.let { fxMenu(it, recFxTool) } }
        barButton(bottomRec, Ikon.CHECK, "Selesai", 52) { selectAudio(null) }
        root.addView(scrollRow(bottomRec), lp(MATCH, WRAP))

        // ---- Toolbar klip terpilih: Kembali, Potong, Crop, Filter, Volume, Hapus ----
        val tCrop = tool(Ikon.CROP, "Crop") { openCrop() }
        icZoom = tCrop.second
        val tFilter = tool(Ikon.FILTER, "Filter") { showFilter() }
        icFilter = tFilter.second
        val tVol = tool(Ikon.VOLUME, "Volume") { showVolume() }
        icVolume = tVol.second
        bottomClip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#212123"))
            setPadding(dp(4), dp(8), dp(4), dp(8))
            visibility = View.GONE
            addBack(this) { clearSelection() }
            addView(tool(Ikon.CUT, "Potong") { splitHere() }.first, lp(0, WRAP, 1f))
            addView(tCrop.first, lp(0, WRAP, 1f))
            addView(tFilter.first, lp(0, WRAP, 1f))
            addView(tVol.first, lp(0, WRAP, 1f))
            addView(tool(Ikon.TRASH, "Hapus") { deleteSel() }.first, lp(0, WRAP, 1f))
        }
        root.addView(bottomClip, lp(MATCH, WRAP))

        // ---- Panel Crop: pilihan ukuran + Batal / Reset / Terapkan ----
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val ratios = listOf(
            intArrayOf(9, 16), intArrayOf(16, 9), intArrayOf(1, 1),
            intArrayOf(4, 5), intArrayOf(3, 4), intArrayOf(4, 3), intArrayOf(2, 3)
        )
        for (r in ratios) {
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                setPadding(0, dp(6), 0, dp(6))
                addView(RatioIcon(this@MainActivity, r[0], r[1]), LinearLayout.LayoutParams(dp(40), dp(34)))
                addView(
                    TextView(this@MainActivity).apply {
                        text = "${r[0]}:${r[1]}"
                        textSize = 12f
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP)
                )
                setOnClickListener { pickCropRatio(r[0], r[1]) }
            }
            cropChips.add(Pair(chip, r))
            chipRow.addView(chip, lp(0, WRAP, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        val fitRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), 0, dp(8), dp(4))
        }
        fun fitButton(label: String, onClick: () -> Unit): TextView {
            val b = TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                isClickable = true
                setPadding(0, dp(8), 0, dp(8))
                background = shape("#1C232B", 10)
                setOnClickListener { onClick() }
            }
            fitRow.addView(b, lp(0, WRAP, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
            return b
        }
        fillChip = fitButton("Isi penuh") { pickFit(true) }
        barChip = fitButton("Bar hitam") { pickFit(false) }
        fitButton("Custom…") { if (!ratioLocked()) askCustomRatio() }
        val cropTitle = TextView(this).apply {
            text = "Crop"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(icon(Ikon.CLOSE, "Batal") { cancelCrop() }, lp(0, dp(52), 1f))
            addView(icon(Ikon.RESET, "Reset") { resetCrop() }, lp(0, dp(52), 1f))
            addView(cropTitle, lp(0, dp(52), 2f))
            addView(icon(Ikon.CHECK, "Terapkan") { closeCrop() }, lp(0, dp(52), 1f))
        }
        bottomCrop = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#212123"))
            visibility = View.GONE
            addView(chipRow, lp(MATCH, WRAP))
            addView(fitRow, lp(MATCH, WRAP))
            addView(actionRow, lp(MATCH, WRAP))
        }
        root.addView(bottomCrop, lp(MATCH, WRAP))

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (cropOpen) {
                    cancelCrop()
                } else if (layer.sel != null) {
                    selectLayer(null)
                } else if (selAudio != null) {
                    selectAudio(null)
                } else if (selSeg >= 0) {
                    clearSelection()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        lockOverlay = buildLock()
        val wrap = FrameLayout(this)
        wrap.addView(root, FrameLayout.LayoutParams(MATCH, MATCH))
        wrap.addView(lockOverlay, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(wrap)
        refreshUndo()

        WindowCompat.getInsetsController(window, root).let {
            it.isAppearanceLightStatusBars = false
            it.isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top + dp(4), b.right, b.bottom)
            insets
        }
        refreshTints()

        val pid = s?.getString("projectId") ?: intent.getStringExtra("projectId")
        if (pid != null) {
            restoreProject(pid)
        } else {
            loadDefaultTemplate()
            applyStartRatio()
        }
    }

    /** Ukuran yang dipilih saat menekan Buat Proyek. Template bawaan, kalau ada, tetap dipakai. */
    private fun applyStartRatio() {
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
    private fun fitBox() {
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

    private fun setRatio(w: Int, h: Int) {
        ratioW = w
        ratioH = h
        ratioChip.text = ratioLabel()
        fitBox()
        previewBox.post { applyZoom() }
        layer.refresh()
    }

    private fun showRatioMenu(anchor: View) {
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

    private fun askCustomRatio() {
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

    private fun showQualityMenu(anchor: View) {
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

    private fun refreshTints() {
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
        audioPreview.prepare(audios)
        refreshTracks()
    }


    // ---------- Menu Crop (ukuran video) ----------

    private fun paintCropChips() {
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

    private fun openCrop() {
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

    private fun pickCropRatio(w: Int, h: Int) {
        if (ratioLocked()) return
        fillMode = true
        setRatio(w, h)
        paintCropChips()
    }

    /** Isi penuh (pinggir terpotong) atau video utuh dengan bar hitam. */
    private fun pickFit(fill: Boolean) {
        if (ratioLocked()) return
        fillMode = fill
        setRatio(ratioW, ratioH)
        paintCropChips()
    }

    private fun endCrop() {
        cropOpen = false
        zoomMode = false
        layer.videoMode = false
        cropFrame.visibility = View.GONE
        updateBottom()
        refreshZoomTint()
    }

    private fun closeCrop() {
        endCrop()
        saveProject()
    }

    private fun cancelCrop() {
        fillMode = cropOldFill
        setRatio(cropOldW, cropOldH)
        layer.vScale = cropOldS
        layer.vTx = cropOldX
        layer.vTy = cropOldY
        layer.post { applyZoom() }
        endCrop()
    }

    private fun resetCrop() {
        fillMode = true
        if (tplBmp == null) setRatio(9, 16)
        layer.vScale = 1f
        layer.vTx = 0f
        layer.vTy = 0f
        layer.post { applyZoom() }
        paintCropChips()
    }


    // ---------- Template (bingkai video) ----------

    private fun ratioLocked(): Boolean {
        if (tplBmp != null) {
            Toast.makeText(
                this, "Ukuran dikunci oleh template. Hapus template di menu Autocut untuk mengubah ukuran.",
                Toast.LENGTH_LONG
            ).show()
            return true
        }
        return false
    }

    private fun nearestRatio(w: Int, h: Int): Pair<Int, Int> {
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

    private fun layoutTemplate() {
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

    private fun setTemplate(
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

    private fun clearTemplate() {
        setTemplate(null, "", null, 0f, 0f, 1f, 1f, true, true)
        setRatio(9, 16)
    }

    private fun installTemplate(u: Uri) {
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

    private fun saveDefaultTemplate() {
        val e = getSharedPreferences("citcut_tpl", MODE_PRIVATE).edit()
        val p = tplPath
        if (p == null) {
            e.clear()
        } else {
            e.putString("path", p).putString("name", tplName)
                .putFloat("l", tplL).putFloat("t", tplT).putFloat("r", tplR).putFloat("b", tplB)
        }
        e.apply()
    }

    private fun loadDefaultTemplate() {
        val sp = getSharedPreferences("citcut_tpl", MODE_PRIVATE)
        val path = sp.getString("path", null) ?: return
        if (!File(path).exists()) return
        val bmp = BitmapFactory.decodeFile(path) ?: return
        setTemplate(
            path, sp.getString("name", "") ?: "", bmp,
            sp.getFloat("l", 0f), sp.getFloat("t", 0f), sp.getFloat("r", 1f), sp.getFloat("b", 1f),
            false, false
        )
    }

    private fun refreshTplBox() {
        if (!::tplBox.isInitialized) return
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

    // ---------- Zoom video ----------

    private fun toggleZoom() {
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

    private fun refreshZoomTint() {
        val zoomed = layer.vScale != 1f || layer.vTx != 0f || layer.vTy != 0f
        icZoom.tint = if (zoomMode || zoomed) cyan else Color.WHITE
    }

    /** Pengali supaya video menutupi seluruh kanvas (bagian yang berlebih terpotong otomatis). */
    private fun fillFactor(): Float {
        if (!fillMode || videoAspect <= 0f) return 1f
        var a = ratioW.toFloat() / ratioH
        if (tplBmp != null) a *= (tplR - tplL) / (tplB - tplT)
        val v = videoAspect
        return maxOf(v / a, a / v)
    }

    /** Zoom dan geser video di pratinjau. Hasil ekspor memakai nilai yang sama. */
    private fun applyZoom() {
        val w = vFrame.width.toFloat()
        val h = vFrame.height.toFloat()
        val k = layer.vScale * fillFactor()
        vv.scaleX = if (k.isNaN() || k < 0.05f) 1f else k
        vv.scaleY = vv.scaleX
        vv.translationX = layer.vTx * w
        vv.translationY = layer.vTy * h
        refreshZoomTint()
    }

    // ---------- Menu Lapisan ----------

    private fun bottomSheet(view: View): AlertDialog {
        val d = AlertDialog.Builder(this, R.style.CitcutDialog).setView(view).create()
        d.window?.setBackgroundDrawable(shape("#000000", 18))
        d.window?.setGravity(Gravity.BOTTOM)
        return d
    }

    private fun layerTitle(o: OverlayItem): String = when (o.kind) {
        0 -> "Gambar: ${o.name}"
        1 -> "Part / Episode: ${layer.epLabel}"
        2 -> "Teks: ${o.text.replace('\n', ' ').take(24)}"
        else -> "Video: ${o.name}"
    }

    private fun layerIcon(o: OverlayItem): Int = when (o.kind) {
        0 -> Ikon.IMAGE
        3 -> Ikon.FILM
        else -> Ikon.TEXT
    }

    private fun layerRow(iconType: Int, title: String, onClick: () -> Unit, onDelete: () -> Unit): View {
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

    /** Kolom isian dengan bingkai kotak (abu-abu, biru saat sedang diketik) di atas latar hitam. */
    private fun EditText.boxedField() {
        val d = resources.displayMetrics.density
        fun box(stroke: String) = GradientDrawable().apply {
            setColor(Color.parseColor("#0B0F13"))
            cornerRadius = 6f * d
            setStroke((1.5f * d).toInt(), Color.parseColor(stroke))
        }
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), box("#00C2FF"))
            addState(intArrayOf(), box("#5A6672"))
        }
        setTextColor(Color.WHITE)
        setHintTextColor(Color.parseColor("#6B7785"))
        setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
        textSize = 14f
    }

    /** Teks bebas: kotak teks muncul di pratinjau bersama keyboard; centang membuka toolbar teks. */
    private fun addFreeText() {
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

    /** Gambar: langsung ke galeri tanpa popup pilihan. */
    private fun addImage() {
        pendingReplace = null
        pickImage.launch(arrayOf("image/*"))
    }

    /** Daftar musik dan suara rekaman (dibuka dengan mengetuk jalur suara di garis waktu). */
    private fun openAudioList() {
        val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
        }
        val holder = arrayOfNulls<AlertDialog>(1)
        if (audios.isEmpty()) {
            box.addView(
                TextView(this).apply {
                    text = "Belum ada musik atau rekaman suara.\nTambahkan lewat tombol Musik atau Rekam."
                    textSize = 13f
                    setTextColor(Color.GRAY)
                }
            )
        }
        for (a in audios.toList()) {
            val t = if (a.kind == 0) "Musik: ${a.name}" else "Suara rekam: ${a.name}"
            box.addView(
                layerRow(if (a.kind == 0) Ikon.MUSIC else Ikon.MIC, t, {
                    holder[0]?.dismiss()
                    selectAudio(a)
                }, {
                    removeAudio(a)
                    holder[0]?.dismiss()
                    openAudioList()
                }),
                lp(MATCH, WRAP).apply { setMargins(0, dp(4), 0, dp(4)) }
            )
        }
        val d = AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Audio")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Selesai", null)
            .create()
        holder[0] = d
        d.show()
    }

    /** Menaruh gambar, video, atau teks di posisi cepat. */
    private fun applyPreset(o: OverlayItem, pos: Int) {
        if (o.kind == 0 || o.kind == 3) {
            val s = o.size
            val ar = o.src?.let { it.height.toFloat() / it.width } ?: 1f
            val cr = ratioW.toFloat() / ratioH
            val hFrac = s * ar * cr
            val m = 0.04f
            val left = m + s / 2f
            val right = 1f - m - s / 2f
            val top = m * cr + hFrac / 2f
            val bottom = 1f - top
            when (pos) {
                1 -> { o.cx = right; o.cy = top }
                2 -> { o.cx = left; o.cy = top }
                3 -> { o.cx = right; o.cy = bottom }
                4 -> { o.cx = left; o.cy = bottom }
                else -> { o.cx = 0.5f; o.cy = 0.5f }
            }
        } else {
            when (pos) {
                1 -> { o.cx = 0.5f; o.cy = 0.07f }
                2 -> { o.cx = 0.5f; o.cy = 0.5f }
                3 -> { o.cx = 0.5f; o.cy = 0.93f }
                4 -> o.cx = 0.2f
                else -> o.cx = 0.8f
            }
        }
        layer.refresh()
    }

    private fun editItem(o: OverlayItem) {
        selectLayer(o)
        if (!o.isMedia) {
            pauseIfPlaying()
            if (o.kind == 2) openKeyboard(o) else openTextBar()
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        fun label(t: String) = box.addView(TextView(this).apply { text = t })
        label(if (o.kind == 0) "Gambar: ${o.name}" else "Video tempelan: ${o.name}")

        label("Posisi")
        val posNames = listOf("Pilih posisi cepat…", "Kanan atas", "Kiri atas", "Kanan bawah", "Kiri bawah", "Tengah")
        box.addView(Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item, posNames
            )
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (pos > 0) {
                        applyPreset(o, pos)
                        setSelection(0)
                    }
                }

                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })

        label("Ukuran (atau cubit di pratinjau)")
        box.addView(SeekBar(this).apply {
            max = 100
            progress = ((o.size - 0.06f) / 0.94f * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        o.size = 0.06f + 0.94f * p / 100f
                        layer.refresh()
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        box.addView(Button(this).apply {
            text = "Ganti file"
            isAllCaps = false
            setOnClickListener {
                pendingReplace = o
                if (o.kind == 0) pickImage.launch(arrayOf("image/*"))
                else pickOverlayVideo.launch(arrayOf("video/*"))
            }
        })

        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle(if (o.kind == 0) "Gambar" else "Video tempelan")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Selesai") { _, _ -> autoSaveNow() }
            .setNeutralButton("Hapus") { _, _ -> removeLayer(o) }
            .show()
    }

    // ---------- Toolbar dan aksi lapisan ----------

    private fun toolRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(8), dp(4), dp(8))
    }

    /** Baris alat yang bisa digeser ke samping. Tampil dan sembunyinya mengikuti [row]. */
    private fun scrollRow(row: LinearLayout) = HorizontalScrollView(this).apply {
        setBackgroundColor(Color.parseColor("#212123"))
        isHorizontalScrollBarEnabled = false
        isFillViewport = true
        visibility = row.visibility
        addView(row)
    }

    private fun showRow(row: LinearLayout, show: Boolean) {
        val v = if (show) View.VISIBLE else View.GONE
        row.visibility = v
        (row.parent as? HorizontalScrollView)?.visibility = v
    }

    /** Tombol kembali sempit dengan garis pemisah, di ujung kiri toolbar. */
    private fun addBack(row: LinearLayout, onClick: () -> Unit) {
        row.addView(icon(Ikon.CHEVRON_LEFT, "Kembali", onClick).also { it.glyphDp = 22f }, lp(dp(44), dp(52)))
        row.addView(View(this).apply { setBackgroundColor(Color.parseColor("#47474A")) }, lp(dp(1), dp(32)).apply {
            setMargins(0, 0, dp(4), 0)
        })
    }

    private fun selectLayer(o: OverlayItem?) {
        if (o != null) {
            selAudio = null
            selSeg = -1
            trim.selIdx = -1
            trim.invalidate()
        }
        layer.sel = o
        layer.refresh()
        updateBottom()
        updateInfo()
    }

    private fun selectSegmentHere() {
        if (videoUri == null) {
            hintAddVideo()
            return
        }
        val i = segIndexAt(trim.positionMs).let { if (it < 0) 0 else it }
        if (i >= segs.size) return
        layer.sel = null
        layer.refresh()
        selAudio = null
        selSeg = i
        trim.selIdx = i
        trim.invalidate()
        updateBottom()
        updateInfo()
    }

    private fun hintAddVideo() {
        Toast.makeText(this, "Tekan + dulu untuk memilih video", Toast.LENGTH_SHORT).show()
    }

    /** Tombol + di garis waktu: tempat memasukkan media. */
    /** Tombol + di garis waktu: hanya menambah video utama. */
    private fun addMedia() {
        if (videoUri == null) {
            pickVideo.launch(arrayOf("video/*"))
            return
        }
        pauseIfPlaying()
        if (exporting) return
        pickAppend.launch(arrayOf("video/*"))
    }

    /** Menambah klip di belakang. Tidak ada file yang digabung, hanya daftar klip yang bertambah. */
    private fun appendVideo(u: Uri) {
        if (videoUri == null || durMs <= 0L || exporting) return
        val d = durationOf(u)
        if (d <= 0L) {
            Toast.makeText(this, "Video ini tidak bisa dibaca", Toast.LENGTH_LONG).show()
            return
        }
        history.add(snapshot())
        redoStack.clear()
        refreshUndo()
        val old = durMs
        clips.add(Clip(u, d))
        syncTrans()
        durMs = totalDur()
        segs.add(longArrayOf(old, durMs))
        trim.durationMs = durMs
        trim.setSource(this, clips.map { it.uri })
        trim.setClipStarts(clipStarts())
        selSeg = -1
        syncSegs()
        showPos(trim.positionMs)
        saveProject()
        Toast.makeText(this, "Video ditambahkan", Toast.LENGTH_SHORT).show()
    }

    private fun askNewVideo() {
        if (videoUri == null) {
            pickVideo.launch(arrayOf("video/*"))
            return
        }
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Pilih video lain?")
            .setMessage("Proyek ini tetap tersimpan. Video yang baru dipilih menjadi proyek baru, teks dan overlay ikut terbawa.")
            .setPositiveButton("Pilih video") { _, _ -> pickVideo.launch(arrayOf("video/*")) }
            .setNegativeButton("Batal", null)
            .show()
    }

    /** Lapisan baru mulai tampil di garis putih. */
    private fun newLayerStart(): Long {
        val p = trim.positionMs
        return if (durMs <= 0L || p < 300L || p > durMs - 1000L) 0L else p
    }

    /** Lapisan baru tampil sepanjang [length] mulai dari garis putih. */
    private fun newLayerTiming(o: OverlayItem, length: Long) {
        o.startMs = newLayerStart()
        val end = AudioPlan.srcOf(segs, AudioPlan.outOf(segs, o.startMs) + length)
        o.endMs = if (segs.isEmpty() || length <= 0L || end >= durMs - 300L || end <= o.startMs) 0L else end
        if (o.endMs > 0L) {
            Toast.makeText(this, "Tarik ujung jalurnya atau tekan Penuh untuk mengatur lamanya", Toast.LENGTH_LONG).show()
        }
    }

    private fun startHere(o: OverlayItem) {
        pauseIfPlaying()
        val p = trim.positionMs
        if (o.endMs > 0L && p >= o.endMs - 300L) o.endMs = 0L
        o.startMs = p
        timingChanged()
    }

    private fun endHere(o: OverlayItem) {
        pauseIfPlaying()
        val p = trim.positionMs
        if (p < o.startMs + 300L) {
            Toast.makeText(this, "Geser garis putih ke sesudah waktu mulai", Toast.LENGTH_SHORT).show()
            return
        }
        o.endMs = p
        timingChanged()
    }

    private fun showAlways(o: OverlayItem) {
        o.startMs = 0L
        o.endMs = 0L
        timingChanged()
    }

    private fun timingChanged() {
        layer.setTime(trim.positionMs, false)
        updateInfo()
        autoSaveNow()
    }

    private fun duplicateLayer(o: OverlayItem) {
        val copy = o.duplicate()
        copy.cx = (o.cx + 0.06f).coerceAtMost(1f)
        copy.cy = (o.cy + 0.06f).coerceAtMost(1f)
        layer.items.add(layer.items.indexOf(o) + 1, copy)
        refreshTints()
        selectLayer(copy)
        autoSaveNow()
    }

    private fun moveLayer(o: OverlayItem, step: Int) {
        val i = layer.items.indexOf(o)
        val to = i + step
        if (i < 0 || to < 0 || to >= layer.items.size) {
            val msg = if (step > 0) "Sudah paling depan" else "Sudah paling belakang"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            return
        }
        layer.items.removeAt(i)
        layer.items.add(to, o)
        layer.refresh()
        updateInfo()
        autoSaveNow()
    }

    private fun removeLayer(o: OverlayItem) {
        layer.items.remove(o)
        if (layer.sel === o) layer.sel = null
        layer.refresh()
        refreshTints()
        updateBottom()
        updateInfo()
        autoSaveNow()
    }

    // ---------- Musik dan rekaman ----------

    /** Panjang tiap potongan hasil. */
    private fun partLength(): Long = if (autocutOn) {
        (etDur.text.toString().toLongOrNull() ?: 150L).coerceAtLeast(10L) * 1000L
    } else {
        Long.MAX_VALUE
    }

    private fun timingOf(a: AudioItem) = AudioPlan.Timing(
        a.durMs, a.offsetMs, a.loop, a.perPart,
        AudioPlan.outOf(segs, a.startMs),
        if (a.endMs > 0L) AudioPlan.outOf(segs, a.endMs) else -1L,
        a.leadMs
    )

    private fun syncAudio() {
        if (!::trim.isInitialized || !::etDur.isInitialized) return
        val playing = uiPlaying && recorder?.recording != true
        audioPreview.sync(audios, AudioPlan.outOf(segs, trim.positionMs), partLength(), playing) { timingOf(it) }
    }

    /** Gambar ulang semua jalur lapisan dan audio di garis waktu. */
    private fun refreshTracks() {
        if (!::trim.isInitialized || !::layer.isInitialized) return
        val refs = ArrayList<Any>()
        refs.addAll(layer.items.asReversed())
        refs.addAll(audios)
        trackRefs = refs
        trim.tracks = refs.map { if (it is OverlayItem) layerTrack(it) else audioTrack(it as AudioItem) }
        val chosen: Any? = layer.sel ?: selAudio
        trim.selTrack = refs.indexOfFirst { it === chosen }
    }

    private fun layerTrack(o: OverlayItem): TrimBar.Track {
        // teks Part / Episode otomatis selalu penuh
        if (o.kind == 1) {
            return TrimBar.Track(0L, durMs, "T Part / Episode (otomatis)", Color.parseColor("#A8642A"), true)
        }
        val name = when (o.kind) {
            0 -> "▣ " + o.name
            2 -> "T " + o.text.replace('\n', ' ')
            else -> "▶ " + o.name
        }
        val color = Color.parseColor(
            when (o.kind) {
                0 -> "#2F6F8F"
                2 -> "#A8642A"
                else -> "#8F3F6B"
            }
        )
        return TrimBar.Track(o.startMs, maxOf(layerEnd(o), o.startMs + 300L), name, color, false)
    }

    private fun audioTrack(a: AudioItem): TrimBar.Track {
        val color = Color.parseColor(if (a.kind == 0) "#1F7A63" else "#6D45B8")
        val name = (if (a.kind == 0) "♪ " else "● ") + a.name
        if (a.perPart) return TrimBar.Track(0L, durMs, "$name • tiap bagian", color, true)
        return TrimBar.Track(a.startMs, maxOf(audioEnd(a), a.startMs + 300L), name, color, false)
    }

    private fun layerEnd(o: OverlayItem): Long = if (o.endMs > 0L) o.endMs else durMs

    /** Waktu asli tempat audio berhenti terdengar. */
    private fun audioEnd(a: AudioItem): Long {
        val stop = AudioPlan.endOf(timingOf(a))
        return if (stop == null) durMs else AudioPlan.srcOf(segs, stop)
    }

    /** Ketuk jalur: pilih. Ketuk lagi yang sudah terpilih: buka pengaturannya. */
    private fun tapTrack(i: Int) {
        when (val ref = trackRefs.getOrNull(i)) {
            is OverlayItem -> if (layer.sel === ref) editItem(ref) else selectLayer(ref)
            is AudioItem -> if (selAudio === ref) editVolume(ref) else selectAudio(ref)
            else -> {
                if (selSeg >= 0) clearSelection()
                selAudio = null
                selectLayer(null)
            }
        }
    }

    private fun moveTrack(i: Int, ms: Long) {
        when (val ref = trackRefs.getOrNull(i)) {
            is OverlayItem -> moveLayerTime(ref, ms)
            is AudioItem -> moveAudio(ref, ms)
        }
    }

    private fun trimTrack(i: Int, which: Int, ms: Long) {
        when (val ref = trackRefs.getOrNull(i)) {
            is OverlayItem -> trimLayer(ref, which, ms)
            is AudioItem -> trimAudio(ref, which, ms)
        }
    }

    private fun layerTimeChanged() {
        layer.setTime(trim.positionMs, false)
        updateInfo()
    }

    private fun moveLayerTime(o: OverlayItem, ms: Long) {
        pauseIfPlaying()
        val len = if (o.endMs > 0L) o.endMs - o.startMs else 0L
        if (len > 0L) {
            val from = ms.coerceIn(0L, maxOf(durMs - len, 0L))
            o.startMs = from
            o.endMs = from + len
        } else {
            o.startMs = ms.coerceIn(0L, maxOf(durMs - 300L, 0L))
        }
        layerTimeChanged()
    }

    /** Tarik ujung lapisan: [which] 1 = ujung awal, 2 = ujung akhir. */
    private fun trimLayer(o: OverlayItem, which: Int, ms: Long) {
        pauseIfPlaying()
        if (which == 1) {
            val from = ms.coerceIn(0L, maxOf(layerEnd(o) - 300L, 0L))
            if (o.kind == 3) {
                // isi video ikut terpotong, bukan hanya tergeser
                var off = o.offsetMs + AudioPlan.outOf(segs, from) - AudioPlan.outOf(segs, o.startMs)
                if (off < 0L && o.mediaMs > 0L) off = off.mod(o.mediaMs)
                o.offsetMs = maxOf(off, 0L)
            }
            o.startMs = from
        } else {
            val to = ms.coerceIn(minOf(o.startMs + 300L, durMs), durMs)
            o.endMs = if (to >= durMs - 30L) 0L else to
        }
        layerTimeChanged()
    }

    private fun trimAudio(a: AudioItem, which: Int, ms: Long) {
        if (a.perPart) return
        pauseIfPlaying()
        val t = timingOf(a)
        if (which == 1) {
            var from = ms.coerceIn(0L, maxOf(audioEnd(a) - 300L, 0L))
            var lead = a.leadMs + AudioPlan.outOf(segs, from) - t.startOut
            if (lead < 0L) {
                if (a.loop && t.usable > 0L) {
                    lead = lead.mod(t.usable)
                } else {
                    // ujung awal tidak bisa ditarik melewati awal suaranya
                    val first = maxOf(t.startOut - a.leadMs, 0L)
                    from = AudioPlan.srcOf(segs, first)
                    lead = a.leadMs + first - t.startOut
                }
            }
            a.startMs = from
            a.leadMs = lead
        } else {
            var to = ms.coerceIn(minOf(a.startMs + 300L, durMs), durMs)
            if (!a.loop && t.usable > 0L) {
                val last = t.startOut + maxOf(t.usable - a.leadMs, 0L)
                to = minOf(to, AudioPlan.srcOf(segs, last))
            }
            a.endMs = if (to >= durMs - 30L) 0L else maxOf(to, a.startMs + 300L)
        }
        refreshTracks()
        updateInfo()
    }

    /** Titik potong di garis putih. null kalau garisnya di luar lapisan atau terlalu dekat ujung. */
    private fun cutPoint(from: Long, to: Long): Long? {
        val p = trim.positionMs
        if (p - from >= 300L && to - p >= 300L) return p
        Toast.makeText(this, "Geser garis putih ke tengah jalur yang mau dipotong", Toast.LENGTH_SHORT).show()
        return null
    }

    private fun splitLayer(o: OverlayItem) {
        pauseIfPlaying()
        val p = cutPoint(o.startMs, layerEnd(o)) ?: return
        val second = o.duplicate()
        second.startMs = p
        if (o.kind == 3) {
            second.offsetMs = o.offsetMs + AudioPlan.outOf(segs, p) - AudioPlan.outOf(segs, o.startMs)
        }
        o.endMs = p
        // animasi masuk hanya di bagian pertama, animasi keluar hanya di bagian kedua
        second.animIn = 0
        o.animOut = 0
        layer.items.add(layer.items.indexOf(o) + 1, second)
        refreshTints()
        selectLayer(second)
        autoSaveNow()
    }

    private fun splitAudio(a: AudioItem) {
        pauseIfPlaying()
        if (a.perPart) {
            Toast.makeText(this, "Matikan Tiap bagian dulu, baru bisa dipotong", Toast.LENGTH_SHORT).show()
            return
        }
        val t = timingOf(a)
        val p = cutPoint(a.startMs, audioEnd(a)) ?: return
        var lead = a.leadMs + AudioPlan.outOf(segs, p) - t.startOut
        if (a.loop && t.usable > 0L) lead %= t.usable
        val second = a.duplicate()
        second.startMs = p
        second.leadMs = lead
        a.endMs = p
        audios.add(audios.indexOf(a) + 1, second)
        refreshTints()
        selectAudio(second)
        autoSaveNow()
    }

    private fun selectAudio(a: AudioItem?) {
        if (a != null) {
            selSeg = -1
            trim.selIdx = -1
            trim.invalidate()
            layer.sel = null
            layer.refresh()
        }
        selAudio = a
        refreshTracks()
        updateBottom()
        updateInfo()
    }

    private fun audioChanged() {
        refreshTracks()
        updateBottom()
        updateInfo()
        autoSaveNow()
    }

    private fun moveAudio(a: AudioItem, ms: Long) {
        pauseIfPlaying()
        if (a.endMs > 0L) a.endMs = maxOf(a.endMs + (ms - a.startMs), ms + 300L)
        a.startMs = ms
        refreshTracks()
        updateInfo()
    }

    private fun editVolume(a: AudioItem) {
        LayerSheets.volume(this, a.vol, {
            a.vol = it
            if (uiPlaying) syncAudio()
        }, { autoSaveNow() })
    }

    private fun startAudioHere(a: AudioItem) {
        pauseIfPlaying()
        val p = trim.positionMs
        if (a.endMs > 0L && p >= a.endMs - 300L) a.endMs = 0L
        a.startMs = p
        if (a.perPart) a.leadMs = 0L
        a.perPart = false
        audioChanged()
    }

    private fun endAudioHere(a: AudioItem) {
        pauseIfPlaying()
        val p = trim.positionMs
        val from = if (a.perPart) 0L else a.startMs
        if (p < from + 300L) {
            Toast.makeText(this, "Geser garis putih ke sesudah waktu mulai", Toast.LENGTH_SHORT).show()
            return
        }
        a.startMs = from
        a.endMs = p
        if (a.perPart) a.leadMs = 0L
        a.perPart = false
        audioChanged()
    }

    private fun editOffset(a: AudioItem) {
        if (a.durMs <= 1000L) {
            Toast.makeText(this, "Audio ini terlalu pendek untuk dipotong", Toast.LENGTH_SHORT).show()
            return
        }
        pauseIfPlaying()
        LayerSheets.audioOffset(this, a) { audioChanged() }
    }

    private fun togglePerPart(a: AudioItem) {
        pauseIfPlaying()
        a.perPart = !a.perPart
        a.startMs = 0L
        a.endMs = 0L
        a.leadMs = 0L
        val msg = if (a.perPart) "Diputar dari awal di tiap potongan" else "Diputar sekali sesuai garis waktu"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        audioChanged()
    }

    private fun toggleLoop(a: AudioItem) {
        pauseIfPlaying()
        a.loop = !a.loop
        val msg = if (a.loop) "Diulang kalau audionya habis" else "Diputar sekali saja"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        audioChanged()
    }

    private fun replaceAudio(a: AudioItem) {
        pauseIfPlaying()
        if (a.kind == 0) {
            pendingReplaceAudio = a
            pickMusic.launch(arrayOf("audio/*"))
        } else {
            openRecorder(a)
        }
    }

    /** Mengganti rekaman dengan file audio dari HP. */
    private fun swapRecording(a: AudioItem) {
        pauseIfPlaying()
        pendingReplaceAudio = a
        pickMusic.launch(arrayOf("audio/*"))
    }

    private fun removeAudio(a: AudioItem) {
        audios.remove(a)
        dropFiles(listOf(a.path, a.origPath))
        if (selAudio === a) selAudio = null
        refreshTints()
        updateBottom()
        updateInfo()
        autoSaveNow()
    }

    // ---------- Rekam suara ----------

    /** Merekam mulai dari garis putih. [replace] diisi kalau merekam ulang. */
    private fun openRecorder(replace: AudioItem?) {
        if (videoUri == null || segs.isEmpty()) {
            Toast.makeText(this, "Pilih video dulu", Toast.LENGTH_SHORT).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingRerecord = replace
            askMic.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        pendingRerecord = null
        pauseIfPlaying()
        var p = if (replace != null && !replace.perPart) replace.startMs else trim.positionMs
        if (segs.last()[1] - p < 500L) p = segs.first()[0]
        if (segIndexAt(p) < 0) {
            val ns = nextStartAfter(p)
            p = if (ns >= 0) ns else segs.first()[0]
        }
        val from = p
        seekTo(from)
        showPos(from)
        val panel = VoiceRecorder(
            this, fmt(from),
            onBegin = { follow ->
                audioPreview.pause()
                layer.muted = true
                if (follow) {
                    // suara video dimatikan supaya tidak ikut terekam
                    try { player?.setVolume(0f, 0f) } catch (_: Exception) {}
                    vv.start()
                    recFollows = true
                    setPlayIcon(true)
                    ui.post(ticker)
                }
            },
            onEnd = {
                recFollows = false
                pauseIfPlaying()
                layer.muted = false
                applyOrigVolume()
                seekTo(from)
                showPos(from)
            },
            onSaved = { addRecording(it, from, replace) }
        )
        recorder = panel
        panel.show()
    }

    private fun addRecording(f: File, from: Long, replace: AudioItem?) {
        val length = durationOf(Uri.fromFile(f))
        val a = if (replace != null && replace in audios) {
            val oldFiles = listOf(replace.path, replace.origPath)
            replace.path = f.absolutePath
            replace.origPath = f.absolutePath
            replace.nr = false
            replace.voice = 0
            replace.fx = 0
            replace.uri = null
            replace.durMs = length
            dropFiles(oldFiles)
            replace
        } else {
            val n = audios.count { it.kind == 1 } + 1
            AudioItem(1, null, f.absolutePath, "Rekaman $n", 100, length).also {
                it.origPath = f.absolutePath
                audios.add(it)
            }
        }
        a.offsetMs = 0L
        a.leadMs = 0L
        a.startMs = from
        a.endMs = 0L
        a.perPart = false
        a.loop = false
        refreshTints()
        selectAudio(a)
        autoSaveNow()
    }

    // ---------- Menu ekspor ----------

    private fun defaultName(): String = if (autocutOn) {
        etPrefix.text.toString().ifBlank { "Episode" }
    } else {
        videoName.substringBeforeLast('.').ifBlank { "Video" }
    }

    private fun openExportSheet() {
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

    private fun buildSettings(): ScrollView {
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
            addView(TextView(this@MainActivity).apply {
                text = "Aktifkan Autocut"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
            })
            addView(TextView(this@MainActivity).apply {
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

    // ---------- Simpan otomatis, riwayat tersimpan, dan kunci saat ekspor ----------

    private val autoSave = object : Runnable {
        override fun run() {
            autoSaveNow()
            ui.postDelayed(this, 2500L)
        }
    }

    /** Simpan proyek kalau isinya berubah (posisi putar diabaikan), supaya HP mati mendadak tidak menghapus kerja. */
    private fun autoSaveNow() {
        val id = projectId ?: return
        if (videoUri == null || durMs <= 0L || segs.isEmpty() || exporting) return
        try {
            val j = projectJson()
            val tmp = JSONObject(j.toString())
            tmp.remove("pos")
            val key = tmp.toString()
            if (key == lastSavedKey) return
            ProjectStore.save(this, id, j)
            lastSavedKey = key
        } catch (_: Exception) {
        }
    }

    private fun snapsToJson(l: List<List<LongArray>>): JSONArray {
        val out = JSONArray()
        for (snap in l) {
            val a = JSONArray()
            for (sg in snap) a.put(JSONArray().put(sg[0]).put(sg[1]))
            out.put(a)
        }
        return out
    }

    private fun jsonToSnaps(a: JSONArray?, into: ArrayList<List<LongArray>>) {
        if (a == null) return
        for (i in 0 until a.length()) {
            val sn = a.optJSONArray(i) ?: continue
            val snap = ArrayList<LongArray>()
            for (k in 0 until sn.length()) {
                val pr = sn.optJSONArray(k) ?: continue
                snap.add(longArrayOf(pr.optLong(0), pr.optLong(1)))
            }
            if (snap.isNotEmpty()) into.add(snap)
        }
    }

    /** Lapisan penutup: editor tidak bisa diubah selama video sedang disimpan. */
    private fun buildLock(): FrameLayout {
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

    // ---------- Autocut hidup/mati, undo/redo, overlay ----------

    private val acListener = android.widget.CompoundButton.OnCheckedChangeListener { _, on ->
        if (on != autocutOn) setAutocut(on)
    }

    private fun setAutocut(on: Boolean) {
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
    private fun applyAutocutUi() {
        if (!::swAutocut.isInitialized) return
        swAutocut.setOnCheckedChangeListener(null)
        swAutocut.isChecked = autocutOn
        swAutocut.setOnCheckedChangeListener(acListener)
        if (::etDur.isInitialized && ::etPrefix.isInitialized && ::etStart.isInitialized) {
            for (e in listOf(etDur, etPrefix, etStart)) {
                e.isEnabled = autocutOn
                e.alpha = if (autocutOn) 1f else 0.4f
            }
        }
    }

    private fun refreshAutocutBtn() {
        if (!::autocutTool.isInitialized) return
        autocutTool.second.tint = if (autocutOn) cyan else Color.WHITE
        autocutTool.first.background = if (autocutOn) CU.box(this, "#12303F", 12) else null
        autocutTool.first.contentDescription = if (autocutOn) "Autocut aktif" else "Autocut mati"
    }

    /** Undo dan redo redup selama belum ada yang bisa diurungkan. */
    private fun refreshUndo() {
        if (!::undoBtn.isInitialized || !::redoBtn.isInitialized) return
        undoBtn.alpha = if (history.isNotEmpty()) 1f else 0.35f
        redoBtn.alpha = if (redoStack.isNotEmpty()) 1f else 0.35f
    }

    /** Ikon Overlay hanya tampil setelah ada media utama. */
    private fun refreshOverlayBtn() {
        if (!::ovBtn.isInitialized || !::layer.isInitialized) return
        ovBtn.visibility = if (videoUri != null) View.VISIBLE else View.GONE
        val n = layer.items.count { it.kind == 0 || it.kind == 3 }
        ovBadge.text = n.toString()
        ovBadge.visibility = if (n > 0) View.VISIBLE else View.GONE
        ovBtn.contentDescription = if (n > 0) "Overlay, $n lapis" else "Overlay"
    }

    private fun openOverlay() {
        val c = this
        val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        val holder = arrayOfNulls<AlertDialog>(1)
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
        }
        fun big(icon: Int, t: String, onClick: () -> Unit) = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = CU.box(c, "#0E1A24", 14, "#00C2FF")
            isClickable = true
            setOnClickListener { onClick() }
            addView(Ikon(c, icon).apply { tint = cyan }, lp(dp(40), dp(36)))
            addView(TextView(c).apply {
                text = t
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
            })
        }
        val addRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        addRow.addView(big(Ikon.IMAGE, "Gambar / logo") {
            holder[0]?.dismiss()
            addImage()
        }, lp(0, dp(80), 1f).apply { setMargins(0, 0, dp(5), 0) })
        addRow.addView(big(Ikon.FILM, "Video") {
            holder[0]?.dismiss()
            pickOverlayVideo.launch(arrayOf("video/*"))
        }, lp(0, dp(80), 1f).apply { setMargins(dp(5), 0, 0, 0) })
        box.addView(addRow, lp(MATCH, WRAP))
        val ovs = layer.items.filter { it.kind == 0 || it.kind == 3 }
        box.addView(TextView(c).apply {
            text = "Overlay aktif (" + ovs.size + ") \u2022 paling atas tampil paling depan"
            textSize = 12f
            setTextColor(Color.GRAY)
        }, lp(MATCH, WRAP).apply { setMargins(0, dp(14), 0, dp(4)) })
        for ((idx, o) in ovs.asReversed().withIndex()) {
            val n = ovs.size - idx
            val nm = "Overlay " + n + " \u2022 " + (if (o.kind == 3) "Video" else "Gambar")
            box.addView(
                layerRow(if (o.kind == 3) Ikon.FILM else Ikon.IMAGE, nm, {
                    holder[0]?.dismiss()
                    selectLayer(o)
                }, {
                    layer.items.remove(o)
                    if (layer.sel === o) layer.sel = null
                    layer.refresh()
                    refreshTints()
                    updateBottom()
                    updateInfo()
                    autoSaveNow()
                    holder[0]?.dismiss()
                    openOverlay()
                }),
                lp(MATCH, WRAP).apply { setMargins(0, dp(4), 0, dp(4)) }
            )
        }
        holder[0] = AlertDialog.Builder(c, R.style.CitcutDialog)
            .setTitle("Overlay")
            .setView(ScrollView(c).apply { addView(box) })
            .setPositiveButton("Selesai", null)
            .show()
    }

    private fun openSettings() {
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

    private fun refreshLabel() {
        val pre = if (::etPrefix.isInitialized) etPrefix.text.toString().ifBlank { "Episode" } else "Episode"
        val no = if (::etStart.isInitialized) etStart.text.toString().toIntOrNull() ?: 1 else 1
        layer.epLabel = "$pre $no"
        layer.refresh()
    }

    // ---------- Berkas dan bantuan ----------

    private fun keep(u: Uri) {
        try {
            contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
        }
    }

    private fun nameOf(u: Uri): String = try {
        contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "berkas"
    } catch (e: Exception) {
        "berkas"
    }

    private fun durationOf(u: Uri): Long = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(this, u)
        val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
        r.release()
        d
    } catch (e: Exception) {
        0L
    }

    private fun hasSound(u: Uri): Boolean = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(this, u)
        val has = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
        r.release()
        has
    } catch (e: Exception) {
        false
    }

    private fun aspectOf(u: Uri): Float = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(this, u)
        var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
        var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
        r.release()
        if (rot == 90 || rot == 270) {
            val t = w
            w = h
            h = t
        }
        if (w > 0 && h > 0) w.toFloat() / h else 0f
    } catch (e: Exception) {
        0f
    }

    private fun videoFirstFrame(u: Uri): Bitmap? = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(this, u)
        val b = r.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        r.release()
        if (b == null) {
            null
        } else {
            val w = 480
            val h = maxOf(1, b.height * w / maxOf(b.width, 1))
            Bitmap.createScaledBitmap(b, w, h, true)
        }
    } catch (e: Exception) {
        null
    }

    private fun loadBitmap(u: Uri): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (o.outWidth / s > 1024) s *= 2
        contentResolver.openInputStream(u)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
        }
    } catch (e: Exception) {
        null
    }

    // ---------- Proyek: simpan dan buka lagi ----------

    private fun layerJson(o: OverlayItem): JSONObject {
        val j = JSONObject()
        j.put("k", o.kind)
        j.put("x", o.cx.toDouble())
        j.put("y", o.cy.toDouble())
        j.put("s", o.size.toDouble())
        j.put("c", o.color)
        j.put("f", o.font)
        j.put("t", o.text)
        j.put("u", o.uri?.toString() ?: "")
        j.put("n", o.name)
        putLayerExtras(j, o)
        return j
    }

    private fun putLayerExtras(j: JSONObject, o: OverlayItem) {
        j.put("r", o.rotation.toDouble())
        j.put("a", o.alpha.toDouble())
        j.put("fl", o.flip)
        j.put("st", o.startMs)
        j.put("en", o.endMs)
        j.put("sy", o.style)
        j.put("al", o.align)
        j.put("fn", o.fontFile)
        j.put("of", o.offsetMs)
        j.put("vl", o.vol)
        j.put("ai", o.animIn)
        j.put("ao", o.animOut)
        j.put("ay", o.animAll)
        j.put("am", o.animMs)
    }

    private fun projectJson(): JSONObject {
        val j = JSONObject()
        j.put("video", videoUri.toString())
        val ca = JSONArray()
        for (c in clips) ca.put(JSONObject().put("u", c.uri.toString()).put("d", c.dur))
        j.put("clips", ca)
        j.put("trans", JSONArray(trans))
        j.put("trms", trMs)
        j.put("name", videoName)
        j.put("durMs", durMs)
        j.put("pos", trim.positionMs)
        val sa = JSONArray()
        for (sg in segs) sa.put(JSONArray().put(sg[0]).put(sg[1]))
        j.put("segs", sa)
        j.put("hist", snapsToJson(history))
        j.put("redo", snapsToJson(redoStack))

        val la = JSONArray()
        for (o in layer.items) la.put(layerJson(o))
        j.put("layers", la)

        val aa = JSONArray()
        for (a in audios) {
            val aj = JSONObject()
            aj.put("k", a.kind)
            aj.put("u", a.uri?.toString() ?: "")
            aj.put("p", a.path)
            aj.put("n", a.name)
            aj.put("v", a.vol)
            aj.put("d", a.durMs)
            aj.put("st", a.startMs)
            aj.put("en", a.endMs)
            aj.put("of", a.offsetMs)
            aj.put("lp", a.loop)
            aj.put("pp", a.perPart)
            aj.put("po", a.origPath)
            aj.put("nr", a.nr)
            aj.put("vo", a.voice)
            aj.put("fx", a.fx)
            aj.put("ld", a.leadMs)
            aa.put(aj)
        }
        j.put("audios", aa)
        j.put("outName", outName)
        j.put("mute", muteOrig)
        j.put("vol", origVol)
        j.put("autocut", autocutOn)
        j.put("tpl", tplPath ?: "")
        j.put("tplName", tplName)
        j.put("tplL", tplL.toDouble())
        j.put("tplT", tplT.toDouble())
        j.put("tplR", tplR.toDouble())
        j.put("tplB", tplB.toDouble())
        j.put("look", flLook)
        j.put("bright", flBright)
        j.put("contrast", flContrast)
        j.put("sat", flSat)

        val z = JSONObject()
        z.put("s", layer.vScale.toDouble())
        z.put("x", layer.vTx.toDouble())
        z.put("y", layer.vTy.toDouble())
        j.put("zoom", z)

        j.put("quality", quality)
        j.put("rw", ratioW)
        j.put("rh", ratioH)
        j.put("fill", fillMode)
        j.put("dur", etDur.text.toString())
        j.put("prefix", etPrefix.text.toString())
        j.put("start", etStart.text.toString())
        return j
    }

    private fun saveProject() {
        val id = projectId ?: return
        val u = videoUri ?: return
        if (durMs <= 0L || segs.isEmpty()) return
        ProjectStore.save(this, id, projectJson())
        makeThumb(id, u)
    }

    /** Simpan proyek ini sebagai template: tiap klip utama jadi slot kosong untuk video lain. */
    private fun saveAsTemplate() {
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

    private fun makeThumb(id: String, u: Uri) {
        val f = ProjectStore.thumbFile(this, id)
        if (f.exists()) return
        val app = applicationContext
        Thread {
            try {
                val r = MediaMetadataRetriever()
                r.setDataSource(app, u)
                val b = r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                r.release()
                if (b != null) {
                    val h = 200
                    val w = maxOf(1, b.width * h / maxOf(b.height, 1))
                    val sb = Bitmap.createScaledBitmap(b, w, h, true)
                    FileOutputStream(f).use { sb.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                }
            } catch (e: Exception) {
            }
        }.start()
    }

    private fun restoreProject(id: String) {
        val j = ProjectStore.load(this, id)
        if (j == null) {
            Toast.makeText(this, "Proyek tidak ditemukan", Toast.LENGTH_SHORT).show()
            return
        }
        projectId = id
        videoName = j.optString("name", "")
        pendingSegs = j.optJSONArray("segs")
        pendingHist = j.optJSONArray("hist")
        pendingRedo = j.optJSONArray("redo")
        pendingPos = j.optLong("pos", 0L)
        quality = j.optInt("quality", 1)
        qualityChip.text = qLabel()
        ratioW = j.optInt("rw", 9).coerceAtLeast(1)
        ratioH = j.optInt("rh", 16).coerceAtLeast(1)
        fillMode = j.optBoolean("fill", true)
        ratioChip.text = ratioLabel()
        etDur.setText(j.optString("dur", "150"))
        etPrefix.setText(j.optString("prefix", "Episode"))
        etStart.setText(j.optString("start", "1"))
        refreshLabel()

        // lapisan visual
        val la = j.optJSONArray("layers")
        if (la != null) {
            layer.items.clear()
            for (n in 0 until la.length()) {
                val lj = la.optJSONObject(n) ?: continue
                val o = OverlayItem(lj.optInt("k", 0))
                o.cx = lj.optDouble("x", 0.5).toFloat()
                o.cy = lj.optDouble("y", 0.5).toFloat()
                o.size = lj.optDouble("s", 0.2).toFloat()
                o.color = lj.optInt("c", Color.WHITE)
                o.font = lj.optInt("f", 0)
                o.text = lj.optString("t", "")
                o.name = lj.optString("n", "")
                o.rotation = lj.optDouble("r", 0.0).toFloat()
                o.alpha = lj.optDouble("a", 1.0).toFloat()
                o.flip = lj.optBoolean("fl", false)
                o.startMs = lj.optLong("st", 0L)
                o.endMs = lj.optLong("en", 0L)
                o.style = lj.optInt("sy", 0)
                o.align = lj.optInt("al", 1)
                o.fontFile = lj.optString("fn", "")
                o.offsetMs = lj.optLong("of", 0L)
                // proyek lama belum punya suara video tempelan: tetap bisu
                o.vol = lj.optInt("vl", 0)
                o.animIn = lj.optInt("ai", 0)
                o.animOut = lj.optInt("ao", 0)
                o.animAll = lj.optInt("ay", 0)
                o.animMs = lj.optLong("am", 600L).coerceIn(200L, 2000L)
                if (o.kind == 0 || o.kind == 3) {
                    val us = lj.optString("u", "")
                    if (us.isEmpty()) continue
                    val u = Uri.parse(us)
                    val bmp = if (o.kind == 0) loadBitmap(u) else videoFirstFrame(u)
                    if (bmp == null) continue
                    o.uri = u
                    o.src = bmp
                    if (o.kind == 3) o.mediaMs = durationOf(u)
                }
                layer.items.add(o)
            }
        }

        // lapisan audio
        audios.clear()
        val aa = j.optJSONArray("audios")
        if (aa != null) {
            for (n in 0 until aa.length()) {
                val aj = aa.optJSONObject(n) ?: continue
                val path = aj.optString("p", "")
                val us = aj.optString("u", "")
                if (path.isNotEmpty() && !File(path).exists()) continue
                if (path.isEmpty() && us.isEmpty()) continue
                audios.add(
                    AudioItem(
                        aj.optInt("k", 0),
                        if (us.isNotEmpty()) Uri.parse(us) else null,
                        path,
                        aj.optString("n", "audio"),
                        aj.optInt("v", 40),
                        aj.optLong("d", 0L)
                    ).apply {
                        startMs = aj.optLong("st", 0L)
                        endMs = aj.optLong("en", 0L)
                        offsetMs = aj.optLong("of", 0L)
                        loop = aj.optBoolean("lp", kind == 0)
                        perPart = aj.optBoolean("pp", true)
                        leadMs = aj.optLong("ld", 0L)
                        origPath = aj.optString("po", "")
                        nr = aj.optBoolean("nr", false)
                        voice = aj.optInt("vo", 0)
                        fx = aj.optInt("fx", 0)
                        if (origPath.isNotEmpty() && !File(origPath).exists()) {
                            origPath = ""
                            nr = false
                            voice = 0
                            fx = 0
                        }
                    }
                )
            }
        }
        muteOrig = j.optBoolean("mute", false)
        outName = j.optString("outName", "")
        origVol = j.optInt("vol", 100)
        autocutOn = j.optBoolean("autocut", true)
        partStash = null
        flLook = j.optInt("look", 0)
        flBright = j.optInt("bright", 0)
        flContrast = j.optInt("contrast", 0)
        flSat = j.optInt("sat", 0)
        val tp = j.optString("tpl", "")
        if (tp.isNotEmpty() && File(tp).exists()) {
            val tb = BitmapFactory.decodeFile(tp)
            if (tb != null) {
                setTemplate(
                    tp, j.optString("tplName", ""), tb,
                    j.optDouble("tplL", 0.0).toFloat(), j.optDouble("tplT", 0.0).toFloat(),
                    j.optDouble("tplR", 1.0).toFloat(), j.optDouble("tplB", 1.0).toFloat(),
                    false, false
                )
            }
        } else if (tplBmp != null) {
            setTemplate(null, "", null, 0f, 0f, 1f, 1f, false, false)
        }

        val z = j.optJSONObject("zoom")
        if (z != null) {
            val zs0 = z.optDouble("s", 1.0).toFloat()
            layer.vScale = if (zs0.isNaN() || zs0 < 0.3f) 1f else zs0.coerceIn(0.5f, 5f)
            val zx0 = z.optDouble("x", 0.0).toFloat()
            val zy0 = z.optDouble("y", 0.0).toFloat()
            layer.vTx = if (zx0.isNaN()) 0f else zx0.coerceIn(-2f, 2f)
            layer.vTy = if (zy0.isNaN()) 0f else zy0.coerceIn(-2f, 2f)
            layer.post { applyZoom() }
        }
        layer.refresh()
        refreshTints()

        val vu = j.optString("video", "")
        clips.clear()
        val ca = j.optJSONArray("clips")
        if (ca != null) {
            for (k in 0 until ca.length()) {
                val c = ca.optJSONObject(k) ?: continue
                val cu = Uri.parse(c.optString("u", ""))
                var cd = c.optLong("d", 0L)
                if (cd <= 0L) cd = durationOf(cu)
                clips.add(Clip(cu, cd))
            }
        }
        if (clips.size == 1) clips[0].dur = 0L
        trans.clear()
        val ta = j.optJSONArray("trans")
        if (ta != null) for (k in 0 until ta.length()) trans.add(ta.optString(k, "none"))
        trMs = j.optLong("trms", 1000L).coerceIn(200L, 2000L)
        syncTrans()
        if (vu.isNotEmpty()) loadVideo(clips.firstOrNull()?.uri ?: Uri.parse(vu), false)
    }

    // ---------- Bagian video: gunting, hapus, tarik ujung, urungkan, ulangi ----------

    private fun segIndexAt(p: Long): Int {
        for ((i, sg) in segs.withIndex()) {
            if (p >= sg[0] && p < sg[1]) return i
        }
        return -1
    }

    private fun nextStartAfter(p: Long): Long {
        var best = -1L
        for (sg in segs) {
            if (sg[0] > p && (best < 0 || sg[0] < best)) best = sg[0]
        }
        return best
    }

    private fun totalKept(): Long = segs.sumOf { it[1] - it[0] }

    private fun snapshot(): List<LongArray> = segs.map { longArrayOf(it[0], it[1]) }

    private fun pushHistory() {
        history.add(snapshot())
        if (history.size > 30) history.removeAt(0)
        redoStack.clear()
        refreshUndo()
    }

    private fun restoreSegs(h: List<LongArray>) {
        segs.clear()
        segs.addAll(h.map { longArrayOf(it[0], it[1]) })
        selSeg = -1
        syncSegs()
    }

    private fun syncSegs() {
        trim.setSegments(segs, selSeg)
        updateBottom()
        updateInfo()
    }

    private fun updateBottom() {
        val clip = selSeg >= 0
        val o = if (clip) null else layer.sel
        val a = if (clip || o != null) null else selAudio
        if (clip || o != null || a != null) trOpen = false
        if (o == null) animOpen = false
        if (o == null || o.isMedia) textOpen = false
        if (!animOpen && !trOpen && !textOpen) dismissPopup()
        showRow(bottomMain, !clip && o == null && a == null && !cropOpen && !trOpen)
        bottomClip.visibility = if (clip && !cropOpen) View.VISIBLE else View.GONE
        showRow(bottomLayer, o != null && !cropOpen && !animOpen && !textOpen)
        showRow(bottomText, o != null && !cropOpen && !animOpen && textOpen)
        textKeyTool?.visibility = if (o?.kind == 2) View.VISIBLE else View.GONE
        showRow(bottomAnim, o != null && !cropOpen && animOpen)
        showRow(bottomTrans, trOpen && !clip && o == null && a == null && !cropOpen)
        showRow(bottomAudio, a != null && a.kind == 0 && !cropOpen)
        showRow(bottomRec, a != null && a.kind == 1 && !cropOpen)
        bottomCrop.visibility = if (cropOpen) View.VISIBLE else View.GONE
        if (o != null) {
            for (v in mediaTools) v.visibility = if (o.isMedia) View.VISIBLE else View.GONE
            for (v in timedTools) v.visibility = if (o.kind == 1) View.GONE else View.VISIBLE
            videoVolTool.visibility = if (o.kind == 3) View.VISIBLE else View.GONE
        }
        if (a != null) {
            perPartTool.second.tint = if (a.perPart) cyan else Color.WHITE
            loopTool.second.tint = if (a.loop) cyan else Color.WHITE
            recNoiseTool.tint = if (a.nr) cyan else Color.WHITE
            recVoiceTool.tint = if (a.voice != 0) cyan else Color.WHITE
            recFxTool.tint = if (a.fx != 0) cyan else Color.WHITE
        }
    }

    private fun clearSelection() {
        if (zoomMode && !cropOpen) {
            zoomMode = false
            layer.videoMode = false
            refreshZoomTint()
        }
        selSeg = -1
        trim.selIdx = -1
        trim.invalidate()
        updateBottom()
        updateInfo()
    }

    private fun splitHere() {
        val p = trim.positionMs
        val i = segIndexAt(p)
        if (i < 0 || p - segs[i][0] < 300L || segs[i][1] - p < 300L) {
            Toast.makeText(
                this, "Geser garis putih ke dalam bagian video, jangan tepat di ujung", Toast.LENGTH_SHORT
            ).show()
            return
        }
        pushHistory()
        val sg = segs[i]
        segs[i] = longArrayOf(sg[0], p)
        segs.add(i + 1, longArrayOf(p, sg[1]))
        selSeg = i
        syncSegs()
    }

    private fun deleteSel() {
        val i = selSeg
        if (i < 0 || i >= segs.size) return
        if (segs.size == 1) {
            Toast.makeText(this, "Minimal harus ada satu bagian video", Toast.LENGTH_SHORT).show()
            return
        }
        pushHistory()
        segs.removeAt(i)
        selSeg = -1
        syncSegs()
    }

    private fun undo() {
        if (history.isEmpty()) {
            Toast.makeText(this, "Tidak ada yang bisa diurungkan", Toast.LENGTH_SHORT).show()
            return
        }
        redoStack.add(snapshot())
        restoreSegs(history.removeAt(history.size - 1))
        refreshUndo()
    }

    private fun redo() {
        if (redoStack.isEmpty()) {
            Toast.makeText(this, "Tidak ada yang bisa diulangi", Toast.LENGTH_SHORT).show()
            return
        }
        history.add(snapshot())
        restoreSegs(redoStack.removeAt(redoStack.size - 1))
        refreshUndo()
    }

    private fun pauseIfPlaying() {
        if (vv.isPlaying) {
            vv.pause()
            setPlayIcon(false)
        }
    }

    private fun jumpTo(ms: Long) {
        if (videoUri == null) return
        pauseIfPlaying()
        val p = ms.coerceIn(0L, durMs)
        seekTo(p)
        showPos(p)
    }

    // ---------- Video dan pratinjau ----------

    private fun loadVideo(u: Uri, fresh: Boolean = true) {
        if (fresh) {
            if (videoUri != null) saveProject()
            projectId = ProjectStore.newId()
            pendingSegs = null
            pendingPos = 0L
            videoName = nameOf(u)
            flLook = 0
            flBright = 0
            flContrast = 0
            flSat = 0
            origVol = 100
            layer.vScale = 1f
            layer.vTx = 0f
            layer.vTy = 0f
            layer.post { applyZoom() }
            for (o in layer.items) {
                o.startMs = 0L
                o.endMs = 0L
                o.offsetMs = 0L
            }
            for (a in audios) {
                a.startMs = 0L
                a.endMs = 0L
                a.leadMs = 0L
            }
            selAudio = null
            outName = ""
        }
        if (fresh || clips.isEmpty()) {
            clips.clear()
            clips.add(Clip(u, 0L))
            trans.clear()
            syncTrans()
        }
        videoUri = clips[0].uri
        curClip = clipAt(if (fresh) 0L else pendingPos)
        clipSwitching = false
        nameText.text = videoName.substringBeforeLast('.').ifBlank { "citcut" }
        durMs = 0L
        segsReady = false
        segs.clear()
        selSeg = -1
        trim.setSegments(segs, -1)
        layer.sel = null
        layer.refresh()
        updateBottom()
        emptyText.visibility = View.GONE
        ui.removeCallbacks(ticker)
        setPlayIcon(false)
        player = null
        vv.setOnPreparedListener { mp ->
            player = mp
            applyOrigVolume()
            if (clipSwitching) {
                // pindah klip: gambar dan volume saja, potongan dan layer tidak disentuh
                clipSwitching = false
                layer.post { applyZoom() }
                if (uiPlaying) applyOrigVolume()
                else forceFrame(switchTarget.toInt())
                return@setOnPreparedListener
            }
            if (segsReady) {
                // Layar mati lalu nyala membuat VideoView menyiapkan ulang video.
                // Potongan (trim) yang sudah dibuat jangan direset, cukup kembali ke posisi terakhir.
                layer.post { applyZoom() }
                val keep = trim.positionMs.coerceIn(0L, maxOf(durMs, 0L))
                setPlayIcon(false)
                forceFrame(keep.toInt())
                return@setOnPreparedListener
            }
            segsReady = true
            if (clips.size == 1 || clips[curClip].dur <= 0L) clips[curClip].dur = vv.duration.toLong()
            durMs = totalDur()
            trim.setClipStarts(clipStarts())
            videoAspect = aspectOf(clips[0].uri)
            if (ratioAuto && videoAspect > 0f) {
                ratioAuto = false
                if (tplBmp == null) {
                    val (rw, rh) = nearestRatio((videoAspect * 1000f).toInt(), 1000)
                    setRatio(rw, rh)
                }
            }
            layer.post { applyZoom() }
            segs.clear()
            val ps = pendingSegs
            if (ps != null && ps.length() > 0) {
                for (k in 0 until ps.length()) {
                    val a = ps.optJSONArray(k) ?: continue
                    val s0 = a.optLong(0).coerceIn(0L, durMs)
                    val e0 = a.optLong(1).coerceIn(0L, durMs)
                    if (e0 - s0 >= 250L) segs.add(longArrayOf(s0, e0))
                }
            }
            if (segs.isEmpty()) segs.add(longArrayOf(0L, durMs))
            pendingSegs = null
            history.clear()
            redoStack.clear()
            jsonToSnaps(pendingHist, history)
            jsonToSnaps(pendingRedo, redoStack)
            pendingHist = null
            pendingRedo = null
            refreshUndo()
            selSeg = -1
            trim.durationMs = durMs
            val startP = pendingPos.coerceIn(0L, durMs)
            pendingPos = 0L
            trim.setPos(startP)
            syncSegs()
            forceFrame(startP.toInt())
            showPos(startP)
            saveProject()
        }
        vv.setOnCompletionListener {
            if (clipSwitching) return@setOnCompletionListener
            if (curClip < clips.lastIndex) {
                // klip habis: lanjut ke klip berikutnya kalau sedang memutar
                if (uiPlaying) {
                    switchClip(curClip + 1, 0L, true)
                    ui.removeCallbacks(ticker)
                    ui.post(ticker)
                }
                return@setOnCompletionListener
            }
            setPlayIcon(false)
            ui.removeCallbacks(ticker)
        }
        vv.setOnErrorListener { _, _, _ ->
            clipSwitching = false
            Toast.makeText(this, "Video tidak bisa diputar di pratinjau", Toast.LENGTH_SHORT).show()
            true
        }
        vv.setVideoURI(clips[curClip].uri)
        trim.setSource(this, clips.map { it.uri })
        trim.setClipStarts(clipStarts())
    }


    // ---------- Volume dan Filter (menu klip) ----------

    private fun applyOrigVolume() {
        val f = if (muteOrig) 0f else minOf(1f, origVol / 100f)
        try {
            player?.setVolume(f, f)
        } catch (e: Exception) {
        }
    }

    private fun showVolume() {
        if (videoUri == null) return
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(4))
        }
        val lab = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
        }
        fun txt(v: Int) {
            lab.text = if (v == 0) "Bisu" else "Volume suara asli: $v%"
        }
        val start = if (muteOrig) 0 else origVol
        txt(start)
        val sb = SeekBar(this).apply {
            max = 200
            progress = start
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    txt(p)
                    val f = minOf(1f, p / 100f)
                    try { player?.setVolume(f, f) } catch (e: Exception) { }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(lab, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(sb, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, dp(12), 0, dp(8))
        })
        box.addView(
            TextView(this).apply {
                text = "Berlaku untuk seluruh video. Di pratinjau maksimal 100%, hasil ekspor bisa sampai 200%."
                textSize = 12f
                setTextColor(Color.GRAY)
                gravity = Gravity.CENTER
            },
            lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Volume")
            .setView(box)
            .setPositiveButton("Terapkan") { _, _ ->
                val v = sb.progress
                muteOrig = v == 0
                if (v > 0) origVol = v
                applyOrigVolume()
                refreshTints()
                saveProject()
            }
            .setNegativeButton("Batal") { _, _ -> applyOrigVolume() }
            .setOnCancelListener { applyOrigVolume() }
            .show()
    }

    private fun grabFrame(u: Uri, ms: Long, maxW: Int): Bitmap? = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(this, u)
        val b = r.getFrameAtTime(ms * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        r.release()
        if (b == null) null else {
            val w = minOf(maxW, b.width)
            val h = maxOf(1, b.height * w / maxOf(b.width, 1))
            Bitmap.createScaledBitmap(b, w, h, true)
        }
    } catch (e: Exception) {
        null
    }

    private fun showFilter() {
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

    private var uiPlaying = false

    /** Paksa gambar pertama tampil (di sebagian HP, seek saat berhenti tidak menggambar apa-apa -> layar hitam). */
    private fun forceFrame(vms: Int) {
        val ci = clipAt(vms.toLong())
        if (ci != curClip) {
            switchClip(ci, vms - clipStart(ci), false)
            return
        }
        val ms = (vms - clipStart(curClip).toInt()).coerceAtLeast(0)
        val mp = player ?: return
        try { mp.setVolume(0f, 0f) } catch (_: Exception) { }
        vv.seekTo(maxOf(ms, 100))
        vv.start()
        vv.postDelayed({
            if (!uiPlaying) {
                try { vv.pause() } catch (_: Exception) { }
                vv.seekTo(maxOf(ms, 100))
            }
            applyOrigVolume()
            applyZoom()
        }, 220L)
    }

    private fun setPlayIcon(playing: Boolean) {
        uiPlaying = playing
        icPlay.type = if (playing) Ikon.PAUSE else Ikon.PLAY
        if (::layer.isInitialized && ::trim.isInitialized) layer.setTime(trim.positionMs, playing)
        if (!playing) {
            audioPreview.pause()
            // video habis saat merekam: rekaman ikut berhenti
            if (recFollows) {
                recFollows = false
                ui.post { recorder?.finish() }
            }
        }
    }

    private fun seekTo(vms: Long) {
        val ci = clipAt(vms)
        if (ci != curClip) {
            switchClip(ci, vms - clipStart(ci), uiPlaying || vv.isPlaying)
            return
        }
        val ms = (vms - clipStart(curClip)).coerceAtLeast(0L)
        val mp = player
        if (mp != null && Build.VERSION.SDK_INT >= 26) {
            try {
                mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST)
                return
            } catch (e: Exception) {
            }
        }
        vv.seekTo(ms.toInt())
    }

    private fun showPos(p: Long) {
        trim.setPos(p)
        timeText.text = "${fmt(p)} / ${fmt(durMs)}"
        layer.totalMs = durMs
        layer.setTime(p, uiPlaying)
        applyTrPreview(p)
        syncAudio()
    }

    private fun togglePlay() {
        if (videoUri == null || segs.isEmpty()) {
            if (videoUri == null) hintAddVideo()
            return
        }
        if (vv.isPlaying) {
            vv.pause()
            setPlayIcon(false)
            return
        }
        val p = trim.positionMs
        if (p >= segs.last()[1] - 200L) {
            seekTo(segs.first()[0])
        } else if (segIndexAt(p) < 0) {
            val ns = nextStartAfter(p)
            seekTo(if (ns >= 0) ns else segs.first()[0])
        }
        vv.start()
        setPlayIcon(true)
        ui.post(ticker)
    }

    private fun updateInfo() {
        refreshTracks()
        if (videoUri == null) return
        val total = totalKept()
        val seg = (etDur.text.toString().toLongOrNull() ?: 150L).coerceAtLeast(10L) * 1000
        val parts = if (total <= 0L) 0L else (total + seg - 1) / seg
        val o = layer.sel
        val a = selAudio
        infoText.text = if (a != null) {
            if (a.perPart) "Audio terdengar di tiap bagian"
            else "Audio mulai ${fmt(a.startMs)} sampai ${if (a.endMs > 0L) fmt(a.endMs) else "habis"}"
        } else if (o != null && o.kind != 1) {
            "Lapisan tampil ${fmt(o.startMs)} sampai ${if (o.endMs > 0L) fmt(o.endMs) else "akhir video"}"
        } else {
            "Dipakai ${fmt(total)} • sekitar $parts bagian"
        }
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    // ---------- Status ekspor ----------

    override fun onResume() {
        super.onResume()
        ui.removeCallbacks(autoSave)
        ui.postDelayed(autoSave, 2500L)
        ProcessService.onStatus = { t, p, m, fin -> show(t, p, m, fin) }
        if (ProcessService.lastText.isNotEmpty()) {
            show(
                ProcessService.lastText, ProcessService.lastP,
                ProcessService.lastM, !ProcessService.running
            )
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        projectId?.let { out.putString("projectId", it) }
    }

    override fun onPause() {
        recorder?.let { if (it.recording) it.finish() }
        audioPreview.pause()
        ui.removeCallbacks(autoSave)
        ProcessService.onStatus = null
        if (::vv.isInitialized && vv.isPlaying) {
            vv.pause()
            setPlayIcon(false)
        }
        if (::layer.isInitialized) layer.pauseVideos()
        saveProject()
        super.onPause()
    }

    override fun onDestroy() {
        loadDlg?.dismiss()
        loadDlg = null
        audioPreview.release()
        exportPanel?.dialog?.dismiss()
        ui.removeCallbacks(ticker)
        if (::trim.isInitialized) trim.release()
        super.onDestroy()
    }

    private fun show(t: String, p: Int, m: Int, fin: Boolean) {
        exporting = !fin
        if (::lockOverlay.isInitialized) lockOverlay.visibility = if (fin) View.GONE else View.VISIBLE
        status.text = t
        status.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE
        bar.visibility = if (fin) View.GONE else View.VISIBLE
        bar.max = maxOf(m, 1)
        bar.progress = p
        btnGo.text = if (fin) "Ekspor" else "Batal"
        btnGo.background = shape(if (fin) "#00C2FF" else "#FF5A5F", 8)
    }

    // ---------- Menu loading saat menyimpan ----------

    private var loadDlg: AlertDialog? = null
    private var loadTitle: TextView? = null
    private var loadPct: TextView? = null
    private var loadBar: ProgressBar? = null
    private var loadMsg: TextView? = null
    private var loadHidden = false

    private fun cancelExport() {
        startService(
            Intent(this, ProcessService::class.java).setAction(ProcessService.ACTION_STOP)
        )
    }

    private fun buildLoading() {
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

    private fun updateLoading(t: String, p: Int, m: Int, fin: Boolean) {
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
    private fun begin() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val sp = getSharedPreferences("citcut_misc", MODE_PRIVATE)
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

    private fun beginExport() {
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

    private fun startJob() {
        val v = videoUri ?: return
        pauseIfPlaying()
        saveProject()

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
        }

        // tanda tangan pengaturan: kalau berubah, hasil yang sudah tersimpan tidak boleh dipakai lagi
        val sb = StringBuilder()
        sb.append(layersJson).append(audiosJson).append(muteOrig).append(origVol)
            .append(tplPath ?: "").append(flLook).append(flBright).append(flContrast).append(flSat)
            .append(autocutOn).append(etDur.text).append(etPrefix.text).append(etStart.text)
            .append(quality).append(ratioW).append(ratioH).append(fillMode)
            .append(layer.vScale).append(layer.vTx).append(layer.vTy)
            .append(segStarts.joinToString(",")).append(segEnds.joinToString(","))
            .append(outName).append(clips.joinToString(",") { it.uri.toString() + it.dur })
            .append(trans.joinToString(",")).append(trMs)
        val sig = sb.toString().hashCode().toString()
        i.putExtra("sig", sig)

        val pid = projectId
        val done = if (pid != null) {
            val sp = getSharedPreferences("citcut_resume", MODE_PRIVATE)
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

    private fun launchJob(i: Intent) {
        show("Menyiapkan...", 0, 0, false)
        startForegroundService(i)
        // halaman loading penyimpanan (cincin progres, persen, Batal, Lihat Hasil)
        startActivity(Intent(this, SavingActivity::class.java))
    }
}

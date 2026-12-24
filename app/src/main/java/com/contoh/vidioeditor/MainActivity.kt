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
    /** Pintu bantu untuk file fitur lain (di luar class tidak bisa pakai ::x.isInitialized langsung). */
    internal val self: MainActivity get() = this
    internal val autocutToolReady: Boolean get() = ::autocutTool.isInitialized
    internal val etDurReady: Boolean get() = ::etDur.isInitialized
    internal val etPrefixReady: Boolean get() = ::etPrefix.isInitialized
    internal val etStartReady: Boolean get() = ::etStart.isInitialized
    internal val lockOverlayReady: Boolean get() = ::lockOverlay.isInitialized
    internal val ovBtnReady: Boolean get() = ::ovBtn.isInitialized
    internal val redoBtnReady: Boolean get() = ::redoBtn.isInitialized
    internal val swAutocutReady: Boolean get() = ::swAutocut.isInitialized
    internal val tplBoxReady: Boolean get() = ::tplBox.isInitialized
    internal val undoBtnReady: Boolean get() = ::undoBtn.isInitialized
    internal val layerReady: Boolean get() = ::layer.isInitialized
    internal val trimReady: Boolean get() = ::trim.isInitialized
    internal val pvReady: Boolean get() = ::pv.isInitialized
    /** Data bersama editor. Variabel di bawah ini hanya "pintu" ke sini, nama lamanya tetap bisa dipakai. */
    internal val st = EditorState()

    internal val cyan = Color.parseColor("#00C2FF")
    /** Lama tampil awal teks dan gambar baru. */
    internal val NEW_LAYER_MS = 5000L

    internal var videoUri: Uri? by st::videoUri
    internal var durMs: Long by st::durMs
    internal val ui = Handler(Looper.getMainLooper())

    // lapisan audio dan pengaturan suara
    internal val audios: MutableList<AudioItem> get() = st.audios
    internal var muteOrig: Boolean by st::muteOrig
    internal var segsReady: Boolean by st::segsReady
    internal var curSpeedPct: Long by st::curSpeedPct
    internal var lastSavedKey: String by st::lastSavedKey
    internal var pendingHist: JSONArray? by st::pendingHist
    internal var pendingRedo: JSONArray? by st::pendingRedo
    internal lateinit var lockOverlay: FrameLayout
    internal var autocutOn: Boolean by st::autocutOn
    internal var partStash: OverlayItem? by st::partStash
    internal lateinit var undoBtn: View
    internal lateinit var redoBtn: View
    internal lateinit var swAutocut: SwitchCompat
    internal lateinit var autocutTool: Pair<LinearLayout, Ikon>
    internal lateinit var ovBtn: FrameLayout
    internal lateinit var ovBadge: TextView
    internal var tplBmp: Bitmap? by st::tplBmp
    internal var tplPath: String? by st::tplPath
    internal var tplName: String by st::tplName
    internal var tplL: Float by st::tplL
    internal var tplT: Float by st::tplT
    internal var tplR: Float by st::tplR
    internal var tplB: Float by st::tplB
    internal lateinit var vFrame: FrameLayout
    internal lateinit var tplView: ImageView
    internal lateinit var tplBox: LinearLayout
    internal var settingsDialog: AlertDialog? = null
    internal var origVol: Int by st::origVol
    internal var flLook: Int by st::flLook
    internal var flBright: Int by st::flBright
    internal var flContrast: Int by st::flContrast
    internal var flSat: Int by st::flSat

    internal var quality: Int by st::quality
    internal var ratioW: Int by st::ratioW
    internal var ratioH: Int by st::ratioH
    internal var exporting: Boolean by st::exporting
    internal var zoomMode: Boolean by st::zoomMode
    internal var fillMode: Boolean by st::fillMode

    internal val clips: ArrayList<EditClip> get() = st.clips
    internal var curClip: Int by st::curClip
    internal var clipSwitching: Boolean by st::clipSwitching
    internal var switchTarget: Long by st::switchTarget

    /** Ukuran video belum ditentukan: mengikuti video yang dipilih. */
    internal var ratioAuto: Boolean by st::ratioAuto
    internal lateinit var fillChip: TextView
    internal lateinit var barChip: TextView
    internal var videoAspect: Float by st::videoAspect

    // proyek yang sedang dibuka
    internal var projectId: String? by st::projectId
    internal var videoName: String by st::videoName
    internal var pendingSegs: JSONArray? by st::pendingSegs
    internal var pendingPos: Long by st::pendingPos

    // bagian video yang dipakai (hasil gunting, hapus, dan tarik ujung)
    internal val segs: MutableList<LongArray> get() = st.segs
    internal var selSeg: Int by st::selSeg
    internal val history: ArrayList<List<LongArray>> get() = st.history
    internal val redoStack: ArrayList<List<LongArray>> get() = st.redoStack

    internal var pendingReplace: OverlayItem? by st::pendingReplace

    internal lateinit var pv: GpuPreview
    internal lateinit var layer: OverlayLayer
    internal lateinit var previewFrame: FrameLayout
    internal lateinit var previewBox: FrameLayout
    internal lateinit var emptyText: TextView
    internal lateinit var trim: TrimBar
    internal lateinit var timeText: TextView
    internal lateinit var infoText: TextView
    internal lateinit var icPlay: Ikon
    internal lateinit var icZoom: Ikon
    internal lateinit var icFilter: Ikon
    internal lateinit var icVolume: Ikon
    internal lateinit var bottomMain: LinearLayout
    internal lateinit var bottomClip: LinearLayout
    internal lateinit var bottomCrop: LinearLayout
    internal lateinit var bottomLayer: LinearLayout
    internal lateinit var bottomAnim: LinearLayout
    internal lateinit var bottomText: LinearLayout
    internal lateinit var bottomTrans: LinearLayout
    internal lateinit var trVeil: View
    internal lateinit var nameText: TextView
    internal lateinit var bottomAudio: LinearLayout
    internal lateinit var bottomRec: LinearLayout
    internal lateinit var perPartTool: Pair<LinearLayout, Ikon>
    internal lateinit var loopTool: Pair<LinearLayout, Ikon>
    internal var selAudio: AudioItem? by st::selAudio
    internal var pendingReplaceAudio: AudioItem? by st::pendingReplaceAudio
    internal var pendingRerecord: AudioItem? by st::pendingRerecord
    internal var recorder: VoiceRecorder? = null
    internal var recFollows: Boolean by st::recFollows
    /** Nama file hasil pilihan sendiri. Kosong = ikut nama bawaan. */
    internal var outName: String by st::outName
    internal var exportPanel: LayerSheets.ExportPanel? = null
    internal val mediaTools = ArrayList<View>()
    internal val timedTools = ArrayList<View>()
    internal lateinit var videoVolTool: View
    /** Isi tiap jalur di garis waktu: lapisan paling depan di atas, lalu musik dan rekaman. */
    internal var trackRefs: List<Any> by st::trackRefs
    internal lateinit var cropFrame: CropFrameView
    internal var cropOpen: Boolean by st::cropOpen
    internal val cropChips = ArrayList<Pair<LinearLayout, IntArray>>()
    internal var cropOldW: Int by st::cropOldW
    internal var cropOldH: Int by st::cropOldH
    internal var cropOldFill: Boolean by st::cropOldFill
    internal var cropOldS: Float by st::cropOldS
    internal var cropOldX: Float by st::cropOldX
    internal var cropOldY: Float by st::cropOldY
    internal lateinit var status: TextView
    internal lateinit var bar: ProgressBar
    internal lateinit var btnGo: Button
    internal lateinit var qualityChip: TextView
    internal lateinit var ratioChip: TextView
    internal lateinit var settings: ScrollView

    internal lateinit var etDur: EditText
    internal lateinit var etPrefix: EditText
    internal lateinit var etStart: EditText

    // ---------- Pemilih file ----------

    internal var galleryAfterPerm: ((Boolean) -> Unit)? = null
    internal val askMediaPerm = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val cb = galleryAfterPerm
        galleryAfterPerm = null
        cb?.invoke(r.values.any { it })
    }

    // boleh memilih beberapa video sekaligus: yang pertama jadi klip utama, sisanya ditambahkan berurutan
    internal val pickVideo = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { list ->
        if (!list.isNullOrEmpty()) {
            keep(list[0])
            loadVideo(list[0], true)
            for (k in 1 until list.size) {
                keep(list[k])
                appendVideo(list[k])
            }
        }
    }

    internal val pickAppend = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { list ->
        if (!list.isNullOrEmpty()) {
            for (u in list) {
                keep(u)
                appendVideo(u)
            }
        }
    }

    internal val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) onImageUri(u)
    }

    internal fun onImageUri(u: Uri) {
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

    internal val pickOverlayVideo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) onOverlayVideoUri(u)
    }

    internal fun onOverlayVideoUri(u: Uri) {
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

    internal val pickTemplate = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            keep(u)
            installTemplate(u)
        }
    }

    internal val pickMusic = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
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

    internal val pickExportFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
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

    internal val pickFontDir = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) {
            try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            FontStore.saveTree(this, u)
            Toast.makeText(this, "Folder font dipilih. Buka lagi menu Jenis teks.", Toast.LENGTH_LONG).show()
        }
    }

    internal val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        startJob()
    }

    internal val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) openRecorder(pendingRerecord)
        else Toast.makeText(this, "Izin mikrofon dibutuhkan untuk merekam suara", Toast.LENGTH_LONG).show()
    }

    // ---------- Animasi lapisan dan transisi klip ----------

    internal var animOpen: Boolean by st::animOpen
    internal var textOpen: Boolean by st::textOpen
    internal var kbDialog: android.app.Dialog? = null
    internal var trOpen: Boolean by st::trOpen
    internal var trJoin: Int by st::trJoin
    internal var trMs: Long by st::trMs
    internal val trans: ArrayList<String> get() = st.trans
    internal var trActive: Boolean by st::trActive
    internal var popup: PopupWindow? = null
    internal var popupKey: String by st::popupKey
    internal var previewTok: Int by st::previewTok

    // ---------- Menu teks ----------

    internal var textKeyTool: View? = null

    // ---------- Olah suara rekaman ----------

    internal lateinit var recNoiseTool: Ikon
    internal lateinit var recVoiceTool: Ikon
    internal lateinit var recFxTool: Ikon
    internal var fxBusy: Boolean by st::fxBusy

    // ---------- Pemutaran pratinjau ----------

    internal val ticker = object : Runnable {
        override fun run() {
            val p = vpos()
            if (pv.ended && uiPlaying) {
                // sampai ujung bagian yang dipakai
                val endP = if (segs.isEmpty()) durMs else segs.last()[1]
                pv.reqSrc = endP
                setPlayIcon(false)
                showPos(endP)
                return
            }
            curClip = clipAt(p)
            showPos(p)
            if (uiPlaying) ui.postDelayed(this, 50)
        }
    }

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
            textSize = 11f
            setTypeface(Typeface.create("sans-serif", Typeface.NORMAL))
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = shape("#2B2B2E", 6)
            setOnClickListener { showQualityMenu(this) }
        }
        btnGo = Button(this).apply {
            text = "Ekspor"
            isAllCaps = false
            setTextColor(Color.BLACK)
            textSize = 12f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            background = shape("#00C2FF", 8)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener {
                if (exporting) {
                    startService(
                        Intent(self, ProcessService::class.java)
                            .setAction(ProcessService.ACTION_STOP)
                    )
                } else {
                    openExportSheet()
                }
            }
        }
        nameText = TextView(this).apply {
            text = "citcut"
            textSize = 13f
            setTypeface(Typeface.create("sans-serif", Typeface.NORMAL))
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
            addView(btnGo, lp(WRAP, dp(30)))
        }
        root.addView(top, lp(MATCH, WRAP))

        // ---- Pratinjau ----
        val frame = FrameLayout(this)
        previewFrame = frame
        val box = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewBox = box
        pv = GpuPreview(this)
        vFrame = FrameLayout(this)
        vFrame.addView(pv.view, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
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
        icPlay = icon(Ikon.PLAY, "Putar") { togglePlay() }.also { it.glyphDp = 18f }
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
            if (idx in segs.indices) segs[idx] = longArrayOf(s0, e0, AudioPlan.speedPct(segs[idx]), AudioPlan.trCode(segs[idx]))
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
            background = CU.box(self, "#00C2FF", 8)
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
            addView(tool(Ikon.SPEED, "Kecepatan") { showSpeed(bottomClip) }.first, lp(0, WRAP, 1f))
            addView(tool(Ikon.E_LEFT, "Urutan") { showClipOrder() }.first, lp(0, WRAP, 1f))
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
                addView(RatioIcon(self, r[0], r[1]), LinearLayout.LayoutParams(dp(40), dp(34)))
                addView(
                    TextView(self).apply {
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
            textSize = 14f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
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

    /** Kolom isian dengan bingkai kotak (abu-abu, biru saat sedang diketik) di atas latar hitam. */
    internal fun EditText.boxedField() {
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

    // ---------- Simpan otomatis, riwayat tersimpan, dan kunci saat ekspor ----------

    internal val autoSave = object : Runnable {
        override fun run() {
            autoSaveNow()
            ui.postDelayed(this, 2500L)
        }
    }

    // ---------- Autocut hidup/mati, undo/redo, overlay ----------

    internal val acListener = android.widget.CompoundButton.OnCheckedChangeListener { _, on ->
        if (on != autocutOn) setAutocut(on)
    }

    internal var uiPlaying: Boolean by st::uiPlaying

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
        ui.removeCallbacks(autoSave)
        ProcessService.onStatus = null
        if (pvReady && pv.playing) {
            pv.pause()
            setPlayIcon(false)
        }
        if (layerReady) layer.pauseVideos()
        saveProject()
        super.onPause()
    }

    override fun onDestroy() {
        loadDlg?.dismiss()
        loadDlg = null
        if (pvReady) pv.release()
        exportPanel?.dialog?.dismiss()
        ui.removeCallbacks(ticker)
        if (trimReady) trim.release()
        super.onDestroy()
    }

    // ---------- Menu loading saat menyimpan ----------

    internal var loadDlg: AlertDialog? = null
    internal var loadTitle: TextView? = null
    internal var loadPct: TextView? = null
    internal var loadBar: ProgressBar? = null
    internal var loadMsg: TextView? = null
    internal var loadHidden: Boolean by st::loadHidden

}

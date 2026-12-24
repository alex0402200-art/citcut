package com.contoh.vidioeditor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.SingleColorLut
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMuxer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream

@OptIn(UnstableApi::class)
class ProcessService : Service() {

    companion object {
        const val ACTION_STOP = "com.contoh.vidioeditor.STOP"
        var running = false
        var lastText = ""
        var lastP = 0
        var lastM = 0
        var lastOk = false
        var onStatus: ((String, Int, Int, Boolean) -> Unit)? = null
        /** Salinan perintah ekspor terakhir, dipakai tombol Lanjutkan di halaman Menyimpan Video. */
        var lastStart: Intent? = null
        private const val CH_RUN = "proses"
        private const val CH_DONE = "selesai"
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var nm: NotificationManager
    private var wake: PowerManager.WakeLock? = null
    private var transformer: Transformer? = null
    private var currentOut: File? = null
    private val tempFiles = mutableListOf<File>()

    /** Pembuat resep Composition yang sama dengan pratinjau GPU. */
    private val core = RenderCore(this).also {
        it.tempFiles = tempFiles
        it.isCancelled = { cancelled }
    }
    private var video: Uri?
        get() = core.video
        set(v) { core.video = v }
    private var vclips: List<Triple<Uri, Long, Long>>
        get() = core.vclips
        set(v) { core.vclips = v }
    private var trans: List<String>
        get() = core.trans
        set(v) { core.trans = v }
    private var trMs: Long
        get() = core.trMs
        set(v) { core.trMs = v }
    private var parts: List<List<LongArray>>
        get() = core.parts
        set(v) { core.parts = v }
    private var layers: List<Lay>
        get() = core.layers
        set(v) { core.layers = v }
    private var auds: List<Aud>
        get() = core.auds
        set(v) { core.auds = v }
    private var outW: Int
        get() = core.outW
        set(v) { core.outW = v }
    private var outH: Int
        get() = core.outH
        set(v) { core.outH = v }
    private var muteOrig: Boolean
        get() = core.muteOrig
        set(v) { core.muteOrig = v }
    private var fill: Boolean
        get() = core.fill
        set(v) { core.fill = v }
    private var zoomS: Float
        get() = core.zoomS
        set(v) { core.zoomS = v }
    private var zoomX: Float
        get() = core.zoomX
        set(v) { core.zoomX = v }
    private var zoomY: Float
        get() = core.zoomY
        set(v) { core.zoomY = v }
    private var dropTo30: Boolean
        get() = core.dropTo30
        set(v) { core.dropTo30 = v }
    private var tplPath: String
        get() = core.tplPath
        set(v) { core.tplPath = v }
    private var tplBmp: Bitmap?
        get() = core.tplBmp
        set(v) { core.tplBmp = v }
    private var tplL: Float
        get() = core.tplL
        set(v) { core.tplL = v }
    private var tplT: Float
        get() = core.tplT
        set(v) { core.tplT = v }
    private var tplR: Float
        get() = core.tplR
        set(v) { core.tplR = v }
    private var tplB: Float
        get() = core.tplB
        set(v) { core.tplB = v }
    private var vAsp: Float
        get() = core.vAsp
        set(v) { core.vAsp = v }
    private var origVol: Float
        get() = core.origVol
        set(v) { core.origVol = v }
    private var look: Int
        get() = core.look
        set(v) { core.look = v }
    private var bright: Int
        get() = core.bright
        set(v) { core.bright = v }
    private var contrast: Int
        get() = core.contrast
        set(v) { core.contrast = v }
    private var sat: Int
        get() = core.sat
        set(v) { core.sat = v }
    private var prefix: String
        get() = core.prefix
        set(v) { core.prefix = v }

    /** Klip video utama: alamat, awal di sumbu gabungan, dan panjangnya. */
    /** Transisi di tiap sambungan klip (id dari [TransFx]) dan lamanya. */

    /** Setiap potongan hasil terdiri dari satu atau lebih klip [awal, akhir] dari video asli. */
    private var idx = 0
    private var saved = 0
    private var pending = 0
    private var renderDone = false
    private var finished = false
    private var cancelled = false
    private var errorMsg: String? = null
    private var retry = 0
    private var skip: Set<Int> = emptySet()
    private var sig = ""

    private var startNo = 1
    private var outName = ""
    private var numbered = true
    @Volatile
    private var folderFailed = false
    private var bitrate = 3_500_000
    private var projectId: String? = null
    private var curPct = 0
    private var lastNotifPct = -1

    /** Membaca persen proses episode yang sedang dirender, supaya loading terasa hidup. */
    private val poll = object : Runnable {
        override fun run() {
            if (!running || finished) return
            val t = transformer
            if (t != null && idx < parts.size) {
                val ph = ProgressHolder()
                if (t.getProgress(ph) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    val pct = ph.progress.coerceIn(0, 100)
                    if (pct != curPct) {
                        curPct = pct
                        update()
                    }
                }
            }
            h.postDelayed(this, 400L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_RUN, "Proses video", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_DONE, "Selesai", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == ACTION_STOP) {
            if (running) cancelAll() else stopSelf()
            return START_NOT_STICKY
        }

        lastStart = i?.let { Intent(it) }
        startForeground(
            1, runNotif("Menyiapkan...", 0, 0),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )

        val v = i?.data
        if (v == null) {
            finishJob("Video tidak terbaca")
            return START_NOT_STICKY
        }
        val freeMb = cacheDir.usableSpace / (1024L * 1024L)
        if (freeMb < 300L) {
            finished = false
            finishJob("Ruang penyimpanan HP hampir penuh (sisa $freeMb MB). Kosongkan dulu, lalu coba lagi.")
            return START_NOT_STICKY
        }
        running = true
        finished = false
        cancelled = false
        errorMsg = null
        renderDone = false
        idx = 0
        saved = 0
        pending = 0
        tempFiles.clear()
        curPct = 0
        lastNotifPct = -1
        retry = 0
        video = v
        projectId = i.getStringExtra("projectId")
        skip = i.getIntArrayExtra("skip")?.toSet() ?: emptySet()
        sig = i.getStringExtra("sig") ?: ""
        projectId?.let { pid ->
            val sp = getSharedPreferences("citcut_resume", MODE_PRIVATE)
            if (skip.isEmpty()) {
                // mulai baru: catat tanda tangan dan kosongkan daftar episode yang sudah jadi
                sp.edit().remove("done_$pid").putString("sig_$pid", sig).apply()
            }
        }
        projectId?.let { ProjectStore.markDone(this, it, false) }

        val seg = (i.getLongExtra("dur", 150L)).coerceAtLeast(10L) * 1000
        val segS = i.getLongArrayExtra("segS")
        val segE = i.getLongArrayExtra("segE")
        val segP = i.getLongArrayExtra("segP")
        val segT = i.getLongArrayExtra("segT")
        startNo = i.getIntExtra("start", 1)
        prefix = i.getStringExtra("prefix") ?: "Episode"
        outName = i.getStringExtra("outName") ?: ""
        numbered = i.getBooleanExtra("numbered", true)
        folderFailed = false
        val q = i.getIntExtra("q", 1)
        // kualitas = sisi pendek kanvas, mengikuti rasio yang dipilih
        val shortSide = when (q) {
            0 -> 540
            2 -> 1080
            else -> 720
        }
        val rw = i.getIntExtra("rw", 9).coerceAtLeast(1)
        val rh = i.getIntExtra("rh", 16).coerceAtLeast(1)
        if (rw <= rh) {
            outW = shortSide
            outH = (shortSide.toLong() * rh / rw).toInt()
        } else {
            outH = shortSide
            outW = (shortSide.toLong() * rw / rh).toInt()
        }
        outW = outW / 2 * 2
        outH = outH / 2 * 2
        bitrate = when (q) {
            0 -> 2_500_000
            2 -> 6_000_000
            else -> 3_500_000
        }


        try {
            core.configure(i)
        } catch (e: Exception) {
            finishJob("Data lapisan tidak terbaca: ${e.message}")
            return START_NOT_STICKY
        }

        wake = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "citcut:proses")
            .apply { acquire(6 * 60 * 60 * 1000L) }

        // persiapan (membaca gambar dan mengambil bingkai video tempelan) di latar belakang
        Thread {
            try {
                val builtParts = core.prepare(v, seg, segS, segE, segP, segT)

                h.post {
                    if (finished || cancelled) return@post
                    parts = builtParts
                    h.removeCallbacks(poll)
                    h.post(poll)
                    next()
                }
            } catch (e: Exception) {
                h.post { finishJob("Gagal menyiapkan: ${e.message}") }
            }
        }.start()

        return START_NOT_STICKY
    }


    private fun audioSequence(a: Aud, partStart: Long, partMs: Long) = core.audioSequence(a, partStart, partMs)

    /** Catat episode yang sudah tersimpan supaya bisa dilanjutkan kalau proses terhenti. */
    private fun markSaved(no: Int) {
        val pid = projectId ?: return
        val sp = getSharedPreferences("citcut_resume", MODE_PRIVATE)
        val set = (sp.getStringSet("done_$pid", emptySet()) ?: emptySet()).toMutableSet()
        set.add(no.toString())
        sp.edit().putStringSet("done_$pid", set).putString("sig_$pid", sig).apply()
    }

    private fun chain(e: Throwable): String {
        val sb = StringBuilder()
        var c: Throwable? = e.cause
        var n = 0
        while (c != null && n < 4) {
            if (sb.isNotEmpty()) sb.append(" <- ")
            sb.append(c.javaClass.simpleName).append(": ").append(c.message)
            c = c.cause
            n++
        }
        return sb.toString()
    }

    private fun next() {
        // lewati episode yang sudah tersimpan pada percobaan sebelumnya
        while (idx < parts.size && (startNo + idx) in skip) {
            idx++
            saved++
        }
        if (idx >= parts.size) {
            renderDone = true
            checkDone()
            return
        }
        val clips = parts[idx]
        val no = startNo + idx
        curPct = 0
        update()

        core.safeMode = retry >= 2
        val items = core.buildPart(clips, no)
        val partMs = clips.sumOf { AudioPlan.outLen(it) }

        val partStart = parts.take(idx).sumOf { p -> p.sumOf { AudioPlan.outLen(it) } }
        val sounds = auds.mapNotNull { audioSequence(it, partStart, partMs) }
        val comp: Composition? = if (sounds.isNotEmpty() || items.size > 1) {
            val seqs = mutableListOf(EditedMediaItemSequence(items, false))
            seqs.addAll(sounds)
            Composition.Builder(seqs).apply { if (core.hasStill) experimentalSetForceAudioTrack(true) }.build()
        } else null

        val out = File(cacheDir, "tmp_$no.mp4")
        if (out.exists()) out.delete()
        currentOut = out

        val enc = DefaultEncoderFactory.Builder(this)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder().setBitrate(bitrate).build()
            ).build()

        val tb = Transformer.Builder(this)
            .setEncoderFactory(enc)
            // HP lambat / hemat daya bisa lama tidak menghasilkan data; jangan dianggap macet sebelum 4 menit
            .setMaxDelayBetweenMuxerSamplesMs(240_000L)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(c: Composition, r: ExportResult) {
                    retry = 0
                    pending++
                    Thread {
                        var err: String? = null
                        val ok = try {
                            saveToGallery(out, no)
                            true
                        } catch (e: Throwable) {
                            err = "${e.javaClass.simpleName}: ${e.message}"
                            false
                        }
                        out.delete()
                        val why = err
                        h.post {
                            pending--
                            if (ok) {
                                saved++
                                markSaved(no)
                                update()
                                checkDone()
                            } else {
                                // jangan lanjut memproses sisa episode kalau menyimpan saja sudah gagal
                                if (errorMsg == null) errorMsg = "Gagal menyimpan Episode $no ($why)"
                                abortRender()
                            }
                        }
                    }.start()
                    idx++
                    next()
                }

                override fun onError(c: Composition, r: ExportResult, e: ExportException) {
                    // gangguan sesaat (misal codec direbut saat pindah ke Home): coba lagi episode yang sama
                    if (!cancelled && !finished && retry < 3) {
                        retry++
                        currentOut?.delete()
                        h.postDelayed({ if (!cancelled && !finished) next() }, 3000L)
                        return
                    }
                    val sisa = try { android.os.StatFs(cacheDir.absolutePath).availableBytes / 1048576L } catch (_: Throwable) { -1L }
                    errorMsg = "Gagal di episode $no: ${e.errorCodeName} - ${e.message} (potongan ${clips.size}, penyimpanan kosong ${sisa} MB, penyebab: ${chain(e)})"
                    renderDone = true
                    checkDone()
                }
            })
        // percobaan ulang memakai penulis MP4 bawaan Media3 (bukan MediaMuxer milik HP) kalau yang pertama gagal menulis
        if (retry >= 1) tb.setMuxerFactory(InAppMuxer.Factory.Builder().build())
        val t = tb.build()
        transformer = t
        if (comp != null) t.start(comp, out.absolutePath) else t.start(items[0], out.absolutePath)
    }

    private fun saveToGallery(f: File, no: Int) {
        val base = AudioPlan.cleanName(outName).ifEmpty { AudioPlan.cleanName(prefix) }.ifEmpty { "Video" }
        val name = if (numbered || parts.size > 1) base + "_" + "%02d".format(no) + ".mp4" else "$base.mp4"
        val tree = Prefs.treeUri(this)
        if (tree != null) {
            var doc: android.net.Uri? = null
            try {
                val parent = DocumentsContract.buildDocumentUriUsingTree(
                    tree, DocumentsContract.getTreeDocumentId(tree)
                )
                doc = DocumentsContract.createDocument(contentResolver, parent, "video/mp4", name)
                    ?: throw IllegalStateException("gagal membuat file di folder pilihan")
                contentResolver.openOutputStream(doc)!!.use { o ->
                    f.inputStream().use { it.copyTo(o, 1 shl 20) }
                }
                return
            } catch (e: Exception) {
                folderFailed = true
                // buang file kosong yang sempat terbentuk, lalu coba simpan ke folder bawaan
                doc?.let { try { DocumentsContract.deleteDocument(contentResolver, it) } catch (_: Exception) {} }
            }
        }
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/citcut")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)
            ?: throw IllegalStateException("galeri menolak membuat file")
        try {
            contentResolver.openOutputStream(uri)!!.use { o ->
                f.inputStream().use { it.copyTo(o, 1 shl 20) }
            }
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                cv.clear()
                cv.put(MediaStore.Video.Media.IS_PENDING, 0)
                contentResolver.update(uri, cv, null, null)
            }
        } catch (e: Exception) {
            try { contentResolver.delete(uri, null, null) } catch (_: Exception) {}
            throw e
        }
    }

    /** Hentikan sisa episode (dipakai saat menyimpan gagal supaya tidak memproses sia-sia). */
    private fun abortRender() {
        try { transformer?.cancel() } catch (_: Exception) {}
        h.removeCallbacks(poll)
        currentOut?.delete()
        idx = parts.size
        renderDone = true
        checkDone()
    }

    private fun cancelAll() {
        cancelled = true
        transformer?.cancel()
        currentOut?.delete()
        idx = parts.size
        renderDone = true
        checkDone()
    }

    private fun checkDone() {
        if (finished || !renderDone || pending > 0) return
        if (!cancelled && errorMsg == null) {
            projectId?.let {
                ProjectStore.markDone(this, it, true)
                getSharedPreferences("citcut_resume", MODE_PRIVATE).edit()
                    .remove("done_$it").remove("sig_$it").apply()
            }
        }
        val msg = when {
            cancelled -> "Dibatalkan, $saved potongan tersimpan"
            errorMsg != null -> errorMsg!!
            folderFailed -> "Selesai! Folder pilihan tidak bisa dipakai, $saved potongan disimpan di Movies/citcut"
            else -> "Selesai! $saved potongan tersimpan di ${Prefs.folderLabel(this)}"
        }
        finishJob(msg)
    }

    private fun finishJob(msg: String) {
        if (finished) return
        finished = true
        running = false
        for (f in tempFiles) f.delete()
        tempFiles.clear()
        closeDecoders()
        lastOk = !cancelled && errorMsg == null && msg.startsWith("Selesai")
        h.removeCallbacks(poll)
        post(msg, maxOf(parts.size, 1) * 100, maxOf(parts.size, 1) * 100, true)
        stopForeground(STOP_FOREGROUND_REMOVE)
        nm.notify(2, doneNotif(msg))
        wake?.let { if (it.isHeld) it.release() }
        stopSelf()
    }

    private fun update() {
        val t = if (idx < parts.size)
            "Memproses ${idx + 1} dari ${parts.size} • tersimpan $saved"
        else "Menyimpan... tersimpan $saved dari ${parts.size}"
        val total = maxOf(parts.size, 1) * 100
        val done = minOf(saved * 100 + (if (idx < parts.size) curPct else 0), total)
        if (done != lastNotifPct) {
            lastNotifPct = done
            nm.notify(1, runNotif(t, done, total))
        }
        post(t, done, total, false)
    }

    private fun post(t: String, p: Int, m: Int, fin: Boolean) {
        lastText = t
        lastP = p
        lastM = m
        onStatus?.invoke(t, p, m, fin)
    }

    private fun openAppIntent(): Intent =
        packageManager.getLaunchIntentForPackage(packageName) ?: Intent(this, HomeActivity::class.java)

    private fun runNotif(text: String, p: Int, max: Int): android.app.Notification {
        val open = PendingIntent.getActivity(this, 0, openAppIntent(), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ProcessService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CH_RUN)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("citcut sedang memproses")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max, p, max == 0)
            .setContentIntent(open)
            .addAction(0, "Batal", stop)
            .build()
    }

    private fun doneNotif(msg: String): android.app.Notification {
        val open = PendingIntent.getActivity(this, 0, openAppIntent(), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH_DONE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("citcut")
            .setContentText(msg)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
    }

    private fun closeDecoders() {
        for (lay in layers) lay.decoder?.close()
    }

    override fun onDestroy() {
        closeDecoders()
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}

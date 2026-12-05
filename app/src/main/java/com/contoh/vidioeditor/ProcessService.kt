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
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream

/** Satu lapisan visual untuk ekspor. k: 0 gambar, 1 teks part, 2 teks bebas, 3 video tempelan. */
private class Lay(
    val k: Int,
    val x: Float,
    val y: Float,
    val size: Float,
    val color: Int,
    val font: Int,
    val text: String,
    val rot: Float,
    val alpha: Float,
    val flip: Boolean,
    val startMs: Long,
    val endMs: Long,
    val style: Int,
    val align: Int,
    val offsetMs: Long,
    val animIn: Int = 0,
    val animOut: Int = 0,
    val animAll: Int = 0,
    val animMs: Long = 600L,
    val fontFile: String = ""
) {
    var bmp: Bitmap? = null
    var decoder: OverlayDecoder? = null
    val hasAnim: Boolean get() = animIn > 0 || animOut > 0 || animAll > 0
}

/** Data gerak satu lapisan untuk ekspor. [endAbs] = akhir tampil sebenarnya (angka mutlak). */
private class Motion(val lay: Lay, val endAbs: Long, val outW: Int, val outH: Int)

/** Satu lapisan audio untuk ekspor. k: 0 musik (diulang), 1 suara rekaman (sekali putar). */
private class Aud(
    val uri: Uri,
    val vol: Float,
    val durMs: Long,
    val offsetMs: Long,
    val loop: Boolean,
    val perPart: Boolean,
    val startOut: Long,
    val endOut: Long,
    val leadMs: Long
) {
    /** Diisi saat persiapan untuk audio yang perlu dipotong: salinan WAV dan file diamnya. */
    var wav: Uri? = null
    var quiet: Uri? = null
    var realDurMs = durMs

    /** Audio yang diputar dari awal tiap potongan bisa dipakai langsung. */
    val direct: Boolean get() = perPart && offsetMs <= 0L

    fun timing() = AudioPlan.Timing(realDurMs, offsetMs, loop, perPart, startOut, endOut, leadMs)
}

/**
 * Lapisan yang punya waktu tampil atau bergerak. [frame] menerima waktu di video asli.
 * Waktu dihitung dari bingkai pertama potongan, jadi sama dengan waktu di pratinjau.
 */
@OptIn(UnstableApi::class)
private class LayerOverlay(
    private val settings: OverlaySettings,
    private val clipStartMs: Long,
    private val startMs: Long,
    private val endMs: Long,
    private val motion: Motion? = null,
    private val frame: (Long) -> Bitmap?
) : BitmapOverlay() {
    private val blank = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private var baseUs = -1L
    private var lastW = 1
    private var lastH = 1

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        if (baseUs < 0L) baseUs = presentationTimeUs
        val ms = clipStartMs + (presentationTimeUs - baseUs) / 1000L
        if (ms < startMs || (endMs > 0L && ms >= endMs)) return blank
        val b = frame(ms) ?: return blank
        lastW = b.width
        lastH = b.height
        return b
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val m = motion ?: return settings
        val base = if (baseUs < 0L) presentationTimeUs else baseUs
        val ms = clipStartMs + (presentationTimeUs - base) / 1000L
        val l = m.lay
        val ps = LayerAnim.pose(l.animIn, l.animOut, l.animAll, l.animMs, l.startMs, m.endAbs, ms)
        val ax = l.x * 2f - 1f + ps.dx * lastW / m.outW * 2f
        val ay = 1f - l.y * 2f - ps.dy * lastH / m.outH * 2f
        return OverlaySettings.Builder()
            .setBackgroundFrameAnchor(ax, ay)
            .setOverlayFrameAnchor(0f, 0f)
            .setScale(ps.s, ps.s)
            .setRotationDegrees(-ps.rot)
            .setAlphaScale(ps.a.coerceIn(0f, 1f))
            .build()
    }
}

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
        private const val QUIET_MS = 10_000L
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var nm: NotificationManager
    private var wake: PowerManager.WakeLock? = null
    private var transformer: Transformer? = null
    private var currentOut: File? = null
    private val tempFiles = mutableListOf<File>()

    private var video: Uri? = null
    /** Klip video utama: alamat, awal di sumbu gabungan, dan panjangnya. */
    private var vclips: List<Triple<Uri, Long, Long>> = emptyList()
    /** Transisi di tiap sambungan klip (id dari [TransFx]) dan lamanya. */
    private var trans: List<String> = emptyList()
    private var trMs = 1000L

    /** Setiap potongan hasil terdiri dari satu atau lebih klip [awal, akhir] dari video asli. */
    private var parts = listOf<List<LongArray>>()
    private var layers = listOf<Lay>()
    private var auds = listOf<Aud>()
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
    private var prefix = "Episode"
    private var outName = ""
    private var numbered = true
    @Volatile
    private var folderFailed = false
    private var outW = 720
    private var outH = 1280
    private var bitrate = 3_500_000
    private var muteOrig = false
    private var fill = true
    private var projectId: String? = null
    private var zoomS = 1f
    private var zoomX = 0f
    private var zoomY = 0f
    private var dropTo30 = false
    private var tplPath = ""
    private var tplBmp: Bitmap? = null
    private var tplL = 0f
    private var tplT = 0f
    private var tplR = 1f
    private var tplB = 1f
    private var vAsp = 0f
    private var origVol = 1f
    private var look = 0
    private var bright = 0
    private var contrast = 0
    private var sat = 0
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
        run {
            val us = i.getStringArrayExtra("vuris")
            val ds = i.getLongArrayExtra("vdur")
            val list = ArrayList<Triple<Uri, Long, Long>>()
            if (us != null && ds != null && us.size == ds.size && us.isNotEmpty()) {
                var at = 0L
                for (k in us.indices) {
                    list.add(Triple(Uri.parse(us[k]), at, ds[k]))
                    at += ds[k]
                }
            }
            vclips = list
            trans = i.getStringArrayExtra("trans")?.toList() ?: emptyList()
            trMs = i.getLongExtra("trms", 1000L).coerceIn(200L, 2000L)
        }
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
        zoomS = i.getFloatExtra("zs", 1f)
        zoomX = i.getFloatExtra("zx", 0f)
        zoomY = i.getFloatExtra("zy", 0f)

        val seg = (i.getLongExtra("dur", 150L)).coerceAtLeast(10L) * 1000
        val segS = i.getLongArrayExtra("segS")
        val segE = i.getLongArrayExtra("segE")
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
        muteOrig = i.getBooleanExtra("mute", false)
        origVol = i.getIntExtra("vol", 100).coerceIn(0, 200) / 100f
        look = i.getIntExtra("look", 0)
        bright = i.getIntExtra("bright", 0)
        contrast = i.getIntExtra("contrast", 0)
        sat = i.getIntExtra("sat", 0)
        fill = i.getBooleanExtra("fill", true)
        tplPath = i.getStringExtra("tpl") ?: ""
        tplL = i.getFloatExtra("tplL", 0f)
        tplT = i.getFloatExtra("tplT", 0f)
        tplR = i.getFloatExtra("tplR", 1f)
        tplB = i.getFloatExtra("tplB", 1f)
        vAsp = i.getFloatExtra("vasp", 0f)

        // daftar lapisan visual dan audio dari editor
        val cd = i.clipData
        fun uriAt(n: Int): Uri? = if (n >= 0) cd?.getItemAt(n)?.uri else null

        val lays = mutableListOf<Lay>()
        val layUris = mutableListOf<Uri?>()
        val audList = mutableListOf<Aud>()
        try {
            val lj = JSONArray(i.getStringExtra("layers") ?: "[]")
            for (n in 0 until lj.length()) {
                val j = lj.getJSONObject(n)
                lays.add(
                    Lay(
                        j.optInt("k", 0),
                        j.optDouble("x", 0.5).toFloat(),
                        j.optDouble("y", 0.5).toFloat(),
                        j.optDouble("s", 0.2).toFloat(),
                        j.optInt("c", -1),
                        j.optInt("f", 0),
                        j.optString("t", ""),
                        j.optDouble("r", 0.0).toFloat(),
                        j.optDouble("a", 1.0).toFloat(),
                        j.optBoolean("fl", false),
                        j.optLong("st", 0L),
                        j.optLong("en", 0L),
                        j.optInt("sy", 0),
                        j.optInt("al", 1),
                        j.optLong("of", 0L),
                        j.optInt("ai", 0),
                        j.optInt("ao", 0),
                        j.optInt("ay", 0),
                        j.optLong("am", 600L),
                        j.optString("fn", "")
                    )
                )
                layUris.add(uriAt(j.optInt("u", -1)))
            }
            val aj = JSONArray(i.getStringExtra("audios") ?: "[]")
            for (n in 0 until aj.length()) {
                val j = aj.getJSONObject(n)
                val path = j.optString("p", "")
                val u = if (path.isNotEmpty()) Uri.fromFile(File(path)) else uriAt(j.optInt("u", -1))
                if (u != null) {
                    audList.add(
                        Aud(
                            u, j.optDouble("v", 0.4).toFloat(), j.optLong("d", 0L),
                            j.optLong("of", 0L),
                            j.optBoolean("lp", j.optInt("k", 0) == 0),
                            j.optBoolean("pp", true),
                            j.optLong("os", 0L),
                            j.optLong("oe", -1L),
                            j.optLong("ld", 0L)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            finishJob("Data lapisan tidak terbaca: ${e.message}")
            return START_NOT_STICKY
        }

        wake = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "citcut:proses")
            .apply { acquire(6 * 60 * 60 * 1000L) }

        val w0 = outW
        // persiapan (membaca gambar dan mengambil bingkai video tempelan) di latar belakang
        Thread {
            try {
                val r = MediaMetadataRetriever()
                r.setDataSource(this, v)
                var full = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                r.release()
                if (vclips.size > 1) full = vclips.sumOf { it.third }
                fullMs = full

                // template: gambar bingkai dengan kotak video yang sudah dilubangi
                tplBmp = if (tplPath.isNotEmpty()) {
                    try {
                        BitmapFactory.decodeFile(tplPath)?.let { Bitmap.createScaledBitmap(ensureHole(it), outW, outH, true) }
                    } catch (e: Throwable) {
                        null
                    }
                } else null

                // video 50/60 fps dijadikan 30 fps: kerja encoder berkurang separuh, proses jauh lebih cepat
                dropTo30 = try {
                    val ex = MediaExtractor()
                    ex.setDataSource(this, v, null)
                    var fps = 0
                    for (k in 0 until ex.trackCount) {
                        val f = ex.getTrackFormat(k)
                        if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("video/") &&
                            f.containsKey(MediaFormat.KEY_FRAME_RATE)
                        ) {
                            fps = f.getInteger(MediaFormat.KEY_FRAME_RATE)
                            break
                        }
                    }
                    ex.release()
                    fps > 45
                } catch (e: Exception) {
                    false
                }

                val segs = mutableListOf<LongArray>()
                if (segS != null && segE != null && segS.size == segE.size) {
                    for (k in segS.indices) {
                        val a = segS[k].coerceIn(0L, full)
                        val b = segE[k].coerceIn(0L, full)
                        if (b - a >= 250L) segs.add(longArrayOf(a, b))
                    }
                }
                if (segs.isEmpty()) segs.add(longArrayOf(0L, full))
                val builtParts = buildParts(segs, seg)

                for ((n, lay) in lays.withIndex()) {
                    val u = layUris[n]
                    if (lay.k == 0 && u != null) {
                        val raw = contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) }
                        if (raw != null) {
                            val tw = (w0 * lay.size).toInt().coerceAtLeast(8)
                            val th = (raw.height * tw / raw.width.toFloat()).toInt().coerceAtLeast(1)
                            val scaled = Bitmap.createScaledBitmap(raw, tw, th, true)
                            lay.bmp = OverlayBake.apply(scaled, lay.rot, lay.alpha, lay.flip)
                        }
                    } else if (lay.k == 3 && u != null) {
                        lay.decoder = OverlayDecoder(applicationContext, u, (w0 * lay.size).toInt().coerceAtLeast(16))
                    }
                }

                prepareAudio(audList)

                h.post {
                    if (finished || cancelled) return@post
                    parts = builtParts
                    layers = lays
                    auds = audList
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

    /**
     * Audio yang tidak diputar dari awal disalin dulu menjadi WAV supaya bisa dipotong tepat.
     * Kalau gagal, file aslinya yang dipakai.
     */
    private fun prepareAudio(list: List<Aud>) {
        // potongan dari file yang sama cukup disalin sekali
        val copies = HashMap<Uri, Pair<Uri, PcmWav.Info>>()
        for ((n, a) in list.withIndex()) {
            if (a.direct || cancelled) continue
            var rate = 44_100
            var channels = 2
            try {
                val old = copies[a.uri]
                val f = File(cacheDir, "audio_$n.wav")
                if (old == null) tempFiles.add(f)
                val info = old?.second ?: PcmWav.decode(this, a.uri, f) { cancelled }
                rate = info.rate
                channels = info.channels
                a.realDurMs = info.durMs
                val copy = old?.first ?: Uri.fromFile(f)
                copies[a.uri] = Pair(copy, info)
                a.wav = copy
            } catch (_: Exception) {
            }
            val q = File(cacheDir, "diam_$n.wav")
            tempFiles.add(q)
            PcmWav.silence(q, rate, channels, QUIET_MS)
            a.quiet = Uri.fromFile(q)
        }
    }

    private fun audioItem(uri: Uri, from: Long, to: Long, vol: Float?): EditedMediaItem {
        val mi = MediaItem.Builder().setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(from).setEndPositionMs(to).build()
            ).build()
        val b = EditedMediaItem.Builder(mi).setRemoveVideo(true)
        if (vol != null) b.setEffects(Effects(listOf<AudioProcessor>(volume(vol)), emptyList()))
        return b.build()
    }

    /** Jalur suara satu audio untuk potongan yang mulai di [partStart]. null = tidak terdengar di sini. */
    private fun audioSequence(a: Aud, partStart: Long, partMs: Long): EditedMediaItemSequence? {
        if (a.direct) {
            // cara lama: dari awal, diulang oleh mesin, atau sekali dan dipotong sepanjang potongan
            val mi = if (!a.loop && a.durMs > partMs) {
                MediaItem.Builder().setUri(a.uri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(0L).setEndPositionMs(partMs).build()
                    ).build()
            } else {
                MediaItem.fromUri(a.uri)
            }
            val ei = EditedMediaItem.Builder(mi)
                .setRemoveVideo(true)
                .setEffects(Effects(listOf<AudioProcessor>(volume(a.vol)), emptyList()))
                .build()
            return EditedMediaItemSequence(listOf(ei), a.loop)
        }
        val plan = AudioPlan.slice(a.timing(), partStart, partMs) ?: return null
        val items = mutableListOf<EditedMediaItem>()
        val quiet = a.quiet
        var wait = plan.delayMs
        while (quiet != null && wait >= 20L) {
            val take = minOf(wait, QUIET_MS)
            items.add(audioItem(quiet, 0L, take, null))
            wait -= take
        }
        val file = a.wav ?: a.uri
        for (c in plan.clips) items.add(audioItem(file, c[0], c[1], a.vol))
        return EditedMediaItemSequence(items, false)
    }

    /**
     * Menyambung semua bagian yang dipakai secara berurutan, lalu memotongnya
     * per [seg] milidetik. Satu potongan bisa berisi beberapa klip kalau melewati titik hapus.
     */
    private fun buildParts(segs: List<LongArray>, seg: Long): List<List<LongArray>> {
        val out = mutableListOf<MutableList<LongArray>>()
        var cur = mutableListOf<LongArray>()
        var curLen = 0L
        for (sg in segs) {
            var s = sg[0]
            val e = sg[1]
            while (s < e) {
                val take = minOf(seg - curLen, e - s)
                cur.add(longArrayOf(s, s + take))
                curLen += take
                s += take
                if (curLen >= seg) {
                    out.add(cur)
                    cur = mutableListOf()
                    curLen = 0L
                }
            }
        }
        if (cur.isNotEmpty()) {
            if (out.isNotEmpty() && curLen < 10_000L) {
                out[out.size - 1].addAll(cur)
            } else {
                out.add(cur)
            }
        }
        // buang klip yang terlalu pendek (di bawah sepertiga detik) karena tidak terlihat
        return out.map { p -> p.filter { it[1] - it[0] >= 300L } }.filter { it.isNotEmpty() }
    }

    private fun volume(v: Float): AudioProcessor {
        val p = ChannelMixingAudioProcessor()
        for (ch in 1..2) {
            p.putChannelMixingMatrix(ChannelMixingMatrix.create(ch, ch).scaleBy(v))
        }
        return p
    }

    private var fullMs = 0L

    private fun motionOf(lay: Lay): Motion? =
        if (lay.hasAnim) Motion(lay, if (lay.endMs > 0L) lay.endMs else fullMs, outW, outH) else null

    private fun place(cx: Float, cy: Float): OverlaySettings =
        OverlaySettings.Builder()
            .setBackgroundFrameAnchor(cx * 2f - 1f, 1f - cy * 2f)
            .setOverlayFrameAnchor(0f, 0f)
            .build()

    /**
     * Gerak transisi untuk satu potongan: ujung klip depan "keluar" dan awal klip belakang "masuk",
     * dengan rumus yang sama seperti pratinjau ([TransFx]). Waktu dihitung dari bingkai pertama potongan.
     */
    private fun transitionFx(exitId: String?, enterId: String?, durMs: Long): List<Effect> {
        val e = exitId?.takeIf { it != "none" }
        val n = enterId?.takeIf { it != "none" }
        if (e == null && n == null) return emptyList()
        val half = minOf(trMs / 2L, durMs / 2L)
        if (half <= 0L) return emptyList()
        var baseUs = -1L
        fun poseAt(us: Long): TrPose? {
            if (baseUs < 0L) baseUs = us
            return TransFx.pose(e, n, (us - baseUs) / 1000L, durMs, half)
        }
        val w = outW.toFloat()
        val h = outH.toFloat()
        val move = MatrixTransformation { us ->
            val ps = poseAt(us)
            val m = Matrix()
            if (ps != null) {
                m.postScale(ps.sx, ps.sy)
                if (ps.rot != 0f) {
                    m.postScale(w, h)
                    m.postRotate(-ps.rot)
                    m.postScale(1f / w, 1f / h)
                }
                m.postTranslate(ps.tx * 2f, -ps.ty * 2f)
            }
            m
        }
        val tint = RgbMatrix { us, _ ->
            val ps = poseAt(us)
            val d = ps?.dark ?: 0f
            val k = 1f - d
            val off = if (ps != null && ps.white) d else 0f
            floatArrayOf(
                k, 0f, 0f, 0f,
                0f, k, 0f, 0f,
                0f, 0f, k, 0f,
                off, off, off, 1f
            )
        }
        return listOf(move, tint)
    }

    /** Satu rentang [a, b] di sumbu gabungan bisa melewati beberapa klip: dipecah per klip. */
    private fun buildEditedAll(a: Long, b: Long, no: Int): List<EditedMediaItem> {
        val list = vclips
        if (list.size <= 1) return listOf(buildEdited(video!!, 0L, a, b, no))
        val out = ArrayList<EditedMediaItem>()
        for ((k, c) in list.withIndex()) {
            val u = c.first
            val s = c.second
            val d = c.third
            val lo = maxOf(a, s)
            val hi = minOf(b, s + d)
            // transisi hanya di potongan yang benar-benar menyentuh ujung klip
            val ex = if (k < list.size - 1 && hi >= s + d - 50L) trans.getOrNull(k) else null
            val en = if (k > 0 && lo <= s + 50L) trans.getOrNull(k - 1) else null
            if (hi - lo >= 100L) out.add(buildEdited(u, s, lo, hi, no, ex, en))
        }
        if (out.isEmpty()) out.add(buildEdited(list[0].first, 0L, a, b, no))
        return out
    }

    /** [a] dan [b] di sumbu gabungan; [base] = awal klip [uri] di sumbu itu. */
    private fun buildEdited(
        uri: Uri, base: Long, a: Long, b: Long, no: Int,
        exitId: String? = null, enterId: String? = null
    ): EditedMediaItem {
        val item = MediaItem.Builder().setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(a - base).setEndPositionMs(b - base).build()
            ).build()

        val ov = ImmutableList.Builder<TextureOverlay>()
        val tb = tplBmp
        if (tb != null) {
            // template digambar paling bawah di antara lapisan, tepat menutupi seluruh kanvas
            ov.add(
                BitmapOverlay.createStaticBitmapOverlay(
                    tb,
                    OverlaySettings.Builder()
                        .setBackgroundFrameAnchor(0f, 0f)
                        .setOverlayFrameAnchor(0f, 0f)
                        .build()
                )
            )
        }
        for (lay in layers) {
            if (lay.k == 3) {
                val decoder = lay.decoder ?: continue
                var raw: Bitmap? = null
                var done: Bitmap? = null
                // waktu di video tempelan mengikuti video jadi (bagian yang dihapus tidak dihitung)
                val kept = parts.flatten()
                val startOut = AudioPlan.outOf(kept, lay.startMs)
                ov.add(LayerOverlay(place(lay.x, lay.y), a, lay.startMs, lay.endMs, motionOf(lay)) { ms ->
                    val local = AudioPlan.outOf(kept, ms) - startOut + lay.offsetMs
                    val fresh = decoder.frameAt(local)
                    if (fresh !== raw) {
                        raw = fresh
                        done = fresh?.let { OverlayBake.apply(it, lay.rot, lay.alpha, lay.flip) }
                    }
                    done
                })
                continue
            }
            val label = if (lay.k == 1) "$prefix $no" else lay.text
            val still: Bitmap? = when {
                lay.k == 0 -> lay.bmp
                label.isBlank() -> null
                else -> OverlayBake.apply(
                    TextRender.render(
                        label, lay.size * outW, lay.color, lay.font, outW * 0.95f, lay.style, lay.align, lay.fontFile
                    ),
                    lay.rot, lay.alpha, false
                )
            }
            if (still == null) continue
            if (lay.startMs <= 0L && lay.endMs <= 0L && !lay.hasAnim) {
                ov.add(BitmapOverlay.createStaticBitmapOverlay(still, place(lay.x, lay.y)))
            } else {
                ov.add(LayerOverlay(place(lay.x, lay.y), a, lay.startMs, lay.endMs, motionOf(lay)) { still })
            }
        }
        val overlays = ov.build()

        val fx = mutableListOf<Effect>()
        if (dropTo30) fx.add(FrameDropEffect.createDefaultFrameDropEffect(30f))
        if (tb != null) {
            // 1) video diisi penuh ke ukuran kotak template (cara yang sama dengan ekspor biasa)
            val wpx = (((tplR - tplL) * outW).toInt().coerceAtLeast(2)) and 1.inv()
            val hpx = (((tplB - tplT) * outH).toInt().coerceAtLeast(2)) and 1.inv()
            fx.add(
                Presentation.createForWidthAndHeight(
                    wpx, hpx,
                    if (fill) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT
                )
            )
            addZoom(fx, wpx, hpx)
            // 2) taruh ke kanvas penuh, lalu kecilkan dan geser tepat ke kotak (semua tetap di dalam bingkai)
            val f = minOf(outW.toFloat() / wpx, outH.toFloat() / hpx)
            val s = 1f / f
            val m = Matrix()
            m.postScale(s, s)
            m.postTranslate((tplL + tplR) - 1f, -((tplT + tplB) - 1f))
            fx.add(Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT))
            fx.add(MatrixTransformation { m })
        } else {
            fx.add(
                Presentation.createForWidthAndHeight(
                    outW, outH,
                    if (fill) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT
                )
            )
            addZoom(fx, outW, outH)
        }
        // filter warna (sebelum logo/teks supaya lapisan tidak ikut berubah warna)
        if (look > 0) fx.add(SingleColorLut.createFromCube(ColorLook.cube(look)))
        if (contrast != 0) fx.add(Contrast(contrast / 100f))
        if (bright != 0) fx.add(Brightness(bright / 100f))
        if (sat != 0) fx.add(HslAdjustment.Builder().adjustSaturation(sat.toFloat()).build())
        fx.addAll(transitionFx(exitId, enterId, b - a))
        if (overlays.isNotEmpty()) fx.add(OverlayEffect(overlays))

        return EditedMediaItem.Builder(item)
            .setRemoveAudio(muteOrig)
            .setEffects(
                Effects(
                    if (!muteOrig && origVol != 1f) listOf<AudioProcessor>(volume(origVol)) else emptyList(),
                    fx
                )
            )
            .build()
    }

    /** Kalau gambar template tidak punya alpha, lubangi kotak videonya (piksel gelap di dalam kotak). */
    private fun ensureHole(src: Bitmap): Bitmap {
        if (src.hasAlpha()) return src
        val b = src.copy(Bitmap.Config.ARGB_8888, true) ?: return src
        b.setHasAlpha(true)
        val w = b.width
        val h = b.height
        val l = (tplL * w).toInt().coerceIn(0, w - 1)
        val r = (tplR * w).toInt().coerceIn(l + 1, w)
        val t = (tplT * h).toInt().coerceIn(0, h - 1)
        val bt = (tplB * h).toInt().coerceIn(t + 1, h)
        val row = IntArray(r - l)
        for (y in t until bt) {
            b.getPixels(row, 0, r - l, l, y, r - l, 1)
            for (x in row.indices) {
                val c = row[x]
                if (maxOf((c shr 16) and 255, maxOf((c shr 8) and 255, c and 255)) <= 28) row[x] = 0
            }
            b.setPixels(row, 0, r - l, l, y, r - l, 1)
        }
        return b
    }

    /**
     * Zoom/geser video. Zoom masuk memakai Crop (batas selalu di dalam bingkai),
     * zoom keluar memakai Matrix yang hanya mengecil (juga tetap di dalam bingkai).
     */
    private fun addZoom(fx: MutableList<Effect>, w: Int, h: Int) {
        val z = zoomS
        if (z == 1f && zoomX == 0f && zoomY == 0f) return
        var tx = zoomX * 2f
        var ty = -zoomY * 2f
        if (z >= 1f) {
            if (z <= 1.001f) return
            var l = (-1f - tx) / z
            var r = (1f - tx) / z
            var b = (-1f - ty) / z
            var t = (1f - ty) / z
            if (l < -1f) { r += -1f - l; l = -1f }
            if (r > 1f) { l -= r - 1f; r = 1f }
            if (b < -1f) { t += -1f - b; b = -1f }
            if (t > 1f) { b -= t - 1f; t = 1f }
            fx.add(Crop(l.coerceIn(-1f, 1f), r.coerceIn(-1f, 1f), b.coerceIn(-1f, 1f), t.coerceIn(-1f, 1f)))
            fx.add(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_STRETCH_TO_FIT))
        } else {
            val lim = 1f - z
            tx = tx.coerceIn(-lim, lim)
            ty = ty.coerceIn(-lim, lim)
            val m = Matrix()
            m.postScale(z, z)
            m.postTranslate(tx, ty)
            fx.add(MatrixTransformation { m })
        }
    }

    /** Catat episode yang sudah tersimpan supaya bisa dilanjutkan kalau proses terhenti. */
    private fun markSaved(no: Int) {
        val pid = projectId ?: return
        val sp = getSharedPreferences("citcut_resume", MODE_PRIVATE)
        val set = (sp.getStringSet("done_$pid", emptySet()) ?: emptySet()).toMutableSet()
        set.add(no.toString())
        sp.edit().putStringSet("done_$pid", set).putString("sig_$pid", sig).apply()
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

        val items = clips.flatMap { c -> buildEditedAll(c[0], c[1], no) }
        val partMs = clips.sumOf { it[1] - it[0] }

        val partStart = parts.take(idx).sumOf { p -> p.sumOf { it[1] - it[0] } }
        val sounds = auds.mapNotNull { audioSequence(it, partStart, partMs) }
        val comp: Composition? = if (sounds.isNotEmpty() || items.size > 1) {
            val seqs = mutableListOf(EditedMediaItemSequence(items, false))
            seqs.addAll(sounds)
            Composition.Builder(seqs).build()
        } else null

        val out = File(cacheDir, "tmp_$no.mp4")
        if (out.exists()) out.delete()
        currentOut = out

        val enc = DefaultEncoderFactory.Builder(this)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder().setBitrate(bitrate).build()
            ).build()

        val t = Transformer.Builder(this)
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
                    if (!cancelled && !finished && retry < 2) {
                        retry++
                        currentOut?.delete()
                        h.postDelayed({ if (!cancelled && !finished) next() }, 3000L)
                        return
                    }
                    errorMsg = "Gagal di episode $no: ${e.errorCodeName} - ${e.message}"
                    renderDone = true
                    checkDone()
                }
            }).build()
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

package com.contoh.vidioeditor

import android.content.Context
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
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream

/** Satu lapisan visual untuk ekspor. k: 0 gambar, 1 teks part, 2 teks bebas, 3 video tempelan. */
internal class Lay(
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
internal class Motion(val lay: Lay, val endAbs: Long, val outW: Int, val outH: Int)

/** Satu lapisan audio untuk ekspor. k: 0 musik (diulang), 1 suara rekaman (sekali putar). */
internal class Aud(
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
internal class LayerOverlay(
    private val settings: OverlaySettings,
    private val clipStartMs: Long,
    private val startMs: Long,
    private val endMs: Long,
    private val motion: Motion? = null,
    private val speed: Double = 1.0,
    private val frame: (Long) -> Bitmap?
) : BitmapOverlay() {
    private val blank = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private var baseUs = -1L
    private var lastW = 1
    private var lastH = 1

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        if (baseUs < 0L) baseUs = presentationTimeUs
        val ms = clipStartMs + ((presentationTimeUs - baseUs) / 1000L * speed).toLong()
        if (ms < startMs || (endMs > 0L && ms >= endMs)) return blank
        val b = frame(ms) ?: return blank
        lastW = b.width
        lastH = b.height
        return b
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val m = motion ?: return settings
        val base = if (baseUs < 0L) presentationTimeUs else baseUs
        val ms = clipStartMs + ((presentationTimeUs - base) / 1000L * speed).toLong()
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


/**
 * Pembuat resep Composition. Dipakai bersama oleh ekspor (ProcessService) dan pratinjau GPU,
 * jadi keduanya menggambar hal yang sama.
 */
@OptIn(UnstableApi::class)
internal class RenderCore(private val ctx: Context) {
    companion object {
        /** Durasi dan penanda fps tinggi per file: tidak berubah selama proses hidup. */
        private val probeCache = java.util.concurrent.ConcurrentHashMap<String, LongArray>()

        const val QUIET_MS = 10_000L
    }

    var tempFiles: MutableList<File> = mutableListOf()
    var isCancelled: () -> Boolean = { false }

    var video: Uri? = null
    /** Klip video utama: alamat, awal di sumbu gabungan, dan panjangnya. */
    var vclips: List<Triple<Uri, Long, Long>> = emptyList()
    /** Transisi di tiap sambungan klip (id dari [TransFx]) dan lamanya. */
    var trans: List<String> = emptyList()
    var trMs = 1000L
    /** Setiap potongan hasil terdiri dari satu atau lebih klip [awal, akhir, kecepatan] dari video asli. */
    var parts: List<List<LongArray>> = listOf()
    var layers: List<Lay> = listOf()
    var auds: List<Aud> = listOf()
    var outW = 720
    var outH = 1280
    var muteOrig = false
    var fill = true
    var zoomS = 1f
    var zoomX = 0f
    var zoomY = 0f
    var dropTo30 = false
    var tplPath = ""
    var tplBmp: Bitmap? = null
    var tplL = 0f
    var tplT = 0f
    var tplR = 1f
    var tplB = 1f
    var vAsp = 0f
    var origVol = 1f
    var look = 0
    var bright = 0
    var contrast = 0
    var sat = 0
    var prefix = "Episode"

    private var pendLays: List<Lay> = emptyList()
    private var pendUris: List<Uri?> = emptyList()
    private var pendAuds: List<Aud> = emptyList()

    /** Membaca perintah ekspor (sama persis dengan yang dikirim ke ProcessService). Melempar kalau data rusak. */
    fun configure(i: Intent) {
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
        zoomS = i.getFloatExtra("zs", 1f)
        zoomX = i.getFloatExtra("zx", 0f)
        zoomY = i.getFloatExtra("zy", 0f)
        // ukuran kanvas mengikuti kualitas dan rasio
        run {
            val q = i.getIntExtra("q", 1)
            val shortSide = when (q) {
                3 -> 360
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
        }
        prefix = i.getStringExtra("prefix") ?: "Episode"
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
        run {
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
        }
        pendLays = lays
        pendUris = layUris
        pendAuds = audList
    }

    /**
     * Persiapan di thread latar: baca durasi, gambar template, gambar lapisan, dekoder video tempelan,
     * salinan audio. Mengembalikan daftar potongan hasil per [seg] milidetik.
     */
    fun prepare(v: Uri, seg: Long, segS: LongArray?, segE: LongArray?, segP: LongArray?, segT: LongArray? = null): List<List<LongArray>> {
        video = v
        val lays = pendLays
        val layUris = pendUris
        val audList = pendAuds
        val w0 = outW
                val cached = probeCache[v.toString()]
                var full = cached?.get(0) ?: if (Still.isStill(ctx, v)) Still.VIRTUAL_MS else run {
                    val r = MediaMetadataRetriever()
                    r.setDataSource(ctx, v)
                    val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                    r.release()
                    d
                }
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
                dropTo30 = if (cached != null) cached[1] == 1L else if (Still.isStill(ctx, v)) false else try {
                    val ex = MediaExtractor()
                    ex.setDataSource(ctx, v, null)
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
                // hasil pemeriksaan file disimpan, supaya pratinjau tidak mengulanginya di tiap edit
                if (cached == null) probeCache[v.toString()] = longArrayOf(full, if (dropTo30) 1L else 0L)

                val segs = mutableListOf<LongArray>()
                if (segS != null && segE != null && segS.size == segE.size) {
                    for (k in segS.indices) {
                        val a = segS[k].coerceIn(0L, full)
                        val b = segE[k].coerceIn(0L, full)
                        val sp = segP?.getOrNull(k)?.takeIf { it in 10L..1000L } ?: 100L
                        val tc = segT?.getOrNull(k)?.takeIf { it in 1L until TransFx.defs.size.toLong() } ?: 0L
                        if (b - a >= 250L) segs.add(longArrayOf(a, b, sp, tc))
                    }
                }
                if (segs.isEmpty()) segs.add(longArrayOf(0L, full))
                val builtParts = buildParts(segs, seg)

                for ((n, lay) in lays.withIndex()) {
                    val u = layUris[n]
                    if (lay.k == 0 && u != null) {
                        val raw = ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) }
                        if (raw != null) {
                            val tw = (w0 * lay.size).toInt().coerceAtLeast(8)
                            val th = (raw.height * tw / raw.width.toFloat()).toInt().coerceAtLeast(1)
                            val scaled = Bitmap.createScaledBitmap(raw, tw, th, true)
                            lay.bmp = OverlayBake.apply(scaled, lay.rot, lay.alpha, lay.flip)
                        }
                    } else if (lay.k == 3 && u != null) {
                        lay.decoder = OverlayDecoder(ctx.applicationContext, u, (w0 * lay.size).toInt().coerceAtLeast(16))
                    }
                }


        prepareAudio(audList)
        layers = lays
        auds = audList
        return builtParts
    }

    /**
     * Audio yang tidak diputar dari awal disalin dulu menjadi WAV supaya bisa dipotong tepat.
     * Kalau gagal, file aslinya yang dipakai.
     */
    fun closeDecoders() {
        for (lay in layers) lay.decoder?.close()
    }

    fun prepareAudio(list: List<Aud>) {
        // potongan dari file yang sama cukup disalin sekali
        val copies = HashMap<Uri, Pair<Uri, PcmWav.Info>>()
        for ((n, a) in list.withIndex()) {
            if (a.direct || isCancelled()) continue
            var rate = 44_100
            var channels = 2
            try {
                val old = copies[a.uri]
                val f = File(ctx.cacheDir, "audio_$n.wav")
                if (old == null) tempFiles.add(f)
                val info = old?.second ?: PcmWav.decode(ctx, a.uri, f) { isCancelled() }
                rate = info.rate
                channels = info.channels
                a.realDurMs = info.durMs
                val copy = old?.first ?: Uri.fromFile(f)
                copies[a.uri] = Pair(copy, info)
                a.wav = copy
            } catch (_: Exception) {
            }
            val q = File(ctx.cacheDir, "diam_$n.wav")
            tempFiles.add(q)
            PcmWav.silence(q, rate, channels, QUIET_MS)
            a.quiet = Uri.fromFile(q)
        }
    }

    fun audioItem(uri: Uri, from: Long, to: Long, vol: Float?, full: Long = 0L): EditedMediaItem {
        val mi = MediaItem.Builder().setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(from).setEndPositionMs(to).build()
            ).build()
        val b = EditedMediaItem.Builder(mi).setRemoveVideo(true)
        if (vol != null) b.setEffects(Effects(listOf<AudioProcessor>(volume(vol)), emptyList()))
        if (withDurations && full > 0L) b.setDurationUs(maxOf(full, to) * 1000L)
        return b.build()
    }

    /** Jalur suara satu audio untuk potongan yang mulai di [partStart]. null = tidak terdengar di sini. */
    fun audioSequence(a: Aud, partStart: Long, partMs: Long): EditedMediaItemSequence? {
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
            val eb = EditedMediaItem.Builder(mi)
                .setRemoveVideo(true)
                .setEffects(Effects(listOf<AudioProcessor>(volume(a.vol)), emptyList()))
            if (withDurations && a.durMs > 0L) eb.setDurationUs(a.durMs * 1000L)
            val ei = eb.build()
            return EditedMediaItemSequence(listOf(ei), a.loop)
        }
        val plan = AudioPlan.slice(a.timing(), partStart, partMs) ?: return null
        val items = mutableListOf<EditedMediaItem>()
        val quiet = a.quiet
        var wait = plan.delayMs
        while (quiet != null && wait >= 20L) {
            val take = minOf(wait, QUIET_MS)
            items.add(audioItem(quiet, 0L, take, null, QUIET_MS))
            wait -= take
        }
        val file = a.wav ?: a.uri
        val fileMs = if (a.wav != null) a.realDurMs else a.durMs
        for (c in plan.clips) items.add(audioItem(file, c[0], c[1], a.vol, fileMs))
        return EditedMediaItemSequence(items, false)
    }

    /**
     * Menyambung semua bagian yang dipakai secara berurutan, lalu memotongnya
     * per [seg] milidetik. Satu potongan bisa berisi beberapa klip kalau melewati titik hapus.
     */
    fun buildParts(segs: List<LongArray>, seg: Long): List<List<LongArray>> =
        AudioPlan.splitParts(segs, seg)

    fun volume(v: Float): AudioProcessor {
        val p = ChannelMixingAudioProcessor()
        for (ch in 1..2) {
            p.putChannelMixingMatrix(ChannelMixingMatrix.create(ch, ch).scaleBy(v))
        }
        return p
    }

    var fullMs = 0L

    /** Pratinjau (CompositionPlayer) mewajibkan durasi media utuh di tiap item; ekspor tidak. */
    var withDurations = false

    fun motionOf(lay: Lay): Motion? =
        if (lay.hasAnim) Motion(lay, if (lay.endMs > 0L) lay.endMs else fullMs, outW, outH) else null

    fun place(cx: Float, cy: Float): OverlaySettings =
        OverlaySettings.Builder()
            .setBackgroundFrameAnchor(cx * 2f - 1f, 1f - cy * 2f)
            .setOverlayFrameAnchor(0f, 0f)
            .build()

    /**
     * Gerak transisi untuk satu potongan: ujung klip depan "keluar" dan awal klip belakang "masuk",
     * dengan rumus yang sama seperti pratinjau ([TransFx]). Waktu dihitung dari bingkai pertama potongan.
     */
    fun transitionFx(exitId: String?, enterId: String?, durMs: Long): List<Effect> {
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
    private fun trId(code: Long): String? =
        if (code in 1L until TransFx.defs.size.toLong()) TransFx.defs[code.toInt()].id else null

    /** Item untuk satu bagian hasil. Transisi di sambungan antar potongan: keluar dari yang sebelumnya, masuk ke yang sesudahnya. */
    /** Mode aman (percobaan ulang setelah gagal): tanpa transisi antar potongan dan tanpa penurun fps ke 30. */
    var safeMode = false

    /** Ada klip foto/warna di garis waktu: butuh jalur suara senyap supaya urutan item tetap sejalan. */
    val hasStill: Boolean get() = vclips.any { Still.isStill(ctx, it.first) } || (video?.let { Still.isStill(ctx, it) } ?: false)

    fun buildPart(clips: List<LongArray>, no: Int): List<EditedMediaItem> {
        val out = ArrayList<EditedMediaItem>()
        for ((i, c) in clips.withIndex()) {
            val en = if (i > 0 && !safeMode) trId(AudioPlan.trCode(c)) else null
            val ex = if (i + 1 < clips.size && !safeMode) trId(AudioPlan.trCode(clips[i + 1])) else null
            out.addAll(buildEditedAll(c[0], c[1], no, AudioPlan.speedPct(c), en, ex))
        }
        return out
    }

    fun buildEditedAll(a: Long, b: Long, no: Int, sp: Long = 100L, en: String? = null, ex: String? = null): List<EditedMediaItem> {
        val list = vclips
        if (list.size <= 1) return listOf(buildEdited(video!!, 0L, a, b, no, ex, en, sp))
        val idx = ArrayList<Int>()
        val los = LongArray(list.size)
        val his = LongArray(list.size)
        for ((k, c) in list.withIndex()) {
            los[k] = maxOf(a, c.second)
            his[k] = minOf(b, c.second + c.third)
            if (his[k] - los[k] >= 100L) idx.add(k)
        }
        val out = ArrayList<EditedMediaItem>()
        for ((n, k) in idx.withIndex()) {
            val c = list[k]
            // transisi hanya di ujung potongan; sambungan antar file di dalam satu potongan tidak diberi transisi
            out.add(buildEdited(c.first, c.second, los[k], his[k], no, if (n == idx.size - 1) ex else null, if (n == 0) en else null, sp))
        }
        if (out.isEmpty()) out.add(buildEdited(list[0].first, 0L, a, b, no, ex, en, sp))
        return out
    }

    fun buildEdited(
        uri: Uri, base: Long, a: Long, b: Long, no: Int,
        exitId: String? = null, enterId: String? = null, sp: Long = 100L
    ): EditedMediaItem {
        val isStill = Still.isStill(ctx, uri)
        val speed = sp / 100.0
        val item = if (isStill) MediaItem.fromUri(Still.renderUri(ctx, uri)) else MediaItem.Builder().setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(a - base).setEndPositionMs(b - base).build()
            ).build()
        val cover = fill || Still.isColor(uri)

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
                ov.add(LayerOverlay(place(lay.x, lay.y), a, lay.startMs, lay.endMs, motionOf(lay), speed) { ms ->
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
                ov.add(LayerOverlay(place(lay.x, lay.y), a, lay.startMs, lay.endMs, motionOf(lay), speed) { still })
            }
        }
        val overlays = ov.build()

        val fx = mutableListOf<Effect>()
        // kecepatan paling awal, supaya efek sesudahnya memakai waktu hasil
        if (sp != 100L && !isStill) fx.add(SpeedChangeEffect(sp / 100f))
        if (dropTo30 && !safeMode && !isStill) fx.add(FrameDropEffect.createDefaultFrameDropEffect(30f))
        if (tb != null) {
            // 1) video diisi penuh ke ukuran kotak template (cara yang sama dengan ekspor biasa)
            val wpx = (((tplR - tplL) * outW).toInt().coerceAtLeast(2)) and 1.inv()
            val hpx = (((tplB - tplT) * outH).toInt().coerceAtLeast(2)) and 1.inv()
            fx.add(
                Presentation.createForWidthAndHeight(
                    wpx, hpx,
                    if (cover) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT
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
                    if (cover) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT
                )
            )
            addZoom(fx, outW, outH)
        }
        // filter warna (sebelum logo/teks supaya lapisan tidak ikut berubah warna)
        if (look > 0) fx.add(SingleColorLut.createFromCube(ColorLook.cube(look)))
        if (contrast != 0) fx.add(Contrast(contrast / 100f))
        if (bright != 0) fx.add(Brightness(bright / 100f))
        if (sat != 0) fx.add(HslAdjustment.Builder().adjustSaturation(sat.toFloat()).build())
        fx.addAll(transitionFx(exitId, enterId, AudioPlan.lenOut(b - a, sp)))
        if (overlays.isNotEmpty()) fx.add(OverlayEffect(overlays))

        val audioFx = ArrayList<AudioProcessor>()
        if (sp != 100L && !muteOrig && !isStill) {
            val sonic = SonicAudioProcessor()
            sonic.setSpeed(sp / 100f)
            sonic.setPitch(1f)
            audioFx.add(sonic)
        }
        if (!muteOrig && origVol != 1f && !isStill) audioFx.add(volume(origVol))

        val eb = EditedMediaItem.Builder(item)
            .setRemoveAudio(muteOrig)
            .setEffects(
                Effects(audioFx, fx)
            )
        if (isStill) {
            // foto/warna: tidak ada berkas video, lamanya ditentukan potongan (dan kecepatan)
            eb.setDurationUs(maxOf(AudioPlan.lenOut(b - a, sp), 100L) * 1000L).setFrameRate(30)
        } else if (withDurations) {
            val full = vclips.firstOrNull { it.first == uri }?.third ?: fullMs
            if (full > 0L) eb.setDurationUs(maxOf(full, b - base) * 1000L)
        }
        return eb.build()
    }

    /** Kalau gambar template tidak punya alpha, lubangi kotak videonya (piksel gelap di dalam kotak). */
    fun ensureHole(src: Bitmap): Bitmap {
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
    fun addZoom(fx: MutableList<Effect>, w: Int, h: Int) {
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

}

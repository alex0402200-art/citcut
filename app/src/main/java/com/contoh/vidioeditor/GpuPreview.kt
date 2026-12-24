package com.contoh.vidioeditor

import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.EditedMediaItemSequence
import java.io.File

/**
 * Pratinjau memakai mesin yang SAMA dengan ekspor.
 * Resep dibuat oleh RenderCore (sama dengan ProcessService), lalu diputar CompositionPlayer
 * di GPU. Jadi filter, zoom, lapisan, transisi, kecepatan, dan suara di pratinjau
 * sama dengan hasil simpan. Satu-satunya pratinjau: tidak ada pemutar lama sebagai cadangan.
 *
 * Waktu di sini adalah waktu hasil (potongan yang dihapus sudah tidak ada);
 * editor memakai waktu asli, jadi dipetakan lewat AudioPlan.outOf / srcOf.
 */
@OptIn(UnstableApi::class)
class GpuPreview(private val act: MainActivity) {
    val view = SurfaceView(act)

    private var player: CompositionPlayer? = null
    private val ui = Handler(Looper.getMainLooper())
    private var gen = 0
    private var core: RenderCore? = null
    private var files: MutableList<File> = mutableListOf()

    /** Resep sudah terpasang dan pemutar siap. */
    @Volatile var ready = false
        private set

    /** Pengguna ingin memutar (tetap benar saat pemutar sedang menyiapkan ulang). */
    var wantPlay = false
        private set

    /** Sudah sampai ujung. */
    var ended = false
        private set

    /** Pesan galat terakhir dari mesin (null = baik). */
    var error: String? = null
        private set

    /** Posisi yang diminta editor dalam waktu asli; dipakai saat berhenti. */
    var reqSrc = 0L

    private var vol = 1f

    var onEnded: (() -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onReady: (() -> Unit)? = null

    private val rebuildRun = Runnable { rebuildNow() }

    private var curListener: Player.Listener? = null
    private var retries = 0

    /** Galat dicoba lagi diam-diam dua kali (biasanya karena pemutar lama belum selesai dilepas); baru ditampilkan kalau tetap gagal. */
    private fun fail(msg: String) {
        building = false
        ready = false
        if (retries < 2) {
            retries++
            error = null
            ui.removeCallbacks(rebuildRun)
            ui.postDelayed(rebuildRun, 700L)
            return
        }
        error = msg
        onError?.invoke(msg)
    }

    /** Pendengar per pemutar: galat dari pemutar lama yang sedang dilepas diabaikan. */
    private fun makeListener(owner: () -> CompositionPlayer?) = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY && owner() === player) retries = 0
            if (state == Player.STATE_ENDED && owner() === player) {
                ended = true
                wantPlay = false
                onEnded?.invoke()
            }
        }

        override fun onPlayerError(e: PlaybackException) {
            if (owner() !== player) return
            fail("${e.errorCodeName}: ${e.message}\n" + causeText(e))
        }
    }

    /** Jejak galat singkat (jenis, penyebab, 5 baris pertama) supaya satu foto cukup untuk melacak. */
    private fun causeText(e: Throwable): String {
        val sb = StringBuilder()
        var t: Throwable? = e.cause
        var n = 0
        while (t != null && n < 3) {
            sb.append("sebab: ").append(t.javaClass.simpleName).append(": ").append(t.message).append('\n')
            t = t.cause
            n++
        }
        for (x in e.stackTrace.take(5)) sb.append("  ").append(x.className.substringAfterLast('.')).append('.').append(x.methodName).append(':').append(x.lineNumber).append('\n')
        return sb.toString()
    }

    /** Memutar atau sedang menunggu mulai memutar. */
    val playing: Boolean get() = wantPlay && !ended && error == null

    /** Posisi putar dalam waktu hasil. */
    fun outPos(): Long = try {
        if (ready) player?.currentPosition ?: 0L else AudioPlan.outOf(act.segs, reqSrc)
    } catch (e: Exception) {
        0L
    }

    /** Waktu asli di posisi sekarang. Berhenti: posisi yang terakhir diminta (bisa di bagian yang dihapus). */
    fun srcPos(): Long = if (playing && ready) AudioPlan.srcOf(act.segs, outPos()) else reqSrc

    /** Jadwalkan pembuatan ulang resep (ditunda supaya perubahan beruntun hanya sekali). */
    private var pending = false
    private var lastKey: String? = null
    private var buildKey: String? = null
    private var forceNext = false
    private var building = false

    /** Kalau ada perubahan yang belum dipasang, pasang sekarang (dipanggil saat Play ditekan). */
    fun flush() {
        if (pending) rebuildNow()
    }

    fun schedule(delayMs: Long = 250L) {
        retries = 0
        pending = true
        ui.removeCallbacks(rebuildRun)
        ui.postDelayed(rebuildRun, delayMs)
    }

    /** HP 32-bit saja (ARMv7) atau RAM kecil: pratinjau dibuat lebih ringan (kanvas 360p). Ekspor tidak terpengaruh. */
    private fun weakDevice(): Boolean = try {
        val am = act.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        android.os.Build.SUPPORTED_64_BIT_ABIS.isEmpty() || am.isLowRamDevice
    } catch (e: Exception) {
        false
    }

    /** Ekspor berjalan: lepas pemutar dan tahan pembuatan resep. */
    fun suspend() {
        building = false
        pending = false
        ui.removeCallbacks(rebuildRun)
        gen++
        wantPlay = false
        val old = player
        player = null
        ready = false
        if (old != null) {
            try {
                curListener?.let { old.removeListener(it) }
                old.playWhenReady = false
                old.release()
            } catch (_: Exception) {}
        }
        core?.closeDecoders()
        core = null
    }

    fun rebuildNow() {
        ui.removeCallbacks(rebuildRun)
        pending = false
        if (act.exporting) return
        val v: Uri = act.videoUri ?: return
        if (!act.segsReady || act.segs.isEmpty()) return
        val i: Intent = try {
            act.buildJobIntent(v).apply { putExtra("q", if (weakDevice()) 3 else 0) }
        } catch (e: Exception) {
            return
        }
        // isi pratinjau tidak berubah (mis. simpan otomatis tanpa edit baru): jangan dibuat ulang, supaya pemutaran tidak terputus
        val key = i.getStringExtra("sig")
        if (!forceNext && ready && key != null && key == lastKey) {
            building = false
            return
        }
        forceNext = false
        val myGen = ++gen
        buildKey = key
        building = true
        // edit saat sedang memutar: lanjut dari posisi sekarang, bukan dari posisi lama
        if (ready && playing) reqSrc = AudioPlan.srcOf(act.segs, outPos())

        val segS = i.getLongArrayExtra("segS")
        val segE = i.getLongArrayExtra("segE")
        val segP = i.getLongArrayExtra("segP")
        val app = act.applicationContext
        Thread {
            val newFiles = mutableListOf<File>()
            val c = RenderCore(app)
            try {
                c.tempFiles = newFiles
                c.isCancelled = { myGen != gen }
                c.withDurations = true
                c.configure(i)
                // satu bagian saja: seluruh garis waktu yang dipakai
                val parts = c.prepare(v, 36_000_000L, segS, segE, segP, i.getLongArrayExtra("segT"))
                if (myGen != gen) {
                    c.closeDecoders()
                    newFiles.forEach { it.delete() }
                    return@Thread
                }
                val clips = parts.firstOrNull() ?: emptyList()
                val items = c.buildPart(clips, 1)
                val partMs = clips.sumOf { AudioPlan.outLen(it) }
                val sounds = c.auds.mapNotNull { c.audioSequence(it, 0L, partMs) }
                val seqs = mutableListOf(EditedMediaItemSequence(items, false))
                seqs.addAll(sounds)
                val comp = Composition.Builder(seqs).apply { if (core?.hasStill == true) experimentalSetForceAudioTrack(true) }.build()
                ui.post {
                    if (myGen != gen) {
                        c.closeDecoders()
                        newFiles.forEach { it.delete() }
                        return@post
                    }
                    install(comp, c, newFiles)
                }
            } catch (e: Throwable) {
                c.closeDecoders()
                newFiles.forEach { it.delete() }
                ui.post {
                    if (myGen == gen) fail("${e.javaClass.simpleName}: ${e.message}\n" + causeText(e))
                }
            }
        }.start()
    }

    private fun install(comp: Composition, c: RenderCore, newFiles: MutableList<File>) {
        building = false
        lastKey = buildKey
        val keepPlay = wantPlay
        val at = AudioPlan.outOf(act.segs, reqSrc)
        error = null
        ended = false
        try {
            // CompositionPlayer (Media3 1.5) hanya boleh diberi komposisi sekali: tiap resep baru = pemutar baru
            val old = player
            player = null
            ready = false
            if (old != null) {
                try {
                    curListener?.let { old.removeListener(it) }
                    old.playWhenReady = false
                    old.release()
                } catch (_: Exception) {}
            }
            val p = CompositionPlayer.Builder(act).build()
            val lst = makeListener { p }
            curListener = lst
            p.addListener(lst)
            p.setVideoSurfaceView(view)
            player = p
            p.setComposition(comp)
            p.prepare()
            p.seekTo(at)
            p.volume = vol
            p.playWhenReady = keepPlay
        } catch (e: Throwable) {
            fail("${e.javaClass.simpleName}: ${e.message}\n" + causeText(e))
            return
        }
        // buang bahan resep lama setelah yang baru terpasang
        core?.closeDecoders()
        files.forEach { it.delete() }
        core = c
        files = newFiles
        ready = true
        onReady?.invoke()
    }

    fun play() {
        if (error != null) return
        wantPlay = true
        ended = false
        // resep baru belum terpasang: jangan putar yang lama, nanti dimulai sendiri begitu terpasang
        if (!building && !pending) try { player?.play() } catch (_: Exception) {}
    }

    fun pause() {
        if (ready && playing) reqSrc = AudioPlan.srcOf(act.segs, outPos())
        wantPlay = false
        try { player?.pause() } catch (_: Exception) {}
    }

    /** Pindah ke waktu asli [srcMs]. */
    fun seek(srcMs: Long) {
        reqSrc = srcMs
        ended = false
        if (!ready) return
        try { player?.seekTo(AudioPlan.outOf(act.segs, srcMs)) } catch (_: Exception) {}
    }

    /** Suara pemutar (0 saat merekam supaya suara video tidak ikut terekam). */
    fun setVolume(f: Float) {
        vol = f
        try { player?.volume = f } catch (_: Exception) {}
    }

    /** Proyek dikosongkan: hentikan dan buang pemutar. */
    fun clear() {
        building = false
        pending = false
        ui.removeCallbacks(rebuildRun)
        gen++
        wantPlay = false
        ended = false
        error = null
        reqSrc = 0L
        try { player?.release() } catch (_: Exception) {}
        player = null
        ready = false
    }

    fun release() {
        ui.removeCallbacks(rebuildRun)
        gen++
        try { player?.release() } catch (_: Exception) {}
        player = null
        ready = false
        core?.closeDecoders()
        files.forEach { it.delete() }
    }
}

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

// Fitur audio, rekam suara, efek suara, volume.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

internal fun MainActivity.toggleNoise(a: AudioItem) {
    changeFx(a, nr = !a.nr)
}

internal fun MainActivity.voiceMenu(a: AudioItem, anchor: View) {
    val rows = AudioFx.voiceNames.map { PickRow(Ikon.VOICE, it) }
    showPopup(anchor, "rvoice", pickerView(rows, a.voice) {
        dismissPopup()
        changeFx(a, voice = it)
    }, 184)
}

internal fun MainActivity.fxMenu(a: AudioItem, anchor: View) {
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
internal fun MainActivity.changeFx(a: AudioItem, nr: Boolean = a.nr, voice: Int = a.voice, fx: Int = a.fx) {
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

internal fun MainActivity.fxApplied() {
    refreshTints()
    updateBottom()
    updateInfo()
    autoSaveNow()
    if (uiPlaying) syncAudio()
}

/** Daftar musik dan suara rekaman (dibuka dengan mengetuk jalur suara di garis waktu). */
internal fun MainActivity.openAudioList() {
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
internal fun MainActivity.applyPreset(o: OverlayItem, pos: Int) {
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

/** Suara tambahan sudah ikut di resep pratinjau, jadi tidak ada yang perlu disinkronkan lagi. */
internal fun MainActivity.syncAudio() {}

internal fun MainActivity.audioTrack(a: AudioItem): TrimBar.Track {
    val color = Color.parseColor(if (a.kind == 0) "#1F7A63" else "#6D45B8")
    val name = (if (a.kind == 0) "♪ " else "● ") + a.name
    if (a.perPart) return TrimBar.Track(0L, durMs, "$name • tiap bagian", color, true)
    return TrimBar.Track(a.startMs, maxOf(audioEnd(a), a.startMs + 300L), name, color, false)
}

/** Waktu asli tempat audio berhenti terdengar. */
internal fun MainActivity.audioEnd(a: AudioItem): Long {
    val stop = AudioPlan.endOf(timingOf(a))
    return if (stop == null) durMs else AudioPlan.srcOf(segs, stop)
}

internal fun MainActivity.trimAudio(a: AudioItem, which: Int, ms: Long) {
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

internal fun MainActivity.splitAudio(a: AudioItem) {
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

internal fun MainActivity.selectAudio(a: AudioItem?) {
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

internal fun MainActivity.audioChanged() {
    refreshTracks()
    updateBottom()
    updateInfo()
    autoSaveNow()
}

internal fun MainActivity.moveAudio(a: AudioItem, ms: Long) {
    pauseIfPlaying()
    if (a.endMs > 0L) a.endMs = maxOf(a.endMs + (ms - a.startMs), ms + 300L)
    a.startMs = ms
    refreshTracks()
    updateInfo()
}

internal fun MainActivity.editVolume(a: AudioItem) {
    LayerSheets.volume(this, a.vol, {
        a.vol = it
        if (uiPlaying) syncAudio()
    }, { autoSaveNow() })
}

internal fun MainActivity.startAudioHere(a: AudioItem) {
    pauseIfPlaying()
    val p = trim.positionMs
    if (a.endMs > 0L && p >= a.endMs - 300L) a.endMs = 0L
    a.startMs = p
    if (a.perPart) a.leadMs = 0L
    a.perPart = false
    audioChanged()
}

internal fun MainActivity.endAudioHere(a: AudioItem) {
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

internal fun MainActivity.editOffset(a: AudioItem) {
    if (a.durMs <= 1000L) {
        Toast.makeText(this, "Audio ini terlalu pendek untuk dipotong", Toast.LENGTH_SHORT).show()
        return
    }
    pauseIfPlaying()
    LayerSheets.audioOffset(this, a) { audioChanged() }
}

internal fun MainActivity.togglePerPart(a: AudioItem) {
    pauseIfPlaying()
    a.perPart = !a.perPart
    a.startMs = 0L
    a.endMs = 0L
    a.leadMs = 0L
    val msg = if (a.perPart) "Diputar dari awal di tiap potongan" else "Diputar sekali sesuai garis waktu"
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    audioChanged()
}

internal fun MainActivity.toggleLoop(a: AudioItem) {
    pauseIfPlaying()
    a.loop = !a.loop
    val msg = if (a.loop) "Diulang kalau audionya habis" else "Diputar sekali saja"
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    audioChanged()
}

internal fun MainActivity.replaceAudio(a: AudioItem) {
    pauseIfPlaying()
    if (a.kind == 0) {
        pendingReplaceAudio = a
        pickMusic.launch(arrayOf("audio/*"))
    } else {
        openRecorder(a)
    }
}

/** Mengganti rekaman dengan file audio dari HP. */
internal fun MainActivity.swapRecording(a: AudioItem) {
    pauseIfPlaying()
    pendingReplaceAudio = a
    pickMusic.launch(arrayOf("audio/*"))
}

internal fun MainActivity.removeAudio(a: AudioItem) {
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
internal fun MainActivity.openRecorder(replace: AudioItem?) {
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
            layer.muted = true
            if (follow) {
                // suara video dimatikan supaya tidak ikut terekam
                pv.setVolume(0f)
                pv.play()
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

internal fun MainActivity.addRecording(f: File, from: Long, replace: AudioItem?) {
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

internal fun MainActivity.defaultName(): String = if (autocutOn) {
    etPrefix.text.toString().ifBlank { "Episode" }
} else {
    videoName.substringBeforeLast('.').ifBlank { "Video" }
}

// ---------- Volume dan Filter (menu klip) ----------

internal fun MainActivity.applyOrigVolume() {
    // volume suara asli sudah ada di resep; pemutar dikembalikan ke 1 lalu resep dibuat ulang
    pv.setVolume(1f)
    pv.schedule()
}

internal fun MainActivity.showVolume() {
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

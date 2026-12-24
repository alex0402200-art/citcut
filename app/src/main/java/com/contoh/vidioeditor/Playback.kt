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

// Pemutaran, klip, dan info video.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

internal fun MainActivity.clipStart(i: Int): Long {
    var s = 0L
    for (k in 0 until minOf(i, clips.size)) s += clips[k].dur
    return s
}

internal fun MainActivity.clipStarts() = LongArray(clips.size) { clipStart(it) }

internal fun MainActivity.clipAt(ms: Long): Int {
    var s = 0L
    for ((i, c) in clips.withIndex()) {
        if (ms < s + c.dur || i == clips.lastIndex) return i
        s += c.dur
    }
    return 0
}

internal fun MainActivity.totalDur() = clips.sumOf { it.dur }

/** Posisi pemutar di sumbu gabungan. */
internal fun MainActivity.vpos(): Long = pv.srcPos()

internal fun MainActivity.nameOf(u: Uri): String = if (Still.isColor(u)) "Warna" else try {
    contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "berkas"
} catch (e: Exception) {
    "berkas"
}

internal fun MainActivity.durationOf(u: Uri): Long = if (Still.isStill(this, u)) Still.VIRTUAL_MS else try {
    val r = MediaMetadataRetriever()
    r.setDataSource(this, u)
    val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
    r.release()
    d
} catch (e: Exception) {
    0L
}

internal fun MainActivity.hasSound(u: Uri): Boolean = if (Still.isStill(this, u)) false else try {
    val r = MediaMetadataRetriever()
    r.setDataSource(this, u)
    val has = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
    r.release()
    has
} catch (e: Exception) {
    false
}

internal fun MainActivity.aspectOf(u: Uri): Float = if (Still.isStill(this, u)) Still.aspect(this, u) else try {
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

internal fun MainActivity.videoFirstFrame(u: Uri): Bitmap? = if (Still.isStill(this, u)) Still.bitmap(this, u, 480) else try {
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

internal fun MainActivity.loadBitmap(u: Uri): Bitmap? = try {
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

internal fun MainActivity.pauseIfPlaying() {
    if (pv.playing) {
        pv.pause()
        setPlayIcon(false)
    }
}

internal fun MainActivity.jumpTo(ms: Long) {
    if (videoUri == null) return
    pauseIfPlaying()
    val p = ms.coerceIn(0L, durMs)
    seekTo(p)
    showPos(p)
}

// ---------- Video dan pratinjau ----------

internal fun MainActivity.loadVideo(u: Uri, fresh: Boolean = true) {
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
        clips.add(EditClip(u, 0L))
        trans.clear()
        syncTrans()
    }
    videoUri = clips[0].uri
    curClip = clipAt(if (fresh) 0L else pendingPos)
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
    for (c in clips) if (c.dur <= 0L) c.dur = durationOf(c.uri)
    if (clips.all { it.dur <= 0L }) {
        Toast.makeText(this, "Video tidak bisa dibaca", Toast.LENGTH_SHORT).show()
        return
    }
    segsReady = true
    durMs = totalDur()
    trim.setSource(this, clips.map { it.uri })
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
            if (e0 - s0 >= 250L) segs.add(segFromJson(a).also { it[0] = s0; it[1] = e0 })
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
    curClip = clipAt(startP)
    pv.reqSrc = startP
    pv.rebuildNow()
    showPos(startP)
    saveProject()
}

internal fun MainActivity.grabFrame(u: Uri, ms: Long, maxW: Int): Bitmap? = if (Still.isStill(this, u)) Still.bitmap(this, u, maxW) else try {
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

internal fun MainActivity.setPlayIcon(playing: Boolean) {
    uiPlaying = playing
    icPlay.type = if (playing) Ikon.PAUSE else Ikon.PLAY
    if (layerReady && trimReady) layer.setTime(trim.positionMs, playing)
    if (!playing) {
        // video habis saat merekam: rekaman ikut berhenti
        if (recFollows) {
            recFollows = false
            ui.post { recorder?.finish() }
        }
    }
}

internal fun MainActivity.seekTo(vms: Long) {
    curClip = clipAt(vms)
    pv.seek(vms)
}

internal fun MainActivity.showPos(p: Long) {
    trim.setPos(p)
    timeText.text = "${fmt(p)} / ${fmt(durMs)}"
    layer.totalMs = durMs
    layer.setTime(p, uiPlaying)
    syncAudio()
}

internal fun MainActivity.togglePlay() {
    if (videoUri == null || segs.isEmpty()) {
        if (videoUri == null) hintAddVideo()
        return
    }
    if (pv.playing) {
        pv.pause()
        setPlayIcon(false)
        return
    }
    pv.error?.let {
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Pratinjau gagal")
            .setMessage(it)
            .setPositiveButton("OK", null)
            .show()
        pv.rebuildNow()
        return
    }
    val p = trim.positionMs
    if (p >= segs.last()[1] - 200L) {
        seekTo(segs.first()[0])
    } else if (segIndexAt(p) < 0) {
        val ns = nextStartAfter(p)
        seekTo(if (ns >= 0) ns else segs.first()[0])
    }
    pv.flush()
    pv.play()
    setPlayIcon(true)
    ui.post(ticker)
}

internal fun MainActivity.updateInfo() {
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

internal fun MainActivity.fmt(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

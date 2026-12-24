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

// Gunting, hapus, urung (undo/redo) potongan video.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

/** Undo dan redo redup selama belum ada yang bisa diurungkan. */
internal fun MainActivity.refreshUndo() {
    if (!undoBtnReady || !redoBtnReady) return
    undoBtn.alpha = if (history.isNotEmpty()) 1f else 0.35f
    redoBtn.alpha = if (redoStack.isNotEmpty()) 1f else 0.35f
}

// ---------- Bagian video: gunting, hapus, tarik ujung, urungkan, ulangi ----------

internal fun MainActivity.segIndexAt(p: Long): Int {
    for ((i, sg) in segs.withIndex()) {
        if (p >= sg[0] && p < sg[1]) return i
    }
    return -1
}

internal fun MainActivity.nextStartAfter(p: Long): Long {
    var best = -1L
    for (sg in segs) {
        if (sg[0] > p && (best < 0 || sg[0] < best)) best = sg[0]
    }
    return best
}

internal fun MainActivity.totalKept(): Long = segs.sumOf { AudioPlan.outLen(it) }

internal fun MainActivity.snapshot(): List<LongArray> = segs.map { it.copyOf() }

internal fun MainActivity.pushHistory() {
    history.add(snapshot())
    if (history.size > 30) history.removeAt(0)
    redoStack.clear()
    refreshUndo()
}

internal fun MainActivity.restoreSegs(h: List<LongArray>) {
    segs.clear()
    segs.addAll(h.map { it.copyOf() })
    selSeg = -1
    syncSegs()
}

internal fun MainActivity.syncSegs() {
    syncTrans()
    trim.setSegments(segs, selSeg)
    updateBottom()
    updateInfo()
    if (pvReady) pv.schedule()
}

internal fun MainActivity.updateBottom() {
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
    (textKeyTool?.parent as? View ?: textKeyTool)?.visibility = if (o?.kind == 2) View.VISIBLE else View.GONE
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

internal fun MainActivity.clearSelection() {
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

internal fun MainActivity.splitHere() {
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
    val sp = AudioPlan.speedPct(sg)
    segs[i] = longArrayOf(sg[0], p, sp, AudioPlan.trCode(sg))
    segs.add(i + 1, longArrayOf(p, sg[1], sp, 0L))
    selSeg = i
    syncSegs()
}

internal fun MainActivity.deleteSel() {
    val i = selSeg
    if (i < 0 || i >= segs.size) return
    if (segs.size == 1) {
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Kosongkan proyek?")
            .setMessage("Ini bagian video terakhir. Kalau dihapus, semua klip dikeluarkan dan kamu mulai dari awal. Teks dan lapisan tetap ada.")
            .setPositiveButton("Kosongkan") { _, _ -> clearMedia() }
            .setNegativeButton("Batal", null)
            .show()
        return
    }
    pushHistory()
    segs.removeAt(i)
    selSeg = -1
    syncSegs()
}

internal fun MainActivity.undo() {
    if (history.isEmpty()) {
        Toast.makeText(this, "Tidak ada yang bisa diurungkan", Toast.LENGTH_SHORT).show()
        return
    }
    redoStack.add(snapshot())
    restoreSegs(history.removeAt(history.size - 1))
    refreshUndo()
}

internal fun MainActivity.redo() {
    if (redoStack.isEmpty()) {
        Toast.makeText(this, "Tidak ada yang bisa diulangi", Toast.LENGTH_SHORT).show()
        return
    }
    history.add(snapshot())
    restoreSegs(redoStack.removeAt(redoStack.size - 1))
    refreshUndo()
}

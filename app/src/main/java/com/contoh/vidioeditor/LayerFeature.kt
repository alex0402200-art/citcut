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

// Fitur layer (teks, gambar, video tambahan), timeline layer, dan penempatan waktu.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

/** Gambar: langsung ke galeri tanpa popup pilihan. */
internal fun MainActivity.addImage() {
    pendingReplace = null
    pickImage.launch(arrayOf("image/*"))
}

internal fun MainActivity.editItem(o: OverlayItem) {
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
            self, android.R.layout.simple_spinner_dropdown_item, posNames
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

internal fun MainActivity.selectLayer(o: OverlayItem?) {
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

internal fun MainActivity.selectSegmentHere() {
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

internal fun MainActivity.hintAddVideo() {
    Toast.makeText(this, "Tekan + dulu untuk memilih video", Toast.LENGTH_SHORT).show()
}

/** Tombol + di garis waktu: tempat memasukkan media. */
/** Tombol + di garis waktu: hanya menambah video utama. */
internal fun MainActivity.addMedia() {
    if (exporting) return
    pauseIfPlaying()
    openGallery(false) { picks -> addMainPicks(picks) }
}

/** Menambah klip di belakang. Tidak ada file yang digabung, hanya daftar klip yang bertambah. */
internal fun MainActivity.appendVideo(u: Uri) {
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
    clips.add(EditClip(u, d))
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

internal fun MainActivity.askNewVideo() {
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
internal fun MainActivity.newLayerStart(): Long {
    val p = trim.positionMs
    return if (durMs <= 0L || p < 300L || p > durMs - 1000L) 0L else p
}

/** Lapisan baru tampil sepanjang [length] mulai dari garis putih. */
internal fun MainActivity.newLayerTiming(o: OverlayItem, length: Long) {
    o.startMs = newLayerStart()
    val end = AudioPlan.srcOf(segs, AudioPlan.outOf(segs, o.startMs) + length)
    o.endMs = if (segs.isEmpty() || length <= 0L || end >= durMs - 300L || end <= o.startMs) 0L else end
    if (o.endMs > 0L) {
        Toast.makeText(this, "Tarik ujung jalurnya atau tekan Penuh untuk mengatur lamanya", Toast.LENGTH_LONG).show()
    }
}

internal fun MainActivity.startHere(o: OverlayItem) {
    pauseIfPlaying()
    val p = trim.positionMs
    if (o.endMs > 0L && p >= o.endMs - 300L) o.endMs = 0L
    o.startMs = p
    timingChanged()
}

internal fun MainActivity.endHere(o: OverlayItem) {
    pauseIfPlaying()
    val p = trim.positionMs
    if (p < o.startMs + 300L) {
        Toast.makeText(this, "Geser garis putih ke sesudah waktu mulai", Toast.LENGTH_SHORT).show()
        return
    }
    o.endMs = p
    timingChanged()
}

internal fun MainActivity.showAlways(o: OverlayItem) {
    o.startMs = 0L
    o.endMs = 0L
    timingChanged()
}

internal fun MainActivity.timingChanged() {
    layer.setTime(trim.positionMs, false)
    updateInfo()
    autoSaveNow()
}

internal fun MainActivity.duplicateLayer(o: OverlayItem) {
    val copy = o.duplicate()
    copy.cx = (o.cx + 0.06f).coerceAtMost(1f)
    copy.cy = (o.cy + 0.06f).coerceAtMost(1f)
    layer.items.add(layer.items.indexOf(o) + 1, copy)
    refreshTints()
    selectLayer(copy)
    autoSaveNow()
}

internal fun MainActivity.moveLayer(o: OverlayItem, step: Int) {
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

internal fun MainActivity.removeLayer(o: OverlayItem) {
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
internal fun MainActivity.partLength(): Long = if (autocutOn) {
    (etDur.text.toString().toLongOrNull() ?: 150L).coerceAtLeast(10L) * 1000L
} else {
    Long.MAX_VALUE
}

internal fun MainActivity.timingOf(a: AudioItem) = AudioPlan.Timing(
    a.durMs, a.offsetMs, a.loop, a.perPart,
    AudioPlan.outOf(segs, a.startMs),
    if (a.endMs > 0L) AudioPlan.outOf(segs, a.endMs) else -1L,
    a.leadMs
)

/** Gambar ulang semua jalur lapisan dan audio di garis waktu. */
internal fun MainActivity.refreshTracks() {
    if (!trimReady || !layerReady) return
    val refs = ArrayList<Any>()
    refs.addAll(layer.items.asReversed())
    refs.addAll(audios)
    trackRefs = refs
    trim.tracks = refs.map { if (it is OverlayItem) layerTrack(it) else audioTrack(it as AudioItem) }
    val chosen: Any? = layer.sel ?: selAudio
    trim.selTrack = refs.indexOfFirst { it === chosen }
}

internal fun MainActivity.layerTrack(o: OverlayItem): TrimBar.Track {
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

internal fun MainActivity.layerEnd(o: OverlayItem): Long = if (o.endMs > 0L) o.endMs else durMs

/** Ketuk jalur: pilih. Ketuk lagi yang sudah terpilih: buka pengaturannya. */
internal fun MainActivity.tapTrack(i: Int) {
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

internal fun MainActivity.moveTrack(i: Int, ms: Long) {
    when (val ref = trackRefs.getOrNull(i)) {
        is OverlayItem -> moveLayerTime(ref, ms)
        is AudioItem -> moveAudio(ref, ms)
    }
}

internal fun MainActivity.trimTrack(i: Int, which: Int, ms: Long) {
    when (val ref = trackRefs.getOrNull(i)) {
        is OverlayItem -> trimLayer(ref, which, ms)
        is AudioItem -> trimAudio(ref, which, ms)
    }
}

internal fun MainActivity.layerTimeChanged() {
    layer.setTime(trim.positionMs, false)
    updateInfo()
}

internal fun MainActivity.moveLayerTime(o: OverlayItem, ms: Long) {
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
internal fun MainActivity.trimLayer(o: OverlayItem, which: Int, ms: Long) {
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

/** Titik potong di garis putih. null kalau garisnya di luar lapisan atau terlalu dekat ujung. */
internal fun MainActivity.cutPoint(from: Long, to: Long): Long? {
    val p = trim.positionMs
    if (p - from >= 300L && to - p >= 300L) return p
    Toast.makeText(this, "Geser garis putih ke tengah jalur yang mau dipotong", Toast.LENGTH_SHORT).show()
    return null
}

internal fun MainActivity.splitLayer(o: OverlayItem) {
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

/** Ikon Overlay hanya tampil setelah ada media utama. */
internal fun MainActivity.refreshOverlayBtn() {
    if (!ovBtnReady || !layerReady) return
    ovBtn.visibility = View.VISIBLE
    val n = layer.items.count { it.kind == 0 || it.kind == 3 }
    ovBadge.text = n.toString()
    ovBadge.visibility = if (n > 0) View.VISIBLE else View.GONE
    ovBtn.contentDescription = if (n > 0) "Overlay, $n lapis" else "Overlay"
}

internal fun MainActivity.openOverlay() {
    if (exporting) return
    if (videoUri == null) {
        Toast.makeText(this, "Tambah video utama dulu dengan tombol +", Toast.LENGTH_SHORT).show()
        return
    }
    pauseIfPlaying()
    openGallery(true) { picks -> addOverlayPicks(picks) }
}

/** Panel lama (daftar overlay aktif). Tidak dipakai lagi dari tombol Overlay. */
internal fun MainActivity.openOverlayOld() {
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
                openOverlayOld()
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

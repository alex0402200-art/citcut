package com.contoh.vidioeditor

import android.widget.Toast
import androidx.appcompat.app.AlertDialog

// Urutan klip dan mengosongkan proyek.
// Semua fungsi di sini adalah bagian dari MainActivity (extension).

/** Dialog untuk memajukan atau memundurkan klip yang sedang di garis putih. */
internal fun MainActivity.showClipOrder() {
    if (clips.size < 2) {
        Toast.makeText(this, "Tambah klip dulu lewat tombol +", Toast.LENGTH_SHORT).show()
        return
    }
    val k = clipAt(trim.positionMs)
    AlertDialog.Builder(this, R.style.CitcutDialog)
        .setTitle("Urutan klip ${k + 1} dari ${clips.size}")
        .setItems(arrayOf("Majukan (tukar dengan klip sebelumnya)", "Mundurkan (tukar dengan klip sesudahnya)")) { _, w ->
            moveClip(if (w == 0) -1 else 1)
        }
        .setNegativeButton("Batal", null)
        .show()
}

/** Menukar klip yang ada di garis putih dengan tetangganya. Semua waktu (bagian, lapisan, audio) ikut dipetakan. */
internal fun MainActivity.moveClip(dir: Int) {
    val p = trim.positionMs
    moveClipAt(clipAt(p), dir, p)
}

/** Memindahkan klip berkas nomor [from] ke nomor [to] (ditahan lalu diseret di garis waktu). */
internal fun MainActivity.moveClipTo(from: Int, to: Int) {
    if (clips.size < 2 || exporting) return
    if (from !in clips.indices || to !in clips.indices || from == to) return
    pauseIfPlaying()
    val dir = if (to > from) 1 else -1
    var k = from
    while (k != to) {
        moveClipAt(k, dir, clipStarts()[k])
        k += dir
    }
}

private fun MainActivity.moveClipAt(k: Int, dir: Int, p: Long) {
    if (clips.size < 2 || exporting) return
    pauseIfPlaying()
    val j = k + dir
    if (j !in clips.indices) {
        Toast.makeText(this, "Sudah di ujung", Toast.LENGTH_SHORT).show()
        return
    }
    val lo = minOf(k, j)
    val hi = lo + 1
    val starts = clipStarts()
    val sLo = starts[lo]
    val lLo = clips[lo].dur
    val sHi = starts[hi]
    val lHi = clips[hi].dur
    val tail = sHi + lHi

    // waktu awal / waktu akhir sesudah dua klip bertukar tempat
    fun fs(t: Long): Long = when {
        t < sLo -> t
        t < sHi -> t + lHi
        t < tail -> t - lLo
        else -> t
    }
    fun fe(t: Long): Long = when {
        t <= sLo -> t
        t <= sHi -> t + lHi
        t <= tail -> t - lLo
        else -> t
    }

    // bagian yang melintasi batas klip dipecah dulu supaya tiap potongan berada di satu klip
    val cuts = longArrayOf(sLo, sHi, tail)
    val pieces = ArrayList<LongArray>()
    for (sg in segs) {
        var a = sg[0]
        val sp = AudioPlan.speedPct(sg)
        var code = AudioPlan.trCode(sg)
        for (c in cuts) {
            if (c > a && c < sg[1]) {
                pieces.add(longArrayOf(a, c, sp, code))
                code = 0L
                a = c
            }
        }
        pieces.add(longArrayOf(a, sg[1], sp, code))
    }
    val mapped = pieces.map { longArrayOf(fs(it[0]), fe(it[1]), it[2], it[3]) }.sortedBy { it[0] }

    history.clear()
    redoStack.clear()
    refreshUndo()
    segs.clear()
    segs.addAll(mapped)

    for (o in layer.items) {
        o.startMs = fs(o.startMs)
        if (o.endMs > 0L) o.endMs = fe(o.endMs)
    }
    for (a in audios) {
        a.startMs = fs(a.startMs)
        if (a.endMs > 0L) a.endMs = fe(a.endMs)
    }

    val t = clips[lo]
    clips[lo] = clips[hi]
    clips[hi] = t
    videoUri = clips[0].uri
    trim.setSource(this, clips.map { it.uri })
    trim.setClipStarts(clipStarts())

    // garis putih ikut klip yang dipindah
    val newStart = if (k == lo) fs(sLo) else sLo
    val off = (p - starts[k]).coerceIn(0L, clips[clipAt(newStart)].dur)
    val np = newStart + off
    selSeg = -1
    trim.setPos(np)
    pv.reqSrc = np
    syncSegs()
    layer.refresh()
    showPos(np)
    saveProject()
}

/** Mengosongkan semua klip dan kembali ke keadaan awal (belum ada video). */
internal fun MainActivity.clearMedia() {
    pauseIfPlaying()
    pv.clear()
    clips.clear()
    trans.clear()
    segs.clear()
    history.clear()
    redoStack.clear()
    videoUri = null
    segsReady = false
    durMs = 0L
    selSeg = -1
    trim.durationMs = 0L
    trim.setSegments(segs, -1)
    trim.setSource(this, emptyList())
    trim.setClipStarts(longArrayOf(0L))
    trim.setPos(0L)
    trim.joins = BooleanArray(0)
    refreshUndo()
    updateBottom()
    updateInfo()
    nameText.text = "citcut"
    Toast.makeText(this, "Proyek dikosongkan. Tekan + untuk memilih video", Toast.LENGTH_SHORT).show()
}

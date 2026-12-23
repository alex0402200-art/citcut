package com.contoh.vidioeditor

import android.view.View
import org.json.JSONArray

/**
 * Kecepatan per bagian video. Tiap bagian di daftar potongan (segs) punya angka ketiga:
 * kecepatan dalam persen (100 = normal, 50 = setengah, 200 = dua kali).
 */
internal val SPEED_CHOICES = intArrayOf(25, 50, 75, 100, 150, 200, 300, 400)

/** "0,5x", "2x", "1,5x". */
internal fun speedTag(pct: Long): String {
    val whole = pct / 100L
    val rest = pct % 100L
    return if (rest == 0L) "${whole}x" else {
        val frac = (rest.toString().padStart(2, '0')).trimEnd('0')
        "$whole,${frac}x"
    }
}

internal fun segToJson(sg: LongArray): JSONArray {
    val a = JSONArray().put(sg[0]).put(sg[1])
    val code = AudioPlan.trCode(sg)
    if (AudioPlan.speedPct(sg) != 100L || code != 0L) a.put(AudioPlan.speedPct(sg))
    if (code != 0L) a.put(code)
    return a
}

/** Selalu tiga angka: awal, akhir, kecepatan (100 kalau proyek lama tidak menyimpannya). */
internal fun segFromJson(a: JSONArray): LongArray {
    val sp = if (a.length() > 2) a.optLong(2, 100L) else 100L
    val code = if (a.length() > 3) a.optLong(3, 0L) else 0L
    return longArrayOf(a.optLong(0), a.optLong(1), if (sp in 10L..1000L) sp else 100L,
        if (code in 1L until TransFx.defs.size.toLong()) code else 0L)
}

internal fun MainActivity.showSpeed(anchor: View) {
    val i = selSeg
    if (i < 0 || i >= segs.size) return
    val cur = AudioPlan.speedPct(segs[i]).toInt()
    val rows = SPEED_CHOICES.map { PickRow(Ikon.SPEED, speedTag(it.toLong())) }
    val at = SPEED_CHOICES.indexOf(cur).coerceAtLeast(0)
    showPopup(anchor, "speed", pickerView(rows, at) { k ->
        dismissPopup()
        applySpeed(i, SPEED_CHOICES[k])
    }, 8 * 40 + 24)
}

internal fun MainActivity.applySpeed(i: Int, pct: Int) {
    if (i < 0 || i >= segs.size) return
    if (AudioPlan.speedPct(segs[i]) == pct.toLong()) return
    pauseIfPlaying()
    pushHistory()
    val sg = segs[i]
    segs[i] = longArrayOf(sg[0], sg[1], pct.toLong(), AudioPlan.trCode(sg))
    curSpeedPct = 100L
    syncSegs()
    refreshTints()
    autoSaveNow()
}

/** Kecepatan sudah ada di resep GPU; tidak ada yang perlu disetel di pemutar. */
internal fun MainActivity.applySegSpeed(p: Long) {}

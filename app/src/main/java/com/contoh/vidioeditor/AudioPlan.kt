package com.contoh.vidioeditor

/**
 * Hitungan waktu musik dan rekaman. Dipakai sama persis oleh pratinjau, garis waktu, dan ekspor.
 *
 * "Waktu hasil" = waktu di video jadi (bagian yang dihapus sudah dibuang).
 * "Waktu asli" = waktu di video sumber (yang tampil di garis waktu).
 */
object AudioPlan {

    /**
     * [durMs] panjang file audio (0 = tidak diketahui), [offsetMs] bagian awal file yang dilewati,
     * [perPart] diputar dari awal di tiap potongan hasil. Kalau tidak, diputar sekali pada
     * rentang [startOut]..[endOut] waktu hasil ([endOut] -1 = tanpa batas).
     */
    class Timing(
        val durMs: Long,
        val offsetMs: Long,
        val loop: Boolean,
        val perPart: Boolean,
        val startOut: Long,
        val endOut: Long,
        /** Sisa potongan: posisi di dalam audio saat potongan ini mulai (tidak dipakai kalau [perPart]). */
        val lead: Long = 0L
    ) {
        /** Bagian awal yang dilewati, diabaikan kalau tidak menyisakan suara. */
        val offset: Long get() = if (durMs > 0L && offsetMs > durMs - 100L) 0L else maxOf(0L, offsetMs)

        /** Panjang audio yang bisa diputar. -1 = tidak diketahui. */
        val usable: Long get() = if (durMs > 0L) durMs - offset else -1L
    }

    /** Satu potongan hasil: diam [delayMs], lalu putar [clips] (rentang waktu di file audio) berurutan. */
    class Slice(val delayMs: Long, val clips: List<LongArray>)

    private const val MAX_CLIPS = 400

    /** Kecepatan potongan dalam persen (100 = normal). Potongan lama hanya punya dua angka. */
    fun speedPct(s: LongArray): Long = if (s.size > 2 && s[2] > 0L) s[2] else 100L

    /** Nomor transisi yang masuk di awal potongan [s] (0 = tanpa). Nomor = urutan di TransFx.defs. */
    fun trCode(s: LongArray): Long = if (s.size > 3 && s[3] > 0L) s[3] else 0L

    /** Lama potongan [s] di video jadi (sudah dihitung dengan kecepatannya). */
    fun outLen(s: LongArray): Long = lenOut(s[1] - s[0], speedPct(s))

    /** Panjang waktu asli [srcLen] jadi panjang waktu hasil pada kecepatan [pct] persen. */
    fun lenOut(srcLen: Long, pct: Long): Long = (srcLen * 100L + pct / 2L) / pct

    /** Waktu asli -> waktu hasil. */
    fun outOf(segs: List<LongArray>, srcMs: Long): Long {
        var out = 0L
        for (s in segs) {
            if (srcMs <= s[0]) break
            out += lenOut(minOf(srcMs, s[1]) - s[0], speedPct(s))
        }
        return out
    }

    /** Waktu hasil -> waktu asli. Lewat dari ujung = ujung bagian terakhir. */
    fun srcOf(segs: List<LongArray>, outMs: Long): Long {
        var left = maxOf(0L, outMs)
        for (s in segs) {
            val len = outLen(s)
            if (left < len) return minOf(s[1], s[0] + (left * speedPct(s) + 50L) / 100L)
            left -= len
        }
        return segs.lastOrNull()?.get(1) ?: 0L
    }

    /** Posisi di file audio yang harus terdengar pada waktu hasil [outMs]. null = diam. */
    fun fileMsAt(t: Timing, outMs: Long, partLen: Long): Long? {
        val skip = if (t.perPart) {
            outMs % maxOf(partLen, 1L)
        } else {
            if (outMs < t.startOut || (t.endOut >= 0L && outMs >= t.endOut)) return null
            outMs - t.startOut + t.lead
        }
        val use = t.usable
        if (use <= 0L) return t.offset + skip
        if (t.loop) return t.offset + skip % use
        return if (skip < use) t.offset + skip else null
    }

    /** Rencana suara untuk potongan hasil yang mulai di [partStart] sepanjang [partLen]. */
    fun slice(t: Timing, partStart: Long, partLen: Long): Slice? {
        val use = t.usable
        val from: Long
        var to: Long
        if (t.perPart) {
            from = partStart
            to = partStart + partLen
            if (!t.loop && use > 0L) to = minOf(to, partStart + use)
        } else {
            var end = if (t.endOut < 0L) Long.MAX_VALUE else t.endOut
            if (!t.loop && use > 0L) end = minOf(end, t.startOut + maxOf(use - t.lead, 0L))
            from = maxOf(t.startOut, partStart)
            to = minOf(end, partStart + partLen)
        }
        if (to - from < 100L) return null
        var skip = if (t.perPart) 0L else from - t.startOut + t.lead
        var rest = to - from
        val clips = ArrayList<LongArray>()
        if (use <= 0L) {
            clips.add(longArrayOf(t.offset + skip, t.offset + skip + rest))
        } else {
            if (t.loop) skip %= use
            while (rest > 0L && clips.size < MAX_CLIPS) {
                val take = minOf(rest, use - skip)
                if (take <= 0L) break
                if (take >= 40L) clips.add(longArrayOf(t.offset + skip, t.offset + skip + take))
                rest -= take
                skip = 0L
                if (!t.loop) break
            }
        }
        if (clips.isEmpty()) return null
        return Slice(from - partStart, clips)
    }

    /** Waktu hasil tempat suara berhenti sendiri atau dihentikan. null = sampai ujung video. */
    fun endOf(t: Timing): Long? {
        var end = if (t.endOut < 0L) Long.MAX_VALUE else t.endOut
        if (!t.loop && t.usable > 0L) end = minOf(end, t.startOut + maxOf(t.usable - t.lead, 0L))
        return if (end == Long.MAX_VALUE) null else end
    }

    /** Nama file hasil yang aman untuk semua folder. */
    fun cleanName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim { it.isWhitespace() || it == '.' }.replace(Regex("\\s+"), "_").take(60)

    fun splitParts(segs: List<LongArray>, seg: Long): List<List<LongArray>> {
        val out = mutableListOf<MutableList<LongArray>>()
        var cur = mutableListOf<LongArray>()
        var curLen = 0L
        for (sg in segs) {
            var s = sg[0]
            val e = sg[1]
            val sp = AudioPlan.speedPct(sg)
            val code = AudioPlan.trCode(sg)
            while (s < e) {
                // ruang di potongan hasil dihitung dalam waktu hasil, lalu diubah ke waktu asli
                val roomSrc = ((seg - curLen) * sp + 50L) / 100L
                val take = minOf(roomSrc, e - s).coerceAtLeast(1L)
                val piece = longArrayOf(s, s + take, sp, if (s == sg[0]) code else 0L)
                cur.add(piece)
                curLen += AudioPlan.outLen(piece)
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
}

package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.widget.OverScroller
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Timeline ala CapCut. Garis putih posisi tetap di tengah, yang bergeser adalah videonya.
 * Geser dengan satu jari (bisa diluncurkan), cubit dengan dua jari untuk zoom,
 * ketuk sebuah bagian untuk memilihnya, lalu tarik pegangan putih di ujung awal atau akhir untuk memotong.
 */
class TrimBar(ctx: Context) : View(ctx) {
    var durationMs = 1L
        set(v) {
            field = maxOf(v, 1L)
            positionMs = positionMs.coerceIn(0L, field)
            invalidate()
        }
    var positionMs = 0L
    var audioLabel = "Suara asli"
        set(v) {
            field = v
            invalidate()
        }

    /** Bagian video yang dipakai: pasangan [awal, akhir] dalam milidetik. */
    var segs: List<LongArray> = emptyList()
    var selIdx = -1

    var onSeek: ((Long) -> Unit)? = null
    var onSelect: ((Int) -> Unit)? = null
    var onAudioTap: (() -> Unit)? = null
    /** Tombol speaker di jalur suara asli. */
    var onMuteTap: (() -> Unit)? = null
    var muted = false
        set(v) {
            field = v
            invalidate()
        }
    private var audioTopY = 0f
    private var audioBotY = 0f
    var onTrimStart: (() -> Unit)? = null

    /** (indeks bagian, awal baru, akhir baru, 1 = ujung awal / 2 = ujung akhir) */
    var onTrim: ((Int, Long, Long, Int) -> Unit)? = null
    var onTrimEnd: (() -> Unit)? = null

    /** Satu jalur audio tambahan. Waktunya waktu video asli. [fixed] = tidak bisa digeser. */
    class Track(val start: Long, val end: Long, val label: String, val color: Int, val fixed: Boolean)

    var tracks: List<Track> = emptyList()
        set(v) {
            field = v
            laneScroll = laneScroll.coerceIn(0f, maxScroll())
            invalidate()
        }
    var selTrack = -1
        set(v) {
            val changed = v != field
            field = v
            if (changed) showLane(v)
            invalidate()
        }

    /** Tinggi garis waktu di layar. Jalur yang tidak muat bisa digulung ke atas dan bawah. */
    var viewHeight = 0
        set(v) {
            field = v
            requestLayout()
        }
    private var laneScroll = 0f
    private var startScroll = 0f
    private var downY = 0f

    /** Jalur audio diketuk (-1 = ketuk tempat kosong di area jalur). */
    var onTrackTap: ((Int) -> Unit)? = null

    /** Gambar ikon speaker kecil; dicoret kalau disenyapkan. */
    private fun drawSpeaker(c: Canvas, cx: Float, cy: Float, h: Float, off: Boolean) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        val sp = Path()
        sp.moveTo(cx - h * 0.9f, cy - h * 0.35f)
        sp.lineTo(cx - h * 0.4f, cy - h * 0.35f)
        sp.lineTo(cx + h * 0.15f, cy - h * 0.85f)
        sp.lineTo(cx + h * 0.15f, cy + h * 0.85f)
        sp.lineTo(cx - h * 0.4f, cy + h * 0.35f)
        sp.lineTo(cx - h * 0.9f, cy + h * 0.35f)
        sp.close()
        c.drawPath(sp, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * dp
        paint.strokeCap = Paint.Cap.ROUND
        if (off) {
            c.drawLine(cx + h * 0.45f, cy - h * 0.4f, cx + h * 1.05f, cy + h * 0.4f, paint)
            c.drawLine(cx + h * 0.45f, cy + h * 0.4f, cx + h * 1.05f, cy - h * 0.4f, paint)
        } else {
            c.drawArc(RectF(cx - h * 0.2f, cy - h * 0.5f, cx + h * 0.8f, cy + h * 0.5f), -50f, 100f, false, paint)
            c.drawArc(RectF(cx - h * 0.35f, cy - h * 0.9f, cx + h * 1.2f, cy + h * 0.9f), -50f, 100f, false, paint)
        }
        paint.style = Paint.Style.FILL
    }
    var onTrackMove: ((Int, Long) -> Unit)? = null
    /** Ujung jalur ditarik: (nomor jalur, 1 = ujung awal / 2 = ujung akhir, waktu baru). */
    var onTrackTrim: ((Int, Int, Long) -> Unit)? = null
    var onTrackDragEnd: (() -> Unit)? = null

    /** Tombol bulat di sambungan antar klip. joins[i] = sambungan klip i dan i+1 sudah punya transisi. */
    var joins: BooleanArray = BooleanArray(0)
        set(v) {
            field = v
            invalidate()
        }
    var onJoinTap: ((Int) -> Unit)? = null

    private val dp = resources.displayMetrics.density
    private var pps = 6f * dp // piksel per detik
    private val minPps = 0.12f * dp
    private val maxPps = 60f * dp
    private val rulerH = 18f * dp
    private val trackH = 40f * dp
    private val gap = 4f * dp
    private val audioH = 18f * dp
    private val baseH = rulerH + trackH + gap + audioH + 8f * dp
    private val laneH = 28f * dp
    private val laneGap = 4f * dp
    private val tileW = 40f * dp
    private val handleW = 14f * dp
    private val slop = 8f * dp

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rulerTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 9f * dp
        color = Color.parseColor("#9AA5B1")
    }
    private val spdTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * dp
        color = Color.WHITE
        isFakeBoldText = true
    }
    private val labelTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * dp
        color = Color.WHITE
    }

    // gambar kecil video
    private val cache = LruCache<Long, Bitmap>(80)
    private val pending = HashSet<Long>()
    private val failed = HashSet<Long>()
    private val exec = Executors.newSingleThreadExecutor()
    @Volatile private var retrievers: List<MediaMetadataRetriever?> = emptyList()
    @Volatile private var stillThumbs: List<Bitmap?> = emptyList()
    /** Awal tiap klip di sumbu waktu gabungan (ms). */
    @Volatile private var clipStarts = longArrayOf(0L)
    private var thumbW = 160
    private var thumbH = 120
    private var gen = 0

    @Volatile
    private var wanted: Set<Long> = emptySet()

    // sentuhan
    private val noneM = 0
    private val panM = 1
    private val startM = 2
    private val endM = 3
    private val moveM = 4
    private val laneStartM = 5
    private val laneEndM = 6
    private val scrollM = 7
    private val reorderM = 8
    private var mode = noneM

    /** Tahan klip lalu seret ke klip lain: (dari, ke) memakai nomor klip berkas, mulai 0. */
    var onReorder: ((Int, Int) -> Unit)? = null
    private var reorderFrom = -1
    private var dragX = 0f

    private fun clipIndexAt(t: Long): Int {
        val st = clipStarts
        var ci = 0
        for (k in st.indices) if (st[k] <= t) ci = k
        return ci
    }

    /** Rentang x klip berkas ke-[ci] di layar (hanya bagian yang dipakai), atau null. */
    private fun clipExtent(ci: Int): FloatArray? {
        val st = clipStarts
        if (ci !in st.indices) return null
        val lo = st[ci]
        val hi = if (ci + 1 < st.size) st[ci + 1] else durationMs
        var a = Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        for (sg in segs) {
            if (sg[1] > lo && sg[0] < hi) {
                a = minOf(a, vx(maxOf(sg[0], lo)))
                b = maxOf(b, vx(minOf(sg[1], hi)))
            }
        }
        return if (a <= b) floatArrayOf(a, b) else null
    }

    private val longPressRun = Runnable {
        if (mode == panM && !moved && !pinching && clipStarts.size > 1) {
            val ci = clipIndexAt(timeAt(downX))
            if (clipExtent(ci) != null) {
                reorderFrom = ci
                dragX = downX
                mode = reorderM
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                postOnAnimation(autoRun)
                invalidate()
            }
        }
    }

    // saat menyeret dekat tepi layar, garis waktu ikut bergulir
    private val autoRun: Runnable = object : Runnable {
        override fun run() {
            if (mode != reorderM) return
            val edge = 44f * dp
            val dir = when {
                dragX < edge -> -1
                dragX > width - edge -> 1
                else -> 0
            }
            if (dir != 0) {
                val d = dOf(positionMs) + (dir * 12f * dp / pps * 1000f).toLong()
                positionMs = uOf(d.coerceIn(0L, totalD()))
                onSeek?.invoke(positionMs)
                invalidate()
            }
            postOnAnimation(this)
        }
    }

    private fun drawReorder(c: Canvas) {
        val top = rulerH
        val bot = rulerH + trackH
        clipExtent(reorderFrom)?.let { e ->
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(140, 0, 0, 0)
            c.drawRect(e[0], top, e[1], bot, paint)
        }
        val tgt = clipIndexAt(timeAt(dragX))
        if (tgt != reorderFrom) {
            clipExtent(tgt)?.let { e ->
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.5f * dp
                paint.color = Color.parseColor("#00C2FF")
                c.drawRect(e[0], top, e[1], bot, paint)
                paint.style = Paint.Style.FILL
            }
        }
        val w = 70f * dp
        val r = RectF(dragX - w / 2f, top + 4f * dp, dragX + w / 2f, bot - 4f * dp)
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(225, 0, 194, 255)
        c.drawRoundRect(r, 8f * dp, 8f * dp, paint)
        paint.color = Color.BLACK
        paint.textSize = 12f * dp
        paint.textAlign = Paint.Align.CENTER
        c.drawText("Klip ${reorderFrom + 1}", r.centerX(), r.centerY() + 4f * dp, paint)
        paint.textAlign = Paint.Align.LEFT
    }
    private var downX = 0f
    private var startPos = 0L
    private var startD = 0L
    private var trimOrig = 0L
    private var grabOff = 0L
    private var moved = false
    private var pinching = false
    private var vt: VelocityTracker? = null
    private val scroller = OverScroller(ctx)

    private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            pps = (pps * d.scaleFactor).coerceIn(minPps, maxPps)
            invalidate()
            return true
        }
    })

    override fun onMeasure(w: Int, h: Int) {
        val total = if (viewHeight > 0) viewHeight else baseH.toInt()
        setMeasuredDimension(MeasureSpec.getSize(w), total)
    }

    // Garis waktu digambar menurut waktu hasil: bagian yang dihapus merapat dan kecepatan ikut memanjang atau memendekkan.
    private fun dOf(ms: Long): Long = AudioPlan.outOf(segs, ms)

    private fun uOf(d: Long): Long = AudioPlan.srcOf(segs, d)

    private fun totalD(): Long = maxOf(1L, AudioPlan.outOf(segs, durationMs))

    private fun vx(ms: Long): Float = width / 2f + (dOf(ms) - dOf(positionMs)) / 1000f * pps

    private fun timeAt(viewX: Float): Long =
        uOf(dOf(positionMs) + ((viewX - width / 2f) / pps * 1000f).toLong())

    /** Batas atas area jalur tambahan. */
    private fun laneArea(): Float = rulerH + trackH + gap + audioH + laneGap / 2f

    private fun laneTop(i: Int): Float = laneArea() + laneGap / 2f + i * (laneH + laneGap) - laneScroll

    private fun maxScroll(): Float =
        maxOf(0f, tracks.size * (laneH + laneGap) - (height - laneArea() - 4f * dp))

    private fun showLane(i: Int) {
        if (i !in tracks.indices || height <= 0) return
        val top = i * (laneH + laneGap)
        val room = height - laneArea() - 4f * dp
        if (top < laneScroll) laneScroll = top
        else if (top + laneH + laneGap > laneScroll + room) laneScroll = top + laneH + laneGap - room
        laneScroll = laneScroll.coerceIn(0f, maxScroll())
    }

    /** Nomor jalur di ketinggian [y], atau -1. */
    private fun laneAt(y: Float): Int {
        if (tracks.isEmpty() || y < laneArea()) return -1
        val pos = y - laneArea() + laneScroll
        val i = (pos / (laneH + laneGap)).toInt()
        return if (i in tracks.indices) i else -1
    }

    /** Nomor sambungan klip yang kena sentuhan (0 = antara klip 1 dan 2), atau -1. */
    private fun joinHit(x: Float, y: Float): Int {
        if (y > rulerH + trackH + 4f * dp || y < 0f) return -1
        for (i in 1 until segs.size) {
            if (joinShown(i) && abs(x - vx(segs[i][0])) <= 18f * dp) return i - 1
        }
        return -1
    }

    /** Tombol transisi di sambungan antara potongan [i]-1 dan [i]. Disembunyikan di dekat pegangan potongan terpilih dan kalau terlalu sempit. */
    private fun joinShown(i: Int): Boolean {
        if (i < 1 || i >= segs.size) return false
        if (selIdx == i || selIdx == i - 1) return false
        val wPrev = vx(segs[i - 1][1]) - vx(segs[i - 1][0])
        val wCur = vx(segs[i][1]) - vx(segs[i][0])
        return wPrev >= 18f * dp || wCur >= 18f * dp
    }

    private fun onBlock(i: Int, x: Float): Boolean =
        x >= vx(tracks[i].start) - 8f * dp && x <= maxOf(vx(tracks[i].end), vx(tracks[i].start) + 6f * dp) + 8f * dp

    fun setSegments(list: List<LongArray>, sel: Int) {
        segs = list.map { it.copyOf() }
        selIdx = sel
        invalidate()
    }

    fun setPos(ms: Long) {
        positionMs = ms.coerceIn(0L, durationMs)
        invalidate()
    }

    fun setClipStarts(starts: LongArray) {
        clipStarts = starts
    }

    fun setSource(ctx: Context, uris: List<Uri>) {
        gen++
        val g = gen
        cache.evictAll()
        pending.clear()
        failed.clear()
        invalidate()
        exec.execute {
            val list = ArrayList<MediaMetadataRetriever?>()
            val sts = ArrayList<Bitmap?>()
            try {
                for (old in retrievers) {
                    try {
                        old?.release()
                    } catch (_: Exception) {
                    }
                }
                for ((n, uri) in uris.withIndex()) {
                    if (Still.isStill(ctx, uri)) {
                        val sb = Still.bitmap(ctx, uri, 240)
                        sts.add(sb)
                        list.add(null)
                        if (n == 0 && sb != null) {
                            thumbH = 100
                            thumbW = maxOf(1, sb.width * 100 / maxOf(sb.height, 1))
                        }
                        continue
                    }
                    sts.add(null)
                    val r = try {
                        MediaMetadataRetriever().also { it.setDataSource(ctx, uri) }
                    } catch (e: Exception) {
                        null
                    }
                    list.add(r)
                    if (n == 0 && r != null) {
                        var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 16
                        var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 9
                        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
                        if (rot == 90 || rot == 270) {
                            val t = w
                            w = h
                            h = t
                        }
                        val th = 100
                        thumbH = th
                        thumbW = maxOf(1, w * th / maxOf(h, 1))
                    }
                }
            } catch (e: Exception) {
            }
            retrievers = list
            stillThumbs = sts
            post { if (g == gen) invalidate() }
        }
    }

    fun release() {
        exec.execute {
            for (r in retrievers) {
                try {
                    r?.release()
                } catch (e: Exception) {
                }
            }
            retrievers = emptyList()
        }
        exec.shutdown()
    }

    private fun request(key: Long) {
        if (key in pending || key in failed) return
        pending.add(key)
        val g = gen
        exec.execute {
            var b: Bitmap? = null
            val starts = clipStarts
            var ci = 0
            for (k in starts.indices) if (starts[k] <= key * 1000L) ci = k
            val r = retrievers.getOrNull(ci)
            val still = stillThumbs.getOrNull(ci)
            if (still != null) {
                b = Bitmap.createScaledBitmap(still, thumbW, thumbH, true)
            } else if (r != null && key in wanted) {
                try {
                    b = r.getScaledFrameAtTime(
                        (key * 1000L - starts[ci]).coerceAtLeast(0L) * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC, thumbW, thumbH
                    )
                } catch (e: Exception) {
                }
            }
            val skipped = r != null && still == null && key !in wanted
            post {
                if (g == gen) {
                    pending.remove(key)
                    if (b != null) {
                        cache.put(key, b)
                        invalidate()
                    } else if (!skipped) {
                        failed.add(key)
                    }
                    if (skipped) invalidate()
                }
            }
        }
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    private fun drawRuler(c: Canvas) {
        val steps = longArrayOf(1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600)
        var step = steps.last()
        for (s in steps) {
            if (s * pps >= 64f * dp) {
                step = s
                break
            }
        }
        val halfSec = width / 2f / pps
        val dpos = dOf(positionMs)
        val leftSec = dpos / 1000f - halfSec
        val rightSec = dpos / 1000f + halfSec
        var t = maxOf(0L, (leftSec / step).toLong() - 1) * step
        paint.style = Paint.Style.FILL
        while (t <= rightSec + step && t <= totalD() / 1000L + step) {
            val x = width / 2f + (t * 1000L - dpos) / 1000f * pps
            paint.color = Color.parseColor("#5C6772")
            c.drawRect(x, rulerH - 6f * dp, x + dp, rulerH - 1f * dp, paint)
            c.drawText(fmt(t * 1000L), x + 3f * dp, 11f * dp, rulerTxt)
            c.drawCircle(x + step * pps / 2f, rulerH - 3.5f * dp, dp * 0.8f, paint)
            t += step
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val trackTop = rulerH
        val trackBot = rulerH + trackH
        val aTop = trackBot + gap
        val aBot = aTop + audioH
        audioTopY = aTop
        audioBotY = aBot
        val dpos = dOf(positionMs)
        val posPx = dpos / 1000f * pps

        drawRuler(c)

        // jalur dasar seluruh video (bagian yang dihapus tampak kosong)
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#1A222B")
        c.drawRoundRect(RectF(vx(0L), trackTop, vx(durationMs), trackBot), 5f * dp, 5f * dp, paint)

        val want = HashSet<Long>()
        val firstTile = ((posPx - w / 2f) / tileW).toInt().coerceAtLeast(0)
        val lastTile = ((posPx + w / 2f) / tileW).toInt()

        var acc = 0L
        for ((i, sg) in segs.withIndex()) {
            val dS = acc
            val len = AudioPlan.outLen(sg)
            acc += len
            val dE = acc
            val l = w / 2f + (dS - dpos) / 1000f * pps
            val r = w / 2f + (dE - dpos) / 1000f * pps
            if (r < -handleW || l > w + handleW) continue
            val sp = AudioPlan.speedPct(sg)

            // gambar kecil, dipotong sesuai bagian
            c.save()
            c.clipRect(l, trackTop, r, trackBot)
            val segStartPx = dS / 1000f * pps
            val segEndPx = dE / 1000f * pps
            val tFrom = maxOf(firstTile, (segStartPx / tileW).toInt())
            val tTo = minOf(lastTile, (segEndPx / tileW).toInt())
            for (idx in tFrom..tTo) {
                val left = w / 2f + (idx * tileW - posPx)
                // tengah gambar kecil (waktu hasil) -> waktu asli di bagian ini
                val dms = ((idx + 0.5f) * tileW / pps * 1000f).toLong().coerceIn(dS, maxOf(dS, dE - 1L))
                val srcMs = sg[0] + (dms - dS) * sp / 100L
                val key = (srcMs / 1000L).coerceAtMost(maxOf(0L, durationMs / 1000L - 1L))
                want.add(key)
                val b = cache.get(key)
                if (b != null) {
                    val bw = b.width
                    val bh = b.height
                    val ta = tileW / trackH
                    val ba = bw.toFloat() / bh
                    val src = if (ba > ta) {
                        val nw = (bh * ta).toInt().coerceIn(1, bw)
                        Rect((bw - nw) / 2, 0, (bw - nw) / 2 + nw, bh)
                    } else {
                        val nh = (bw / ta).toInt().coerceIn(1, bh)
                        Rect(0, (bh - nh) / 2, bw, (bh - nh) / 2 + nh)
                    }
                    c.drawBitmap(b, src, RectF(left, trackTop, left + tileW, trackBot), null)
                } else {
                    request(key)
                }
            }
            c.restore()

            // penanda kecepatan, mis. "2x"
            val spd = AudioPlan.speedPct(sg)
            if (spd != 100L && r - l > 26f * dp) {
                val tag = speedTag(spd)
                val tw = spdTxt.measureText(tag)
                paint.style = Paint.Style.FILL
                paint.color = Color.parseColor("#CC000000")
                c.drawRoundRect(RectF(l + 3f * dp, trackTop + 3f * dp, l + 9f * dp + tw, trackTop + 17f * dp), 4f * dp, 4f * dp, paint)
                c.drawText(tag, l + 6f * dp, trackTop + 14f * dp, spdTxt)
            }

            // garis pemisah di titik potong yang bersambung
            if (i > 0) {
                paint.color = Color.parseColor("#0E0E10")
                c.drawRect(l - 1.5f * dp, trackTop, l + 1.5f * dp, aBot, paint)
            }

            // jalur suara
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#1B3A57")
            c.drawRoundRect(RectF(l, aTop, r, aBot), 5f * dp, 5f * dp, paint)
            c.save()
            c.clipRect(l, aTop, r, aBot)
            c.drawText(
                "♪ $audioLabel", maxOf(l, 0f) + 6f * dp,
                aTop + audioH / 2f + labelTxt.textSize * 0.35f, labelTxt
            )
            c.restore()
            if (i == 0) {
                // tombol senyapkan, tetap di kiri layar
                val chip = RectF(4f * dp, aTop, 4f * dp + 30f * dp, aBot)
                paint.style = Paint.Style.FILL
                paint.color = if (muted) Color.parseColor("#7A2A2A") else Color.parseColor("#0F2438")
                c.drawRoundRect(chip, 5f * dp, 5f * dp, paint)
                drawSpeaker(c, chip.centerX(), chip.centerY(), 7f * dp, muted)
            }

            // bingkai tipis untuk klip yang belum dipilih
            if (i != selIdx) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1f * dp
                paint.color = Color.argb(150, 255, 255, 255)
                c.drawRect(l, trackTop, r, trackBot, paint)
                paint.style = Paint.Style.FILL
            }
            // bingkai tebal dan pegangan awal / akhir untuk bagian yang dipilih
            if (i == selIdx) {
                paint.style = Paint.Style.FILL
                paint.color = Color.WHITE
                c.drawRect(l, trackTop - 2f * dp, r, trackTop, paint)
                c.drawRect(l, trackBot, r, trackBot + 2f * dp, paint)
                c.drawRoundRect(
                    RectF(l - handleW, trackTop - 2f * dp, l, trackBot + 2f * dp), 5f * dp, 5f * dp, paint
                )
                c.drawRoundRect(
                    RectF(r, trackTop - 2f * dp, r + handleW, trackBot + 2f * dp), 5f * dp, 5f * dp, paint
                )
                paint.color = Color.parseColor("#3A434D")
                val midY = (trackTop + trackBot) / 2f
                c.drawRect(l - handleW / 2f - dp, midY - 7f * dp, l - handleW / 2f + dp, midY + 7f * dp, paint)
                c.drawRect(r + handleW / 2f - dp, midY - 7f * dp, r + handleW / 2f + dp, midY + 7f * dp, paint)
            }
        }
        wanted = want

        // tombol transisi di tiap sambungan antar potongan
        for (k in 1 until segs.size) {
            if (!joinShown(k)) continue
            val cx = vx(segs[k][0])
            if (cx < -14f * dp || cx > w + 14f * dp) continue
            val cy = (trackTop + trackBot) / 2f
            val on = (k - 1) < joins.size && joins[k - 1]
            paint.style = Paint.Style.FILL
            paint.color = if (on) Color.parseColor("#00C2FF") else Color.WHITE
            c.drawCircle(cx, cy, 12f * dp, paint)
            paint.style = Paint.Style.STROKE
            paint.color = Color.parseColor("#0E0E10")
            paint.strokeWidth = 1.6f * dp
            paint.strokeCap = Paint.Cap.ROUND
            val a = 5f * dp
            c.drawLine(cx - a, cy - 2.5f * dp, cx + a, cy - 2.5f * dp, paint)
            c.drawLine(cx + a, cy - 2.5f * dp, cx + a - 2.5f * dp, cy - 5f * dp, paint)
            c.drawLine(cx + a, cy - 2.5f * dp, cx + a - 2.5f * dp, cy, paint)
            c.drawLine(cx + a, cy + 2.5f * dp, cx - a, cy + 2.5f * dp, paint)
            c.drawLine(cx - a, cy + 2.5f * dp, cx - a + 2.5f * dp, cy, paint)
            c.drawLine(cx - a, cy + 2.5f * dp, cx - a + 2.5f * dp, cy + 5f * dp, paint)
            paint.style = Paint.Style.FILL
        }

        // jalur lapisan dan audio tambahan
        c.save()
        c.clipRect(0f, laneArea(), w, height.toFloat())
        for ((i, tr) in tracks.withIndex()) {
            val l = vx(tr.start)
            val r = maxOf(vx(tr.end), l + 6f * dp)
            val top = laneTop(i)
            if (r < -handleW || l > w + handleW || top > height || top + laneH < laneArea()) continue
            paint.style = Paint.Style.FILL
            paint.color = tr.color
            c.drawRoundRect(RectF(l, top, r, top + laneH), 5f * dp, 5f * dp, paint)
            c.save()
            c.clipRect(l, top, r, top + laneH)
            c.drawText(tr.label, maxOf(l, 0f) + 6f * dp, top + laneH / 2f + labelTxt.textSize * 0.35f, labelTxt)
            c.restore()
            if (i == selTrack) {
                paint.color = Color.WHITE
                c.drawRect(l, top, r, top + 2f * dp, paint)
                c.drawRect(l, top + laneH - 2f * dp, r, top + laneH, paint)
                if (!tr.fixed) {
                    // pegangan untuk menarik ujung awal dan akhir
                    c.drawRoundRect(RectF(l - handleW, top, l, top + laneH), 4f * dp, 4f * dp, paint)
                    c.drawRoundRect(RectF(r, top, r + handleW, top + laneH), 4f * dp, 4f * dp, paint)
                    paint.color = Color.parseColor("#3A434D")
                    val mid = top + laneH / 2f
                    c.drawRect(l - handleW / 2f - dp, mid - 6f * dp, l - handleW / 2f + dp, mid + 6f * dp, paint)
                    c.drawRect(r + handleW / 2f - dp, mid - 6f * dp, r + handleW / 2f + dp, mid + 6f * dp, paint)
                }
            }
        }
        c.restore()

        if (mode == reorderM) drawReorder(c)

        // garis putih posisi, tetap di tengah
        val px = w / 2f
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawRect(px - dp, 1f * dp, px + dp, height - 1f * dp, paint)
        c.drawCircle(px, 3f * dp, 3.5f * dp, paint)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            positionMs = uOf((scroller.currX / pps * 1000f).toLong().coerceIn(0L, totalD()))
            onSeek?.invoke(positionMs)
            invalidate()
            postInvalidateOnAnimation()
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        if (scaler.isInProgress || e.pointerCount > 1) {
            pinching = true
            removeCallbacks(longPressRun)
            mode = noneM
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        val minLen = 300L
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                scroller.abortAnimation()
                vt?.recycle()
                vt = VelocityTracker.obtain()
                vt?.addMovement(e)
                downX = e.x
                startPos = positionMs
                startD = dOf(positionMs)
                moved = false
                pinching = false
                mode = panM

                // pegangan ujung awal / akhir dari bagian yang dipilih
                if (selIdx in segs.indices && e.y < rulerH + trackH + 6f * dp) {
                    val sg = segs[selIdx]
                    val hl = vx(sg[0]) - handleW / 2f
                    val hr = vx(sg[1]) + handleW / 2f
                    val reach = 22f * dp
                    val dl = abs(e.x - hl)
                    val dr = abs(e.x - hr)
                    if (dl <= dr && dl < reach) {
                        mode = startM
                        trimOrig = sg[0]
                        onTrimStart?.invoke()
                    } else if (dr < dl && dr < reach) {
                        mode = endM
                        trimOrig = sg[1]
                        onTrimStart?.invoke()
                    }
                }
                removeCallbacks(longPressRun)
                if (mode == panM && e.y >= rulerH && e.y <= rulerH + trackH && clipStarts.size > 1) {
                    postDelayed(longPressRun, 450L)
                }
                // jalur yang sudah dipilih bisa digeser dan ditarik ujungnya
                downY = e.y
                startScroll = laneScroll
                val lane = laneAt(e.y)
                if (lane >= 0 && lane == selTrack && !tracks[lane].fixed) {
                    val tr = tracks[lane]
                    val hl = vx(tr.start) - handleW / 2f
                    val hr = maxOf(vx(tr.end), vx(tr.start) + 6f * dp) + handleW / 2f
                    val reach = 18f * dp
                    val dl = abs(e.x - hl)
                    val dr = abs(e.x - hr)
                    if (dl <= dr && dl < reach) {
                        mode = laneStartM
                        grabOff = timeAt(e.x) - tr.start
                    } else if (dr < dl && dr < reach) {
                        mode = laneEndM
                        grabOff = timeAt(e.x) - tr.end
                    } else if (onBlock(lane, e.x)) {
                        mode = moveM
                        grabOff = timeAt(e.x) - tr.start
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinching) return true
                vt?.addMovement(e)
                // geser tegak di area jalur = menggulung daftar jalur
                if (!moved && (mode == panM || mode == moveM) && downY >= laneArea() && maxScroll() > 0f &&
                    abs(e.y - downY) > slop && abs(e.y - downY) > abs(e.x - downX)
                ) {
                    mode = scrollM
                    moved = true
                }
                when (mode) {
                    scrollM -> {
                        laneScroll = (startScroll - (e.y - downY)).coerceIn(0f, maxScroll())
                        invalidate()
                    }
                    laneStartM, laneEndM -> {
                        if (!moved && abs(e.x - downX) > slop / 2f) moved = true
                        if (moved && selTrack in tracks.indices) {
                            val which = if (mode == laneStartM) 1 else 2
                            onTrackTrim?.invoke(selTrack, which, (timeAt(e.x) - grabOff).coerceIn(0L, durationMs))
                        }
                    }
                    startM -> {
                        val sg = segs[selIdx]
                        val minS = if (selIdx > 0) segs[selIdx - 1][1] else 0L
                        val dv = ((e.x - downX) / pps * 1000f * AudioPlan.speedPct(sg) / 100f).toLong()
                        val ns = (trimOrig + dv).coerceIn(minS, sg[1] - minLen)
                        segs[selIdx][0] = ns
                        onTrim?.invoke(selIdx, ns, sg[1], 1)
                        invalidate()
                    }
                    endM -> {
                        val sg = segs[selIdx]
                        val maxE = if (selIdx < segs.size - 1) segs[selIdx + 1][0] else durationMs
                        val dv = ((e.x - downX) / pps * 1000f * AudioPlan.speedPct(sg) / 100f).toLong()
                        val ne = (trimOrig + dv).coerceIn(sg[0] + minLen, maxE)
                        segs[selIdx][1] = ne
                        onTrim?.invoke(selIdx, sg[0], ne, 2)
                        invalidate()
                    }
                    moveM -> {
                        if (!moved && abs(e.x - downX) > slop) moved = true
                        if (moved && selTrack in tracks.indices) {
                            val ns = (timeAt(e.x) - grabOff).coerceIn(0L, maxOf(durationMs - 300L, 0L))
                            onTrackMove?.invoke(selTrack, ns)
                        }
                    }
                    reorderM -> {
                        dragX = e.x
                        invalidate()
                    }
                    panM -> {
                        if (!moved && abs(e.x - downX) > slop) {
                            moved = true
                            removeCallbacks(longPressRun)
                        }
                        if (moved) {
                            positionMs = uOf((startD - (e.x - downX) / pps * 1000f).toLong().coerceIn(0L, totalD()))
                            onSeek?.invoke(positionMs)
                            invalidate()
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasPinch = pinching
                val m = mode
                pinching = false
                mode = noneM
                removeCallbacks(longPressRun)
                parent?.requestDisallowInterceptTouchEvent(false)
                if (m == reorderM) {
                    val to = clipIndexAt(timeAt(e.x))
                    val from = reorderFrom
                    reorderFrom = -1
                    invalidate()
                    if (e.actionMasked == MotionEvent.ACTION_UP && from >= 0 && to != from) onReorder?.invoke(from, to)
                } else if (m == startM || m == endM) {
                    onTrimEnd?.invoke()
                } else if (m == moveM || m == laneStartM || m == laneEndM) {
                    if (moved) onTrackDragEnd?.invoke()
                    else if (!wasPinch && e.actionMasked == MotionEvent.ACTION_UP) onTrackTap?.invoke(selTrack)
                } else if (m == scrollM) {
                    invalidate()
                } else if (!wasPinch && e.actionMasked == MotionEvent.ACTION_UP) {
                    val jh = if (moved) -1 else joinHit(e.x, e.y)
                    if (jh >= 0) {
                        onJoinTap?.invoke(jh)
                    } else if (!moved && tracks.isNotEmpty() && e.y >= laneArea()) {
                        val lane = laneAt(e.y)
                        selTrack = if (lane >= 0 && onBlock(lane, e.x)) lane else -1
                        onTrackTap?.invoke(selTrack)
                        invalidate()
                    } else if (!moved && e.y >= audioTopY - 4f * dp && e.y <= audioBotY + 1.5f * dp && e.x < 52f * dp) {
                        onMuteTap?.invoke()
                    } else if (!moved && e.y >= audioTopY - 4f * dp && e.y <= audioBotY + 1.5f * dp) {
                        // ketuk jalur suara: buka daftar audio
                        onAudioTap?.invoke()
                    } else if (!moved) {
                        // ketuk: pilih bagian video di bawah jari
                        val t = timeAt(e.x)
                        var idx = -1
                        for ((i, sg) in segs.withIndex()) {
                            if (t >= sg[0] && t < sg[1]) {
                                idx = i
                                break
                            }
                        }
                        selIdx = idx
                        onSelect?.invoke(idx)
                        invalidate()
                    } else {
                        vt?.let {
                            it.addMovement(e)
                            it.computeCurrentVelocity(1000)
                            val v = -it.xVelocity
                            if (abs(v) > 600f) {
                                val startPx = (dOf(positionMs) / 1000f * pps).toInt()
                                val maxPx = (totalD() / 1000f * pps).toInt()
                                scroller.fling(startPx, 0, v.toInt(), 0, 0, maxPx, 0, 0)
                                postInvalidateOnAnimation()
                            }
                        }
                    }
                }
                vt?.recycle()
                vt = null
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}

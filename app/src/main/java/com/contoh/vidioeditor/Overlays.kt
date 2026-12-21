package com.contoh.vidioeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.media.MediaPlayer
import android.net.Uri
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Satu lapisan visual di atas video.
 * kind: 0 = gambar (logo dan sejenisnya), 1 = teks Part/Episode, 2 = teks bebas, 3 = video tempelan.
 * Posisi cx, cy dan ukuran adalah pecahan 0..1 dari lebar/tinggi kanvas.
 */
class OverlayItem(val kind: Int) {
    var cx = 0.5f
    var cy = 0.5f
    var size = 0.2f
    var color = Color.WHITE
    var font = 0
    /** Font dari folder pengguna (path file di penyimpanan aplikasi). Kosong = pakai [font]. */
    var fontFile = ""
    var text = ""
    var src: Bitmap? = null
    var uri: Uri? = null
    var name = ""
    /** Putaran dalam derajat, searah jarum jam. */
    var rotation = 0f
    /** 0 = tidak terlihat, 1 = pekat. */
    var alpha = 1f
    /** Dicerminkan kiri-kanan (gambar dan video saja). */
    var flip = false
    /** Waktu tampil dalam milidetik video utama. endMs 0 = sampai akhir. */
    var startMs = 0L
    var endMs = 0L
    /** Gaya teks: 0 garis tepi, 1 polos, 2 kotak, 3 bayangan. */
    var style = 0
    /** Rata teks: 0 kiri, 1 tengah, 2 kanan. */
    var align = 1
    /** Video tempelan: waktu di video itu saat mulai tampil, panjang videonya, dan volume suaranya. */
    var offsetMs = 0L
    var mediaMs = 0L
    var vol = 100
    /** Animasi: 0 = tanpa. Pilihan dan lamanya ada di [LayerAnim]. */
    var animIn = 0
    var animOut = 0
    var animAll = 0
    var animMs = 600L
    internal var cache: Bitmap? = null
    internal var cacheKey = ""

    val isMedia: Boolean get() = kind == 0 || kind == 3

    fun visibleAt(ms: Long): Boolean = ms >= startMs && (endMs <= 0L || ms < endMs)

    val hasAnim: Boolean get() = animIn > 0 || animOut > 0 || animAll > 0

    fun duplicate(): OverlayItem {
        val o = OverlayItem(kind)
        o.cx = cx
        o.cy = cy
        o.size = size
        o.color = color
        o.font = font
        o.fontFile = fontFile
        o.text = text
        o.src = src
        o.uri = uri
        o.name = name
        o.rotation = rotation
        o.alpha = alpha
        o.flip = flip
        o.startMs = startMs
        o.endMs = endMs
        o.style = style
        o.align = align
        o.offsetMs = offsetMs
        o.mediaMs = mediaMs
        o.vol = vol
        o.animIn = animIn
        o.animOut = animOut
        o.animAll = animAll
        o.animMs = animMs
        return o
    }
}

/** Satu lapisan audio. kind: 0 = musik, 1 = suara rekaman. */
class AudioItem(
    val kind: Int,
    var uri: Uri?,
    var path: String,
    var name: String,
    var vol: Int,
    var durMs: Long
) {
    /** Waktu mulai dan berhenti di video asli (dipakai kalau [perPart] mati). endMs 0 = tanpa batas. */
    var startMs = 0L
    var endMs = 0L
    /** Bagian awal file audio yang dilewati. */
    var offsetMs = 0L
    /** Diulang kalau audionya habis. */
    var loop = kind == 0
    /** Diputar dari awal di tiap potongan hasil. */
    var perPart = true
    /** Posisi di dalam audio saat potongan ini mulai (hasil memotong atau menarik ujung awal). */
    var leadMs = 0L
    /** Rekaman asli sebelum diolah. Kosong kalau belum pernah diberi efek. */
    var origPath = ""
    /** Penghilang noise, ubah suara (0 asli, 1 pria, 2 wanita, 3 anak kecil), efek suara (0 natural). */
    var nr = false
    var voice = 0
    var fx = 0

    fun duplicate(): AudioItem {
        val a = AudioItem(kind, uri, path, name, vol, durMs)
        a.startMs = startMs
        a.endMs = endMs
        a.offsetMs = offsetMs
        a.loop = loop
        a.perPart = perPart
        a.leadMs = leadMs
        a.origPath = origPath
        a.nr = nr
        a.voice = voice
        a.fx = fx
        return a
    }
}

object TextRender {
    val fontNames = listOf("Tebal", "Biasa", "Miring", "Serif", "Monospace", "Sempit", "Tulisan tangan")
    val styleNames = listOf("Garis tepi", "Polos", "Kotak", "Bayangan")
    val alignNames = listOf("Kiri", "Tengah", "Kanan")

    private val fileFaces = HashMap<String, Typeface>()

    /** Font dari file. Kalau file hilang atau rusak, kembali ke font bawaan nomor [i]. */
    fun face(i: Int, file: String): Typeface {
        if (file.isEmpty()) return face(i)
        fileFaces[file]?.let { return it }
        return try {
            val f = java.io.File(file)
            if (!f.exists()) face(i) else Typeface.createFromFile(f).also { fileFaces[file] = it }
        } catch (e: Exception) {
            face(i)
        }
    }

    fun face(i: Int): Typeface = when (i) {
        0 -> Typeface.DEFAULT_BOLD
        1 -> Typeface.DEFAULT
        2 -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
        3 -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        4 -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        5 -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
        else -> Typeface.create("cursive", Typeface.BOLD)
    }

    /** Dipakai sama persis oleh pratinjau dan ekspor supaya hasilnya sama. */
    fun render(
        text: String, sizePx: Float, col: Int, font: Int, maxW: Float,
        style: Int = 0, align: Int = 1, fontFile: String = ""
    ): Bitmap {
        val lines = text.split("\n").map { if (it.isEmpty()) " " else it }

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.textSize = sizePx
        fill.color = col
        fill.typeface = face(font, fontFile)

        val line = Paint(fill)
        line.style = Paint.Style.STROKE
        line.strokeWidth = sizePx * 0.14f
        val lum = (Color.red(col) * 299 + Color.green(col) * 587 + Color.blue(col) * 114) / 1000
        line.color = if (lum < 110) Color.WHITE else Color.BLACK

        fun widest(): Float = lines.maxOf { fill.measureText(it) }

        var wmax = widest()
        if (wmax > maxW && wmax > 0f) {
            val k = maxW / wmax
            fill.textSize *= k
            line.textSize *= k
            line.strokeWidth *= k
            wmax = widest()
        }

        val fm = fill.fontMetrics
        val lh = fm.descent - fm.ascent
        val pad = fill.textSize * 0.3f
        val w = (wmax + pad * 2).toInt().coerceAtLeast(1)
        val h = (lh * lines.size + pad * 2).toInt().coerceAtLeast(1)

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (style == 2) {
            val back = Paint(Paint.ANTI_ALIAS_FLAG)
            back.color = if (lum < 110) Color.argb(220, 255, 255, 255) else Color.argb(180, 0, 0, 0)
            c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), pad * 0.8f, pad * 0.8f, back)
        }
        if (style == 3) {
            fill.setShadowLayer(fill.textSize * 0.12f, 0f, fill.textSize * 0.06f, Color.argb(200, 0, 0, 0))
        }
        lines.forEachIndexed { i, s ->
            val tw = fill.measureText(s)
            val x = when (align) {
                0 -> pad
                2 -> w - pad - tw
                else -> (w - tw) / 2f
            }
            val y = pad - fm.ascent + i * lh
            if (style == 0) c.drawText(s, x, y, line)
            c.drawText(s, x, y, fill)
        }
        return bmp
    }
}

/** Putar, cerminkan, dan transparansi ditanam ke gambarnya. Dipakai ekspor. */
object OverlayBake {
    fun apply(src: Bitmap, rotation: Float, alpha: Float, flip: Boolean): Bitmap {
        if (rotation == 0f && alpha >= 0.999f && !flip) return src
        val m = Matrix()
        if (flip) m.postScale(-1f, 1f, src.width / 2f, src.height / 2f)
        m.postRotate(rotation, src.width / 2f, src.height / 2f)
        val box = RectF(0f, 0f, src.width.toFloat(), src.height.toFloat())
        m.mapRect(box)
        val w = box.width().toInt().coerceAtLeast(1)
        val h = box.height().toInt().coerceAtLeast(1)
        m.postTranslate(-box.left, -box.top)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        Canvas(out).drawBitmap(src, m, p)
        return out
    }
}

/** Pemutar satu video tempelan di pratinjau (tanpa suara, mengikuti video utama). */
private class VideoSprite(
    private val ctx: Context,
    private val uri: Uri,
    private val onFirstFrame: () -> Unit
) : TextureView.SurfaceTextureListener {
    val view = TextureView(ctx)
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var ready = false
    private var wantMs = 0L
    private var wantPlay = false
    private var lastSeek = -1L
    private var volume = 0f

    fun setVolume(v: Float) {
        if (v == volume) return
        volume = v
        try {
            if (ready) player?.setVolume(v, v)
        } catch (_: Exception) {
        }
    }

    init {
        view.isOpaque = false
        view.surfaceTextureListener = this
    }

    fun sync(ms: Long, playing: Boolean) {
        wantMs = ms
        wantPlay = playing
        apply()
    }

    private fun apply() {
        val mp = player ?: return
        if (!ready) return
        try {
            val dur = mp.duration.toLong()
            val t = if (dur > 0L) wantMs % dur else wantMs
            if (wantPlay) {
                if (!mp.isPlaying) {
                    mp.seekTo(t, MediaPlayer.SEEK_CLOSEST)
                    mp.start()
                } else {
                    var gap = abs(mp.currentPosition - t)
                    if (dur > 0L) gap = minOf(gap, abs(dur - gap))
                    if (gap > 600L) mp.seekTo(t, MediaPlayer.SEEK_CLOSEST)
                }
                lastSeek = -1L
            } else {
                if (mp.isPlaying) mp.pause()
                if (lastSeek < 0L || abs(t - lastSeek) > 30L) {
                    mp.seekTo(t, MediaPlayer.SEEK_CLOSEST)
                    lastSeek = t
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        release()
        try {
            val s = Surface(st)
            surface = s
            val mp = MediaPlayer()
            player = mp
            mp.setDataSource(ctx, uri)
            mp.setSurface(s)
            mp.setVolume(volume, volume)
            mp.isLooping = true
            mp.setOnPreparedListener {
                ready = true
                mp.setVolume(volume, volume)
                apply()
            }
            // gagal diputar: gambar bingkai pertama tetap tampil
            mp.setOnErrorListener { _, _, _ -> true }
            mp.prepareAsync()
        } catch (_: Exception) {
            release()
        }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
        onFirstFrame()
    }

    fun release() {
        ready = false
        lastSeek = -1L
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        surface?.release()
        surface = null
    }
}

/** Tampilan satu lapisan di pratinjau. */
private class Holder(val box: FrameLayout, val image: ImageView) {
    var sprite: VideoSprite? = null
    var spriteUri: Uri? = null
    var shown: Bitmap? = null
}

/**
 * Mesin lapisan di pratinjau. Tiap lapisan punya tampilan sendiri, jadi menggeser,
 * memutar, dan mengubah transparansi tidak perlu menggambar ulang yang lain.
 */
class OverlayLayer(ctx: Context) : FrameLayout(ctx) {
    /** Urutan daftar = urutan tumpukan (yang paling akhir ada di paling atas). */
    val items = ArrayList<OverlayItem>()
    var epLabel = "Episode 1"
    /** Lapisan dipilih (atau null kalau pilihan dilepas). */
    var onSelect: ((OverlayItem?) -> Unit)? = null
    /** Lapisan yang sudah terpilih diketuk lagi. */
    var onEdit: ((OverlayItem) -> Unit)? = null
    /** Lapisan selesai digeser, diperbesar, atau diputar. */
    var onChanged: (() -> Unit)? = null

    /** Lapisan terpilih. Cubit dua jari di mana saja mengubah ukuran dan putarannya. */
    var sel: OverlayItem? = null

    /** Mode zoom video: cubit untuk zoom, geser untuk memindah. */
    var videoMode = false
    var vScale = 1f
    var vTx = 0f
    var vTy = 0f
    /** Ukuran kotak video terhadap kanvas (1 = penuh). Dipakai saat template aktif. */
    var vFracW = 1f
    var vFracH = 1f
    var onVideo: (() -> Unit)? = null
    private var vDownX = 0f
    private var vDownY = 0f
    private var vStartTx = 0f
    private var vStartTy = 0f
    private var rebase = false
    private var overlayTouch = false

    /** Panjang video di garis waktu, dipakai animasi keluar untuk lapisan yang tampil sampai akhir. */
    var totalMs = 0L

    /** Waktu di dalam video tempelan untuk posisi video utama tertentu. */
    var localOf: ((OverlayItem, Long) -> Long)? = null
    /** Suara video tempelan dimatikan (saat merekam). */
    var muted = false
        set(v) {
            field = v
            setTime(timeMs, playing)
        }
    private var timeMs = 0L
    private var playing = false
    private val holders = HashMap<OverlayItem, Holder>()

    private var drag: OverlayItem? = null
    private var downX = 0f
    private var downY = 0f
    private var offX = 0f
    private var offY = 0f
    private var moved = false
    private var wasSelected = false
    private var multi = false
    private var startAngle = 0f
    private var startRotation = 0f
    private val dens = resources.displayMetrics.density

    /** Tombol bulat di pojok kanan bawah lapisan terpilih. 0 = tarik untuk memutar, 1 = tarik untuk ubah ukuran. */
    private var hMode = 0
    private var hActive = false
    private var hMoved = false
    private var hDownX = 0f
    private var hDownY = 0f
    private var hAngle0 = 0f
    private var hRot0 = 0f
    private var hDist0 = 1f
    private var hSize0 = 0.2f
    private val hFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00C2FF") }
    private val hRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = 2f * dens
    }
    private val hIcon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#00212C")
        strokeWidth = 2f * dens
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** Titik tengah tombol (koordinat tampilan), atau null kalau tidak ada lapisan terpilih. */
    private fun handlePoint(o: OverlayItem): FloatArray? {
        val b = holders[o]?.shown ?: return null
        val lx = b.width / 2f + 6 * dens
        val ly = b.height / 2f + 6 * dens
        val a = Math.toRadians(o.rotation.toDouble())
        val x = o.cx * width + (lx * cos(a) - ly * sin(a)).toFloat()
        val y = o.cy * height + (lx * sin(a) + ly * cos(a)).toFloat()
        return floatArrayOf(x, y)
    }
    private val slop = 8 * dens
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#00C2FF")
        strokeWidth = 1.5f * dens
    }

    init {
        setWillNotDraw(false)
        clipChildren = true
    }

    private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            if (videoMode && !overlayTouch) {
                vScale = (vScale * detector.scaleFactor).coerceIn(0.5f, 5f)
                onVideo?.invoke()
                return true
            }
            val o = sel ?: return false
            val lo = if (o.isMedia) 0.06f else 0.02f
            val hi = if (o.isMedia) 1f else 0.25f
            o.size = (o.size * detector.scaleFactor).coerceIn(lo, hi)
            update(o)
            invalidate()
            return true
        }
    })

    /** Panggil setelah daftar atau isi lapisan berubah. */
    fun refresh() {
        val gone = holders.keys.filter { it !in items }
        for (o in gone) {
            val h = holders.remove(o) ?: continue
            h.sprite?.release()
            removeView(h.box)
        }
        for ((i, o) in items.withIndex()) {
            update(o)
            holders[o]?.box?.translationZ = i * 0.001f
        }
        invalidate()
    }

    /** Posisi putar video utama berubah. */
    fun setTime(ms: Long, isPlaying: Boolean) {
        timeMs = ms
        playing = isPlaying
        for (o in items) applyTime(o)
        invalidate()
    }

    fun pauseVideos() = setTime(timeMs, false)

    private fun holderFor(o: OverlayItem): Holder = holders[o] ?: run {
        val box = FrameLayout(context)
        val image = ImageView(context)
        image.scaleType = ImageView.ScaleType.FIT_XY
        box.addView(image, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(box, FrameLayout.LayoutParams(1, 1))
        val h = Holder(box, image)
        holders[o] = h
        h
    }

    private fun update(o: OverlayItem) {
        if (width == 0) return
        val h = holderFor(o)
        val b = bitmapFor(o)
        if (b == null) {
            h.box.visibility = View.INVISIBLE
            return
        }
        if (h.shown !== b) {
            h.image.setImageBitmap(b)
            h.shown = b
        }
        val u = o.uri
        // isi lapisan digambar mesin GPU (sama dengan ekspor); tampilan ini hanya bingkai pilihan dan pegangan
        if (false && o.kind == 3 && u != null && h.spriteUri != u) {
            h.sprite?.let {
                it.release()
                h.box.removeView(it.view)
            }
            h.image.visibility = View.VISIBLE
            val sprite = VideoSprite(context, u) { h.image.visibility = View.INVISIBLE }
            h.sprite = sprite
            h.spriteUri = u
            h.box.addView(sprite.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        val p = h.box.layoutParams as FrameLayout.LayoutParams
        if (p.width != b.width || p.height != b.height) {
            p.width = b.width
            p.height = b.height
            h.box.layoutParams = p
        }
        h.box.translationX = o.cx * width - b.width / 2f
        h.box.translationY = o.cy * height - b.height / 2f
        h.box.pivotX = b.width / 2f
        h.box.pivotY = b.height / 2f
        h.box.rotation = o.rotation
        h.box.scaleX = if (o.flip && o.isMedia) -1f else 1f
        h.box.scaleY = 1f
        applyTime(o)
    }

    private fun applyTime(o: OverlayItem) {
        val h = holders[o] ?: return
        if (h.shown == null) return
        val inTime = o.visibleAt(timeMs)
        // di luar waktu tampil, lapisan terpilih tetap terlihat samar supaya bisa diatur
        h.box.visibility = if (inTime || o === sel) View.VISIBLE else View.INVISIBLE
        h.box.alpha = if (inTime) o.alpha else o.alpha * 0.35f
        if (o.hasAnim && width > 0) {
            val b = h.shown
            if (b != null) {
                val end = if (o.endMs > 0L) o.endMs else maxOf(totalMs, o.startMs + 1L)
                val ps = LayerAnim.pose(o.animIn, o.animOut, o.animAll, o.animMs, o.startMs, end, timeMs)
                h.box.alpha = (if (inTime) o.alpha else o.alpha * 0.35f) * ps.a.coerceIn(0f, 1f)
                h.box.translationX = o.cx * width - b.width / 2f + ps.dx * b.width
                h.box.translationY = o.cy * height - b.height / 2f + ps.dy * b.height
                h.box.rotation = o.rotation + ps.rot
                val f = if (o.flip && o.isMedia) -1f else 1f
                h.box.scaleX = f * ps.s
                h.box.scaleY = ps.s
            }
        }
        val sprite = h.sprite ?: return
        sprite.setVolume(if (muted) 0f else (o.vol / 100f).coerceIn(0f, 1f))
        val local = localOf?.invoke(o, timeMs) ?: (timeMs - o.startMs + o.offsetMs)
        sprite.sync(maxOf(0L, local), playing && inTime)
    }

    private fun bitmapFor(o: OverlayItem): Bitmap? {
        if (width == 0) return null
        if (o.isMedia) {
            val src = o.src ?: return null
            val tw = (o.size * width).toInt().coerceAtLeast(8)
            val key = "L$tw|${System.identityHashCode(src)}"
            if (o.cacheKey != key) {
                val th = (src.height * tw / src.width.toFloat()).toInt().coerceAtLeast(1)
                o.cache = Bitmap.createScaledBitmap(src, tw, th, true)
                o.cacheKey = key
            }
            return o.cache
        }
        val label = if (o.kind == 1) epLabel else o.text
        if (label.isBlank()) return null
        val key = "T$label|${o.size}|${o.color}|${o.font}|${o.fontFile}|${o.style}|${o.align}|$width"
        if (o.cacheKey != key) {
            o.cache = TextRender.render(label, o.size * width, o.color, o.font, width * 0.95f, o.style, o.align, o.fontFile)
            o.cacheKey = key
        }
        return o.cache
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        post { refresh() }
    }

    /** Isi lapisan tidak digambar di sini: sudah ada di pratinjau GPU. */
    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean = false

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val o = sel ?: return
        val b = holders[o]?.shown ?: return
        if (o !in items) return
        val x = o.cx * width
        val y = o.cy * height
        canvas.save()
        canvas.rotate(o.rotation, x, y)
        canvas.drawRect(x - b.width / 2f, y - b.height / 2f, x + b.width / 2f, y + b.height / 2f, outline)
        canvas.restore()
        val hp = handlePoint(o) ?: return
        val r = 13 * dens
        canvas.drawCircle(hp[0], hp[1], r, hFill)
        canvas.drawCircle(hp[0], hp[1], r, hRing)
        val k = r * 0.5f
        if (hMode == 0) {
            // panah melingkar: putar
            val box = RectF(hp[0] - k, hp[1] - k, hp[0] + k, hp[1] + k)
            canvas.drawArc(box, -50f, 280f, false, hIcon)
            val ax = hp[0] + k * cos(Math.toRadians(-50.0)).toFloat()
            val ay = hp[1] + k * sin(Math.toRadians(-50.0)).toFloat()
            canvas.drawLine(ax, ay, ax - k * 0.2f, ay - k * 0.8f, hIcon)
            canvas.drawLine(ax, ay, ax + k * 0.8f, ay - k * 0.1f, hIcon)
        } else {
            // panah diagonal dua arah: ubah ukuran
            canvas.drawLine(hp[0] - k, hp[1] + k, hp[0] + k, hp[1] - k, hIcon)
            canvas.drawLine(hp[0] + k, hp[1] - k, hp[0] + k * 0.1f, hp[1] - k, hIcon)
            canvas.drawLine(hp[0] + k, hp[1] - k, hp[0] + k, hp[1] - k * 0.1f, hIcon)
            canvas.drawLine(hp[0] - k, hp[1] + k, hp[0] - k * 0.1f, hp[1] + k, hIcon)
            canvas.drawLine(hp[0] - k, hp[1] + k, hp[0] - k, hp[1] + k * 0.1f, hIcon)
        }
    }

    /** Sentuhan di tombol bulat: tarik = putar atau ubah ukuran, ketuk = ganti mode. */
    private fun handleTouch(e: MotionEvent): Boolean {
        val o = sel ?: run { hActive = false; return false }
        val cx = o.cx * width
        val cy = o.cy * height
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                hActive = true
                hMoved = false
                hDownX = e.x
                hDownY = e.y
                hAngle0 = Math.toDegrees(atan2((e.y - cy).toDouble(), (e.x - cx).toDouble())).toFloat()
                hRot0 = o.rotation
                hDist0 = kotlin.math.hypot((e.x - cx).toDouble(), (e.y - cy).toDouble()).toFloat().coerceAtLeast(1f)
                hSize0 = o.size
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!hMoved && kotlin.math.hypot((e.x - hDownX).toDouble(), (e.y - hDownY).toDouble()) > slop) hMoved = true
                if (hMoved) {
                    if (hMode == 0) {
                        val a = Math.toDegrees(atan2((e.y - cy).toDouble(), (e.x - cx).toDouble())).toFloat()
                        o.rotation = snap(hRot0 + (a - hAngle0))
                    } else {
                        val d = kotlin.math.hypot((e.x - cx).toDouble(), (e.y - cy).toDouble()).toFloat()
                        val lo = if (o.isMedia) 0.06f else 0.02f
                        val hi = if (o.isMedia) 1f else 0.25f
                        o.size = (hSize0 * d / hDist0).coerceIn(lo, hi)
                    }
                    update(o)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                hActive = false
                parent?.requestDisallowInterceptTouchEvent(false)
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    if (hMoved) onChanged?.invoke() else hMode = 1 - hMode
                    refresh()
                }
            }
        }
        invalidate()
        return true
    }

    /** Cari lapisan yang kena sentuh. Area sentuh diperlebar, dan teks diutamakan di atas gambar. */
    private fun hitTest(x: Float, y: Float): OverlayItem? {
        val pad = 14 * dens
        fun inside(o: OverlayItem): Boolean {
            val h = holders[o] ?: return false
            val b = h.shown ?: return false
            if (h.box.visibility != View.VISIBLE) return false
            val dx = x - o.cx * width
            val dy = y - o.cy * height
            val a = Math.toRadians(-o.rotation.toDouble())
            val rx = (dx * cos(a) - dy * sin(a)).toFloat()
            val ry = (dx * sin(a) + dy * cos(a)).toFloat()
            return abs(rx) <= b.width / 2f + pad && abs(ry) <= b.height / 2f + pad
        }
        val rev = items.asReversed()
        return rev.firstOrNull { !it.isMedia && inside(it) } ?: rev.firstOrNull { inside(it) }
    }

    private fun handleVideo(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        if (e.pointerCount > 1 || scaler.isInProgress) {
            rebase = true
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                vDownX = e.x
                vDownY = e.y
                vStartTx = vTx
                vStartTy = vTy
                rebase = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (rebase) {
                    vDownX = e.x
                    vDownY = e.y
                    vStartTx = vTx
                    vStartTy = vTy
                    rebase = false
                }
                if (width > 0 && height > 0) {
                    vTx = (vStartTx + (e.x - vDownX) / (width * vFracW)).coerceIn(-2f, 2f)
                    vTy = (vStartTy + (e.y - vDownY) / (height * vFracH)).coerceIn(-2f, 2f)
                    onVideo?.invoke()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    private fun fingerAngle(e: MotionEvent): Float = Math.toDegrees(
        atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble())
    ).toFloat()

    /** Putaran menempel ke 0, 90, 180, 270 kalau sudah dekat. */
    private fun snap(deg: Float): Float {
        var d = deg % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        for (s in floatArrayOf(-180f, -90f, 0f, 90f, 180f)) if (abs(d - s) < 4f) return s
        return d
    }

    /** Semua sentuhan ditangani di sini, bukan oleh tampilan lapisannya. */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            overlayTouch = videoMode && hitTest(event.x, event.y) != null
        }
        if (videoMode && !overlayTouch) return handleVideo(event)
        if (hActive) return handleTouch(event)
        if (action == MotionEvent.ACTION_DOWN && event.pointerCount == 1) {
            val so = sel
            val hp = if (so != null && so in items) handlePoint(so) else null
            if (hp != null && kotlin.math.hypot((event.x - hp[0]).toDouble(), (event.y - hp[1]).toDouble()) <= 24 * dens) {
                return handleTouch(event)
            }
        }
        scaler.onTouchEvent(event)
        if (event.pointerCount > 1) {
            val o = sel
            if (o != null) {
                if (action == MotionEvent.ACTION_POINTER_DOWN) {
                    startAngle = fingerAngle(event)
                    startRotation = o.rotation
                } else if (action == MotionEvent.ACTION_MOVE) {
                    val turn = fingerAngle(event) - startAngle
                    // putaran kecil diabaikan supaya mencubit tidak ikut memutar
                    if (abs(snap(turn)) > 6f) {
                        o.rotation = snap(startRotation + turn)
                        update(o)
                        invalidate()
                    }
                }
            }
            multi = true
            drag = null
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                multi = false
                moved = false
                downX = event.x
                downY = event.y
                val hit = hitTest(event.x, event.y)
                if (hit == null) {
                    drag = null
                    // tidak ada yang dipilih: biarkan sentuhan lewat ke tampilan di bawahnya
                    return sel != null
                }
                wasSelected = hit === sel
                sel = hit
                drag = hit
                offX = hit.cx * width - event.x
                offY = hit.cy * height - event.y
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (abs(event.x - downX) > slop || abs(event.y - downY) > slop)) moved = true
                val d = drag ?: return true
                if (moved && width > 0 && height > 0) {
                    d.cx = ((event.x + offX) / width).coerceIn(0f, 1f)
                    d.cy = ((event.y + offY) / height).coerceIn(0f, 1f)
                    update(d)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val d = drag
                drag = null
                parent?.requestDisallowInterceptTouchEvent(false)
                if (action == MotionEvent.ACTION_UP) {
                    if (multi) {
                        onSelect?.invoke(sel)
                        onChanged?.invoke()
                    } else if (d != null) {
                        onSelect?.invoke(d)
                        if (moved) onChanged?.invoke()
                        else if (wasSelected) onEdit?.invoke(d)
                    } else if (!moved && sel != null) {
                        sel = null
                        onSelect?.invoke(null)
                    }
                    refresh()
                }
                return true
            }
        }
        return true
    }
}

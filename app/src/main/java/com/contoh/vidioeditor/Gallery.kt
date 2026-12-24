package com.contoh.vidioeditor

import android.Manifest
import android.app.Dialog
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

// Galeri sendiri (tab Warna / Foto / Video, dikelompokkan per nama folder) untuk tombol + dan tombol Overlay.

/** kind: 0 video, 1 foto, 2 warna polos. */
internal class GalleryPick(val kind: Int, val uri: Uri?, val color: Int)

private class MediaRow(val uri: Uri, val video: Boolean, val durMs: Long, val bucket: String)

private val PALETTE = intArrayOf(
    0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF8E8E93.toInt(), 0xFF3A3A3C.toInt(),
    0xFFFF3B30.toInt(), 0xFFFF9500.toInt(), 0xFFFFCC00.toInt(), 0xFF34C759.toInt(),
    0xFF00C7BE.toInt(), 0xFF00C2FF.toInt(), 0xFF007AFF.toInt(), 0xFF5856D6.toInt(),
    0xFFAF52DE.toInt(), 0xFFFF2D55.toInt(), 0xFF8B4513.toInt(), 0xFFF5DEB3.toInt(),
    0xFF0B1F3A.toInt(), 0xFF1B4332.toInt(), 0xFF5C1A1A.toInt(), 0xFF2D1B4E.toInt(),
    0xFFFFB6C1.toInt(), 0xFFB5EAD7.toInt(), 0xFFC7CEEA.toInt(), 0xFFFFDAC1.toInt()
)

private fun MainActivity.hasMediaPerm(): Boolean {
    fun ok(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 34 ->
            (ok(Manifest.permission.READ_MEDIA_IMAGES) && ok(Manifest.permission.READ_MEDIA_VIDEO)) ||
                ok(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 ->
            ok(Manifest.permission.READ_MEDIA_IMAGES) && ok(Manifest.permission.READ_MEDIA_VIDEO)
        else -> ok(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

/** Membuka galeri. Kalau izin ditolak, jatuh ke pemilih berkas bawaan Android seperti sebelumnya. */
internal fun MainActivity.openGallery(overlay: Boolean, onDone: (List<GalleryPick>) -> Unit) {
    if (hasMediaPerm()) {
        showGallery(overlay, onDone)
        return
    }
    galleryAfterPerm = { granted ->
        if (granted && hasMediaPerm()) showGallery(overlay, onDone)
        else {
            Toast.makeText(this, "Izin galeri ditolak, memakai pemilih berkas", Toast.LENGTH_LONG).show()
            fallbackPicker(overlay)
        }
    }
    val perms = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    askMediaPerm.launch(perms)
}

private fun MainActivity.fallbackPicker(overlay: Boolean) {
    when {
        overlay -> { pendingReplace = null; pickOverlayVideo.launch(arrayOf("video/*")) }
        videoUri == null -> pickVideo.launch(arrayOf("video/*"))
        else -> pickAppend.launch(arrayOf("video/*"))
    }
}

private fun MainActivity.queryMedia(): List<MediaRow> {
    val out = ArrayList<MediaRow>()
    fun run(video: Boolean) {
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val cols = if (video)
            arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DURATION)
        else
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
        val order = (if (video) MediaStore.Video.Media.DATE_ADDED else MediaStore.Images.Media.DATE_ADDED) + " DESC"
        try {
            contentResolver.query(base, cols, null, null, order)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val bucket = c.getString(1) ?: "Lainnya"
                    val dur = if (video) c.getLong(2) else 0L
                    out.add(MediaRow(ContentUris.withAppendedId(base, id), video, dur, bucket))
                }
            }
        } catch (e: Exception) {
        }
    }
    run(true)
    run(false)
    return out
}

private fun fmtDur(ms: Long): String {
    val s = (ms + 500) / 1000
    return String.format("%d:%02d", s / 60, s % 60)
}

private fun MainActivity.showGallery(overlay: Boolean, onDone: (List<GalleryPick>) -> Unit) {
    val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    val cyanC = Color.parseColor("#00C2FF")
    val dlg = Dialog(this, android.R.style.Theme_Material_NoActionBar)
    dlg.window?.apply {
        setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.parseColor("#0E0E10")))
        statusBarColor = Color.parseColor("#0E0E10")
        navigationBarColor = Color.parseColor("#0E0E10")
    }

    val picks = ArrayList<GalleryPick>()
    var tab = if (overlay) 1 else 2          // 0 warna, 1 foto, 2 video
    var bucket: String? = null
    var rows: List<MediaRow> = emptyList()
    val ui = Handler(Looper.getMainLooper())
    val pool = Executors.newFixedThreadPool(3)
    val cache = LruCache<Uri, Bitmap>(160)

    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    // ---- atas ----
    val title = TextView(this).apply {
        text = if (overlay) "Tambah overlay" else "Tambah media"
        textSize = 14f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(Color.WHITE)
    }
    root.addView(
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(12), 0)
            addView(icon(Ikon.CLOSE, "Tutup") { dlg.dismiss() }, lp(dp(44), dp(48)))
            addView(title, lp(0, WRAP, 1f))
        },
        lp(MATCH, WRAP)
    )

    // ---- tab ----
    val tabViews = ArrayList<TextView>()
    val tabNames = listOf("Warna", "Foto", "Video")
    val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val content = FrameLayout(this)
    val albumTv = TextView(this).apply {
        textSize = 12f
        setTextColor(Color.WHITE)
        setPadding(dp(16), dp(8), dp(16), dp(8))
    }
    val grid = androidx.recyclerview.widget.RecyclerView(this)
    val colorScroll = ScrollView(this)
    val countTv = TextView(this).apply { textSize = 12f; setTextColor(Color.parseColor("#A1A1A6")) }
    val addBtn = TextView(this).apply {
        textSize = 13f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        setPadding(dp(22), dp(9), dp(22), dp(9))
    }

    fun refreshBottom() {
        countTv.text = if (picks.isEmpty()) "Belum ada yang dipilih" else "${picks.size} dipilih"
        addBtn.text = "Tambah"
        addBtn.setTextColor(if (picks.isEmpty()) Color.parseColor("#6B6B70") else Color.BLACK)
        addBtn.background = CU.box(this, if (picks.isEmpty()) "#2B2B2E" else "#00C2FF", 8)
        addBtn.isEnabled = picks.isNotEmpty()
    }

    fun shown(): List<MediaRow> = rows.filter { it.video == (tab == 2) && (bucket == null || it.bucket == bucket) }

    fun badgeOf(uri: Uri?, color: Int, kind: Int): Int =
        picks.indexOfFirst { it.kind == kind && it.uri == uri && (kind != 2 || it.color == color) }

    class Holder(val box: FrameLayout, val img: ImageView, val badge: TextView, val dur: TextView) :
        androidx.recyclerview.widget.RecyclerView.ViewHolder(box)

    val adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<Holder>() {
        var data: List<MediaRow> = emptyList()
        override fun getItemCount() = data.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int): Holder {
            val box = FrameLayout(p.context)
            val img = ImageView(p.context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.parseColor("#1C1C1E"))
            }
            box.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
            val d = TextView(p.context).apply {
                textSize = 10f
                setTextColor(Color.WHITE)
                setShadowLayer(3f, 0f, 0f, Color.BLACK)
                setPadding(0, 0, dp(4), dp(2))
            }
            box.addView(d, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.END or Gravity.BOTTOM))
            val b = TextView(p.context).apply {
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(Color.BLACK)
            }
            box.addView(b, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.END or Gravity.TOP).apply { setMargins(0, dp(4), dp(4), 0) })
            box.layoutParams = ViewGroup.LayoutParams(MATCH, ((resources.displayMetrics.widthPixels - dp(3)) / 4))
            return Holder(box, img, b, d)
        }

        override fun onBindViewHolder(h: Holder, pos: Int) {
            val r = data[pos]
            h.dur.text = if (r.video) fmtDur(r.durMs) else ""
            val bi = badgeOf(r.uri, 0, if (r.video) 0 else 1)
            if (bi >= 0) {
                h.badge.text = (bi + 1).toString()
                h.badge.background = CU.box(this@showGallery, "#00C2FF", 11)
                h.img.alpha = 0.6f
            } else {
                h.badge.text = ""
                h.badge.background = CU.box(this@showGallery, "#66000000", 11, "#FFFFFF")
                h.img.alpha = 1f
            }
            h.img.tag = r.uri
            val hit = cache.get(r.uri)
            if (hit != null) h.img.setImageBitmap(hit) else {
                h.img.setImageDrawable(null)
                pool.execute {
                    val bmp = try { contentResolver.loadThumbnail(r.uri, Size(240, 240), null) } catch (e: Exception) { null }
                    if (bmp != null) {
                        cache.put(r.uri, bmp)
                        ui.post { if (h.img.tag == r.uri) h.img.setImageBitmap(bmp) }
                    }
                }
            }
            h.box.setOnClickListener {
                val kind = if (r.video) 0 else 1
                val i = badgeOf(r.uri, 0, kind)
                if (i >= 0) picks.removeAt(i) else picks.add(GalleryPick(kind, r.uri, 0))
                refreshBottom()
                notifyDataSetChanged()
            }
        }
    }
    grid.layoutManager = androidx.recyclerview.widget.GridLayoutManager(this, 4)
    grid.adapter = adapter
    grid.setPadding(0, 0, 0, 0)
    grid.itemAnimator = null

    // ---- warna ----
    val colorGrid = GridLayout(this).apply { columnCount = 4; setPadding(dp(12), dp(12), dp(12), dp(12)) }
    fun fillColors() {
        colorGrid.removeAllViews()
        val cell = (resources.displayMetrics.widthPixels - dp(24)) / 4
        for (col in PALETTE) {
            val i = badgeOf(null, col, 2)
            val v = FrameLayout(this).apply {
                background = CU.box(this@showGallery, String.format("#%06X", col and 0xFFFFFF), 10, if (i >= 0) "#00C2FF" else "#3A3A3C")
                setOnClickListener {
                    val k = badgeOf(null, col, 2)
                    if (k >= 0) picks.removeAt(k) else picks.add(GalleryPick(2, null, col))
                    refreshBottom()
                    fillColors()
                }
                if (i >= 0) {
                    addView(TextView(context).apply {
                        text = (i + 1).toString()
                        textSize = 11f
                        gravity = Gravity.CENTER
                        setTextColor(Color.BLACK)
                        background = CU.box(this@showGallery, "#00C2FF", 11)
                    }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.END or Gravity.TOP).apply { setMargins(0, dp(6), dp(6), 0) })
                }
            }
            colorGrid.addView(v, GridLayout.LayoutParams().apply {
                width = cell - dp(8); height = cell - dp(8); setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
    }
    colorScroll.addView(colorGrid)

    for ((i, n) in tabNames.withIndex()) {
        if (overlay && i == 0) continue
        val t = TextView(this).apply {
            text = n
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(10), dp(18), dp(10))
        }
        tabViews.add(t)
        tabRow.addView(t, lp(0, WRAP, 1f))
    }
    val tabOffset = if (overlay) 1 else 0
    fun applyTabSafe() {
        for ((j, t) in tabViews.withIndex()) {
            val on = (j + tabOffset) == tab
            t.setTextColor(if (on) cyanC else Color.parseColor("#A1A1A6"))
            t.typeface = Typeface.create(if (on) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        }
        albumTv.visibility = if (tab == 0) View.GONE else View.VISIBLE
        grid.visibility = if (tab == 0) View.GONE else View.VISIBLE
        colorScroll.visibility = if (tab == 0) View.VISIBLE else View.GONE
        albumTv.text = (bucket ?: "Semua folder") + "  \u25BE"
        if (tab == 0) fillColors() else {
            adapter.data = shown()
            adapter.notifyDataSetChanged()
        }
    }
    for ((j, t) in tabViews.withIndex()) t.setOnClickListener { tab = j + tabOffset; bucket = null; applyTabSafe() }

    root.addView(tabRow, lp(MATCH, WRAP))
    root.addView(albumTv, lp(WRAP, WRAP))
    albumTv.setOnClickListener { v ->
        val names = rows.filter { it.video == (tab == 2) }.groupingBy { it.bucket }.eachCount().entries.sortedBy { it.key.lowercase() }
        val m = PopupMenu(this, v)
        m.menu.add(0, 0, 0, "Semua folder")
        for ((i, e) in names.withIndex()) m.menu.add(0, i + 1, i + 1, "${e.key} (${e.value})")
        m.setOnMenuItemClickListener { mi ->
            bucket = if (mi.itemId == 0) null else names[mi.itemId - 1].key
            applyTabSafe()
            true
        }
        m.show()
    }
    content.addView(grid, FrameLayout.LayoutParams(MATCH, MATCH))
    content.addView(colorScroll, FrameLayout.LayoutParams(MATCH, MATCH))
    root.addView(content, lp(MATCH, 0, 1f))

    // ---- bawah ----
    root.addView(
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#212123"))
            setPadding(dp(16), dp(10), dp(16), dp(10))
            addView(countTv, lp(0, WRAP, 1f))
            addView(addBtn, lp(WRAP, WRAP))
        },
        lp(MATCH, WRAP)
    )
    addBtn.setOnClickListener {
        if (picks.isEmpty()) return@setOnClickListener
        val result = ArrayList(picks)
        dlg.dismiss()
        onDone(result)
    }
    refreshBottom()
    dlg.setContentView(root)
    dlg.setOnDismissListener { pool.shutdownNow() }
    dlg.show()
    dlg.window?.setLayout(MATCH, MATCH)
    applyTabSafe()

    Executors.newSingleThreadExecutor().execute {
        val r = queryMedia()
        ui.post {
            rows = r
            applyTabSafe()
        }
    }
}

// ---------- Hasil pilihan ----------

/** Dipakai tombol +: video langsung, foto dan warna dibuat jadi klip diam dulu. */
internal fun MainActivity.addMainPicks(picks: List<GalleryPick>) {
    if (picks.isEmpty()) return
    val needStill = picks.any { it.kind != 0 }
    if (!needStill) {
        applyMainUris(picks.map { it.uri!! })
        return
    }
    makeStills(picks, STILL_SRC_MS)
}

/** Sumber klip diam dibuat panjang supaya bisa ditarik lebih panjang di timeline; yang tampil awalnya hanya STILL_SHOW_MS. */
private const val STILL_SRC_MS = 120_000L
private const val STILL_SHOW_MS = 5_000L
private val stillSet = HashSet<Uri>()

private fun MainActivity.applyMainUris(list: List<Uri>) {
    if (list.isEmpty()) return
    var from = 0
    if (videoUri == null) {
        keep(list[0])
        loadVideo(list[0], true)
        if (list[0] in stillSet && segs.isNotEmpty()) {
            segs[0][1] = minOf(segs[0][1], STILL_SHOW_MS)
            syncSegs()
            saveProject()
        }
        from = 1
    }
    for (k in from until list.size) {
        keep(list[k])
        val before = segs.size
        appendVideo(list[k])
        if (list[k] in stillSet && segs.size > before) {
            val l = segs.last()
            l[1] = minOf(l[1], l[0] + STILL_SHOW_MS)
            syncSegs()
            saveProject()
        }
    }
}

private fun MainActivity.makeStills(picks: List<GalleryPick>, durMs: Long) {
    val prog = AlertDialog.Builder(this, R.style.CitcutDialog)
        .setTitle("Menyiapkan klip")
        .setMessage("Mohon tunggu\u2026")
        .setCancelable(false)
        .show()
    val result = ArrayList<Uri>()
    fun step(i: Int) {
        if (i >= picks.size) {
            prog.dismiss()
            applyMainUris(result)
            return
        }
        prog.setMessage("Klip ${i + 1} dari ${picks.size}")
        val p = picks[i]
        if (p.kind == 0) {
            result.add(p.uri!!)
            step(i + 1)
        } else {
            stillClip(p, durMs) { u ->
                if (u != null) result.add(u)
                else Toast.makeText(this, "Satu foto/warna gagal dibuat", Toast.LENGTH_SHORT).show()
                step(i + 1)
            }
        }
    }
    step(0)
}

/** Membuat klip video diam (dengan jalur suara senyap) dari foto atau warna polos. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun MainActivity.stillClip(p: GalleryPick, durMs: Long, done: (Uri?) -> Unit) {
    try {
        val dir = File(filesDir, "stills").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        var w = 1280
        var h = 720
        val src: Uri
        if (p.kind == 2) {
            val f = File(cacheDir, "warna_$stamp.png")
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(p.color)
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            src = Uri.fromFile(f)
        } else {
            src = p.uri!!
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, o) }
            if (o.outHeight > o.outWidth) { w = 720; h = 1280 }
        }
        val out = File(dir, "klip_$stamp.mp4")
        val item = EditedMediaItem.Builder(MediaItem.fromUri(src))
            .setDurationUs(durMs * 1000L)
            .setFrameRate(10)
            .setEffects(Effects(emptyList(), listOf(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT))))
            .build()
        val seq = EditedMediaItemSequence.Builder(item).build()
        val comp = Composition.Builder(seq).experimentalSetForceAudioTrack(true).build()
        val t = Transformer.Builder(this)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    val u = Uri.fromFile(out)
                    stillSet.add(u)
                    done(u)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    out.delete()
                    done(null)
                }
            })
            .build()
        t.start(comp, out.absolutePath)
    } catch (e: Exception) {
        done(null)
    }
}

/** Dipakai tombol Overlay: foto jadi lapisan gambar, video jadi lapisan video. */
internal fun MainActivity.addOverlayPicks(picks: List<GalleryPick>) {
    for (p in picks) {
        pendingReplace = null
        when (p.kind) {
            0 -> { keep(p.uri!!); onOverlayVideoUri(p.uri) }
            1 -> { keep(p.uri!!); onImageUri(p.uri) }
        }
    }
}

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

// Simpan dan buka proyek.
// Semua fungsi di sini adalah bagian dari MainActivity (extension), jadi bisa memakai datanya langsung.

/** Simpan proyek kalau isinya berubah (posisi putar diabaikan), supaya HP mati mendadak tidak menghapus kerja. */
internal fun MainActivity.autoSaveNow() {
    val id = projectId ?: return
    if (videoUri == null || durMs <= 0L || segs.isEmpty() || exporting) return
    try {
        val j = projectJson()
        val tmp = JSONObject(j.toString())
        tmp.remove("pos")
        val key = tmp.toString()
        if (key == lastSavedKey) return
        ProjectStore.save(this, id, j)
        lastSavedKey = key
        if (pvReady) pv.schedule()
    } catch (_: Exception) {
    }
}

internal fun MainActivity.snapsToJson(l: List<List<LongArray>>): JSONArray {
    val out = JSONArray()
    for (snap in l) {
        val a = JSONArray()
        for (sg in snap) a.put(segToJson(sg))
        out.put(a)
    }
    return out
}

internal fun MainActivity.jsonToSnaps(a: JSONArray?, into: ArrayList<List<LongArray>>) {
    if (a == null) return
    for (i in 0 until a.length()) {
        val sn = a.optJSONArray(i) ?: continue
        val snap = ArrayList<LongArray>()
        for (k in 0 until sn.length()) {
            val pr = sn.optJSONArray(k) ?: continue
            snap.add(segFromJson(pr))
        }
        if (snap.isNotEmpty()) into.add(snap)
    }
}

// ---------- Proyek: simpan dan buka lagi ----------

internal fun MainActivity.layerJson(o: OverlayItem): JSONObject {
    val j = JSONObject()
    j.put("k", o.kind)
    j.put("x", o.cx.toDouble())
    j.put("y", o.cy.toDouble())
    j.put("s", o.size.toDouble())
    j.put("c", o.color)
    j.put("f", o.font)
    j.put("t", o.text)
    j.put("u", o.uri?.toString() ?: "")
    j.put("n", o.name)
    putLayerExtras(j, o)
    return j
}

internal fun MainActivity.putLayerExtras(j: JSONObject, o: OverlayItem) {
    j.put("r", o.rotation.toDouble())
    j.put("a", o.alpha.toDouble())
    j.put("fl", o.flip)
    j.put("st", o.startMs)
    j.put("en", o.endMs)
    j.put("sy", o.style)
    j.put("al", o.align)
    j.put("fn", o.fontFile)
    j.put("of", o.offsetMs)
    j.put("vl", o.vol)
    j.put("ai", o.animIn)
    j.put("ao", o.animOut)
    j.put("ay", o.animAll)
    j.put("am", o.animMs)
}

internal fun MainActivity.projectJson(): JSONObject {
    val j = JSONObject()
    j.put("video", videoUri.toString())
    val ca = JSONArray()
    for (c in clips) ca.put(JSONObject().put("u", c.uri.toString()).put("d", c.dur))
    j.put("clips", ca)
    j.put("trans", JSONArray(trans))
    j.put("trms", trMs)
    j.put("name", videoName)
    j.put("durMs", durMs)
    j.put("pos", trim.positionMs)
    val sa = JSONArray()
    for (sg in segs) sa.put(segToJson(sg))
    j.put("segs", sa)
    j.put("hist", snapsToJson(history))
    j.put("redo", snapsToJson(redoStack))

    val la = JSONArray()
    for (o in layer.items) la.put(layerJson(o))
    j.put("layers", la)

    val aa = JSONArray()
    for (a in audios) {
        val aj = JSONObject()
        aj.put("k", a.kind)
        aj.put("u", a.uri?.toString() ?: "")
        aj.put("p", a.path)
        aj.put("n", a.name)
        aj.put("v", a.vol)
        aj.put("d", a.durMs)
        aj.put("st", a.startMs)
        aj.put("en", a.endMs)
        aj.put("of", a.offsetMs)
        aj.put("lp", a.loop)
        aj.put("pp", a.perPart)
        aj.put("po", a.origPath)
        aj.put("nr", a.nr)
        aj.put("vo", a.voice)
        aj.put("fx", a.fx)
        aj.put("ld", a.leadMs)
        aa.put(aj)
    }
    j.put("audios", aa)
    j.put("outName", outName)
    j.put("mute", muteOrig)
    j.put("vol", origVol)
    j.put("autocut", autocutOn)
    j.put("tpl", tplPath ?: "")
    j.put("tplName", tplName)
    j.put("tplL", tplL.toDouble())
    j.put("tplT", tplT.toDouble())
    j.put("tplR", tplR.toDouble())
    j.put("tplB", tplB.toDouble())
    j.put("look", flLook)
    j.put("bright", flBright)
    j.put("contrast", flContrast)
    j.put("sat", flSat)

    val z = JSONObject()
    z.put("s", layer.vScale.toDouble())
    z.put("x", layer.vTx.toDouble())
    z.put("y", layer.vTy.toDouble())
    j.put("zoom", z)

    j.put("quality", quality)
    j.put("rw", ratioW)
    j.put("rh", ratioH)
    j.put("fill", fillMode)
    j.put("dur", etDur.text.toString())
    j.put("prefix", etPrefix.text.toString())
    j.put("start", etStart.text.toString())
    return j
}

internal fun MainActivity.saveProject() {
    val id = projectId ?: return
    val u = videoUri ?: return
    if (durMs <= 0L || segs.isEmpty()) return
    ProjectStore.save(this, id, projectJson())
    makeThumb(id, u)
}

internal fun MainActivity.makeThumb(id: String, u: Uri) {
    val f = ProjectStore.thumbFile(this, id)
    if (f.exists()) return
    val app = applicationContext
    Thread {
        try {
            val b: Bitmap? = if (Still.isStill(app, u)) Still.bitmap(app, u, 360) else {
                val r = MediaMetadataRetriever()
                r.setDataSource(app, u)
                val fb = r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                r.release()
                fb
            }
            if (b != null) {
                val h = 200
                val w = maxOf(1, b.width * h / maxOf(b.height, 1))
                val sb = Bitmap.createScaledBitmap(b, w, h, true)
                FileOutputStream(f).use { sb.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            }
        } catch (e: Exception) {
        }
    }.start()
}

internal fun MainActivity.restoreProject(id: String) {
    val j = ProjectStore.load(this, id)
    if (j == null) {
        Toast.makeText(this, "Proyek tidak ditemukan", Toast.LENGTH_SHORT).show()
        return
    }
    projectId = id
    videoName = j.optString("name", "")
    pendingSegs = j.optJSONArray("segs")
    pendingHist = j.optJSONArray("hist")
    pendingRedo = j.optJSONArray("redo")
    pendingPos = j.optLong("pos", 0L)
    quality = j.optInt("quality", 1)
    qualityChip.text = qLabel()
    ratioW = j.optInt("rw", 9).coerceAtLeast(1)
    ratioH = j.optInt("rh", 16).coerceAtLeast(1)
    fillMode = j.optBoolean("fill", true)
    ratioChip.text = ratioLabel()
    etDur.setText(j.optString("dur", "150"))
    etPrefix.setText(j.optString("prefix", "Episode"))
    etStart.setText(j.optString("start", "1"))
    refreshLabel()

    // lapisan visual
    val la = j.optJSONArray("layers")
    if (la != null) {
        layer.items.clear()
        for (n in 0 until la.length()) {
            val lj = la.optJSONObject(n) ?: continue
            val o = OverlayItem(lj.optInt("k", 0))
            o.cx = lj.optDouble("x", 0.5).toFloat()
            o.cy = lj.optDouble("y", 0.5).toFloat()
            o.size = lj.optDouble("s", 0.2).toFloat()
            o.color = lj.optInt("c", Color.WHITE)
            o.font = lj.optInt("f", 0)
            o.text = lj.optString("t", "")
            o.name = lj.optString("n", "")
            o.rotation = lj.optDouble("r", 0.0).toFloat()
            o.alpha = lj.optDouble("a", 1.0).toFloat()
            o.flip = lj.optBoolean("fl", false)
            o.startMs = lj.optLong("st", 0L)
            o.endMs = lj.optLong("en", 0L)
            o.style = lj.optInt("sy", 0)
            o.align = lj.optInt("al", 1)
            o.fontFile = lj.optString("fn", "")
            o.offsetMs = lj.optLong("of", 0L)
            // proyek lama belum punya suara video tempelan: tetap bisu
            o.vol = lj.optInt("vl", 0)
            o.animIn = lj.optInt("ai", 0)
            o.animOut = lj.optInt("ao", 0)
            o.animAll = lj.optInt("ay", 0)
            o.animMs = lj.optLong("am", 600L).coerceIn(200L, 2000L)
            if (o.kind == 0 || o.kind == 3) {
                val us = lj.optString("u", "")
                if (us.isEmpty()) continue
                val u = Uri.parse(us)
                val bmp = if (o.kind == 0) loadBitmap(u) else videoFirstFrame(u)
                if (bmp == null) continue
                o.uri = u
                o.src = bmp
                if (o.kind == 3) o.mediaMs = durationOf(u)
            }
            layer.items.add(o)
        }
    }

    // lapisan audio
    audios.clear()
    val aa = j.optJSONArray("audios")
    if (aa != null) {
        for (n in 0 until aa.length()) {
            val aj = aa.optJSONObject(n) ?: continue
            val path = aj.optString("p", "")
            val us = aj.optString("u", "")
            if (path.isNotEmpty() && !File(path).exists()) continue
            if (path.isEmpty() && us.isEmpty()) continue
            audios.add(
                AudioItem(
                    aj.optInt("k", 0),
                    if (us.isNotEmpty()) Uri.parse(us) else null,
                    path,
                    aj.optString("n", "audio"),
                    aj.optInt("v", 40),
                    aj.optLong("d", 0L)
                ).apply {
                    startMs = aj.optLong("st", 0L)
                    endMs = aj.optLong("en", 0L)
                    offsetMs = aj.optLong("of", 0L)
                    loop = aj.optBoolean("lp", kind == 0)
                    perPart = aj.optBoolean("pp", true)
                    leadMs = aj.optLong("ld", 0L)
                    origPath = aj.optString("po", "")
                    nr = aj.optBoolean("nr", false)
                    voice = aj.optInt("vo", 0)
                    fx = aj.optInt("fx", 0)
                    if (origPath.isNotEmpty() && !File(origPath).exists()) {
                        origPath = ""
                        nr = false
                        voice = 0
                        fx = 0
                    }
                }
            )
        }
    }
    muteOrig = j.optBoolean("mute", false)
    outName = j.optString("outName", "")
    origVol = j.optInt("vol", 100)
    autocutOn = j.optBoolean("autocut", true)
    partStash = null
    flLook = j.optInt("look", 0)
    flBright = j.optInt("bright", 0)
    flContrast = j.optInt("contrast", 0)
    flSat = j.optInt("sat", 0)
    val tp = j.optString("tpl", "")
    if (tp.isNotEmpty() && File(tp).exists()) {
        val tb = BitmapFactory.decodeFile(tp)
        if (tb != null) {
            setTemplate(
                tp, j.optString("tplName", ""), tb,
                j.optDouble("tplL", 0.0).toFloat(), j.optDouble("tplT", 0.0).toFloat(),
                j.optDouble("tplR", 1.0).toFloat(), j.optDouble("tplB", 1.0).toFloat(),
                false, false
            )
        }
    } else if (tplBmp != null) {
        setTemplate(null, "", null, 0f, 0f, 1f, 1f, false, false)
    }

    val z = j.optJSONObject("zoom")
    if (z != null) {
        val zs0 = z.optDouble("s", 1.0).toFloat()
        layer.vScale = if (zs0.isNaN() || zs0 < 0.3f) 1f else zs0.coerceIn(0.5f, 5f)
        val zx0 = z.optDouble("x", 0.0).toFloat()
        val zy0 = z.optDouble("y", 0.0).toFloat()
        layer.vTx = if (zx0.isNaN()) 0f else zx0.coerceIn(-2f, 2f)
        layer.vTy = if (zy0.isNaN()) 0f else zy0.coerceIn(-2f, 2f)
        layer.post { applyZoom() }
    }
    layer.refresh()
    refreshTints()

    val vu = j.optString("video", "")
    clips.clear()
    val ca = j.optJSONArray("clips")
    if (ca != null) {
        for (k in 0 until ca.length()) {
            val c = ca.optJSONObject(k) ?: continue
            val cu = Uri.parse(c.optString("u", ""))
            var cd = c.optLong("d", 0L)
            if (cd <= 0L) cd = durationOf(cu)
            clips.add(EditClip(cu, cd))
        }
    }
    if (clips.size == 1) clips[0].dur = 0L
    trans.clear()
    val ta = j.optJSONArray("trans")
    if (ta != null) for (k in 0 until ta.length()) trans.add(ta.optString(k, "none"))
    trMs = j.optLong("trms", 1000L).coerceIn(200L, 2000L)
    syncTrans()
    if (vu.isNotEmpty()) loadVideo(clips.firstOrNull()?.uri ?: Uri.parse(vu), false)
}

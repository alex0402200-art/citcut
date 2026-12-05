package com.contoh.vidioeditor

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Pemetaan waktu murni (tanpa Android) supaya mudah diuji. */
object TemplateMap {
    /** Panjang slot baru: dipotong ke panjang slot template kalau video pilihan lebih panjang. */
    fun newLens(slotLens: LongArray, picked: LongArray): LongArray =
        LongArray(slotLens.size) { minOf(slotLens[it], maxOf(1L, picked[it])) }

    /**
     * Memindahkan waktu [p] di sumbu lama (slot sepanjang [oldLens]) ke sumbu baru ([newLens]).
     * Waktu di dalam slot dipertahankan dari awal slot, dipotong kalau slot baru lebih pendek.
     */
    fun map(p: Long, oldLens: LongArray, newLens: LongArray): Long {
        var o = 0L
        var n = 0L
        for (i in oldLens.indices) {
            if (p < o + oldLens[i]) return n + minOf(p - o, newLens[i]).coerceAtLeast(0L)
            o += oldLens[i]
            n += newLens[i]
        }
        return n
    }
}

class TemplateInfo(
    val id: String,
    val name: String,
    val rw: Int,
    val rh: Int,
    val slots: LongArray,
    val poster: File?
) {
    val totalMs: Long get() = slots.sum()
}

/**
 * Template = proyek tanpa video utamanya. Tiap klip utama menjadi satu "slot" kosong;
 * lapisan, musik, bingkai, warna, transisi dan ukuran ikut tersimpan.
 * Disimpan di filesDir/tplpacks/<id>/ (template.json, poster.jpg, assets/).
 * Folder ini sengaja beda dari filesDir/templates yang dipakai bingkai video.
 */
object TemplateStore {
    private fun root(ctx: Context) = File(ctx.filesDir, "tplpacks").apply { mkdirs() }

    private fun safeId(id: String) = id.isNotEmpty() && id.all { it.isLetterOrDigit() }

    private fun folder(ctx: Context, id: String): File? =
        if (safeId(id)) File(root(ctx), id) else null

    fun list(ctx: Context): List<TemplateInfo> {
        val out = ArrayList<TemplateInfo>()
        val dirs = root(ctx).listFiles { f -> f.isDirectory } ?: return out
        for (d in dirs) {
            try {
                val j = JSONObject(File(d, "template.json").readText())
                val sa = j.getJSONArray("slots")
                val slots = LongArray(sa.length()) { sa.getLong(it) }
                if (slots.isEmpty()) continue
                val poster = File(d, "poster.jpg").takeIf { it.exists() }
                out.add(
                    TemplateInfo(
                        d.name, j.optString("tname", "Template"),
                        j.optInt("rw", 9), j.optInt("rh", 16), slots, poster
                    )
                )
            } catch (e: Exception) {
                // folder rusak dilewati
            }
        }
        out.sortBy { it.name.lowercase() }
        return out
    }

    fun nameTaken(ctx: Context, name: String) =
        list(ctx).any { it.name.equals(name.trim(), ignoreCase = true) }

    fun delete(ctx: Context, id: String) {
        val d = folder(ctx, id) ?: return
        if (d.parentFile == root(ctx)) d.deleteRecursively()
    }

    private fun copyIn(ctx: Context, from: Uri, dir: File, base: String): String? {
        return try {
            val ext = (from.lastPath() ?: "").substringAfterLast('.', "").take(5)
                .filter { it.isLetterOrDigit() }.ifEmpty { "bin" }
            val f = File(dir, "$base.$ext")
            val ins: java.io.InputStream? =
                if (from.scheme == "file") java.io.FileInputStream(File(from.path ?: "")) else ctx.contentResolver.openInputStream(from)
            if (ins == null) {
                null
            } else {
                ins.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                f.name
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun Uri.lastPath(): String? = this.lastPathSegment

    private fun copyFile(src: File, dir: File, base: String): String? = try {
        val ext = src.name.substringAfterLast('.', "bin").take(5)
        val f = File(dir, "$base.$ext")
        src.copyTo(f, overwrite = true)
        f.name
    } catch (e: Exception) {
        null
    }

    /** Simpan [proj] (JSON proyek) sebagai template. Mengembalikan pesan galat, atau null kalau berhasil. */
    fun save(ctx: Context, nameIn: String, proj: JSONObject, poster: File?): String? {
        val name = nameIn.trim()
        if (name.isEmpty()) return "Nama template kosong"
        if (nameTaken(ctx, name)) return "Nama \"$name\" sudah dipakai"
        val j = JSONObject(proj.toString())
        val ca = j.optJSONArray("clips") ?: JSONArray()
        val slots = JSONArray()
        if (ca.length() > 1) {
            for (k in 0 until ca.length()) slots.put(ca.getJSONObject(k).optLong("d", 0L))
        } else if (ca.length() == 1) {
            slots.put(j.optLong("durMs", 0L))
        }
        if (slots.length() == 0) return "Proyek belum punya video"
        for (k in 0 until slots.length()) if (slots.getLong(k) <= 0L) return "Durasi klip belum terbaca"

        val id = ProjectStore.newId()
        val dir = File(root(ctx), id)
        val assets = File(dir, "assets")
        assets.mkdirs()
        try {
            val la = j.optJSONArray("layers")
            if (la != null) {
                for (n in 0 until la.length()) {
                    val lj = la.getJSONObject(n)
                    val k = lj.optInt("k", 0)
                    if (k != 0 && k != 3) continue
                    val us = lj.optString("u", "")
                    if (us.isEmpty()) continue
                    val nm = copyIn(ctx, Uri.parse(us), assets, "l$n")
                        ?: return fail(dir, "Gambar/video tempelan tidak bisa disalin")
                    lj.put("u", "assets/$nm")
                }
            }
            val aa = j.optJSONArray("audios")
            if (aa != null) {
                for (n in 0 until aa.length()) {
                    val aj = aa.getJSONObject(n)
                    val p = aj.optString("p", "")
                    val us = aj.optString("u", "")
                    val nm = when {
                        p.isNotEmpty() && File(p).exists() -> copyFile(File(p), assets, "a$n")
                        us.isNotEmpty() -> copyIn(ctx, Uri.parse(us), assets, "a$n")
                        else -> null
                    } ?: return fail(dir, "Audio tidak bisa disalin")
                    aj.put("p", "assets/$nm")
                    aj.put("u", "")
                }
            }
            val tp = j.optString("tpl", "")
            if (tp.isNotEmpty()) {
                val nm = if (File(tp).exists()) copyFile(File(tp), assets, "frame") else null
                j.put("tpl", if (nm != null) "assets/$nm" else "")
            }
            for (key in listOf("video", "clips", "hist", "redo", "pos", "segs", "outName", "name", "id", "updatedAt", "done")) {
                j.remove(key)
            }
            j.put("tname", name)
            j.put("slots", slots)
            File(dir, "template.json").writeText(j.toString())
            if (poster != null && poster.exists()) poster.copyTo(File(dir, "poster.jpg"), overwrite = true)
        } catch (e: Exception) {
            return fail(dir, "Gagal menyimpan: ${e.message}")
        }
        return null
    }

    private fun fail(dir: File, msg: String): String {
        dir.deleteRecursively()
        return msg
    }

    /**
     * Buat proyek baru dari template. [uris] dan [durs] = video untuk tiap slot, urut.
     * Mengembalikan id proyek baru, atau null kalau gagal.
     */
    fun instantiate(ctx: Context, id: String, uris: List<Uri>, durs: LongArray): String? {
        val dir = folder(ctx, id) ?: return null
        return try {
            val j = JSONObject(File(dir, "template.json").readText())
            val sa = j.getJSONArray("slots")
            val old = LongArray(sa.length()) { sa.getLong(it) }
            if (uris.size != old.size || durs.size != old.size) return null
            val nl = TemplateMap.newLens(old, durs)
            val single = old.size == 1
            val total = if (single) durs[0] else nl.sum()
            val shown = if (single) minOf(old[0], durs[0]) else total

            val newId = ProjectStore.newId()
            val pa = File(ctx.filesDir, "projassets/$newId").apply { mkdirs() }
            File(dir, "assets").listFiles()?.forEach { it.copyTo(File(pa, it.name), overwrite = true) }
            fun abs(rel: String) = File(pa, rel.removePrefix("assets/"))

            val la = j.optJSONArray("layers")
            if (la != null) {
                for (n in 0 until la.length()) {
                    val lj = la.getJSONObject(n)
                    val u = lj.optString("u", "")
                    if (u.startsWith("assets/")) lj.put("u", Uri.fromFile(abs(u)).toString())
                    val st = TemplateMap.map(lj.optLong("st", 0L), old, nl)
                    lj.put("st", st)
                    val en = lj.optLong("en", 0L)
                    if (en > 0L) lj.put("en", maxOf(TemplateMap.map(en, old, nl), st + 300L))
                }
            }
            val aa = j.optJSONArray("audios")
            if (aa != null) {
                for (n in 0 until aa.length()) {
                    val aj = aa.getJSONObject(n)
                    val p = aj.optString("p", "")
                    if (p.startsWith("assets/")) aj.put("p", abs(p).absolutePath)
                    aj.put("st", TemplateMap.map(aj.optLong("st", 0L), old, nl))
                    val en = aj.optLong("en", 0L)
                    if (en > 0L) aj.put("en", TemplateMap.map(en, old, nl))
                }
            }
            val tp = j.optString("tpl", "")
            if (tp.startsWith("assets/")) j.put("tpl", abs(tp).absolutePath)

            val ca = JSONArray()
            for (k in uris.indices) {
                ca.put(JSONObject().put("u", uris[k].toString()).put("d", if (single) 0L else nl[k]))
            }
            j.put("clips", ca)
            j.put("video", uris[0].toString())
            j.put("name", j.optString("tname", "Template"))
            j.put("durMs", total)
            j.put("segs", JSONArray().put(JSONArray().put(0L).put(shown)))
            j.put("hist", JSONArray())
            j.put("redo", JSONArray())
            j.put("pos", 0L)
            j.put("outName", "")
            j.remove("slots")
            j.remove("tname")
            ProjectStore.save(ctx, newId, j)
            val poster = File(dir, "poster.jpg")
            if (poster.exists()) poster.copyTo(ProjectStore.thumbFile(ctx, newId), overwrite = true)
            newId
        } catch (e: Exception) {
            null
        }
    }
}

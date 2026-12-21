package com.contoh.vidioeditor

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONObject
import java.io.File

/** Menyimpan proyek edit sebagai file JSON kecil di penyimpanan aplikasi. */
object ProjectStore {
    private fun dir(ctx: Context): File = File(ctx.filesDir, "projects").apply { mkdirs() }

    fun newId(): String = System.currentTimeMillis().toString(36) + (100..999).random()

    private fun file(ctx: Context, id: String) = File(dir(ctx), "$id.json")

    fun thumbFile(ctx: Context, id: String) = File(dir(ctx), "$id.jpg")

    fun load(ctx: Context, id: String): JSONObject? = try {
        val f = file(ctx, id)
        if (f.exists()) JSONObject(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    fun save(ctx: Context, id: String, json: JSONObject) {
        try {
            val old = load(ctx, id)
            json.put("id", id)
            json.put("updatedAt", System.currentTimeMillis())
            json.put("done", old?.optBoolean("done", false) ?: false)
            file(ctx, id).writeText(json.toString())
        } catch (e: Exception) {
        }
    }

    fun markDone(ctx: Context, id: String, done: Boolean) {
        try {
            val j = load(ctx, id) ?: return
            j.put("done", done)
            file(ctx, id).writeText(j.toString())
        } catch (e: Exception) {
        }
    }

    fun delete(ctx: Context, id: String) {
        file(ctx, id).delete()
        thumbFile(ctx, id).delete()
    }

    /** Semua proyek, yang terbaru diubah ada di atas. */
    fun list(ctx: Context): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        val files = dir(ctx).listFiles { f -> f.name.endsWith(".json") } ?: return out
        for (f in files) {
            try {
                out.add(JSONObject(f.readText()))
            } catch (e: Exception) {
            }
        }
        out.sortByDescending { it.optLong("updatedAt", 0L) }
        return out
    }
}

/** Pengaturan sederhana: folder tujuan hasil ekspor. */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("citcut", Context.MODE_PRIVATE)

    fun treeUri(ctx: Context): Uri? = sp(ctx).getString("tree", null)?.let { Uri.parse(it) }

    fun setTree(ctx: Context, u: Uri?) {
        sp(ctx).edit().apply {
            if (u == null) remove("tree") else putString("tree", u.toString())
        }.apply()
    }

    fun folderLabel(ctx: Context): String {
        val t = treeUri(ctx) ?: return "Movies/citcut"
        return try {
            val id = DocumentsContract.getTreeDocumentId(t)
            val path = id.substringAfter(':', id)
            if (path.isEmpty()) "Penyimpanan internal" else path
        } catch (e: Exception) {
            "folder pilihan"
        }
    }
}

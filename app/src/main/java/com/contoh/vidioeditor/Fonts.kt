package com.contoh.vidioeditor

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/**
 * "Font saya": pengguna memilih satu folder (misalnya folder font di memori perangkat).
 * Setiap kali daftar font dibuka, isi folder dibaca lagi dan file font yang baru disalin
 * ke penyimpanan aplikasi, jadi font yang ditaruh di sana langsung muncul.
 */
object FontStore {
    private const val PREFS = "citcut_fonts"
    private const val KEY = "tree"

    fun isFontName(name: String): Boolean {
        val n = name.lowercase()
        return n.endsWith(".ttf") || n.endsWith(".otf") || n.endsWith(".ttc")
    }

    private fun dir(ctx: Context): File {
        val d = File(ctx.filesDir, "fonts")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun treeUri(ctx: Context): Uri? {
        val s = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return null
        return Uri.parse(s)
    }

    fun saveTree(ctx: Context, u: Uri) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, u.toString()).apply()
    }

    /** Nama file aman untuk disimpan di penyimpanan aplikasi. */
    fun safeName(name: String): String = name.replace(Regex("[^A-Za-z0-9._ -]"), "_")

    /** Font yang sudah tersalin di penyimpanan aplikasi, urut nama. */
    fun local(ctx: Context): List<File> {
        val all = dir(ctx).listFiles() ?: return emptyList()
        return all.filter { it.isFile && isFontName(it.name) }.sortedBy { it.name.lowercase() }
    }

    /** Nama tampilan: nama file tanpa ekstensi. */
    fun label(f: File): String = f.name.substringBeforeLast('.')

    /**
     * Baca folder pilihan dan salin font yang baru atau berubah.
     * Mengembalikan font yang ada di folder sekarang, atau semua salinan lokal kalau folder tidak terbaca.
     */
    fun sync(ctx: Context): List<File> {
        val tree = treeUri(ctx) ?: return local(ctx)
        val present = HashSet<String>()
        try {
            val docId = DocumentsContract.getTreeDocumentId(tree)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE
            )
            val c = ctx.contentResolver.query(children, cols, null, null, null) ?: return local(ctx)
            try {
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val size = c.getLong(2)
                    if (!isFontName(name)) continue
                    val target = File(dir(ctx), safeName(name))
                    present.add(target.name)
                    if (target.exists() && target.length() == size) continue
                    val src = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    copy(ctx, src, target)
                }
            } finally {
                c.close()
            }
        } catch (e: Exception) {
            return local(ctx)
        }
        return local(ctx).filter { it.name in present }
    }

    private fun copy(ctx: Context, src: Uri, target: File) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            ctx.contentResolver.openInputStream(src)?.use { input ->
                tmp.outputStream().use { out -> input.copyTo(out) }
            }
            if (tmp.length() > 0L) {
                if (target.exists()) target.delete()
                tmp.renameTo(target)
            }
        } catch (e: Exception) {
            // file ini dilewati; yang lain tetap disalin
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}

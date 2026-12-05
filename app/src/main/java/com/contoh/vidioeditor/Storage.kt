package com.contoh.vidioeditor

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/** Menyimpan pilihan folder hasil ekspor. Kosong = default (Movies/VidioEditor di galeri). */
object Storage {
    private const val PREF = "citcut"
    private const val KEY = "tree"
    const val DEFAULT_LABEL = "Movies/VidioEditor"

    fun treeUri(c: Context): Uri? =
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)?.let { Uri.parse(it) }

    fun setTree(c: Context, u: Uri?) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().apply {
            if (u == null) remove(KEY) else putString(KEY, u.toString())
        }.apply()
    }

    fun label(c: Context): String {
        val t = treeUri(c) ?: return DEFAULT_LABEL
        return try {
            DocumentsContract.getTreeDocumentId(t).substringAfter(':').ifEmpty { "Penyimpanan internal" }
        } catch (_: Exception) {
            "Folder pilihan"
        }
    }
}

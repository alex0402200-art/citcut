package com.contoh.vidioeditor

import android.graphics.Bitmap
import android.net.Uri
import org.json.JSONArray

/**
 * Data bersama editor (hanya data, tanpa View).
 * Fitur baru cukup membaca/menulis di sini, tanpa menyentuh isi MainActivity.
 */
class EditorState {
    // proyek
    var projectId: String? = null
    var videoName: String = ""

    // ukuran dan kualitas hasil
    var quality: Int = 1
    var ratioW: Int = 9
    var ratioH: Int = 16
    var ratioAuto: Boolean = false
    var videoAspect: Float = 0f
    var zoomMode: Boolean = false
    var fillMode: Boolean = true

    // suara video asli
    var muteOrig: Boolean = false
    var origVol: Int = 100

    // filter warna
    var flLook: Int = 0
    var flBright: Int = 0
    var flContrast: Int = 0
    var flSat: Int = 0

    // template (bingkai)
    var tplBmp: Bitmap? = null
    var tplPath: String? = null
    var tplName: String = ""
    var tplL: Float = 0f
    var tplT: Float = 0f
    var tplR: Float = 1f
    var tplB: Float = 1f

    // data lain (klip, audio, potongan, proyek, dsb.)
    var videoUri: Uri? = null
    var durMs: Long = 0L
    val audios: MutableList<AudioItem> = mutableListOf<AudioItem>()
    var segsReady: Boolean = false
    var lastSavedKey: String = ""
    var pendingHist: JSONArray? = null
    var pendingRedo: JSONArray? = null
    var autocutOn: Boolean = false
    var partStash: OverlayItem? = null
    var exporting: Boolean = false
    val clips: ArrayList<EditClip> = ArrayList<EditClip>()
    var curClip: Int = 0
    var clipSwitching: Boolean = false
    var switchTarget: Long = 0L
    var pendingSegs: JSONArray? = null
    var pendingPos: Long = 0L
    val segs: MutableList<LongArray> = mutableListOf<LongArray>()
    var selSeg: Int = -1
    val history: ArrayList<List<LongArray>> = ArrayList<List<LongArray>>()
    val redoStack: ArrayList<List<LongArray>> = ArrayList<List<LongArray>>()
    var pendingReplace: OverlayItem? = null
    var selAudio: AudioItem? = null
    var pendingReplaceAudio: AudioItem? = null
    var pendingRerecord: AudioItem? = null
    var recFollows: Boolean = false
    var outName: String = ""
    var trackRefs: List<Any> = emptyList()
    var cropOpen: Boolean = false
    var cropOldW: Int = 9
    var cropOldH: Int = 16
    var cropOldFill: Boolean = true
    var cropOldS: Float = 1f
    var cropOldX: Float = 0f
    var cropOldY: Float = 0f
    var animOpen: Boolean = false
    var textOpen: Boolean = false
    var trOpen: Boolean = false
    var trJoin: Int = 0
    var trMs: Long = 1000L
    val trans: ArrayList<String> = ArrayList<String>()
    var trActive: Boolean = false
    var popupKey: String = ""
    var previewTok: Int = 0
    var fxBusy: Boolean = false
    /** Kecepatan putar pratinjau yang sedang dipakai pemutar (100 = normal). */
    var curSpeedPct: Long = 100L
    var uiPlaying: Boolean = false
    var loadHidden: Boolean = false
}

/** Satu video di daftar klip. Semua waktu di editor memakai sumbu gabungan semua klip. */
internal class EditClip(val uri: Uri, var dur: Long)

internal class PickRow(val icon: Int, val label: String)

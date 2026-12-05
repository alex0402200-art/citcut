package com.contoh.vidioeditor

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/** Panel bawah untuk mengatur lapisan. Pratinjau di atasnya tidak digelapkan. */
object LayerSheets {
    private const val PANEL = "#000000"
    private const val RAISED = "#2B2B2E"
    private const val ACCENT = "#00C2FF"
    private const val FG = "#F5F5F7"
    private const val MUTED = "#A1A1A6"

    internal fun dp(a: Activity, n: Int) = (n * a.resources.displayMetrics.density).toInt()

    internal fun round(a: Activity, hex: String, r: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(hex))
        cornerRadius = dp(a, r).toFloat()
    }

    internal fun label(a: Activity, box: LinearLayout, t: String) {
        box.addView(TextView(a).apply {
            text = t
            textSize = 12f
            setTextColor(Color.parseColor(MUTED))
            setPadding(0, dp(a, 12), 0, dp(a, 6))
        })
    }

    private fun slider(a: Activity, box: LinearLayout, value: Int, top: Int = 100, change: (Int) -> Unit) {
        box.addView(SeekBar(a).apply {
            max = top
            progress = value.coerceIn(0, top)
            progressTintList = ColorStateList.valueOf(Color.parseColor(ACCENT))
            thumbTintList = ColorStateList.valueOf(Color.parseColor(ACCENT))
            setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) change(progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        })
    }

    internal fun chips(a: Activity, box: LinearLayout, names: List<String>, selected: Int, pick: (Int) -> Unit) {
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        val all = ArrayList<TextView>()
        fun paint(on: Int) {
            for ((i, v) in all.withIndex()) {
                v.background = round(a, if (i == on) ACCENT else RAISED, 8)
                v.setTextColor(Color.parseColor(if (i == on) "#04121A" else FG))
            }
        }
        for ((i, n) in names.withIndex()) {
            val v = TextView(a).apply {
                text = n
                textSize = 13f
                gravity = Gravity.CENTER
                minWidth = dp(a, 56)
                setPadding(dp(a, 12), 0, dp(a, 12), 0)
                setOnClickListener {
                    paint(i)
                    pick(i)
                }
            }
            all.add(v)
            row.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 40)).apply {
                setMargins(0, 0, dp(a, 8), 0)
            })
        }
        paint(selected)
        box.addView(HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
    }

    internal fun button(a: Activity, t: String, filled: Boolean, click: () -> Unit) = TextView(a).apply {
        text = t
        textSize = 14f
        gravity = Gravity.CENTER
        setTypeface(null, Typeface.BOLD)
        background = round(a, if (filled) ACCENT else RAISED, 8)
        setTextColor(Color.parseColor(if (filled) "#04121A" else FG))
        setPadding(dp(a, 18), 0, dp(a, 18), 0)
        setOnClickListener { click() }
    }

    internal fun sheet(
        a: Activity, title: String, heightPart: Float, close: String = "Selesai",
        body: (LinearLayout, Dialog) -> Unit
    ): Dialog {
        val d = Dialog(a)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(PANEL))
            setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 12))
        }
        val head = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                TextView(a).apply {
                    text = title
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(FG))
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(button(a, close, true) { d.dismiss() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 36)))
        }
        root.addView(head)
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        body(box, d)
        root.addView(
            ScrollView(a).apply { addView(box) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        d.setContentView(root)
        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.parseColor(PANEL)))
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setGravity(Gravity.BOTTOM)
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        d.show()
        d.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (a.resources.displayMetrics.heightPixels * heightPart).toInt()
        )
        return d
    }

    /** Edit teks bebas atau teks Part: isi, ukuran, warna, huruf, gaya, rata, transparansi. */
    fun editText(a: Activity, o: OverlayItem, change: () -> Unit, delete: () -> Unit, done: () -> Unit) {
        var removed = false
        val d = sheet(a, if (o.kind == 1) "Teks Part / Episode" else "Edit teks", 0.46f) { box, dialog ->
            if (o.kind == 2) {
                box.addView(EditText(a).apply {
                    setText(o.text)
                    hint = "Tulis teks di sini"
                    textSize = 16f
                    setTextColor(Color.parseColor(FG))
                    setHintTextColor(Color.parseColor(MUTED))
                    background = round(a, "#19191B", 8)
                    setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10))
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    setSelectAllOnFocus(o.text == "Teks bebas")
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                        override fun afterTextChanged(s: Editable?) {
                            o.text = s?.toString() ?: ""
                            change()
                        }
                    })
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(a, 10), 0, 0)
                })
            } else {
                label(a, box, "Isi teks berubah otomatis tiap potongan. Awalan dan nomor mulai diatur di Autocut.")
            }

            label(a, box, "Ukuran (atau cubit di pratinjau)")
            slider(a, box, ((o.size - 0.02f) / 0.23f * 100).toInt()) {
                o.size = 0.02f + 0.23f * it / 100f
                change()
            }

            label(a, box, "Warna")
            val dots = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            val colors = listOf(
                "#FFFFFF", "#000000", "#FFD400", "#FF3B30", "#FF9500",
                "#34C759", "#00C2FF", "#0A66FF", "#AF52DE", "#FF2D92"
            )
            for (hex in colors) {
                val col = Color.parseColor(hex)
                dots.addView(View(a).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(col)
                        setStroke(dp(a, 1), Color.GRAY)
                    }
                    contentDescription = "Warna $hex"
                    setOnClickListener {
                        o.color = col
                        change()
                    }
                }, LinearLayout.LayoutParams(dp(a, 36), dp(a, 36)).apply { setMargins(0, 0, dp(a, 10), 0) })
            }
            box.addView(HorizontalScrollView(a).apply {
                isHorizontalScrollBarEnabled = false
                addView(dots)
            })

            label(a, box, "Jenis huruf")
            chips(a, box, TextRender.fontNames, o.font) {
                o.font = it
                change()
            }
            label(a, box, "Gaya")
            chips(a, box, TextRender.styleNames, o.style) {
                o.style = it
                change()
            }
            label(a, box, "Rata (untuk teks lebih dari satu baris)")
            chips(a, box, TextRender.alignNames, o.align) {
                o.align = it
                change()
            }
            label(a, box, "Kepekatan")
            slider(a, box, (o.alpha * 100).toInt()) {
                o.alpha = (it / 100f).coerceAtLeast(0.05f)
                change()
            }
            box.addView(button(a, "Hapus teks", false) {
                removed = true
                dialog.dismiss()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 44)).apply {
                setMargins(0, dp(a, 16), 0, 0)
            })
        }
        d.setOnDismissListener {
            if (removed || (o.kind == 2 && o.text.isBlank())) delete() else done()
        }
    }

    /** Kepekatan lapisan (100 = pekat). */
    fun opacity(a: Activity, o: OverlayItem, change: () -> Unit, done: () -> Unit) {
        val d = sheet(a, "Transparansi", 0.22f) { box, _ ->
            label(a, box, "Geser ke kiri supaya makin tembus pandang")
            slider(a, box, (o.alpha * 100).toInt()) {
                o.alpha = (it / 100f).coerceAtLeast(0.05f)
                change()
            }
        }
        d.setOnDismissListener { done() }
    }

    /** Putaran lapisan. */
    fun rotation(a: Activity, o: OverlayItem, change: () -> Unit, done: () -> Unit) {
        val d = sheet(a, "Putar", 0.28f) { box, dialog ->
            label(a, box, "Geser, atau putar dengan dua jari di pratinjau")
            slider(a, box, ((o.rotation + 180f) / 3.6f).toInt()) {
                o.rotation = (it * 3.6f - 180f).let { deg -> if (kotlin.math.abs(deg) < 4f) 0f else deg }
                change()
            }
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button(a, "Putar 90°", false) {
                o.rotation = (o.rotation + 90f).let { deg -> if (deg > 180f) deg - 360f else deg }
                change()
                dialog.dismiss()
            }, LinearLayout.LayoutParams(0, dp(a, 44), 1f).apply { setMargins(0, 0, dp(a, 8), 0) })
            row.addView(button(a, "Luruskan", false) {
                o.rotation = 0f
                change()
                dialog.dismiss()
            }, LinearLayout.LayoutParams(0, dp(a, 44), 1f))
            box.addView(row)
        }
        d.setOnDismissListener { done() }
    }

    private fun clock(ms: Long): String = "%02d:%02d".format(ms / 60000L, ms / 1000L % 60L)

    /** Volume 0 sampai 200 persen. */
    fun volume(a: Activity, start: Int, change: (Int) -> Unit, done: () -> Unit) {
        val d = sheet(a, "Volume", 0.28f) { box, _ ->
            val now = TextView(a).apply {
                text = "$start%"
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor(FG))
                setPadding(0, dp(a, 8), 0, 0)
            }
            box.addView(now)
            slider(a, box, start, 200) {
                now.text = "$it%"
                change(it)
            }
            label(a, box, "Di pratinjau paling keras 100%. Di hasil ekspor bisa sampai 200%.")
        }
        d.setOnDismissListener { done() }
    }

    /** Memilih dari detik ke berapa file audio mulai diputar. */
    fun audioOffset(a: Activity, item: AudioItem, done: () -> Unit) {
        val last = maxOf(item.durMs - 500L, 0L)
        val d = sheet(a, "Potong awal", 0.28f) { box, _ ->
            fun words(ms: Long) = "Mulai dari ${clock(ms)} (panjang ${clock(item.durMs)})"
            val now = TextView(a).apply {
                text = words(item.offsetMs)
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor(FG))
                setPadding(0, dp(a, 8), 0, 0)
            }
            box.addView(now)
            val steps = (last / 100L).toInt().coerceAtLeast(1)
            slider(a, box, (item.offsetMs / 100L).toInt(), steps) {
                item.offsetMs = minOf(it * 100L, last)
                now.text = words(item.offsetMs)
            }
            label(a, box, "Bagian awal yang dilewati tidak ikut terdengar.")
        }
        d.setOnDismissListener { done() }
    }

    /** Menu ekspor yang sedang terbuka. */
    class ExportPanel(val dialog: Dialog, private val folderText: TextView, private val folder: () -> String) {
        fun refreshFolder() {
            folderText.text = folder()
        }
    }

    /** Menu sebelum menyimpan: nama file, kualitas, dan folder tujuan. */
    fun export(
        a: Activity, name: String, quality: Int, info: String, folder: () -> String,
        pickFolder: () -> Unit, defaultFolder: () -> Unit,
        pickQuality: (Int) -> Unit, rename: (String) -> Unit, save: () -> Unit
    ): ExportPanel {
        var folderText: TextView? = null
        val d = sheet(a, "Ekspor video", 0.72f, "Tutup") { box, dialog ->
            label(a, box, info)
            label(a, box, "Nama file")
            box.addView(EditText(a).apply {
                setText(name)
                textSize = 16f
                setSingleLine(true)
                setTextColor(Color.parseColor(FG))
                background = round(a, "#19191B", 8)
                setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        rename(s?.toString() ?: "")
                    }
                })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            label(a, box, "Kualitas")
            chips(a, box, listOf("540p", "720p", "1080p"), quality, pickQuality)

            label(a, box, "Simpan di folder")
            val where = TextView(a).apply {
                text = folder()
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(FG))
                background = round(a, "#19191B", 8)
                setPadding(dp(a, 12), dp(a, 12), dp(a, 12), dp(a, 12))
                setOnClickListener { pickFolder() }
            }
            folderText = where
            box.addView(where, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button(a, "Pilih folder", false) { pickFolder() },
                LinearLayout.LayoutParams(0, dp(a, 44), 1f).apply { setMargins(0, 0, dp(a, 8), 0) })
            row.addView(button(a, "Folder bawaan", false) { defaultFolder() },
                LinearLayout.LayoutParams(0, dp(a, 44), 1f))
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(a, 8), 0, 0)
            })

            box.addView(button(a, "Simpan video", true) {
                dialog.dismiss()
                save()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 50)).apply {
                setMargins(0, dp(a, 18), 0, 0)
            })
        }
        return ExportPanel(d, folderText!!, folder)
    }
}

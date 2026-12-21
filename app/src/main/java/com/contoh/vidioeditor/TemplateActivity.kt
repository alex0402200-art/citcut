package com.contoh.vidioeditor

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Galeri template: pilih template, isi tiap slot dengan video sendiri, lalu jadi proyek baru. */
class TemplateActivity : AppCompatActivity() {
    private lateinit var listBox: LinearLayout
    private val cyan = Color.parseColor("#00C2FF")

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

    // pengisian slot yang sedang berjalan
    private var cur: TemplateInfo? = null
    private var picks = arrayOfNulls<Uri>(0)
    private var pickDur = LongArray(0)
    private var pendingSlot = -1
    private var slotDialog: AlertDialog? = null

    private val pickVideo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        val i = pendingSlot
        pendingSlot = -1
        if (u != null && i in picks.indices) {
            try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            val d = durationOf(u)
            if (d <= 0L) {
                Toast.makeText(this, "Video ini tidak bisa dibaca", Toast.LENGTH_SHORT).show()
            } else {
                picks[i] = u
                pickDur[i] = d
            }
        }
        showSlots()
    }

    private fun durationOf(u: Uri): Long = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(this, u)
        val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
        r.release()
        d
    } catch (e: Exception) {
        0L
    }

    private fun fmt(ms: Long): String {
        val s = (ms + 500) / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#04060F"), Color.parseColor("#0A1030"))
            )
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ikon(this@TemplateActivity, Ikon.BACK).apply {
                glyphDp = 24f
                tooltipText = "Kembali"
                contentDescription = "Kembali"
                setOnClickListener { finish() }
            }, lp(dp(48), dp(48)))
            addView(TextView(this@TemplateActivity).apply {
                text = "Template"
                textSize = 22f
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
            })
        }
        root.addView(top, lp(MATCH, WRAP).apply { setMargins(dp(12), dp(8), dp(12), dp(8)) })
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(listBox) }, lp(MATCH, 0, 1f))
        setContentView(root)

        WindowCompat.getInsetsController(window, root).let {
            it.isAppearanceLightStatusBars = false
            it.isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun label(t: String, size: Float, color: String, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.parseColor(color))
        if (bold) setTypeface(null, Typeface.BOLD)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun refresh() {
        listBox.removeAllViews()
        listBox.addView(label("Template saya", 15f, "#8FA0D8", true), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(20), dp(4), dp(20), dp(10))
        })
        val list = TemplateStore.list(this)
        if (list.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "Belum ada template.\nBuka proyek di editor, lalu tekan ikon template di bagian atas untuk menyimpannya sebagai template."
                setTextColor(Color.parseColor("#8FA0D8"))
                gravity = Gravity.CENTER
                setPadding(dp(32), dp(72), dp(32), dp(24))
            })
            return
        }
        var i = 0
        while (i < list.size) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in 0..1) {
                val t = list.getOrNull(i + k)
                r.addView(
                    if (t != null) card(t) else View(this),
                    lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) }
                )
            }
            listBox.addView(r, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(8), 0, dp(8), 0)
            })
            i += 2
        }
    }

    private fun card(t: TemplateInfo): View {
        val poster = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.parseColor("#111A3A"))
            val f = t.poster
            if (f != null) {
                try {
                    setImageBitmap(BitmapFactory.decodeFile(f.absolutePath))
                } catch (e: Exception) {
                }
            }
        }
        val del = Ikon(this, Ikon.TRASH).apply {
            glyphDp = 18f
            tint = Color.WHITE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#99000000"))
            }
            tooltipText = "Hapus template"
            contentDescription = "Hapus template"
            setOnClickListener {
                AlertDialog.Builder(this@TemplateActivity, R.style.CitcutDialog)
                    .setTitle("Hapus template?")
                    .setMessage("Template \"${t.name}\" dihapus. Proyek yang sudah dibuat darinya tidak ikut terhapus.")
                    .setPositiveButton("Hapus") { _, _ ->
                        TemplateStore.delete(this@TemplateActivity, t.id)
                        refresh()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        }
        val frame = android.widget.FrameLayout(this).apply {
            addView(poster, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(del, android.widget.FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END).apply {
                setMargins(0, dp(6), dp(6), 0)
            })
        }
        val badge = "${t.rw}:${t.rh} • ${t.slots.size} slot • ${fmt(t.totalMs)}"
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0A1128"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#26356B"))
            }
            clipToOutline = true
            addView(frame, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(190)))
            addView(
                LinearLayout(this@TemplateActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(12))
                    addView(label(t.name, 15f, "#FFFFFF", true))
                    addView(label(badge, 12f, "#8FA0D8"))
                },
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            setOnClickListener { startFill(t) }
        }
    }

    private fun startFill(t: TemplateInfo) {
        cur = t
        picks = arrayOfNulls(t.slots.size)
        pickDur = LongArray(t.slots.size)
        showSlots()
    }

    private fun showSlots() {
        val t = cur ?: return
        slotDialog?.dismiss()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        box.addView(label("Isi tiap slot dengan videomu, berurutan.", 13f, "#8FA0D8").apply { maxLines = 2 })
        for (i in t.slots.indices) {
            val got = picks[i] != null
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#141C3A"))
                    cornerRadius = dp(12).toFloat()
                    if (got) setStroke(dp(1), cyan)
                }
                setPadding(dp(12), dp(8), dp(12), dp(8))
                addView(
                    LinearLayout(this@TemplateActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(label("Slot ${i + 1} • ${fmt(t.slots[i])}", 14f, "#FFFFFF", true))
                        addView(
                            label(
                                if (got) "Terisi • video ${fmt(pickDur[i])}" +
                                    (if (pickDur[i] > t.slots[i] + 500) " (dipakai ${fmt(t.slots[i])} awal)" else "")
                                else "Belum diisi — ketuk untuk memilih video",
                                12f, if (got) "#34C759" else "#8FA0D8"
                            )
                        )
                    },
                    lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                if (got) addView(Ikon(this@TemplateActivity, Ikon.CHECK).apply {
                    glyphDp = 22f
                    tint = Color.parseColor("#34C759")
                }, lp(dp(32), dp(32)))
                setOnClickListener {
                    pendingSlot = i
                    pickVideo.launch(arrayOf("video/*"))
                }
            }
            box.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(8), 0, 0)
            })
        }
        val ready = picks.all { it != null }
        val d = AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle(t.name)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Buat proyek", null)
            .setNegativeButton("Batal") { _, _ -> cur = null }
            .create()
        d.setOnShowListener {
            val b = d.getButton(AlertDialog.BUTTON_POSITIVE)
            b.isEnabled = ready
            b.setOnClickListener {
                b.isEnabled = false
                b.text = "Menyiapkan…"
                build(t, d)
            }
        }
        d.setOnCancelListener { cur = null }
        slotDialog = d
        d.show()
    }

    private fun build(t: TemplateInfo, d: AlertDialog) {
        val uris = picks.map { it!! }
        val durs = pickDur.copyOf()
        val app = applicationContext
        Thread {
            val id = TemplateStore.instantiate(app, t.id, uris, durs)
            runOnUiThread {
                if (id == null) {
                    Toast.makeText(this, "Gagal membuat proyek dari template", Toast.LENGTH_LONG).show()
                    d.dismiss()
                    cur = null
                } else {
                    d.dismiss()
                    cur = null
                    startActivity(Intent(this, MainActivity::class.java).putExtra("projectId", id))
                }
            }
        }.start()
    }
}

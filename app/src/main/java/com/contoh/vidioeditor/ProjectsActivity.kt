package com.contoh.vidioeditor

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProjectsActivity : AppCompatActivity() {
    private lateinit var listBox: LinearLayout

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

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
            addView(Ikon(this@ProjectsActivity, Ikon.BACK).apply {
                tooltipText = "Kembali"
                contentDescription = "Kembali"
                setOnClickListener { finish() }
            }, lp(dp(48), dp(48)))
            addView(TextView(this@ProjectsActivity).apply {
                text = "Proyek Saya"
                textSize = 22f
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
            })
        }
        root.addView(top, lp(MATCH, WRAP).apply { setMargins(dp(12), dp(8), dp(12), dp(8)) })

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(
            ScrollView(this).apply { addView(listBox) },
            lp(MATCH, 0, 1f)
        )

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

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    private fun refresh() {
        listBox.removeAllViews()
        val list = ProjectStore.list(this)
        if (list.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "Belum ada proyek.\nTekan Mulai Edit untuk membuat proyek baru."
                setTextColor(Color.parseColor("#8FA0D8"))
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(80), dp(24), dp(24))
            })
            return
        }
        val fmtDate = SimpleDateFormat("d MMM HH:mm", Locale("id"))
        for (j in list) {
            listBox.addView(row(j, fmtDate), lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(16), dp(6), dp(16), dp(6))
            })
        }
    }

    private fun keptMs(j: JSONObject): Long {
        val a = j.optJSONArray("segs") ?: return j.optLong("durMs", 0L)
        var t = 0L
        for (k in 0 until a.length()) {
            val p = a.optJSONArray(k) ?: continue
            t += AudioPlan.outLen(segFromJson(p))
        }
        return t
    }

    private fun row(j: JSONObject, fmtDate: SimpleDateFormat): View {
        val id = j.optString("id")
        val done = j.optBoolean("done", false)

        val thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.parseColor("#111A3A"))
            val f = ProjectStore.thumbFile(this@ProjectsActivity, id)
            if (f.exists()) {
                try {
                    setImageBitmap(BitmapFactory.decodeFile(f.absolutePath))
                } catch (e: Exception) {
                }
            }
        }

        val title = TextView(this).apply {
            text = j.optString("name", "").ifBlank { "Proyek tanpa nama" }
            textSize = 15f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val status = TextView(this).apply {
            text = if (done) "Selesai" else "Belum selesai"
            textSize = 13f
            setTextColor(Color.parseColor(if (done) "#34C759" else "#FFB020"))
        }
        val detail = TextView(this).apply {
            text = "dipakai ${fmt(keptMs(j))} • ${fmtDate.format(Date(j.optLong("updatedAt", 0L)))}"
            textSize = 12f
            setTextColor(Color.parseColor("#8FA0D8"))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(status)
            addView(detail)
        }

        val del = Ikon(this, Ikon.TRASH).apply {
            tint = Color.parseColor("#FF6B6B")
            tooltipText = "Hapus proyek"
            contentDescription = "Hapus proyek"
            setOnClickListener {
                AlertDialog.Builder(this@ProjectsActivity, R.style.CitcutDialog)
                    .setTitle("Hapus proyek?")
                    .setMessage("Proyek ini akan dihapus dari daftar. Video aslinya tidak ikut terhapus.")
                    .setPositiveButton("Hapus") { _, _ ->
                        ProjectStore.delete(this@ProjectsActivity, id)
                        refresh()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0A1128"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#26356B"))
            }
            setPadding(dp(12), dp(12), dp(8), dp(12))
            addView(thumb, lp(dp(64), dp(64)))
            addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(12), 0, dp(8), 0) })
            addView(del, lp(dp(44), dp(44)))
            setOnClickListener {
                startActivity(Intent(this@ProjectsActivity, MainActivity::class.java).putExtra("projectId", id))
            }
        }
    }
}

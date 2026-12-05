package com.contoh.vidioeditor

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class HomeActivity : AppCompatActivity() {
    private val tiktokUrl = "https://www.tiktok.com/@kotokostore0?_r=1&_t=ZS-9AnoX312rgc"
    private val supportUrl = "https://sociabuzz.com/bangudin0402/support"

    private lateinit var projSub: TextView

    private val pickTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: Exception) {
            }
            Prefs.setTree(this, u)
            Toast.makeText(this, "Hasil ekspor disimpan di: ${Prefs.folderLabel(this)}", Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)

    private fun box(fill: String, r: Int, stroke: String) = GradientDrawable().apply {
        setColor(Color.parseColor(fill))
        cornerRadius = dp(r).toFloat()
        setStroke(dp(2), Color.parseColor(stroke))
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        val wPx = resources.displayMetrics.widthPixels

        val frame = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#03050A")) }
        frame.addView(HomeGlow(this), FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.home_reel)
                scaleType = ImageView.ScaleType.FIT_XY
            },
            FrameLayout.LayoutParams(MATCH, (wPx * 602f / 838f).toInt()).apply { topMargin = (wPx * 240f / 838f).toInt() }
        )
        frame.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.home_strip)
                scaleType = ImageView.ScaleType.FIT_XY
            },
            FrameLayout.LayoutParams(MATCH, (wPx * 331f / 838f).toInt(), Gravity.BOTTOM)
        )

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // ---- Atas: ikon, nama, dan pengaturan ----
        val appIcon = ImageView(this).apply {
            setImageResource(R.drawable.citcut_icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = CU.box(this@HomeActivity, "#0A0F1E", 12, "#2A3550")
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            contentDescription = "citcut"
        }
        val logoText = TextView(this).apply {
            text = "citcut"
            textSize = 26f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD_ITALIC)
        }
        val gear = Ikon(this, Ikon.GEAR).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0B1020"))
                setStroke(dp(1), Color.parseColor("#2A3550"))
            }
            tooltipText = "Pengaturan"
            contentDescription = "Pengaturan"
            setOnClickListener { showMenu(this) }
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(appIcon, lp(dp(48), dp(48)))
            addView(logoText, lp(0, WRAP, 1f).apply { setMargins(dp(14), 0, 0, 0) })
            addView(gear, lp(dp(46), dp(46)))
        }
        col.addView(top, lp(MATCH, WRAP).apply { setMargins(dp(20), dp(12), dp(20), 0) })

        col.addView(View(this), lp(MATCH, 0, 0.36f))

        // ---- Dua tombol bulat: Buat Proyek dan Template ----
        fun ring(icon: Int, label: String, onClick: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = RingDrawable(this@HomeActivity)
            isClickable = true
            contentDescription = label
            setOnClickListener { onClick() }
            addView(Ikon(this@HomeActivity, icon), lp(dp(40), dp(40)))
            addView(TextView(this@HomeActivity).apply {
                text = label
                textSize = 13f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
            })
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row.addView(ring(Ikon.PLUS, "Buat Proyek") { askRatio() }, lp(dp(94), dp(94)))
        row.addView(
            View(this).apply { setBackgroundColor(Color.parseColor("#3A4150")) },
            lp(dp(1), dp(50)).apply { setMargins(dp(28), 0, dp(28), 0) }
        )
        row.addView(ring(Ikon.TEMPLATE, "Template") {
            startActivity(Intent(this, TemplateActivity::class.java))
        }, lp(dp(94), dp(94)))
        col.addView(row, lp(MATCH, WRAP))

        col.addView(View(this), lp(MATCH, 0, 0.06f))

        // ---- Proyek Saya ----
        projSub = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#8FA0D8"))
            visibility = View.GONE
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@HomeActivity).apply {
                text = "Proyek Saya"
                textSize = 20f
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
            })
            addView(projSub)
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#B0070A14"))
                cornerRadius = dp(34).toFloat()
                setStroke(dp(2), Color.parseColor("#3B4560"))
            }
            setPadding(dp(24), dp(14), dp(22), dp(14))
            isClickable = true
            addView(Ikon(this@HomeActivity, Ikon.FILM), lp(dp(40), dp(36)))
            addView(
                View(this@HomeActivity).apply { setBackgroundColor(Color.parseColor("#55FFFFFF")) },
                lp(dp(1), dp(34)).apply { setMargins(dp(14), 0, dp(18), 0) }
            )
            addView(titleCol, lp(0, WRAP, 1f))
            addView(Ikon(this@HomeActivity, Ikon.CHEVRON).apply { tint = Color.parseColor("#9AA8E0") }, lp(dp(28), dp(28)))
            setOnClickListener { startActivity(Intent(this@HomeActivity, ProjectsActivity::class.java)) }
        }
        col.addView(pill, lp(MATCH, WRAP).apply { setMargins(dp(30), 0, dp(30), 0) })

        col.addView(View(this), lp(MATCH, 0, 0.08f))

        // ---- TikTok ----
        val tik = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0B0F1A"))
                setStroke(dp(2), Color.parseColor("#2A3144"))
            }
            isClickable = true
            contentDescription = "TikTok"
            addView(Ikon(this@HomeActivity, Ikon.TIKTOK), FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER))
            setOnClickListener { openUrl(tiktokUrl) }
        }
        col.addView(tik, lp(dp(60), dp(60)).apply { gravity = Gravity.CENTER_HORIZONTAL })

        col.addView(View(this), lp(MATCH, 0, 0.12f))

        frame.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(frame)

        WindowCompat.getInsetsController(window, frame).let {
            it.isAppearanceLightStatusBars = false
            it.isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(frame) { _, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            col.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        val list = ProjectStore.list(this)
        val open = list.count { !it.optBoolean("done", false) }
        projSub.visibility = if (open > 0) View.VISIBLE else View.GONE
        projSub.text = when {
            list.isEmpty() -> "Lihat dan kelola proyek edit Anda"
            open > 0 -> "$open proyek belum selesai diedit"
            else -> "${list.size} proyek tersimpan"
        }
    }

    // ---------- Buat proyek: pilih ukuran video ----------

    private class Size(val label: String, val note: String, val w: Int, val h: Int)

    /** Pilihan ukuran video, lalu masuk ke editor yang masih kosong. */
    private fun askRatio() {
        val sizes = listOf(
            Size("Asli", "ikut video", 0, 0),
            Size("9:16", "TikTok", 9, 16),
            Size("16:9", "YouTube", 16, 9),
            Size("1:1", "Persegi", 1, 1),
            Size("4:5", "Instagram", 4, 5),
            Size("3:4", "Potret", 3, 4),
            Size("4:3", "Klasik", 4, 3),
            Size("2:3", "Poster", 2, 3)
        )
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        val holder = arrayOfNulls<AlertDialog>(1)
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(4))
        }
        for (four in sizes.chunked(4)) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (s in four) {
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = CU.box(this@HomeActivity, "#1C232B", 10)
                    isClickable = true
                    contentDescription = "${s.label} ${s.note}"
                    setPadding(0, dp(8), 0, dp(8))
                    val picture: View = if (s.w == 0) {
                        Ikon(this@HomeActivity, Ikon.FILM)
                    } else {
                        RatioIcon(this@HomeActivity, s.w, s.h)
                    }
                    addView(picture, lp(dp(40), dp(36)))
                    addView(TextView(this@HomeActivity).apply {
                        text = s.label
                        textSize = 13f
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                    })
                    addView(TextView(this@HomeActivity).apply {
                        text = s.note
                        textSize = 10f
                        setTextColor(Color.parseColor("#8A97A8"))
                        gravity = Gravity.CENTER
                        maxLines = 1
                    })
                    setOnClickListener {
                        holder[0]?.dismiss()
                        newProject(s.w, s.h)
                    }
                }
                line.addView(tile, lp(0, WRAP, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
            grid.addView(line)
        }
        val d = AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Pilih ukuran video")
            .setView(grid)
            .setNegativeButton("Batal", null)
            .create()
        d.window?.setGravity(Gravity.BOTTOM)
        holder[0] = d
        d.show()
    }

    /** [w] dan [h] 0 = ukuran mengikuti video yang nanti dipilih. */
    private fun newProject(w: Int, h: Int) {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra("ratioW", w)
                .putExtra("ratioH", h)
                .putExtra("ratioAuto", w == 0)
        )
    }

    // ---------- Menu pengaturan (popup kecil) ----------

    private fun showMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 0, 0, "Atur letak penyimpanan")
        m.menu.add(0, 1, 1, "Tentang")
        m.menu.add(0, 2, 2, "Support")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                0 -> showStorage()
                1 -> showAbout()
                else -> openUrl(supportUrl)
            }
            true
        }
        m.show()
    }

    private fun showStorage() {
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Letak penyimpanan")
            .setMessage(
                "Hasil ekspor disimpan di:\n${Prefs.folderLabel(this)}\n\n" +
                    "Folder bawaan: Movies/citcut"
            )
            .setPositiveButton("Pilih folder") { _, _ -> pickTree.launch(null) }
            .setNeutralButton("Pakai bawaan") { _, _ ->
                Prefs.setTree(this, null)
                Toast.makeText(this, "Kembali ke folder bawaan: Movies/citcut", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showAbout() {
        val ver = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.3"
        } catch (e: Exception) {
            "1.3"
        }
        val accent = Color.parseColor("#00C2FF")
        val muted = Color.parseColor("#A1A1A6")
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(4))
        }
        fun tv(t: String, size: Float, color: Int, bold: Boolean = false, top: Int = 0) =
            TextView(this).apply {
                text = t
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(null, Typeface.BOLD)
                setLineSpacing(0f, 1.15f)
                col.addView(this, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(top), 0, 0)
                })
            }
        fun link(t: String, top: Int, onClick: () -> Unit) =
            tv(t, 14f, accent, false, top).apply {
                setPadding(0, dp(6), 0, dp(6))
                setOnClickListener { onClick() }
            }

        tv("citcut", 22f, Color.WHITE, true)
        tv("Versi $ver", 13f, muted)
        tv("Editor video untuk Android.", 14f, Color.WHITE, false, 10)

        tv("Pembuat", 12f, muted, true, 16)
        tv("kotoko (iqbaludin)", 15f, Color.WHITE)
        link("kotoko.my.id", 4) { openUrl("https://kotoko.my.id/") }
        link("udinikbal661@gmail.com", 0) {
            try {
                startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:udinikbal661@gmail.com")))
            } catch (e: Exception) {
                Toast.makeText(this, "Tidak ada aplikasi email", Toast.LENGTH_SHORT).show()
            }
        }

        tv("Lisensi perorangan", 12f, muted, true, 16)
        tv(
            "© 2026 kotoko (iqbaludin). Hak cipta dilindungi.\n\n" +
                "Aplikasi ini boleh dipakai dan boleh dibagikan. " +
                "Tidak boleh diperjualbelikan atau disewakan tanpa izin pemilik. " +
                "Tidak boleh dibongkar.\n\n" +
                "Aplikasi diberikan apa adanya, tanpa jaminan apa pun.",
            13f, Color.WHITE, false, 4
        )

        tv("Pustaka pihak ketiga", 12f, muted, true, 16)
        tv(
            "AndroidX (AppCompat, ConstraintLayout, Startup, Interpolator), " +
                "Material Components, dan Media3 (Transformer, Effect, Common). " +
                "Semuanya berlisensi Apache License 2.0.",
            13f, Color.WHITE, false, 4
        )
        link("Teks Apache License 2.0", 4) { openUrl("https://www.apache.org/licenses/LICENSE-2.0") }

        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Tentang")
            .setView(android.widget.ScrollView(this).apply { addView(col) })
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "Tidak bisa membuka tautan", Toast.LENGTH_SHORT).show()
        }
    }
}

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
import android.widget.ScrollView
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

    private lateinit var recentBox: LinearLayout

    private val bgDark = "#0B0E1A"
    private val card = "#1C1F2E"
    private val purple = "#6D2BFF"

    private fun fill(color: String, r: Int, stroke: String? = null) = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(r).toFloat()
        if (stroke != null) setStroke(dp(1), Color.parseColor(stroke))
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }

        // ---- Atas: ikon, nama, dan pengaturan ----
        val appIcon = ImageView(this).apply {
            setImageResource(R.drawable.citcut_icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            background = fill("#0A0F1E", 10)
            clipToOutline = true
            contentDescription = "citcut"
        }
        val gear = Ikon(this, Ikon.GEAR).apply {
            tooltipText = "Pengaturan"
            contentDescription = "Pengaturan"
            setOnClickListener { showMenu(this) }
        }
        col.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(appIcon, lp(dp(34), dp(34)))
                addView(TextView(this@HomeActivity).apply {
                    text = "citcut"
                    textSize = 22f
                    setTextColor(Color.WHITE)
                    setTypeface(Typeface.create("sans-serif", Typeface.NORMAL))
                }, lp(0, WRAP, 1f).apply { setMargins(dp(10), 0, 0, 0) })
                addView(gear, lp(dp(44), dp(44)))
            },
            lp(MATCH, WRAP).apply { setMargins(dp(4), dp(4), dp(4), dp(14)) }
        )

        // ---- Spanduk ----
        val banner = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#3A1B9A"), Color.parseColor("#6D2BFF"), Color.parseColor("#2A1380"))
            ).apply { cornerRadius = dp(22).toFloat() }
        }
        banner.addView(
            Ikon(this, Ikon.CLAPPER).apply { tint = Color.parseColor("#C9B2FF") },
            FrameLayout.LayoutParams(dp(84), dp(84), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(16) }
        )
        val bannerText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(TextView(this@HomeActivity).apply {
                text = "Mulai Mengedit\ndengan citcut"
                textSize = 19f
                setTextColor(Color.WHITE)
                setTypeface(Typeface.create("sans-serif", Typeface.NORMAL))
            })
            addView(TextView(this@HomeActivity).apply {
                text = "Buat video luar biasa dengan\nalat profesional."
                textSize = 11.5f
                setTextColor(Color.parseColor("#D3C6FF"))
                setPadding(0, dp(6), 0, dp(12))
            })
            addView(TextView(this@HomeActivity).apply {
                text = "Pelajari Lebih Lanjut  ›"
                textSize = 11.5f
                setTextColor(Color.WHITE)
                background = fill("#00000000", 20, "#FFFFFF")
                setPadding(dp(14), dp(6), dp(14), dp(6))
                isClickable = true
                setOnClickListener { showTutorial() }
            }, lp(WRAP, WRAP))
        }
        banner.addView(bannerText, FrameLayout.LayoutParams(dp(230), WRAP))
        col.addView(banner, lp(MATCH, WRAP))

        // ---- Dua tombol besar ----
        fun big(icon: Int, label: String, bg: String, onClick: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = fill(bg, 18)
            isClickable = true
            contentDescription = label
            setOnClickListener { onClick() }
            addView(Ikon(this@HomeActivity, icon), lp(dp(26), dp(26)))
            addView(TextView(this@HomeActivity).apply {
                text = label
                textSize = 13.5f
                setTextColor(Color.WHITE)
                setTypeface(Typeface.create("sans-serif", Typeface.NORMAL))
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            })
        }
        col.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(big(Ikon.PLUS, "Proyek Baru", purple) { askRatio() }, lp(0, dp(76), 1f).apply { setMargins(0, 0, dp(6), 0) })
                addView(big(Ikon.TEMPLATE, "Template", card) {
                    startActivity(Intent(this@HomeActivity, TemplateActivity::class.java))
                }, lp(0, dp(76), 1f).apply { setMargins(dp(6), 0, 0, 0) })
            },
            lp(MATCH, WRAP).apply { setMargins(0, dp(12), 0, dp(10)) }
        )

        // ---- Tiga tombol kecil ----
        fun small(icon: Int, label: String, onClick: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = fill(card, 16)
            isClickable = true
            contentDescription = label
            setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { onClick() }
            addView(Ikon(this@HomeActivity, icon), lp(dp(20), dp(20)))
            addView(TextView(this@HomeActivity).apply {
                text = label
                textSize = 11f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            })
        }
        col.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                val m = { l: Int, r: Int -> lp(0, WRAP, 1f).apply { setMargins(l, 0, r, 0) } }
                addView(small(Ikon.PLAY, "Proyek Sample") {
                    Toast.makeText(this@HomeActivity, "Proyek contoh belum tersedia", Toast.LENGTH_SHORT).show()
                }, m(0, dp(5)))
                addView(small(Ikon.EDIT, "Tutorial") { showTutorial() }, m(dp(5), dp(5)))
                addView(small(Ikon.AUTOCUT, "Tips & Trik") { showTips() }, m(dp(5), 0))
            },
            lp(MATCH, WRAP)
        )

        // ---- Proyek Terbaru ----
        col.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@HomeActivity).apply {
                    text = "Proyek Terbaru"
                    textSize = 17f
                    setTextColor(Color.WHITE)
                    setTypeface(Typeface.create("sans-serif", Typeface.NORMAL))
                }, lp(0, WRAP, 1f))
                addView(TextView(this@HomeActivity).apply {
                    text = "Lihat Semua  ›"
                    textSize = 12f
                    setTextColor(Color.parseColor("#9D6BFF"))
                    setPadding(dp(6), dp(8), 0, dp(8))
                    isClickable = true
                    setOnClickListener { startActivity(Intent(this@HomeActivity, ProjectsActivity::class.java)) }
                })
            },
            lp(MATCH, WRAP).apply { setMargins(dp(2), dp(18), 0, dp(4)) }
        )
        recentBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(recentBox, lp(MATCH, WRAP))

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(bgDark))
            isFillViewport = true
            addView(col)
        }
        setContentView(scroll)

        WindowCompat.getInsetsController(window, scroll).let {
            it.isAppearanceLightStatusBars = false
            it.isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRecent()
    }

    private fun refreshRecent() {
        recentBox.removeAllViews()
        val list = ProjectStore.list(this).take(3)
        if (list.isEmpty()) {
            recentBox.addView(TextView(this).apply {
                text = "Belum ada proyek. Tekan Proyek Baru untuk mulai."
                textSize = 13f
                setTextColor(Color.parseColor("#8FA0D8"))
                setPadding(dp(2), dp(10), 0, dp(10))
            })
            return
        }
        val fmtDate = java.text.SimpleDateFormat("d MMM yyyy, HH.mm", java.util.Locale("id"))
        for (j in list) {
            val id = j.optString("id")
            val thumb = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = fill("#111A3A", 8)
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                clipToOutline = true
                val f = ProjectStore.thumbFile(this@HomeActivity, id)
                if (f.exists()) {
                    try {
                        setImageBitmap(android.graphics.BitmapFactory.decodeFile(f.absolutePath))
                    } catch (e: Exception) {
                    }
                }
            }
            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@HomeActivity).apply {
                    text = j.optString("name", "").ifBlank { "Proyek tanpa nama" }
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    setTypeface(Typeface.create("sans-serif", Typeface.NORMAL))
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                addView(TextView(this@HomeActivity).apply {
                    text = "Terakhir dibuka: " + fmtDate.format(java.util.Date(j.optLong("updatedAt", 0L)))
                    textSize = 11f
                    setTextColor(Color.parseColor("#8A93B0"))
                    setPadding(0, dp(3), 0, 0)
                })
                val done = j.optBoolean("done", false)
                addView(TextView(this@HomeActivity).apply {
                    text = if (done) "Selesai" else "Belum selesai"
                    textSize = 11f
                    setTextColor(Color.parseColor(if (done) "#34C759" else "#FFB020"))
                    setPadding(0, dp(2), 0, 0)
                })
            }
            val more = TextView(this).apply {
                text = "⋮"
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                contentDescription = "Menu proyek"
                setOnClickListener { v ->
                    val m = PopupMenu(this@HomeActivity, v)
                    m.menu.add(0, 0, 0, "Hapus proyek")
                    m.setOnMenuItemClickListener {
                        AlertDialog.Builder(this@HomeActivity, R.style.CitcutDialog)
                            .setTitle("Hapus proyek?")
                            .setMessage("Proyek ini akan dihapus dari daftar. Video aslinya tidak ikut terhapus.")
                            .setPositiveButton("Hapus") { _, _ ->
                                ProjectStore.delete(this@HomeActivity, id)
                                refreshRecent()
                            }
                            .setNegativeButton("Batal", null)
                            .show()
                        true
                    }
                    m.show()
                }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                addView(thumb, lp(dp(84), dp(56)))
                addView(info, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(14), 0, dp(8), 0) })
                addView(more, lp(dp(40), dp(40)))
                isClickable = true
                setOnClickListener {
                    startActivity(Intent(this@HomeActivity, MainActivity::class.java).putExtra("projectId", id))
                }
            }
            recentBox.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            recentBox.addView(
                View(this).apply { setBackgroundColor(Color.parseColor("#1F2438")) },
                lp(ViewGroup.LayoutParams.MATCH_PARENT, 1)
            )
        }
    }

    private fun showTutorial() {
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Tutorial")
            .setMessage(
                "1. Tekan Proyek Baru, pilih ukuran video, lalu pilih video.\n\n" +
                    "2. Potong video di timeline. Bagian yang dihapus otomatis rapat.\n\n" +
                    "3. Tambah teks, gambar, musik, transisi, atau filter dari menu bawah.\n\n" +
                    "4. Tekan ekspor. Hasil disimpan di galeri (folder bisa diatur di Pengaturan)."
            )
            .setPositiveButton("Mengerti", null)
            .show()
    }

    private fun showTips() {
        AlertDialog.Builder(this, R.style.CitcutDialog)
            .setTitle("Tips & Trik")
            .setMessage(
                "• Tombol bulat di antara dua potongan untuk memilih transisi.\n\n" +
                    "• Tahan klip lalu seret untuk menukar urutan.\n\n" +
                    "• Autocut memotong video panjang jadi beberapa episode.\n\n" +
                    "• HP lama: kualitas 720p lebih cepat diekspor."
            )
            .setPositiveButton("Mengerti", null)
            .show()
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
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.4"
        } catch (e: Exception) {
            "1.0.4"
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

        tv("Mesin pratinjau dan ekspor", 12f, muted, true, 16)
        tv(
            "Pratinjau dan ekspor memakai mesin yang sama, yaitu Media3 Transformer dan " +
                "CompositionPlayer dengan pemrosesan GPU (OpenGL). Pratinjau tidak lagi memakai VideoView, " +
                "jadi yang kamu lihat di layar sama dengan hasil ekspor.",
            13f, Color.WHITE, false, 4
        )

        tv("Pustaka pihak ketiga", 12f, muted, true, 16)
        tv(
            "AndroidX (AppCompat, ConstraintLayout, Startup, Interpolator), " +
                "Material Components, dan Media3 (Transformer, Effect, ExoPlayer, Muxer, Common). " +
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

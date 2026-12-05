package com.contoh.vidioeditor

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Tambahan gerak satu lapisan pada satu saat. dx dan dy dalam satuan ukuran lapisan itu sendiri. */
class AnimPose(var dx: Float = 0f, var dy: Float = 0f, var s: Float = 1f, var rot: Float = 0f, var a: Float = 1f)

/**
 * Animasi masuk, keluar, dan keseluruhan untuk lapisan (teks, gambar, video tempelan).
 * Dipakai sama persis oleh pratinjau dan ekspor supaya gerakannya sama.
 */
object LayerAnim {
    val inNames = listOf("Tanpa", "Pudar", "Naik", "Geser", "Zoom", "Putar", "Pantul")
    val outNames = listOf("Tanpa", "Pudar", "Turun", "Geser", "Zoom", "Putar")
    val allNames = listOf("Tanpa", "Denyut", "Melayang", "Putar", "Getar", "Kedip")

    fun names(kind: Int): List<String> = when (kind) {
        0 -> inNames
        1 -> outNames
        else -> allNames
    }

    private fun easeOut(q: Float): Float = 1f - (1f - q) * (1f - q) * (1f - q)
    private fun easeIn(q: Float): Float = q * q * q

    private fun bounce(q0: Float): Float {
        var q = q0
        return when {
            q < 1f / 2.75f -> 7.5625f * q * q
            q < 2f / 2.75f -> {
                q -= 1.5f / 2.75f
                7.5625f * q * q + 0.75f
            }
            q < 2.5f / 2.75f -> {
                q -= 2.25f / 2.75f
                7.5625f * q * q + 0.9375f
            }
            else -> {
                q -= 2.625f / 2.75f
                7.5625f * q * q + 0.984375f
            }
        }
    }

    /**
     * Gerak lapisan pada waktu [t]. [startMs] dan [endMs] adalah waktu tampil sebenarnya
     * (endMs sudah berupa angka mutlak, bukan 0). Di luar waktu itu tidak ada gerak tambahan.
     */
    fun pose(inId: Int, outId: Int, allId: Int, animMs: Long, startMs: Long, endMs: Long, t: Long): AnimPose {
        val ps = AnimPose()
        if (inId <= 0 && outId <= 0 && allId <= 0) return ps
        if (t < startMs || t >= endMs || endMs <= startMs) return ps
        val d = min(animMs, max(1L, (endMs - startMs) / 2L)).toFloat()
        if (inId > 0) {
            val q = ((t - startMs) / d).coerceIn(0f, 1f)
            if (q < 1f) {
                val e = easeOut(q)
                when (inId) {
                    1 -> ps.a *= e
                    2 -> {
                        ps.dy = (1f - e) * 0.8f
                        ps.a *= e
                    }
                    3 -> {
                        ps.dx = -(1f - e) * 1.5f
                        ps.a *= e
                    }
                    4 -> {
                        ps.s *= 0.2f + 0.8f * e
                        ps.a *= e
                    }
                    5 -> {
                        ps.rot += -120f * (1f - e)
                        ps.s *= 0.5f + 0.5f * e
                        ps.a *= e
                    }
                    6 -> {
                        ps.dy = -3f * (1f - bounce(q))
                        ps.a *= min(1f, q * 3f)
                    }
                }
            }
        }
        if (outId > 0) {
            val q = ((t - (endMs - d)) / d).coerceIn(0f, 1f)
            if (q > 0f) {
                val e = easeIn(q)
                when (outId) {
                    1 -> ps.a *= 1f - e
                    2 -> {
                        ps.dy += 1.6f * e
                        ps.a *= 1f - e
                    }
                    3 -> {
                        ps.dx += 1.5f * e
                        ps.a *= 1f - e
                    }
                    4 -> {
                        ps.s *= 1f - 0.8f * e
                        ps.a *= 1f - e
                    }
                    5 -> {
                        ps.rot += 120f * e
                        ps.s *= 1f - 0.5f * e
                        ps.a *= 1f - e
                    }
                }
            }
        }
        if (allId > 0) {
            val cycle = max(1L, animMs * 2L)
            val ph = ((t - startMs) % cycle).toFloat() / cycle.toFloat()
            when (allId) {
                1 -> ps.s *= 1f + 0.15f * sin(PI.toFloat() * ph)
                2 -> ps.dy += -0.3f * sin(PI.toFloat() * ph)
                3 -> ps.rot += 360f * ph
                4 -> ps.dx += 0.06f * sin(2f * PI.toFloat() * ph * 3f)
                5 -> ps.a *= 0.65f + 0.35f * cos(2f * PI.toFloat() * ph)
            }
        }
        return ps
    }
}

/** Keadaan gambar video utama pada saat transisi. tx dan ty dalam pecahan lebar dan tinggi layar. */
class TrPose(
    var tx: Float = 0f, var ty: Float = 0f,
    var sx: Float = 1f, var sy: Float = 1f,
    var rot: Float = 0f, var dark: Float = 0f, var white: Boolean = false
)

/**
 * Transisi antar klip utama. Ujung klip depan "keluar" selama separuh lama transisi, lalu
 * awal klip belakang "masuk" selama separuh sisanya. Panjang video total tidak berubah.
 * Pratinjau dan ekspor memakai fungsi yang sama.
 */
object TransFx {
    class Def(val id: String, val name: String, val cat: String)

    val cats = listOf("Dasar", "Geser", "Zoom", "Efek")
    val defs = listOf(
        Def("none", "Tanpa", "Dasar"),
        Def("fade", "Pudar", "Dasar"),
        Def("fwhite", "Pudar putih", "Dasar"),
        Def("sl", "Geser kiri", "Geser"),
        Def("sr", "Geser kanan", "Geser"),
        Def("su", "Geser atas", "Geser"),
        Def("sd", "Geser bawah", "Geser"),
        Def("zi", "Zoom masuk", "Zoom"),
        Def("zo", "Zoom keluar", "Zoom"),
        Def("zs", "Zoom putar", "Zoom"),
        Def("sp", "Putar", "Efek"),
        Def("fl", "Balik", "Efek")
    )

    fun inCat(c: String): List<Def> = defs.filter { it.cat == c }
    fun nameOf(id: String): String = defs.firstOrNull { it.id == id }?.name ?: "Tanpa"

    private fun smooth(p: Float): Float = p * p * (3f - 2f * p)

    private fun fill(id: String, exit: Boolean, p: Float, ps: TrPose) {
        val e = smooth(p.coerceIn(0f, 1f))
        // keluar: e naik dari 0 ke 1. masuk: e naik dari 0 ke 1 juga, tapi gambar kembali normal.
        val k = if (exit) e else 1f - e
        when (id) {
            "fade" -> ps.dark = k
            "fwhite" -> {
                ps.dark = k
                ps.white = true
            }
            "sl" -> ps.tx = if (exit) -e else 1f - e
            "sr" -> ps.tx = if (exit) e else -(1f - e)
            "su" -> ps.ty = if (exit) -e else 1f - e
            "sd" -> ps.ty = if (exit) e else -(1f - e)
            "zi" -> {
                val s = if (exit) 1f + 1.6f * e else 0.8f + 0.2f * e
                ps.sx = s
                ps.sy = s
                ps.dark = k
            }
            "zo" -> {
                val s = if (exit) 1f - 0.3f * e else 2.6f - 1.6f * e
                ps.sx = s
                ps.sy = s
                ps.dark = k
            }
            "zs" -> {
                val s = if (exit) 1f - 0.7f * e else max(0.05f, e)
                ps.sx = s
                ps.sy = s
                ps.rot = if (exit) 90f * e else -180f * (1f - e)
                ps.dark = k
            }
            "sp" -> {
                val s = if (exit) 1f - 0.7f * e else 0.3f + 0.7f * e
                ps.sx = s
                ps.sy = s
                ps.rot = if (exit) 90f * e else -90f * (1f - e)
                ps.dark = k
            }
            "fl" -> ps.sx = max(0.02f, if (exit) cos(e * PI.toFloat() / 2f) else sin(e * PI.toFloat() / 2f))
        }
    }

    /**
     * Keadaan pada waktu [t] di dalam satu klip yang panjangnya [dur].
     * [exitId] dipakai di ujung klip, [enterId] di awal klip. null = tidak ada gerak.
     */
    fun pose(exitId: String?, enterId: String?, t: Long, dur: Long, half: Long): TrPose? {
        if (half <= 0L) return null
        val hasExit = exitId != null && exitId != "none"
        val hasEnter = enterId != null && enterId != "none"
        if (hasExit && t >= dur - half) {
            val ps = TrPose()
            fill(exitId!!, true, (t - (dur - half)).toFloat() / half, ps)
            return ps
        }
        if (hasEnter && t < half) {
            val ps = TrPose()
            fill(enterId!!, false, t.toFloat() / half, ps)
            return ps
        }
        return null
    }
}

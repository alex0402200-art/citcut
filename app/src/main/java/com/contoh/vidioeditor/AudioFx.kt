package com.contoh.vidioeditor

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pengolah suara rekaman, semuanya dihitung di perangkat (tanpa AI, tanpa internet):
 * penghilang noise (spectral gating), ubah suara (geser nada), dan efek ruang / gema.
 * Bekerja pada satu saluran (mono) supaya hemat memori.
 */
object AudioFx {
    class Mono(val rate: Int, val data: FloatArray)

    val voiceNames = listOf("Asli", "Pria", "Wanita", "Anak kecil")
    val fxNames = listOf("Natural", "Studio", "Gereja", "Katedral", "Delay", "Radio", "Gema")

    /** Rekaman yang lebih panjang dari ini tidak diolah (menjaga memori dan waktu). */
    const val MAX_SEC = 300

    fun semitones(voice: Int): Double = when (voice) {
        1 -> -4.0
        2 -> 4.0
        3 -> 7.0
        else -> 0.0
    }

    // ---------------------------------------------------------------- WAV

    fun readWav(f: File): Mono {
        RandomAccessFile(f, "r").use { raf ->
            val head = ByteArray(12)
            raf.readFully(head)
            if (String(head, 0, 4) != "RIFF" || String(head, 8, 4) != "WAVE") throw IllegalStateException("bukan WAV")
            var rate = 0
            var ch = 0
            var bits = 0
            while (true) {
                val h = ByteArray(8)
                if (raf.read(h) < 8) throw IllegalStateException("data tidak ada")
                val id = String(h, 0, 4)
                val size = ByteBuffer.wrap(h, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (id == "fmt ") {
                    val b = ByteArray(size.toInt())
                    raf.readFully(b)
                    val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
                    bb.short
                    ch = bb.short.toInt()
                    rate = bb.int
                    bb.int
                    bb.short
                    bits = bb.short.toInt()
                } else if (id == "data") {
                    if (bits != 16 || ch < 1 || rate <= 0) throw IllegalStateException("format WAV tidak didukung")
                    val remain = raf.length() - raf.filePointer
                    val bytes = if (size == 0L || size > remain) remain else size
                    val frames = (bytes / (2L * ch)).toInt()
                    val out = FloatArray(frames)
                    val buf = ByteArray(65536 - 65536 % (2 * ch))
                    var done = 0
                    while (done < frames) {
                        val want = min((frames - done) * 2 * ch, buf.size)
                        val n = raf.read(buf, 0, want)
                        if (n <= 0) break
                        val bb = ByteBuffer.wrap(buf, 0, n).order(ByteOrder.LITTLE_ENDIAN)
                        var k = 0
                        while (bb.remaining() >= 2 * ch && done + k < frames) {
                            var sum = 0f
                            for (c in 0 until ch) sum += bb.short / 32768f
                            out[done + k] = sum / ch
                            k++
                        }
                        done += k
                    }
                    return Mono(rate, out)
                } else {
                    raf.seek(raf.filePointer + size + (size and 1L))
                }
            }
        }
    }

    fun writeWav(f: File, m: Mono) {
        val len = m.data.size * 2
        RandomAccessFile(f, "rw").use { raf ->
            raf.setLength(0L)
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray())
            h.putInt(36 + len)
            h.put("WAVEfmt ".toByteArray())
            h.putInt(16)
            h.putShort(1)
            h.putShort(1)
            h.putInt(m.rate)
            h.putInt(m.rate * 2)
            h.putShort(2)
            h.putShort(16)
            h.put("data".toByteArray())
            h.putInt(len)
            raf.write(h.array())
            val buf = ByteBuffer.allocate(65536).order(ByteOrder.LITTLE_ENDIAN)
            var i = 0
            while (i < m.data.size) {
                buf.clear()
                while (i < m.data.size && buf.remaining() >= 2) {
                    val v = (m.data[i] * 32767f).toInt().coerceIn(-32768, 32767)
                    buf.putShort(v.toShort())
                    i++
                }
                raf.write(buf.array(), 0, buf.position())
            }
        }
    }

    // ---------------------------------------------------------------- jalur utama

    fun process(m: Mono, nr: Boolean, voice: Int, fx: Int, cancelled: () -> Boolean = { false }): Mono {
        var cur = m
        if (nr) cur = noiseReduce(cur, cancelled)
        val st = semitones(voice)
        if (st != 0.0) cur = pitchShift(cur, st, cancelled)
        if (fx > 0) cur = effect(cur, fx)
        limit(cur.data)
        return cur
    }

    /** Menurunkan seluruh sinyal kalau puncaknya melewati batas supaya tidak pecah. */
    private fun limit(d: FloatArray) {
        var peak = 0f
        for (v in d) peak = max(peak, abs(v))
        if (peak > 0.98f) {
            val g = 0.95f / peak
            for (i in d.indices) d[i] *= g
        }
    }

    // ---------------------------------------------------------------- FFT

    private fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = 2.0 * PI / len * (if (inverse) 1 else -1)
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = a + len / 2
                    val xr = re[b] * cr - im[b] * ci
                    val xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                    val nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len = len shl 1
        }
        if (inverse) for (i in 0 until n) {
            re[i] /= n
            im[i] /= n
        }
    }

    // ---------------------------------------------------------------- penghilang noise

    private const val NN = 1024
    private const val HOP = 256

    /**
     * Spectral gating: profil noise diambil dari bagian paling pelan di rekaman, lalu
     * tiap frekuensi dikurangi sebesar profil itu. Cocok untuk desis atau dengung tetap.
     */
    fun noiseReduce(m: Mono, cancelled: () -> Boolean = { false }): Mono {
        val x = m.data
        if (x.size < NN * 4) return m
        val win = DoubleArray(NN) { sqrt(0.5 - 0.5 * cos(2.0 * PI * it / NN)) }
        val frames = (x.size + NN) / HOP + 1
        // posisi sampel frame f: f*HOP - NN (diisi nol di luar rekaman)
        fun sample(i: Int): Double = if (i < 0 || i >= x.size) 0.0 else x[i].toDouble()

        val energy = DoubleArray(frames)
        for (f in 0 until frames) {
            val s = f * HOP - NN
            var e = 0.0
            var k = 0
            while (k < NN) {
                val v = sample(s + k)
                e += v * v
                k += 4
            }
            energy[f] = e
        }
        // hanya frame yang benar-benar berisi rekaman
        val first = NN / HOP
        val last = x.size / HOP
        val idx = (first..min(last, frames - 1)).sortedBy { energy[it] }
        val take = (idx.size / 10).coerceIn(5, 300).coerceAtMost(idx.size)
        val bins = NN / 2 + 1
        val noise = DoubleArray(bins)
        val re = DoubleArray(NN)
        val im = DoubleArray(NN)
        for (t in 0 until take) {
            val s = idx[t] * HOP - NN
            for (k in 0 until NN) {
                re[k] = sample(s + k) * win[k]
                im[k] = 0.0
            }
            fft(re, im, false)
            for (b in 0 until bins) noise[b] += sqrt(re[b] * re[b] + im[b] * im[b]) / take
        }

        val out = FloatArray(x.size)
        val prev = DoubleArray(bins) { 1.0 }
        val gain = DoubleArray(bins)
        val alpha = 1.6
        val floor = 0.12
        for (f in 0 until frames) {
            if (f % 512 == 0 && cancelled()) throw IllegalStateException("dibatalkan")
            val s = f * HOP - NN
            for (k in 0 until NN) {
                re[k] = sample(s + k) * win[k]
                im[k] = 0.0
            }
            fft(re, im, false)
            for (b in 0 until bins) {
                val mag = sqrt(re[b] * re[b] + im[b] * im[b]) + 1e-9
                var g = max(floor, 1.0 - alpha * noise[b] / mag)
                // naik cepat, turun pelan: mengurangi bunyi "air" di sisa noise
                if (g < prev[b]) g = prev[b] * 0.6 + g * 0.4
                prev[b] = g
                gain[b] = g
            }
            for (b in 0 until bins) {
                val l = gain[max(0, b - 1)]
                val r = gain[min(bins - 1, b + 1)]
                val g = (l + 2.0 * gain[b] + r) / 4.0
                re[b] *= g
                im[b] *= g
                if (b in 1 until NN / 2) {
                    re[NN - b] = re[b]
                    im[NN - b] = -im[b]
                }
            }
            fft(re, im, true)
            for (k in 0 until NN) {
                val i = s + k
                if (i in x.indices) out[i] += (re[k] * win[k] / 2.0).toFloat()
            }
        }
        return Mono(m.rate, out)
    }

    // ---------------------------------------------------------------- ubah suara (geser nada)

    /** Geser nada tanpa mengubah panjang: regang waktu (WSOLA) lalu ambil sampel ulang. */
    fun pitchShift(m: Mono, semis: Double, cancelled: () -> Boolean = { false }): Mono {
        if (abs(semis) < 0.01) return m
        val r = 2.0.pow(semis / 12.0)
        val stretched = wsola(m.data, r, m.rate, cancelled)
        val out = FloatArray(m.data.size)
        for (i in out.indices) {
            val p = i * r
            val a = p.toInt()
            if (a + 1 >= stretched.size) break
            val fr = (p - a).toFloat()
            out[i] = stretched[a] * (1f - fr) + stretched[a + 1] * fr
        }
        return Mono(m.rate, out)
    }

    /** Memanjangkan (s > 1) atau memendekkan (s < 1) durasi dengan nada tetap. */
    private fun wsola(x: FloatArray, s: Double, rate: Int, cancelled: () -> Boolean): FloatArray {
        var n = (rate * 0.032).toInt()
        if (n % 2 == 1) n++
        val hs = n / 2
        val ha = hs / s
        val tol = n / 4
        val outLen = (x.size * s).toInt() + n * 2
        val out = FloatArray(outLen)
        val norm = FloatArray(outLen)
        val win = FloatArray(n) { (0.5 - 0.5 * cos(2.0 * PI * it / n)).toFloat() }
        val refLen = hs
        var prevPos = 0
        var k = 0
        while (true) {
            val outPos = k * hs
            if (outPos + n >= outLen) break
            var pos: Int
            if (k == 0) {
                pos = 0
            } else {
                val nominal = (k * ha).toInt()
                if (nominal - tol >= x.size - n) break
                val refStart = prevPos + hs
                var best = -1.0
                pos = nominal.coerceIn(0, max(0, x.size - n))
                val lo = max(0, nominal - tol)
                val hi = min(x.size - n, nominal + tol)
                var cand = lo
                while (cand <= hi) {
                    var dot = 0.0
                    var e = 1e-9
                    var i = 0
                    while (i < refLen && refStart + i < x.size) {
                        val a = x[refStart + i]
                        val b = x[cand + i]
                        dot += a * b
                        e += b * b
                        i += 4
                    }
                    val score = dot / sqrt(e)
                    if (score > best) {
                        best = score
                        pos = cand
                    }
                    cand += 2
                }
            }
            if (pos + n > x.size) break
            for (i in 0 until n) {
                out[outPos + i] += x[pos + i] * win[i]
                norm[outPos + i] += win[i]
            }
            prevPos = pos
            k++
            if (k % 2000 == 0 && cancelled()) throw IllegalStateException("dibatalkan")
        }
        val used = min(outLen, k * hs + n)
        for (i in 0 until used) if (norm[i] > 1e-3f) out[i] /= norm[i]
        return if (used == outLen) out else out.copyOf(used)
    }

    // ---------------------------------------------------------------- filter dan efek

    private class Biquad(val b0: Double, val b1: Double, val b2: Double, a0: Double, a1: Double, a2: Double) {
        private val na1 = a1 / a0
        private val na2 = a2 / a0
        private val nb0 = b0 / a0
        private val nb1 = b1 / a0
        private val nb2 = b2 / a0
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        fun run(d: FloatArray) {
            for (i in d.indices) {
                val x = d[i].toDouble()
                val y = nb0 * x + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2
                x2 = x1; x1 = x
                y2 = y1; y1 = y
                d[i] = y.toFloat()
            }
        }

        companion object {
            fun highpass(rate: Int, f: Double, q: Double = 0.707): Biquad {
                val w = 2 * PI * f / rate
                val al = sin(w) / (2 * q)
                val c = cos(w)
                return Biquad((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al)
            }

            fun lowpass(rate: Int, f: Double, q: Double = 0.707): Biquad {
                val w = 2 * PI * f / rate
                val al = sin(w) / (2 * q)
                val c = cos(w)
                return Biquad((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al)
            }

            fun peaking(rate: Int, f: Double, q: Double, gainDb: Double): Biquad {
                val a = 10.0.pow(gainDb / 40.0)
                val w = 2 * PI * f / rate
                val al = sin(w) / (2 * q)
                val c = cos(w)
                return Biquad(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a)
            }
        }
    }

    private fun extend(d: FloatArray, tailSec: Double, rate: Int): FloatArray =
        d.copyOf(d.size + (tailSec * rate).toInt())

    fun effect(m: Mono, fx: Int): Mono = when (fx) {
        1 -> studio(m)
        2 -> reverbFx(m, rt60 = 2.0, wet = 0.30, preMs = 15.0, tail = 1.8)
        3 -> reverbFx(m, rt60 = 4.0, wet = 0.40, preMs = 40.0, tail = 3.5)
        4 -> echoFx(m, delayMs = 400.0, feedback = 0.32, wet = 0.45, damp = 0.0, tail = 1.8)
        5 -> radio(m)
        6 -> gema(m)
        else -> m
    }

    private fun studio(m: Mono): Mono {
        val d = extend(m.data, 0.3, m.rate)
        Biquad.highpass(m.rate, 90.0).run(d)
        Biquad.peaking(m.rate, 3200.0, 1.0, 3.5).run(d)
        Biquad.peaking(m.rate, 180.0, 0.8, 1.5).run(d)
        // kompresor lembut: suara keras ditekan, suara pelan ikut terdengar
        val thr = 0.18
        val ratio = 3.0
        val att = exp(-1.0 / (0.005 * m.rate))
        val rel = exp(-1.0 / (0.08 * m.rate))
        var env = 0.0
        for (i in d.indices) {
            val a = abs(d[i]).toDouble()
            env = if (a > env) att * env + (1 - att) * a else rel * env + (1 - rel) * a
            if (env > thr) d[i] = (d[i] * ((thr + (env - thr) / ratio) / env)).toFloat()
        }
        var peak = 0f
        for (v in d) peak = max(peak, abs(v))
        if (peak > 1e-4f) {
            val g = 0.8f / peak
            for (i in d.indices) d[i] *= g
        }
        return reverbFx(Mono(m.rate, d), rt60 = 0.4, wet = 0.08, preMs = 0.0, tail = 0.0)
    }

    private fun radio(m: Mono): Mono {
        val d = m.data.copyOf()
        Biquad.highpass(m.rate, 450.0).run(d)
        Biquad.highpass(m.rate, 450.0).run(d)
        Biquad.lowpass(m.rate, 3200.0).run(d)
        Biquad.lowpass(m.rate, 3200.0).run(d)
        val drive = 3.0
        val norm = tanh(drive).toFloat()
        for (i in d.indices) d[i] = tanh(d[i] * drive).toFloat() / norm
        // bagian bass dan treble terbuang, jadi suaranya diangkat lagi
        var peak = 0f
        for (v in d) peak = max(peak, abs(v))
        if (peak > 1e-4f) {
            val g = 0.8f / peak
            for (i in d.indices) d[i] *= g
        }
        return Mono(m.rate, d)
    }

    private fun gema(m: Mono): Mono {
        val e = echoFx(m, delayMs = 170.0, feedback = 0.6, wet = 0.5, damp = 0.35, tail = 2.2)
        return reverbFx(e, rt60 = 0.8, wet = 0.15, preMs = 0.0, tail = 0.0)
    }

    /** Pengulangan suara. [damp] melembutkan tiap pantulan supaya terdengar seperti gema ruang. */
    private fun echoFx(m: Mono, delayMs: Double, feedback: Double, wet: Double, damp: Double, tail: Double): Mono {
        val d = extend(m.data, tail, m.rate)
        val dl = max(1, (delayMs * m.rate / 1000.0).toInt())
        val y = FloatArray(d.size)
        var lp = 0.0
        for (i in d.indices) {
            val src = if (i < m.data.size) m.data[i].toDouble() else 0.0
            var fb = 0.0
            if (i >= dl) {
                val tap = y[i - dl].toDouble()
                lp = damp * lp + (1 - damp) * tap
                fb = lp
            }
            y[i] = (src + feedback * fb).toFloat()
            // y menyimpan sinyal beserta pantulannya; keluaran hanya pantulan yang tertunda
            d[i] = (src + wet * (if (i >= dl) fb * 1.0 else 0.0)).toFloat()
        }
        return Mono(m.rate, d)
    }

    /** Pantulan ruang gaya Schroeder: empat comb paralel lalu dua allpass. */
    private fun reverbFx(m: Mono, rt60: Double, wet: Double, preMs: Double, tail: Double): Mono {
        val d = extend(m.data, tail, m.rate)
        val rate = m.rate
        val combMs = doubleArrayOf(29.7, 37.1, 41.1, 43.7)
        val combs = Array(4) { FloatArray(max(1, (combMs[it] * rate / 1000.0).toInt())) }
        val fbs = DoubleArray(4) { 10.0.pow(-3.0 * combMs[it] / 1000.0 / rt60) }
        val lps = DoubleArray(4)
        val pos = IntArray(4)
        val apMs = doubleArrayOf(5.0, 1.7)
        val aps = Array(2) { FloatArray(max(1, (apMs[it] * rate / 1000.0).toInt())) }
        val apPos = IntArray(2)
        val pre = max(0, (preMs * rate / 1000.0).toInt())
        val damp = 0.25
        val out = FloatArray(d.size)
        for (i in d.indices) {
            val src = if (i - pre >= 0) d[i - pre].toDouble() else 0.0
            var sum = 0.0
            for (c in 0 until 4) {
                val buf = combs[c]
                val y = buf[pos[c]].toDouble()
                lps[c] = damp * lps[c] + (1 - damp) * y
                buf[pos[c]] = (src + lps[c] * fbs[c]).toFloat()
                pos[c] = (pos[c] + 1) % buf.size
                sum += y
            }
            var v = sum * 0.25
            for (a in 0 until 2) {
                val buf = aps[a]
                val bufOut = buf[apPos[a]].toDouble()
                val inp = v + 0.7 * bufOut
                buf[apPos[a]] = inp.toFloat()
                apPos[a] = (apPos[a] + 1) % buf.size
                v = bufOut - 0.7 * inp
            }
            out[i] = v.toFloat()
        }
        for (i in d.indices) d[i] = (d[i] * (1.0 - wet * 0.4) + out[i] * wet * 2.2).toFloat()
        return Mono(rate, d)
    }
}

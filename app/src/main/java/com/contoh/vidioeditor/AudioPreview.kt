package com.contoh.vidioeditor

import android.content.Context
import android.media.MediaPlayer
import android.os.SystemClock
import kotlin.math.abs

/** Memutar musik dan rekaman di pratinjau, mengikuti posisi video. */
class AudioPreview(private val ctx: Context) {
    private class Voice(val player: MediaPlayer, val key: String) {
        var ready = false
        var broken = false
        var seekedAt = 0L
    }

    private val voices = HashMap<AudioItem, Voice>()

    private fun keyOf(a: AudioItem) = a.path.ifEmpty { a.uri.toString() }

    private fun voiceFor(a: AudioItem): Voice {
        val key = keyOf(a)
        val old = voices[a]
        if (old != null && old.key == key) return old
        old?.player?.release()
        voices.remove(a)
        val mp = MediaPlayer()
        val v = Voice(mp, key)
        return try {
            if (a.path.isNotEmpty()) mp.setDataSource(a.path) else mp.setDataSource(ctx, a.uri!!)
            mp.setOnPreparedListener { v.ready = true }
            mp.setOnErrorListener { _, _, _ ->
                v.broken = true
                true
            }
            mp.prepareAsync()
            voices[a] = v
            v
        } catch (_: Exception) {
            // file tidak bisa dibuka: ditandai rusak supaya tidak dicoba terus-menerus
            mp.release()
            v.broken = true
            voices[a] = v
            v
        }
    }

    /** Siapkan pemutar lebih dulu supaya suara tidak terlambat saat tombol putar ditekan. */
    fun prepare(items: List<AudioItem>) {
        val gone = voices.keys.filter { it !in items }
        for (a in gone) voices.remove(a)?.player?.release()
        for (a in items) voiceFor(a)
    }

    /** [outMs] adalah waktu di video hasil, [partLen] panjang tiap potongan. */
    fun sync(
        items: List<AudioItem>, outMs: Long, partLen: Long, playing: Boolean,
        timingOf: (AudioItem) -> AudioPlan.Timing
    ) {
        if (!playing) {
            pause()
            return
        }
        prepare(items)
        for (a in items) {
            val v = voices[a] ?: continue
            if (!v.ready || v.broken) continue
            try {
                val want = AudioPlan.fileMsAt(timingOf(a), outMs, partLen)
                val mp = v.player
                if (want == null || (mp.duration > 0 && want >= mp.duration - 30)) {
                    if (mp.isPlaying) mp.pause()
                    continue
                }
                val vol = (a.vol / 100f).coerceIn(0f, 1f)
                mp.setVolume(vol, vol)
                val now = SystemClock.elapsedRealtime()
                if (!mp.isPlaying) {
                    mp.seekTo(want, MediaPlayer.SEEK_CLOSEST)
                    mp.start()
                    v.seekedAt = now
                } else if (abs(mp.currentPosition - want) > 400L && now - v.seekedAt > 1000L) {
                    mp.seekTo(want, MediaPlayer.SEEK_CLOSEST)
                    v.seekedAt = now
                }
            } catch (_: Exception) {
            }
        }
    }

    fun pause() {
        for (v in voices.values) {
            try {
                if (v.ready && v.player.isPlaying) v.player.pause()
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        for (v in voices.values) v.player.release()
        voices.clear()
    }
}

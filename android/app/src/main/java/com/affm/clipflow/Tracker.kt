package com.affm.clipflow

import kotlin.math.abs
import kotlin.math.roundToInt

/** Gambar abu-abu kecil untuk pelacakan. */
class Gray(val width: Int, val height: Int, val data: IntArray) {
    fun at(x: Float, y: Float) = data[y.toInt().coerceIn(0, height - 1) * width + x.toInt().coerceIn(0, width - 1)]
}

/** Titik hasil lacak; x dan y 0..1 pada bingkai, size = perbandingan ukuran objek dengan awal. */
data class TrackPoint(val time: Double, val x: Float, val y: Float, val size: Float = 1f)

/**
 * Pelacak cocok-pola: ambil potongan di sekitar titik yang diketuk, lalu cari potongan paling mirip
 * di bingkai berikutnya. Tiga skala dicoba supaya objek yang mendekat atau menjauh ikut terbaca.
 */
class Tracker(first: Gray, startX: Float, startY: Float) {
    private val half = maxOf(7, first.width / 12)
    private val step = maxOf(1, half / 8)
    private val offsets = (-half..half step step).toList()
    var x = startX * first.width
        private set
    var y = startY * first.height
        private set
    var size = 1f
        private set
    private var pattern = sample(first, x, y, 1f)

    private fun sample(frame: Gray, cx: Float, cy: Float, scale: Float): IntArray {
        val out = IntArray(offsets.size * offsets.size)
        var i = 0
        for (dy in offsets) for (dx in offsets) out[i++] = frame.at(cx + dx * scale, cy + dy * scale)
        // Buang rata-rata supaya perubahan terang tidak mengganggu.
        val mean = out.sum() / out.size
        for (k in out.indices) out[k] -= mean
        return out
    }

    private fun difference(a: IntArray): Float {
        var total = 0
        for (k in a.indices) total += abs(a[k] - pattern[k])
        return total.toFloat() / a.size
    }

    /** Cari posisi baru. Bila tidak ada yang mirip (tertutup), posisi ditahan. */
    fun next(frame: Gray) {
        val reach = frame.width / 7
        var best = Float.MAX_VALUE
        var bestX = x
        var bestY = y
        var bestSize = size
        fun attempt(px: Float, py: Float, scale: Float) {
            // Sedikit lebih suka posisi dekat dan ukuran tetap.
            val score = difference(sample(frame, px, py, scale)) + (abs(px - x) + abs(py - y)) * 0.02f + abs(scale - size) * 4f
            if (score < best) {
                best = score
                bestX = px
                bestY = py
                bestSize = scale
            }
        }
        for (dy in -reach..reach step 3) for (dx in -reach..reach step 3) attempt(x + dx, y + dy, size)
        val coarseX = bestX
        val coarseY = bestY
        val from = size
        for (scale in floatArrayOf(from, from * 0.96f, from * 1.04f)) {
            for (dy in -2..2) for (dx in -2..2) attempt(coarseX + dx, coarseY + dy, scale.coerceIn(0.4f, 2.5f))
        }
        if (best > 40f) return
        x = bestX.coerceIn(0f, frame.width - 1f)
        y = bestY.coerceIn(0f, frame.height - 1f)
        size = bestSize
        if (best < 18f) {
            val seen = sample(frame, x, y, size)
            pattern = IntArray(seen.size) { (pattern[it] * 0.85f + seen[it] * 0.15f).roundToInt() }
        }
    }
}

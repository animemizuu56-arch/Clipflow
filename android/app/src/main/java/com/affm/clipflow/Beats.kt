package com.affm.clipflow

import kotlin.math.sqrt

/**
 * Cari ketukan dari puncak volume tiap 10 ms: lonjakan yang jauh di atas rata-rata sebelumnya.
 * Sederhana dan jalan di ponsel; cocok untuk lagu berketukan jelas.
 */
fun findBeats(peaks: FloatArray, window: Double = 0.01, minGap: Double = 0.28): List<Double> {
    if (peaks.size < 20) return emptyList()
    val flux = FloatArray(peaks.size)
    var sum = 0f
    for (i in peaks.indices) {
        val past = minOf(i, 12)
        flux[i] = if (past == 0) 0f else maxOf(0f, peaks[i] - sum / past)
        sum += peaks[i]
        if (i >= 12) sum -= peaks[i - 12]
    }
    val mean = flux.average().toFloat()
    val deviation = sqrt(flux.map { (it - mean) * (it - mean) }.average()).toFloat()
    val threshold = maxOf(mean + 1.4f * deviation, 0.04f)
    val beats = mutableListOf<Double>()
    for (i in 1 until flux.size - 1) {
        if (flux[i] >= threshold && flux[i] >= flux[i - 1] && flux[i] >= flux[i + 1]) {
            val t = i * window
            if (beats.isEmpty() || t - beats.last() >= minGap) beats.add(t)
        }
    }
    return beats
}

/** Ulangi ketukan musik sepanjang video (musik diputar berulang). */
fun loopBeats(beats: List<Double>, musicLength: Double, total: Double): List<Double> {
    if (musicLength <= 0.1) return beats.filter { it < total }
    return generateSequence(0.0) { it + musicLength }.takeWhile { it < total }
        .flatMap { base -> beats.asSequence().map { base + it } }.filter { it < total }.toList()
}

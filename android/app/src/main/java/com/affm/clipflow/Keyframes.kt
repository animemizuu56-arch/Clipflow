package com.affm.clipflow

/** Posisi, zoom, dan putaran pada satu waktu di video asli. x dan y bernilai -1 (kiri/atas) sampai 1. */
data class Keyframe(
    val time: Double,
    val zoom: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val rotation: Float = 0f,
    /** Cara bergerak MENUJU titik ini: halus, lurus, atau pantul. */
    val ease: String = "halus",
)

fun ease(kind: String, raw: Float): Float = when (kind) {
    "lurus" -> raw
    // Melewati tujuan sedikit lalu kembali.
    "pantul" -> { val u = raw - 1; 1 + 2.7f * u * u * u + 1.7f * u * u }
    else -> raw * raw * (3 - 2 * raw)
}

/** Nilai pada waktu t: diam di ujung, bergerak di antara dua keyframe. */
fun frameAt(keys: List<Keyframe>, t: Double): Keyframe {
    if (keys.isEmpty()) return Keyframe(t)
    val sorted = keys.sortedBy { it.time }
    val next = sorted.indexOfFirst { it.time > t }
    if (next == 0) return sorted.first().copy(time = t)
    if (next < 0) return sorted.last().copy(time = t)
    val a = sorted[next - 1]
    val b = sorted[next]
    val s = ease(b.ease, ((t - a.time) / (b.time - a.time)).toFloat())
    fun mix(from: Float, to: Float) = from + (to - from) * s
    return Keyframe(t, mix(a.zoom, b.zoom), mix(a.x, b.x), mix(a.y, b.y), mix(a.rotation, b.rotation), b.ease)
}

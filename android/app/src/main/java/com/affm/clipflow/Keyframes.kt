package com.affm.clipflow

/** Zoom dan posisi pada satu waktu di video asli. x dan y bernilai -1 (kiri/atas) sampai 1. */
data class Keyframe(val time: Double, val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f)

/** Nilai pada waktu t: diam di ujung, bergerak halus di antara dua keyframe. */
fun frameAt(keys: List<Keyframe>, t: Double): Keyframe {
    if (keys.isEmpty()) return Keyframe(t)
    val sorted = keys.sortedBy { it.time }
    val next = sorted.indexOfFirst { it.time > t }
    if (next == 0) return sorted.first().copy(time = t)
    if (next < 0) return sorted.last().copy(time = t)
    val a = sorted[next - 1]
    val b = sorted[next]
    val raw = ((t - a.time) / (b.time - a.time)).toFloat()
    val s = raw * raw * (3 - 2 * raw)
    return Keyframe(t, a.zoom + (b.zoom - a.zoom) * s, a.x + (b.x - a.x) * s, a.y + (b.y - a.y) * s)
}

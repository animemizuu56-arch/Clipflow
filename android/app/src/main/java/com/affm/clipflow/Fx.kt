package com.affm.clipflow

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** Tampilan bingkai video pada satu saat. Dipakai sama persis oleh pratinjau dan ekspor. */
data class Look(
    val zoom: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val rotation: Float = 0f,
    /** 0..1 memutih (kilat). */
    val flash: Float = 0f,
    /** 0..1 menggelap. */
    val dim: Float = 0f,
)

val JJ_STYLES = listOf("mati" to "Mati", "zoom" to "Zoom", "goyang" to "Goyang", "kilat" to "Kilat", "campur" to "Campur")
val TRANSITIONS = listOf("tidak" to "Tidak ada", "gelap" to "Gelap", "kilat" to "Kilat", "zoom" to "Zoom")
const val TRANSITION_SECONDS = 0.3

/** Kuat ketukan pada waktu t (1 tepat di ketukan, lalu meluruh) beserta nomor ketukannya. */
fun beatAt(beats: List<Double>, t: Double): Pair<Float, Int> {
    var index = beats.binarySearch(t + 0.001)
    if (index < 0) index = -index - 2
    if (index < 0) return 0f to -1
    val age = (t - beats[index]).coerceAtLeast(0.0)
    return (if (age > 0.45) 0f else exp(-age * 8).toFloat()) to index
}

/**
 * @param t waktu di hasil akhir
 * @param source waktu di video asli klip
 */
fun lookAt(project: Project, index: Int, t: Double, source: Double): Look {
    val clip = project.clips.getOrNull(index) ?: return Look()
    val key = frameAt(clip.keyframes, source)
    var zoom = key.zoom
    var x = key.x
    var y = key.y
    var rotation = key.rotation
    var flash = 0f
    var dim = 0f

    if (project.jj != "mati") {
        val (power, beat) = beatAt(project.beats, t)
        val force = power * project.jjPower
        if (force > 0f) {
            val age = (t - project.beats[beat]).toFloat()
            val style = if (project.jj == "campur") listOf("zoom", "goyang", "kilat")[beat % 3] else project.jj
            when (style) {
                "zoom" -> zoom *= 1 + 0.28f * force
                "goyang" -> {
                    zoom *= 1 + 0.2f * force
                    x += sin(age * 60) * 0.9f * force
                    rotation += sin(age * 45) * 6f * force
                }
                else -> {
                    flash = 0.75f * force
                    zoom *= 1 + 0.1f * force
                }
            }
        }
    }

    // Transisi: separuh di akhir klip sebelumnya, separuh di awal klip ini.
    val local = t - project.startOf(index)
    val remaining = clip.duration - local
    var kind = "tidak"
    var strength = 0f
    if (index > 0 && clip.transition != "tidak" && local < TRANSITION_SECONDS) {
        kind = clip.transition
        strength = (1 - local / TRANSITION_SECONDS).toFloat()
    }
    val next = project.clips.getOrNull(index + 1)
    if (next != null && next.transition != "tidak" && remaining < TRANSITION_SECONDS) {
        kind = next.transition
        strength = (1 - remaining / TRANSITION_SECONDS).toFloat()
    }
    strength = strength.coerceIn(0f, 1f)
    when (kind) {
        "gelap" -> dim = strength
        "kilat" -> flash = maxOf(flash, strength)
        "zoom" -> zoom *= 1 + 0.6f * strength * strength
    }
    // Geser saat goyang hanya terlihat bila gambar diperbesar.
    if (abs(x) > 1.5f) x = x.coerceIn(-1.5f, 1.5f)
    return Look(zoom, x, y, rotation, flash, dim)
}

/** Matriks warna 3x3 (baris demi baris) dan geseran terang: filter, lalu atur warna klip. */
fun colorOf(clip: Clip, look: Look): Pair<FloatArray, Float> {
    val filter = FILTERS.getValue(clip.filter).matrix()
    val saturate = Filter("", saturation = 1 + clip.saturation).matrix()
    val contrast = 1 + clip.contrast * 0.6f
    val keep = (1 - look.flash) * (1 - look.dim)
    val matrix = FloatArray(9) { i ->
        val row = i / 3
        val column = i % 3
        (0..2).sumOf { (saturate[row * 3 + it] * filter[it * 3 + column]).toDouble() }.toFloat() * contrast * keep
    }
    val offset = ((1 - contrast) * 0.5f + clip.brightness * 0.35f) * keep + look.flash * (1 - look.dim)
    return matrix to offset
}

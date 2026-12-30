package com.affm.clipflow

/**
 * Ubah titik video asli (0..1) menjadi titik bingkai hasil (0..1), dengan urutan yang sama seperti
 * ekspor: cermin, putar, pas-kan ke bingkai, lalu zoom keyframe.
 */
class Mapping(private val project: Project, private val clip: Clip) {
    private val turned = clip.turn % 180 != 0
    private val source = run {
        val w = if (clip.width > 0) clip.width else 9
        val h = if (clip.height > 0) clip.height else 16
        if (turned) h.toFloat() / w else w.toFloat() / h
    }
    private val fill = (source > project.aspect) == (project.fit == "crop")

    /** Ukuran video relatif terhadap bingkai. */
    val width = if (fill) source / project.aspect else 1f
    val height = if (fill) 1f else project.aspect / source

    private fun orient(u: Float, v: Float): Pair<Float, Float> {
        val m = if (clip.mirror) 1 - u else u
        return when (clip.turn) {
            90 -> 1 - v to m
            180 -> 1 - m to 1 - v
            270 -> v to 1 - m
            else -> m to v
        }
    }

    private fun restore(u: Float, v: Float): Pair<Float, Float> {
        val (a, b) = when (clip.turn) {
            90 -> v to 1 - u
            180 -> 1 - u to 1 - v
            270 -> 1 - v to u
            else -> u to v
        }
        return (if (clip.mirror) 1 - a else a) to b
    }

    fun toFrame(u: Float, v: Float, sourceTime: Double): Pair<Float, Float> {
        val (a, b) = orient(u, v)
        val key = frameAt(clip.keyframes, sourceTime)
        val x = 0.5f + (a - 0.5f) * width
        val y = 0.5f + (b - 0.5f) * height
        return 0.5f + (x - 0.5f) * key.zoom - key.x * (key.zoom - 1) / 2 to 0.5f + (y - 0.5f) * key.zoom - key.y * (key.zoom - 1) / 2
    }

    fun toVideo(x: Float, y: Float, sourceTime: Double): Pair<Float, Float> {
        val key = frameAt(clip.keyframes, sourceTime)
        val px = 0.5f + (x - 0.5f + key.x * (key.zoom - 1) / 2) / key.zoom
        val py = 0.5f + (y - 0.5f + key.y * (key.zoom - 1) / 2) / key.zoom
        return restore(0.5f + (px - 0.5f) / width, 0.5f + (py - 0.5f) / height)
    }
}
